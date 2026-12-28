package studio.rollport

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.os.StatFs
import android.util.Log
import androidx.core.database.sqlite.transaction
import java.io.ByteArrayOutputStream
import java.io.File

/** Private, disposable catalogue and rendered previews. Original files never enter this database. */
internal class AlbumCache(context: Context) : SQLiteOpenHelper(
    context.applicationContext, File(context.cacheDir, "album.db").absolutePath, null, 5
) {
    private val directory = context.cacheDir
    private var totalBytes: Long? = null
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE files (
            camera TEXT NOT NULL, handle INTEGER NOT NULL, name TEXT, size INTEGER,
            w INTEGER, h INTEGER, taken TEXT, storage INTEGER, parent INTEGER,
            PRIMARY KEY(camera,handle))""")
        db.execSQL("""CREATE TABLE thumbs (
            camera TEXT NOT NULL, photo TEXT NOT NULL, detail INTEGER NOT NULL,
            touched INTEGER NOT NULL, jpeg BLOB NOT NULL, PRIMARY KEY(camera,photo))""")
        db.execSQL("CREATE INDEX recent ON thumbs(touched)")
        addSignatures(db)
        addOrientation(db)
        addSourceAngle(db)
        addPreviewIndex(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) addSignatures(db)
        if (oldVersion < 3) addOrientation(db)
        if (oldVersion < 4) addSourceAngle(db)
        if (oldVersion < 5) addPreviewIndex(db)
    }

    private fun addOrientation(db: SQLiteDatabase) {
        // 0 = legacy, 1 = already upright, 2..8 = transform remaining on the stored JPEG.
        db.execSQL("ALTER TABLE thumbs ADD COLUMN orientation INTEGER NOT NULL DEFAULT 0")
    }

    private fun addSourceAngle(db: SQLiteDatabase) {
        // The full-size file's EXIF can differ from the already upright cached pixels.
        db.execSQL("ALTER TABLE thumbs ADD COLUMN source_angle INTEGER")
    }

    private fun addSignatures(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE thumbs ADD COLUMN signature BLOB")
    }

    private fun addPreviewIndex(db: SQLiteDatabase) {
        // Include pending rotations without reading a single JPEG during inventory.
        db.execSQL("DROP INDEX IF EXISTS covers")
        db.execSQL("CREATE INDEX covers ON thumbs(camera,photo,signature,orientation)")
    }

    // Unavailable cache space must never turn a successful camera read into a disconnect.
    private inline fun <T> optional(fallback: T, block: () -> T): T = try {
        block()
    } catch (e: SQLiteException) {
        Log.w("RollPort", "Cache unavailable: ${e.javaClass.simpleName}")
        fallback
    }

    fun catalogue(camera: String, restoreSta: Boolean = false): Map<Int, Photo?> = optional(emptyMap()) {
        val result = HashMap<Int, Photo?>()
        readableDatabase.rawQuery(
            "SELECT handle,name,size,w,h,taken,storage,parent FROM files WHERE camera=?", arrayOf(camera)
        ).use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getInt(0)
                if (rows.isNull(1)) result[id] = null
                else makePhoto(id, rows.getString(1), rows.getLong(2), rows.getInt(3), rows.getInt(4),
                    rows.getString(5), rows.getInt(6), rows.getInt(7))?.let { result[id] = it }
            }
        }
        if (restoreSta && result.values.any { it?.staAlias == true }) {
            val recovered = mutableMapOf<Int, Photo?>()
            readableDatabase.rawQuery("SELECT photo FROM thumbs WHERE camera=?", arrayOf(camera)).use { rows ->
                while (rows.moveToNext()) {
                    val native = nativePreviewKey(rows.getString(0)) ?: continue
                    val id = native.id.toInt()
                    val entry = result[id] ?: continue
                    if (entry.staAlias && entry.sameStaObject(native)) {
                        recovered[id] = native
                        result[id] = native
                    }
                }
            }
            update(camera, emptySet(), recovered)
        }
        result
    }

    fun update(camera: String, removed: Set<Int>, entries: Map<Int, Photo?>) {
        if (removed.isEmpty() && entries.isEmpty()) return
        optional(Unit) {
            writableDatabase.transaction(exclusive = false) {
                for (id in removed) delete("files", "camera=? AND handle=?", arrayOf(camera, id.toString()))
                if (entries.isNotEmpty()) {
                    compileStatement("INSERT OR REPLACE INTO files VALUES (?,?,?,?,?,?,?,?,?)").use { insert ->
                        for ((id, photo) in entries) {
                            insert.clearBindings()
                            insert.bindString(1, camera)
                            insert.bindLong(2, id.toLong())
                            if (photo != null) {
                                insert.bindString(3, photo.name)
                                insert.bindLong(4, photo.size)
                                insert.bindLong(5, photo.width.toLong())
                                insert.bindLong(6, photo.height.toLong())
                                insert.bindString(7, photo.taken)
                                insert.bindLong(8, photo.storageId.toLong())
                                insert.bindLong(9, photo.parentId.toLong())
                            }
                            insert.executeInsert()
                        }
                    }
                }
            }
        }
    }

    data class Tile(
        val bitmap: Bitmap, val compact: Boolean, val sourceAngle: Int? = null, val legacy: Boolean = false,
        val encodedPreview: ByteArray? = null
    )

    /** Some files have no embedded thumbnail. Build it from an image the user already opened. */
    fun rememberOpened(camera: String, photo: Photo, bitmap: Bitmap) {
        val exists = optional(true) {
            readableDatabase.rawQuery("SELECT 1 FROM thumbs WHERE camera=? AND photo=? AND orientation<>0",
                arrayOf(camera, photo.cacheKey())).use { it.moveToFirst() }
        }
        if (exists) return
        val scale = minOf(1f, 840f / maxOf(bitmap.width, bitmap.height))
        val tile = if (scale == 1f) bitmap else Bitmap.createScaledBitmap(bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        try {
            remember(camera, photo, Tile(tile, compact = false))
        } finally {
            if (tile !== bitmap) tile.recycle()
        }
    }

    fun thumbnail(camera: String, photo: Photo, dense: Boolean): Tile? = optional(null) {
        val args = arrayOf(camera, photo.cacheKey())
        val jpeg: ByteArray
        val touched: Long
        val compact: Boolean
        val orientation: Int
        val sourceAngle: Int?
        readableDatabase.rawQuery(
            "SELECT jpeg,touched,detail,orientation,source_angle FROM thumbs WHERE camera=? AND photo=?", args
        ).use {
            if (!it.moveToFirst()) return@optional null
            jpeg = it.getBlob(0)
            touched = it.getLong(1)
            compact = it.getInt(2) == 0
            orientation = it.getInt(3)
            sourceAngle = it.getInt(4).takeIf { angle -> angle in 1..8 }
        }
        val now = System.currentTimeMillis()
        if (now - touched > 3_600_000L) {
            writableDatabase.execSQL("UPDATE thumbs SET touched=? WHERE camera=? AND photo=?",
                arrayOf(now, camera, args[1]))
        }
        Photos.decode(jpeg, if (dense) 384 else 960)?.let {
            Tile(Photos.rotate(it, orientation), compact, sourceAngle, legacy = orientation == 0)
        }
    }

    /** Preserve the original cached bytes, including the resolution of detail previews. */
    fun orientLegacy(camera: String, photo: Photo, tile: Tile, sourceAngle: Int?): Tile {
        val orientation = previewOrientation(tile.bitmap.width, tile.bitmap.height, null, sourceAngle)
        val image = Photos.rotate(tile.bitmap, orientation)
        optional(Unit) {
            if (orientation == 1) {
                writableDatabase.execSQL("UPDATE thumbs SET orientation=1,source_angle=? WHERE camera=? AND photo=? AND orientation=0",
                    arrayOf(sourceAngle, camera, photo.cacheKey()))
            } else {
                writableDatabase.execSQL("UPDATE thumbs SET orientation=?,source_angle=?,signature=? WHERE camera=? AND photo=? AND orientation=0",
                    arrayOf(orientation, sourceAngle, fingerprint(image), camera, photo.cacheKey()))
            }
        }
        return Tile(image, tile.compact, sourceAngle)
    }

    /** An older build may have cached landscape pixels without checking the original's EXIF. */
    fun inventory(camera: String, legacy: MutableSet<String>): Map<String, ByteArray?> = optional(emptyMap()) {
        val present = HashMap<String, ByteArray?>()
        readableDatabase.rawQuery("SELECT photo,signature,orientation FROM thumbs WHERE camera=?", arrayOf(camera)).use { rows ->
            while (rows.moveToNext()) {
                val key = rows.getString(0)
                if (rows.getInt(2) == 0) legacy.add(key)
                else present[key] = if (rows.isNull(1)) null else rows.getBlob(1)
            }
        }
        present
    }

    // Take the sum once, then adjust it in the same critical section as each successful write.
    @Synchronized
    fun bytes(): Long = optional(PREVIEW_LIMIT) {
        totalBytes ?: readableDatabase.rawQuery("SELECT sum(length(jpeg)) FROM thumbs", null).use {
            it.moveToFirst()
            it.getLong(0).also { sum -> totalBytes = sum }
        }
    }

    // Use free bytes now. Reclaimable space could evict another app's files to cache previews.
    private fun available() = runCatching { StatFs(directory.path).availableBytes }.getOrDefault(0L)

    fun hasRoom() = canPrefetch(bytes(), available())

    fun hasTemporarySpace(size: Long) = size > 0 && size <= available() - STORAGE_RESERVE

    fun signature(camera: String, photo: Photo): ByteArray? = optional(null) {
        val args = arrayOf(camera, photo.cacheKey())
        // Do not read a large blob into the cursor window when only checking for
        // a cache hit. Old rows without a fingerprint can still backfill it.
        readableDatabase.rawQuery("SELECT signature FROM thumbs WHERE camera=? AND photo=?", args).use { rows ->
            if (!rows.moveToFirst()) return@optional null
            if (!rows.isNull(0)) return@optional rows.getBlob(0)
        }
        val image = readableDatabase.rawQuery(
            "SELECT jpeg FROM thumbs WHERE camera=? AND photo=? AND signature IS NULL", args
        ).use { rows ->
            if (!rows.moveToFirst()) return@optional null
            Photos.decode(rows.getBlob(0), 64)
        } ?: return@optional null
        val sample = fingerprint(image)
        image.recycle()
        writableDatabase.execSQL("UPDATE thumbs SET signature=? WHERE camera=? AND photo=? AND signature IS NULL",
            arrayOf(sample, camera, args[1]))
        sample
    }

    fun remember(camera: String, photo: Photo, tile: Tile, background: Boolean = false): ByteArray? {
        val bitmap = tile.bitmap
        val dense = tile.compact
        // Only upright camera JPEGs may skip encoding. All new rows can be displayed as-is.
        val jpeg = tile.encodedPreview ?: run {
            val buffer = ByteArrayOutputStream(32 * 1024)
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, if (dense) 82 else 89, buffer) ||
                buffer.size() > MAX_PREVIEW) return null
            buffer.toByteArray()
        }
        val sample = fingerprint(bitmap)
        return optional(null) {
            synchronized(this) {
                val db = writableDatabase
                val key = photo.cacheKey()
                val old = db.rawQuery("SELECT detail,length(jpeg) FROM thumbs WHERE camera=? AND photo=?",
                    arrayOf(camera, key)).use {
                    if (it.moveToFirst()) {
                        if (dense && it.getInt(0) > 0) return@optional sample
                        it.getLong(1)
                    } else 0L
                }
                val size = bytes()
                val free = available()
                if (free < STORAGE_RESERVE + jpeg.size || background && !canPrefetch(size, free)) {
                    return@optional null
                }
                var nextSize = size - old + jpeg.size
                db.transaction(exclusive = false) {
                    // When full, demand reads can evict an old preview. Speculative reads never
                    // chase their own evictions through a card larger than the cache.
                    if (nextSize > PREVIEW_LIMIT) {
                        val expired = ArrayList<Long>()
                        rawQuery("""SELECT rowid,length(jpeg) FROM thumbs
                            WHERE NOT (camera=? AND photo=?) ORDER BY touched""", arrayOf(camera, key)).use {
                            while (nextSize > PREVIEW_LIMIT - (32L shl 20) && it.moveToNext()) {
                                expired.add(it.getLong(0))
                                nextSize -= it.getLong(1)
                            }
                        }
                        for (ids in expired.chunked(256)) {
                            execSQL("DELETE FROM thumbs WHERE rowid IN (${ids.joinToString()})")
                        }
                    }
                    execSQL("""INSERT OR REPLACE INTO thumbs (camera,photo,detail,touched,jpeg,signature,orientation,source_angle)
                        VALUES (?,?,?,?,?,?,?,?)""",
                        arrayOf(camera, key, if (dense) 0 else 1, System.currentTimeMillis(), jpeg, sample, 1, tile.sourceAngle))
                }
                totalBytes = nextSize
                sample
            }
        }
    }
}

/** Pool 4x4 samples per cell to avoid classifying small changes in noise as a new scene. */
private fun fingerprint(bitmap: Bitmap): ByteArray {
    val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
    val pixels = IntArray(32 * 32)
    small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
    if (small !== bitmap) small.recycle()
    val sums = IntArray(8 * 8 * 3)
    for (i in pixels.indices) {
        val offset = ((i / 128) * 8 + (i % 32) / 4) * 3
        val color = pixels[i]
        sums[offset] += color shr 16 and 255
        sums[offset + 1] += color shr 8 and 255
        sums[offset + 2] += color and 255
    }
    return ByteArray(sums.size) { (sums[it] / 16).toByte() }
}
