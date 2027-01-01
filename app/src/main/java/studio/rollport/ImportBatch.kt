package studio.rollport

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/** A retry contains the exact original files. A late RAW companion, a reused PTP
 * handle, or a changed destination must never silently change the user's request. */
internal class ImportBatch private constructor(
    val camera: String,
    private val folder: String?,
    val files: List<Photo>,
    private val names: Map<Long, Photo>,
    private val owners: Map<Long, Long>
) {
    fun published(photo: Photo): Photo = names[photo.id] ?: photo

    fun shotsWritten(ids: Set<Long>) = ids.mapNotNullTo(hashSetOf()) { owners[it] }.size

    fun without(completed: Set<Long>): ImportBatch? {
        if (completed.isEmpty()) return this
        val missing = files.filterNot { it.id in completed }
        return if (missing.isEmpty()) null else ImportBatch(camera, folder, missing, names, owners)
    }

    fun targets(identity: String, target: String?) = identity == camera && folder == target

    fun matches(identity: String, target: String?, shots: List<Shot>): Boolean {
        if (!targets(identity, target)) return false
        val remaining = files.toHashSet()
        for (shot in shots) {
            remaining.remove(shot.cover)
            shot.companionRaw?.let(remaining::remove)
            if (remaining.isEmpty()) return true
        }
        return false
    }

    fun writeTo(output: OutputStream) {
        if (files.size !in 1..MAX_FILES) throw IOException("Invalid batch size")

        val digest = MessageDigest.getInstance("SHA-256")
        val checked = DigestOutputStream(output, digest)
        val data = DataOutputStream(checked.buffered())
        val budget = TextBudget()

        data.writeInt(MAGIC)
        data.writeInt(VERSION)
        budget.write(data, camera)
        data.writeBoolean(folder != null)
        if (folder != null) budget.write(data, folder)
        data.writeInt(files.size)

        for (photo in files) {
            val owner = owners[photo.id] ?: throw IOException("Missing batch owner")
            data.writeLong(photo.id)
            budget.write(data, photo.name)
            data.writeLong(photo.size)
            data.writeInt(photo.width)
            data.writeInt(photo.height)
            budget.write(data, photo.taken)
            data.writeBoolean(photo.raw)
            data.writeInt(photo.storageId)
            data.writeInt(photo.parentId)
            data.writeLong(owner)

            val alias = names[photo.id]
            data.writeBoolean(alias != null)
            if (alias != null) {
                budget.write(data, alias.name)
                budget.write(data, alias.taken)
            }
        }

        data.flush()
        output.write(digest.digest())
        output.flush()
    }

    companion object {
        private const val MAGIC = 0x52504254
        private const val VERSION = 1
        private const val MAX_FILES = 100_000
        private const val MAX_TEXT_CHARS = 32_768
        private const val MAX_TOTAL_CHARS = 4 * 1024 * 1024
        private const val DIGEST_SIZE = 32

        private class TextBudget {
            private var remaining = MAX_TOTAL_CHARS

            private fun consume(length: Int) {
                if (length !in 0..MAX_TEXT_CHARS || length > remaining) {
                    throw IOException("Invalid batch text length")
                }
                remaining -= length
            }

            fun write(data: DataOutputStream, value: String) {
                consume(value.length)
                data.writeInt(value.length)
                data.writeChars(value)
            }

            fun read(data: DataInputStream): String {
                val length = data.readInt()
                consume(length)
                if (length == 0) return ""
                return String(CharArray(length) { data.readChar() })
            }
        }

        private fun DataInputStream.readFlag(): Boolean = when (readUnsignedByte()) {
            0 -> false
            1 -> true
            else -> throw IOException("Invalid batch flag")
        }

        fun readFrom(input: InputStream): ImportBatch? {
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                val checked = DigestInputStream(input.buffered(), digest)
                val data = DataInputStream(checked)
                val budget = TextBudget()

                if (data.readInt() != MAGIC || data.readInt() != VERSION) return null

                val camera = budget.read(data)
                val folder = if (data.readFlag()) budget.read(data) else null
                val count = data.readInt()
                if (count !in 1..MAX_FILES) return null

                val files = ArrayList<Photo>()
                val names = mutableMapOf<Long, Photo>()
                val owners = mutableMapOf<Long, Long>()

                repeat(count) {
                    val id = data.readLong()
                    if (owners.containsKey(id)) return null

                    val photo = Photo(
                        id = id,
                        name = budget.read(data),
                        size = data.readLong(),
                        width = data.readInt(),
                        height = data.readInt(),
                        taken = budget.read(data),
                        raw = data.readFlag(),
                        storageId = data.readInt(),
                        parentId = data.readInt()
                    )
                    owners[id] = data.readLong()
                    if (data.readFlag()) {
                        if (!photo.staAlias) return null
                        names[id] = photo.copy(
                            name = budget.read(data),
                            taken = budget.read(data)
                        )
                    }
                    files.add(photo)
                }

                checked.on(false)
                val expected = ByteArray(DIGEST_SIZE)
                data.readFully(expected)
                if (!MessageDigest.isEqual(digest.digest(), expected)) return null
                if (data.read() != -1) return null

                ImportBatch(camera, folder, files, names, owners)
            } catch (_: IOException) {
                null
            }
        }

        fun create(
            identity: String, folder: String?, selected: List<Shot>, format: DownloadFormat,
            include: ((Photo) -> Boolean)? = null
        ): ImportBatch? {
            val queue = downloadQueue(selected, format)
            val files = if (include == null) queue else queue.filter(include)
            if (files.isEmpty()) return null
            val names = mutableMapOf<Long, Photo>()
            val owners = mutableMapOf<Long, Long>()
            fun record(shot: Shot, file: Photo) {
                if (include != null && !include(file)) return
                owners[file.id] = shot.id
                if (file.staAlias && shot.paired) names[file.id] = shot.publication(file)
            }
            for (shot in selected) {
                shot.jpeg?.let { record(shot, it) }
                if (format == DownloadFormat.BOTH) shot.negative?.let { record(shot, it) }
            }
            return ImportBatch(identity, folder, files, names, owners)
        }
    }
}
