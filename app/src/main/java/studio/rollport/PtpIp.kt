package studio.rollport

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.DigestOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** CIPA DC-005 PTP/IP. Card operations are read-only. New STA host registration requires approval. */
internal class PtpIp private constructor(
    private val command: Socket,
    private val events: Socket,
    private val sta: Boolean,
    private val log: (String) -> Unit,
    private val reconnect: () -> PtpIp
) : Camera {
    private val input = DataInputStream(command.getInputStream().buffered(128 * 1024))
    private val output = command.getOutputStream()
    private val scratch = ByteArray(256 * 1024)
    private val spare = lazy { ByteArray(scratch.size) }
    // No worker thread is started until a slow file write has actually been observed.
    private val diskWriter = Executors.newSingleThreadExecutor { task ->
        Thread(task, "RollPort-write").apply { isDaemon = true }
    }
    private var transaction = 0
    private lateinit var device: PtpDevice
    private var partial = false
    private val window = TransferWindow()
    override val model get() = device.model
    override val identity get() = device.model + "/" + device.serial
    @Volatile private var closed = false
    @Volatile override var mediaRevision = 0L
        private set
    val isClosed get() = closed

    companion object {
        const val PORT = 15740

        fun open(guid: UUID, sta: Boolean = false, log: (String) -> Unit = {}, socket: () -> Socket): PtpIp {
            val cmd = socket()
            var event: Socket? = null
            try {
                val name = "RollPort\u0000".toByteArray(Charsets.UTF_16LE)
                val request = le(20 + name.size).putLong(guid.mostSignificantBits)
                    .putLong(guid.leastSignificantBits).put(name).putInt(0x10000)
                cmd.getOutputStream().frame(1, request)
                val ack = DataInputStream(cmd.getInputStream()).control(2)
                requireTransfer(ack.remaining() >= 4, "相机握手响应不完整")
                event = socket()
                event.getOutputStream().frame(3, le(4).putInt(ack.int))
                DataInputStream(event.getInputStream()).control(4)
                event.soTimeout = 0
                val transport = PtpIp(cmd, event, sta, log) { open(guid, sta, log, socket) }
                transport.startEvents()
                transport.initialize()
                return transport
            } catch (e: Exception) {
                runCatching { event?.close() }
                runCatching { cmd.close() }
                throw e
            }
        }

        private fun OutputStream.frame(type: Int, payload: ByteBuffer = le(0)) {
            val length = payload.position()
            write(le(length + 8).putInt(length + 8).putInt(type).put(payload.array(), 0, length).array())
            flush()
        }

        private fun DataInputStream.number(): Int = Integer.reverseBytes(readInt())
        private fun DataInputStream.control(expected: Int): ByteBuffer {
            val length = number()
            val type = number()
            requireTransfer(length in 8..65536, "相机握手包长度错误")
            if (type == 5) throw IOException("相机拒绝连接，请退出 SnapBridge 后重开相机 Wi-Fi")
            requireTransfer(type == expected, "未收到相机握手确认")
            return ByteArray(length - 8).also { readFully(it) }.little()
        }
    }

    private fun startEvents() {
        thread(name = "RollPort events", isDaemon = true) {
            try {
                val stream = DataInputStream(events.getInputStream().buffered())
                while (!closed) {
                    val length = stream.number()
                    val type = stream.number()
                    requireTransfer(length in 8..65536)
                    val payload = ByteArray(length - 8)
                    stream.readFully(payload)
                    when (type) {
                        // DevicePropChanged (battery, exposure, etc.) can fire continuously.
                        8 -> if (payload.size < 2 || payload.little().u16() != 0x4006) mediaRevision++
                        13 -> events.getOutputStream().frame(14)
                    }
                }
            } catch (_: IOException) {
                if (!closed) close()
            }
        }
    }

    private fun initialize() {
        // OpenSession itself uses transaction zero. All in-session requests start at 1.
        try {
            data(0x1002, 0, 1)
        } catch (e: CameraResponse) {
            if (e.code != 0x201e) throw e
        }
        device = data(0x1001, 256 * 1024).device()
        partial = 0x101b in device.operations
        if (sta) {
            val media = listOf(0x1007, 0x1008, 0x100a, 0x101b, 0x9010, 0x90c4, 0x920f,
                0x9421, 0x9431, 0x9434, 0x9435, 0x9803, 0x9805).filter { it in device.operations }
            log("STA 机身能力 · " + media.joinToString(" ") { it.toString(16) })
        }
    }

    fun keepAlive() {
        data(0x1001, 256 * 1024)
    }

    /** Reuse only the original bound network and endpoint. Never run discovery or pairing here. */
    fun resumeConnection(): PtpIp? {
        if (!closed) {
            try {
                keepAlive()
            } catch (e: IOException) {
                if (!closed) return null
            }
        }
        if (!closed) return null
        val next = reconnect()
        if (next.identity != identity || next.requiresPairing) {
            next.close()
            throw IOException("相机已更换或需要重新配对，请重新连接")
        }
        return next
    }

    /** Android can report the Wi-Fi route before it can open the replacement socket.
     * Retry transport failures only. A changed device or a pairing request must stop here. */
    suspend fun recoverConnection(onRetry: () -> Unit): PtpIp? {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return resumeConnection()
            } catch (e: IOException) {
                if (attempt == 3 || e !is SocketException && e !is SocketTimeoutException && e !is EOFException) throw e
                if (attempt == 0) onRetry()
                delay(500L shl attempt++)
            }
        }
    }

    val requiresPairing get() = device.operations.isStaPairingProfile()

    suspend fun registerHost(ask: suspend (PairRequest) -> String) {
        requireTransfer(requiresPairing, "相机不在配对状态")
        var challenge = data(0x952b, 4096)
        var attempts = 0
        while ((challenge.isEmpty() || challenge.size >= 4 && challenge.little().int == 0) && attempts++ < 8) {
            kotlinx.coroutines.delay(250)
            challenge = data(0x952b, 4096)
        }
        val expected = pairingDigits(challenge)
        val entered = ask(PairRequest(model, expected.length))
        requireTransfer(entered == expected, "验证码不匹配，请在机身重新开始配对")
        data(0x935a, 0, 0x2001)
    }

    private var extended = false
    private val storageByHandle = HashMap<Int, Int>()
    private val exifEnds = HashMap<Int, Int>()
    // If a visible tile follows prefetch, reuse its prefix when EXIF had no thumbnail.
    // Bound this separately from the disk cache to at most four 96 KiB prefixes.
    private val pendingJpegHeaders = LinkedHashMap<Int, ByteArray>()
    fun takeMissingPreviewPrefix(handle: Int) = pendingJpegHeaders.remove(handle)
    // A detailed tile and the viewer ask Nikon for the exact same FHD JPEG.
    // Only retain compressed previews for this enumeration, never original files.
    private val recentFhd = LinkedHashMap<Int, ByteArray>(16, 0.75f, true)
    private var fhdBytes = 0

    private fun retainFhd(handle: Int, jpeg: ByteArray) {
        val limit = 4 * 1024 * 1024
        if (jpeg.size > limit) return
        while (recentFhd.size >= 12 || fhdBytes + jpeg.size > limit) {
            fhdBytes -= recentFhd.remove(recentFhd.keys.first())!!.size
        }
        recentFhd[handle] = jpeg
        fhdBytes += jpeg.size
    }
    private val unavailablePreviews = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
    // Guarded by the same session mutex as all other PTP reads. These bytes live
    // only until the grid asks for them. A full refresh may reuse old handles.
    private val openingPreviews = mutableMapOf<Int, ByteArray>()

    fun primeCompact(handle: Int) {
        if (handle in openingPreviews || 0x90c4 !in device.operations || 0x90c4 in unavailablePreviews) return
        val jpeg = try {
            picture(handle, dense = true)
        } catch (_: CameraResponse) {
            // Optional preview refused, including DeviceBusy. Normal visible
            // reads can retry or choose a different representation.
            null
        }
        if (jpeg != null && jpeg.size <= 256 * 1024) openingPreviews[handle] = jpeg
    }

    override val canUpgradeThumbnail get() = 0x920f in device.operations && 0x920f !in unavailablePreviews
    private val embeddedAngles = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    override fun knownOrientation(handle: Int) = embeddedAngles[handle]

    override fun handles(): IntArray {
        storageByHandle.clear()
        openingPreviews.clear()
        exifEnds.clear()
        pendingJpegHeaders.clear()
        recentFhd.clear()
        fhdBytes = 0
        embeddedAngles.clear()
        val ids = liveHandles()
        if (sta) log("STA 读卡 · ${ids.size} 个对象")
        return ids
    }

    // Polling for new files must not evict the viewer's staged previews and orientation metadata.
    override fun liveHandles(): IntArray {
        val storage = data(0x1004, 65536).ids()
        val result = ArrayList<Int>()
        for (id in storage) {
            if (id and 0xffff == 0) continue // slot without media
            try {
                val ids = data(0x1007, 4_000_004, id, 0, 0).ids()
                if (sta) ids.forEach { storageByHandle[it] = id }
                if (storage.size == 1) return ids
                ids.forEach { result.add(it) }
            } catch (e: CameraResponse) {
                if (e.code != 0x2013) throw e // StoreNotAvailable
            }
        }
        return result.toIntArray()
    }

    override fun info(handle: Int) = info(handle, null)

    fun info(handle: Int, previous: Photo?, cachedMate: Photo? = null): Photo? {
        if (!extended) {
            try {
                return data(0x1008, 65536, handle).photo(handle)
            } catch (e: CameraResponse) {
                if (!sta || e.code != 0x200f || 0x9421 !in device.operations || 0x9431 !in device.operations) throw e
                log("STA · ${e.message}，改用机身公布的 Nikon 文件信息接口")
                extended = true
            }
        }
        // Only consider handles from the authenticated session's own catalogue.
        val storage = storageByHandle[handle] ?: return null
        if ((handle ushr 24) == 0x11 && (handle and 0x3fff) == 0) return null
        val length = data(0x9421, 64, handle).nikonSize()
        if (length !in 1..0xfffffffeL) return null
        val count = minOf(4096L, length).toInt()
        val prefix = data(0x9431, count, handle, 0, 0, count, 0)
        requireTransfer(prefix.size == count, "未完整收到照片信息，请重新读取")
        var photo = staPhoto(handle, storage, length, prefix, previous) ?: return null
        // An embedded JPEG is wholly inside APP1. Avoid requesting the rest
        // of the old 96 KiB window for every thumbnail on an STA connection.
        exifEnds.remove(handle)
        if (!photo.raw && length > 96 * 1024) {
            val end = jpegTiffRange(prefix)?.last?.plus(1)
            if (end != null && end in 16 until 96 * 1024) exifEnds[handle] = end
        }
        sourceOrientation(prefix)?.let { embeddedAngles[handle] = it }
        // A JPEG supplies the date while listing a new pair. When verifying a cached
        // native NEF, however, the camera's own Exif time is required for identity.
        val range = handle ushr 24
        val pairedHandle = (range == 0x09 || range == 0x29) &&
            storageByHandle[handle xor 0x20000000] == storage
        val verifyTime = previous?.raw == true && (previous.taken.isNotEmpty() && photo != previous ||
            cachedMate != null && cachedMate.taken.isNotEmpty() && photo.taken.isEmpty())
        if (photo.raw && (verifyTime || !pairedHandle && photo.taken.isEmpty()) && length > count) {
            val tailSize = minOf(64L * 1024, length).toInt() - count
            val tail = data(0x9431, tailSize, handle, count, 0, tailSize, 0)
            requireTransfer(tail.size == tailSize, "未完整收到 NEF 文件信息，请重新读取")
            photo = staPhoto(handle, storage, length, prefix + tail, previous) ?: return null
        }
        return if (pairedHandle && photo.raw) photo.restoreUndatedStaRaw(previous, cachedMate) else photo
    }

    val usesNikonFiles get() = extended

    fun pairedPreview(shot: Shot, checkActive: () -> Unit): StaPairPreview? {
        val raw = shot.companionRaw ?: return null
        val handle = raw.id.toInt()
        if (!extended || storageByHandle[handle] != raw.storageId ||
            storageByHandle[shot.cover.id.toInt()] != shot.cover.storageId) return null
        return readStaPairPreview(shot, { data(0x9421, 64, handle).nikonSize() }) { offset, count ->
            checkActive()
            part(handle, offset, count)
        }
    }

    override fun thumbnail(handle: Int, dense: Boolean) = readThumbnail(handle, dense, 0L)

    override fun visibleThumbnail(photo: Photo, dense: Boolean) =
        readThumbnail(photo.id.toInt(), dense, if (photo.raw) 0L else photo.size)

    private fun readThumbnail(handle: Int, dense: Boolean, visibleJpegSize: Long): ByteArray? {
        picture(handle, dense)?.let { return it }
        if (0x100a !in unavailablePreviews) {
            try {
                return data(0x100a, 4 * 1024 * 1024, handle)
            } catch (e: CameraResponse) {
                if (!extended || e.code !in listOf(0x200f, 0x2005)) throw e
                unavailablePreviews.add(0x100a)
                log("STA 预览 · 使用照片内嵌缩略图")
            }
        }
        if (!extended || handle !in storageByHandle) return null
        // Prefetch never follows a missing JPEG thumbnail into a full original.
        val exifEnd = exifEnds[handle]
        val headSize = if (visibleJpegSize in 1L..(96L * 1024)) visibleJpegSize.toInt()
            else exifEnd ?: (96 * 1024)
        val header = pendingJpegHeaders.remove(handle)
            ?: data(0x9431, headSize, handle, 0, 0, headSize, 0)
        val jpeg = header.size >= 2 && header[0] == 0xff.toByte() && header[1] == 0xd8.toByte()
        val tiff = if (jpeg) jpegTiff(header) else header
        sourceOrientation(tiff)?.let { embeddedAngles[handle] = it }
        embeddedThumb(tiff)?.let { return it }
        if (jpeg) {
            // The final bytes in APP1 can themselves be an EOI marker. They do
            // not mean that the complete source file was received.
            val image = if (exifEnd != null && visibleJpegSize == 0L) null
            else completeSmallJpeg(header, visibleJpegSize) { offset, count ->
                part(handle, offset, count)
            }
            if (image == null && (visibleJpegSize == 0L || visibleJpegSize in LARGE_GRID_JPEG)) {
                if (pendingJpegHeaders.size >= 4) pendingJpegHeaders.remove(pendingJpegHeaders.keys.first())
                pendingJpegHeaders[handle] = header
            }
            return image
        }
        val preview = nefPreview(header, Long.MAX_VALUE) ?: return null
        return preview.readJpeg(header) { offset, size -> part(handle, offset, size) }
    }
    override fun largeThumbnail(handle: Int): ByteArray? = picture(handle, false)

    private fun picture(handle: Int, dense: Boolean): ByteArray? {
        val compact = openingPreviews.remove(handle)
        if (!dense) recentFhd[handle]?.let { return it }
        for (op in if (dense) listOf(0x90c4) else listOf(0x920f, 0x90c4)) {
            if (op == 0x90c4 && compact != null) return compact
            if (op !in device.operations || op in unavailablePreviews) continue
            try {
                val bytes = data(op, 12 * 1024 * 1024, handle)
                if (bytes.size >= 4 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte()) {
                    if (op == 0x920f) retainFhd(handle, bytes)
                    return bytes
                }
            } catch (e: CameraResponse) {
                if (e.code == 0x2005 || extended && e.code == 0x200f) unavailablePreviews.add(op)
            }
        }
        return null
    }

    override fun part(handle: Int, offset: Long, size: Int): ByteArray? {
        if (extended) return data(0x9431, size, handle, offset.toInt(), 0, size, 0)
        if (!partial) return null
        return try {
            data(0x101b, size, handle, offset.toInt(), size)
        } catch (_: CameraResponse) {
            null
        }
    }

    val canReadRanges get() = partial || extended

    override fun copy(photo: Photo, output: OutputStream, progress: (Long) -> Unit) =
        copyFrom(photo, output, 0L, progress)

    /** The caller has already written [start] bytes from this exact session and object. */
    fun copyFrom(photo: Photo, output: OutputStream, start: Long, progress: (Long) -> Unit) {
        require(start in 0..photo.size && (start == 0L || canReadRanges))
        val handle = photo.id.toInt()
        var offset = start
        // Report committed writes within each request. On cancellation drain just
        // this PTP transaction before leaving, so the next selection can reuse it.
        while ((partial || extended) && offset < photo.size) {
            val size = window.size(photo.size - offset)
            var cancelled: CancellationException? = null
            var reported = 0L
            val onWrite: (Long) -> Unit = { received ->
                if (received < size && cancelled == null) {
                    try {
                        progress(offset + received)
                        reported = received
                    } catch (e: CancellationException) {
                        cancelled = e
                    }
                }
            }
            val started = System.nanoTime()
            val count = try {
                if (extended) request(0x9431, intArrayOf(handle, offset.toInt(), 0, size.toInt(), 0), output, size, onWrite)
                else request(0x101b, intArrayOf(handle, offset.toInt(), size.toInt()), output, size, onWrite)
            } catch (e: CameraResponse) {
                if (window.retrySmaller(size, e.code)) continue
                if (extended || offset > 0 || e.code !in listOf(0x2005, 0x2006, 0x201d)) throw e
                partial = false
                break
            }
            cancelled?.let { throw it }
            requireTransfer(count in 1..size, "分块读取提前结束")
            window.completed(size, count, System.nanoTime() - started)
            offset += count
            if (reported != count) progress(offset)
        }
        if (!partial && !extended) {
            val received = request(0x1009, intArrayOf(handle), output, photo.size, progress)
            requireTransfer(received == photo.size, "原片长度不符，未保存")
        }
    }

    // PTP typically announces the exact JPEG length. Reuse that buffer directly instead
    // of expanding a ByteArrayOutputStream and copying a second FHD image on every tile.
    private class Payload : ByteArrayOutputStream() {
        fun reserve(length: Long) {
            if (length > 0 && count == 0) buf = ByteArray(length.toInt())
        }
        fun receive(input: DataInputStream, length: Int) {
            // The transaction has already checked both the declaration and the limit.
            input.readFully(buf, count, length)
            count += length
        }
        fun finish(): ByteArray = if (count == buf.size) buf else toByteArray()
    }

    private fun data(op: Int, maxBytes: Int, vararg params: Int): ByteArray {
        val buffer = Payload()
        request(op, params, buffer, maxBytes.toLong()) {}
        return buffer.finish()
    }

    private fun request(op: Int, params: IntArray, target: OutputStream, limit: Long, progress: (Long) -> Unit): Long {
        var retries = 0
        while (true) {
            try {
                // Only local file sinks can be written off-thread. The camera still has one
                // reader, one transaction and at most one disk write in flight.
                val writer = if (limit >= 1024 * 1024 && (target is FileOutputStream || target is DigestOutputStream)) {
                    FileBlocks(target, spare, diskWriter, progress)
                } else null
                return writer.use { readTransaction(op, params, target, limit, progress, it) }
            } catch (e: CameraResponse) {
                if (e.code != 0x2019 || retries >= 3) throw e
                Thread.sleep(100L shl retries++)
            } catch (e: Exception) {
                // Never issue another request on a partially consumed stream.
                close()
                throw e
            }
        }
    }

    private fun readTransaction(
        op: Int, params: IntArray, target: OutputStream, limit: Long, progress: (Long) -> Unit,
        writer: FileBlocks?
    ): Long {
        val id = transaction++
        val payload = le(10 + params.size * 4).putInt(1).putShort(op.toShort()).putInt(id)
        params.forEach { payload.putInt(it) }
        output.frame(6, payload)
        var expected: Long? = null
        var received = 0L
        var buffered = 0
        var block = scratch
        var ended = false
        while (true) {
            val length = input.number().toLong() and 0xffffffffL
            val type = input.number()
            requireTransfer(length >= 8)
            when (type) {
                9 -> {
                    requireTransfer(length == 20L && expected == null && input.number() == id)
                    val declared = java.lang.Long.reverseBytes(input.readLong())
                    requireTransfer(declared == -1L || declared in 0..limit, "相机返回的数据超过预期大小")
                    if (target is Payload) target.reserve(declared)
                    expected = declared
                }
                10, 12 -> {
                    requireTransfer(length >= 12 && expected != null && !ended && input.number() == id)
                    var left = length - 12
                    val declared = expected ?: throw IOException("缺少数据起始包")
                    requireTransfer(received + left <= limit && (declared == -1L || received + left <= declared))
                    while (left > 0) {
                        val n = minOf(left, (block.size - buffered).toLong()).toInt()
                        if (target is Payload && declared >= 0L) target.receive(input, n)
                        else {
                            // PTP packets can be only a few KiB. Reuse the existing
                            // scratch space and coalesce adjacent writes to MediaStore.
                            input.readFully(block, buffered, n)
                            buffered += n
                        }
                        left -= n
                        received += n
                        if (buffered == block.size) {
                            if (writer != null) {
                                block = writer.submit(block, received)
                            } else {
                                target.write(block, 0, buffered)
                                progress(received)
                            }
                            buffered = 0
                        }
                    }
                    ended = type == 12
                    if (ended) writer?.finish()
                    if (ended && buffered > 0) {
                        target.write(block, 0, buffered)
                        buffered = 0
                        progress(received)
                    }
                }
                7 -> {
                    requireTransfer(length in 14..34 && (length - 14) % 4 == 0L)
                    val code = java.lang.Short.reverseBytes(input.readShort()).toInt() and 0xffff
                    requireTransfer(input.number() == id, "相机事务号不匹配")
                    repeat(((length - 14) / 4).toInt()) { input.number() }
                    if (code != 0x2001) {
                        requireTransfer(received == 0L, "传输未完成")
                        throw CameraResponse(code, op)
                    }
                    requireTransfer(expected == null || ended && (expected == -1L || expected == received), "相机数据提前结束")
                    return received
                }
                13 -> {
                    requireTransfer(length == 8L)
                    output.frame(14)
                }
                14 -> requireTransfer(length == 8L)
                else -> throw IOException("不支持的相机数据包 $type")
            }
        }
    }

    override fun close() {
        closed = true
        runCatching { command.close() }
        runCatching { events.close() }
        diskWriter.shutdown()
    }
}
