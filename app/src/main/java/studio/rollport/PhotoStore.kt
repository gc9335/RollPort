package studio.rollport

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import java.io.File
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.provider.OpenableColumns
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId

internal class PhotoStore(context: Context, val folder: DownloadFolder = DownloadFolder.read(context)) {
    private val app = context.applicationContext
    private val resolver = context.contentResolver
    private val records = context.getSharedPreferences("saved", Context.MODE_PRIVATE)
    private val publications = AtomicLong()
    val revision: Long get() = publications.get()
    private val gallery = Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    companion object {
        private const val ALBUM = "Pictures/RollPort/"
        private var startupChecked = false
    }

    /** A killed process cannot run publish's finally block. Only the previous process's
     * unpublished rows in our own default album are disposable. Never touch user folders.
     * All inserts, including local watermark export, cross this barrier before starting. */
    fun discardAbandonedWrites() = synchronized(PhotoStore::class.java) {
        if (startupChecked) return@synchronized
        startupChecked = true
        val where = "${Media.IS_PENDING} = 1 AND ${Media.OWNER_PACKAGE_NAME} = ? AND ${Media.RELATIVE_PATH} = ?"
        val args = arrayOf(app.packageName, ALBUM)
        val columns = arrayOf(Media._ID, Media.IS_PENDING, Media.OWNER_PACKAGE_NAME, Media.RELATIVE_PATH)
        try {
            // On Android 10+ the normal gallery view hides unfinished rows even with
            // an explicit IS_PENDING predicate. Include them for this cleanup only.
            @Suppress("DEPRECATION")
            val pending = MediaStore.setIncludePending(gallery)
            val stale = mutableListOf<Long>()
            resolver.query(pending, columns, where, args, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getInt(1) == 1 && cursor.getString(2) == app.packageName &&
                        cursor.getString(3) == ALBUM) stale += cursor.getLong(0)
                }
            }
            for (id in stale) resolver.delete(ContentUris.withAppendedId(pending, id), where, args)
        } catch (_: RuntimeException) {
            // Providers that cannot prove ownership can expire their pending rows normally.
        }
    }

    private fun key(identity: String, photo: Photo): String {
        val fields = listOf(identity, photo.name, photo.taken, photo.size, photo.width, photo.height)
        val scope = folder.tree?.let { "$it\u0000" }.orEmpty()
        val bytes = MessageDigest.getInstance("SHA-256").digest((scope + fields.joinToString("\u0000")).toByteArray())
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }

    fun hasRecords() = records.all.isNotEmpty()

    /** Check only this app's recorded MediaStore IDs. A document tree can refer to
     * any provider, so that path retains its per-document freshness check. */
    suspend fun savedInAlbum(identity: String, shots: List<Shot>): Set<Long> =
        savedFiles(identity, shots.asSequence().flatMap { it.files(DownloadFormat.BOTH) })

    suspend fun savedFiles(identity: String, photos: Sequence<Photo>): Set<Long> {
        val entries = records.all
        if (entries.isEmpty()) return emptySet()
        val context = currentCoroutineContext()
        if (folder.tree != null) return photos.mapNotNull { photo ->
            context.ensureActive()
            if (saved(identity, photo)) photo.id else null
        }.toSet()
        val known = photos.mapNotNull { photo ->
            context.ensureActive()
            val id = entries[key(identity, photo)] as? Long ?: return@mapNotNull null
            id to photo
        }
        return verifiedDownloads(known, ::publishedSizes) { photo ->
            context.ensureActive()
            saved(identity, photo)
        }
    }

    // A null cursor or unsupported selection falls back to checking individual URIs.
    private fun publishedSizes(ids: List<Long>): Map<Long, Long>? = runCatching {
        val columns = if (android.os.Build.VERSION.SDK_INT >= 30)
            arrayOf(Media._ID, Media.SIZE, Media.IS_PENDING, Media.IS_TRASHED)
        else arrayOf(Media._ID, Media.SIZE, Media.IS_PENDING)
        val selection = "${Media._ID} IN (${ids.joinToString(",") { "?" }})"
        resolver.query(gallery, columns, selection, ids.map { it.toString() }.toTypedArray(), null)?.use { rows ->
            val sizes = HashMap<Long, Long>()
            while (rows.moveToNext()) {
                if (rows.getInt(2) == 0 && (rows.columnCount == 3 || rows.getInt(3) == 0))
                    sizes[rows.getLong(0)] = rows.getLong(1)
            }
            sizes
        }
    }.getOrNull()

    fun saved(identity: String, photo: Photo): Boolean {
        if (folder.tree != null) {
            val doc = records.getString(key(identity, photo), null)?.let(Uri::parse) ?: return false
            return runCatching {
                resolver.query(doc, arrayOf(OpenableColumns.SIZE), null, null, null)
                    ?.use { it.moveToFirst() && it.getLong(0) == photo.size } == true
            }.getOrDefault(false)
        }
        val id = records.getLong(key(identity, photo), -1)
        if (id < 0L) return false
        return runCatching {
            val columns = if (android.os.Build.VERSION.SDK_INT >= 30) arrayOf(Media.SIZE, Media.IS_PENDING, Media.IS_TRASHED)
                else arrayOf(Media.SIZE, Media.IS_PENDING)
            resolver.query(ContentUris.withAppendedId(gallery, id),
                columns, null, null, null)?.use {
                it.moveToFirst() && it.getLong(0) == photo.size && it.getInt(1) == 0 && (it.columnCount < 3 || it.getInt(2) == 0)
            } == true
        }.getOrDefault(false)
    }

    // Only our published MediaStore originals. Custom document providers may be remote.
    fun openSavedJpeg(identity: String, photo: Photo): InputStream? {
        if (folder.tree != null || photo.raw || !saved(identity, photo)) return null
        val id = records.getLong(key(identity, photo), -1L)
        if (id < 0L) return null
        return resolver.openInputStream(ContentUris.withAppendedId(gallery, id))
    }

    suspend fun save(
        identity: String, photo: Photo, publication: Photo, beforePublish: suspend () -> Unit = {},
        write: (FileOutputStream) -> Unit
    ) {
        val key = key(identity, photo)
        publish(publication.name, captureTime(publication.taken), photo.size, write, beforePublish) { uri ->
            // Record only closed, size-checked files, just before making them visible.
            // A still-pending MediaStore row can never pass saved() after a crash.
            val edit = records.edit()
            if (folder.tree != null) edit.putString(key, uri.toString())
            else edit.putLong(key, ContentUris.parseId(uri))
            requireTransfer(edit.commit(), "无法记录保存结果，请检查手机空间")
        }
        publications.incrementAndGet()
    }

    suspend fun saveCopy(
        stem: String, taken: LocalDateTime?, beforePublish: suspend () -> Unit, write: (FileOutputStream) -> Unit
    ) {
        publish(stem.take(180) + "_RollPort.jpg", taken, null, write, beforePublish)
    }

    private suspend fun publish(
        name: String, taken: LocalDateTime?, expected: Long?, write: (FileOutputStream) -> Unit,
        beforePublish: suspend () -> Unit = {}, record: (Uri) -> Unit = {}
    ): Uri {
        val mime = when (name.substringAfterLast('.').lowercase()) {
            "nef" -> "image/x-nikon-nef"
            "nrw" -> "image/x-nikon-nrw"
            else -> "image/jpeg"
        }
        val tree = folder.tree
        val uri = if (tree != null) {
            try {
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                // createDocument creates a new entry even when a same-named photo already exists.
                DocumentsContract.createDocument(resolver, parent, mime, name)
            } catch (e: Exception) {
                throw IOException("无法写入所选文件夹，请重新选择保存位置", e)
            } ?: throw IOException("请重新选择可写的保存位置")
        } else {
            discardAbandonedWrites()
            val values = ContentValues().apply {
                put(Media.DISPLAY_NAME, name)
                put(Media.MIME_TYPE, mime)
                put(Media.RELATIVE_PATH, ALBUM)
                put(Media.IS_PENDING, 1)
                if (taken != null) put(Media.DATE_TAKEN, taken.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            }
            resolver.insert(gallery, values) ?: throw IOException("无法创建相册文件，请检查可用空间")
        }
        var published = false
        try {
            val fd = resolver.openFileDescriptor(uri, "w") ?: throw IOException("无法写入相册")
            android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd).use { file ->
                write(file)
                file.flush()
                val length = file.channel.size()
                requireTransfer(length > 0 && (expected == null || length == expected), "照片长度校验失败")
            }
            beforePublish()
            currentCoroutineContext().ensureActive()
            record(uri)
            currentCoroutineContext().ensureActive()
            if (tree == null) {
                val publish = ContentValues().apply { put(Media.IS_PENDING, 0) }
                requireTransfer(resolver.update(uri, publish, null, null) == 1, "无法完成相册保存")
            }
            published = true
            // The system DocumentsProvider may have indexed a large NEF midway through writing.
            // Refresh only the completed file, and only for an Android local storage provider.
            if (tree != null && uri.authority == "com.android.externalstorage.documents") {
                runCatching {
                    val id = DocumentsContract.getDocumentId(uri)
                    if (id.startsWith("primary:")) {
                        val path = File(Environment.getExternalStorageDirectory(), id.substringAfter(':'))
                        MediaScannerConnection.scanFile(app, arrayOf(path.absolutePath), arrayOf(mime), null)
                    }
                }
            }
            return uri
        } finally {
            if (!published) runCatching {
                if (tree == null) resolver.delete(uri, null, null) else DocumentsContract.deleteDocument(resolver, uri)
            }
        }
    }
}
