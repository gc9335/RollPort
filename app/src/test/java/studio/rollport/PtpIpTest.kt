package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Independent loopback responder. Checks on-wire init, transaction numbers and data phases. */
class PtpIpTest {
    private class Peer(val socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        fun receive(kind: Int): ByteBuffer {
            val length = Integer.reverseBytes(input.readInt())
            assertEquals(kind, Integer.reverseBytes(input.readInt()))
            assertTrue(length in 8..2048)
            return ByteArray(length - 8).also { input.readFully(it) }.little()
        }
        fun send(kind: Int, body: ByteArray) {
            val header = le(8).putInt(8 + body.size).putInt(kind).array()
            // Deliberately split a header and its body across writes.
            output.write(header, 0, 3)
            output.write(header, 3, 5)
            output.write(body)
            output.flush()
        }
        fun command(op: Int, id: Int, vararg args: Int) {
            val p = receive(6)
            assertEquals(1, p.int)
            assertEquals(op, p.u16())
            assertEquals(id, p.int)
            args.forEach { assertEquals(it, p.int) }
            assertFalse(p.hasRemaining())
        }
        fun response(id: Int, code: Int = 0x2001) =
            send(7, le(6).putShort(code.toShort()).putInt(id).array())
        fun data(id: Int, value: ByteArray) {
            send(9, le(12).putInt(id).putLong(value.size.toLong()).array())
            val split = value.size / 2
            send(10, le(4).putInt(id).array() + value.copyOfRange(0, split))
            send(12, le(4).putInt(id).array() + value.copyOfRange(split, value.size))
            response(id)
        }
    }

    private fun simulation(partial: Boolean, serve: Peer.() -> Unit,
                           operations: List<Int> = emptyList(), resumeSerial: String? = null,
                           sta: Boolean = false,
                           interruptReconnect: Boolean = false,
                           client: (PtpIp) -> Unit) {
        val host = InetAddress.getLoopbackAddress()
        ServerSocket(0, 2, host).use { server ->
            server.soTimeout = 5000
            fun respond(serial: String) {
                server.accept().use { cmd ->
                    cmd.soTimeout = 5000
                    cmd.tcpNoDelay = true
                    val peer = Peer(cmd)
                    val hello = peer.receive(1)
                    assertEquals(65536, hello.getInt(hello.limit() - 4))
                    peer.send(2, le(4).putInt(19).array() + ByteArray(24))
                    server.accept().use { event ->
                        event.soTimeout = 5000
                        val channel = Peer(event)
                        assertEquals(19, channel.receive(3).int)
                        channel.send(4, byteArrayOf())
                        channel.send(13, byteArrayOf())
                        channel.receive(14)
                        peer.command(0x1002, 0, 1)
                        peer.response(0)
                        peer.command(0x1001, 1)
                        val capabilities = le(256).putShort(100).putInt(10).putShort(100)
                            .put(0).putShort(0).putInt(1 + operations.size)
                            .putShort(if (partial) 0x101b else 0x1009)
                        operations.forEach { capabilities.putShort(it.toShort()) }
                        capabilities.put(ByteArray(16))
                        for (word in listOf("NIKON", "Z 30", "1.00", serial)) {
                            capabilities.put((word.length+1).toByte()).put((word + "\u0000").toByteArray(Charsets.UTF_16LE))
                        }
                        peer.data(1, capabilities.array().copyOf(capabilities.position()))
                        serve(peer)
                        // Wait for the client to close before dropping its event socket.
                        runCatching { peer.input.read() }
                    }
                }
            }
            val task = FutureTask {
                respond("123")
                if (resumeSerial != null) respond(resumeSerial)
            }
            thread(isDaemon = true) { task.run() }
            try {
                var sockets = 0
                PtpIp.open(UUID.randomUUID(), sta = sta) {
                    if (++sockets == 3 && interruptReconnect) throw java.net.NoRouteToHostException("test route down")
                    Socket(host, server.localPort).apply { soTimeout = 5000; tcpNoDelay = true }
                }.use(client)
            } finally {
                task.get(7, TimeUnit.SECONDS)
            }
        }
    }

    private val photo = Photo(0xf1000001, "abc.NEF", 11, 800, 600, "", true)

    @Test fun openingThumbnailIsConsumedOnceAndCannotSurviveAReusedHandle() {
        val card = 0x10001
        val first = byteArrayOf(-1, -40, 1, 2, -1, -39)
        val next = byteArrayOf(-1, -40, 3, 4, -1, -39)
        simulation(false, {
            command(0x90c4, 2, 5)
            data(2, first)
            command(0x90c4, 3, 7)
            data(3, first)
            command(0x1004, 4)
            data(4, le(8).putInt(1).putInt(card).array())
            command(0x1007, 5, card, 0, 0)
            data(5, le(8).putInt(1).putInt(7).array())
            command(0x90c4, 6, 7)
            data(6, next)
        }, operations = listOf(0x90c4)) { camera ->
            camera.primeCompact(5)
            camera.primeCompact(5)
            assertArrayEquals(first, camera.thumbnail(5, dense = true))
            camera.primeCompact(7)
            assertArrayEquals(intArrayOf(7), camera.handles())
            assertArrayEquals(next, camera.thumbnail(7, dense = true))
        }
    }

    @Test fun optionalWarmupDoesNotDowngradeTheRequestedQualityOrHideBusyFiles() {
        val compact = byteArrayOf(-1, -40, 1, 2, -1, -39)
        val large = byteArrayOf(-1, -40, 3, 4, 5, -1, -39)
        simulation(false, {
            command(0x90c4, 2, 9)
            data(2, compact)
            command(0x920f, 3, 9)
            data(3, large)
            command(0x90c4, 4, 10)
            response(4, 0x2019)
            command(0x90c4, 5, 10)
            data(5, compact)
            command(0x90c4, 6, 11)
            response(6, 0x2009)
            command(0x90c4, 7, 11)
            data(7, compact)
        }, operations = listOf(0x90c4, 0x920f)) { camera ->
            camera.primeCompact(9)
            assertArrayEquals(large, camera.thumbnail(9, dense = false))
            camera.primeCompact(10)
            assertArrayEquals(compact, camera.thumbnail(10, dense = true))
            camera.primeCompact(11)
            assertArrayEquals(compact, camera.thumbnail(11, dense = true))
        }
    }

    @Test fun staCataloguePreviewAndOriginalStayOnTheSameSession() {
        val id = 0x29000073
        val card = 0x10001
        val root = le(26).putShort(0x4949).putShort(42).putInt(8).putShort(1)
            .putShort(274).putShort(3).putInt(1).putShort(6).putShort(0).putInt(0).array()
        val jpeg = byteArrayOf(-1, -40, -1, -32, 0, 4, 1, 2, -1, -31, 0, 34, 69, 120, 105, 102, 0, 0) +
            root + byteArrayOf(-1, -37, 0, 2, -1, -39)
        simulation(false, {
            command(0x1004, 2)
            data(2, le(8).putInt(1).putInt(card).array())
            command(0x1007, 3, card, 0, 0)
            data(3, le(8).putInt(1).putInt(id).array())
            command(0x1008, 4, id)
            response(4, 0x200f)
            command(0x9421, 5, id)
            data(5, le(8).putLong(jpeg.size.toLong()).array())
            command(0x9431, 6, id, 0, 0, jpeg.size, 0)
            data(6, jpeg)
            command(0x100a, 7, id)
            response(7, 0x200f)
            command(0x9431, 8, id, 0, 0, 96 * 1024, 0)
            data(8, jpeg)
            command(0x9431, 9, id, 0, 0, jpeg.size, 0)
            data(9, jpeg.copyOfRange(0, 4))
            command(0x9431, 10, id, 4, 0, jpeg.size - 4, 0)
            data(10, jpeg.copyOfRange(4, jpeg.size))
        }, operations = listOf(0x1007, 0x9421, 0x9431), sta = true) { camera ->
            assertEquals(id, camera.handles().single())
            val media = requireNotNull(camera.info(id))
            assertTrue(media.staAlias)
            assertFalse(camera.canUpgradeThumbnail)
            assertFalse(media.raw)
            // Neither call may insert a partial read between the scripted PTP transactions.
            assertEquals(6, camera.readOrientation(media))
            assertNull(camera.info(id + 1))
            assertArrayEquals(jpeg, camera.thumbnail(id, true))
            assertEquals(6, camera.readOrientation(media))
            val output = ByteArrayOutputStream()
            camera.copy(media, output) {}
            assertArrayEquals(jpeg, output.toByteArray())
            assertFalse(camera.isClosed)
        }
    }

    @Test fun staAsksOnlyForTheDeclaredApp1SegmentForAnEmbeddedThumbnail() {
        val card = 0x10001
        val id = 0x09000007
        val thumb = byteArrayOf(-1, -40, 12, 34, -1, -39)
        val tiff = le(8180).apply {
            putShort(0x4949).putShort(42).putInt(8)
            putShort(1).putShort(274).putShort(3).putInt(1).putInt(6).putInt(48)
            position(48)
            putShort(2)
            putShort(513).putShort(4).putInt(1).putInt(8000)
            putShort(514).putShort(4).putInt(1).putInt(thumb.size)
            position(8000)
            put(thumb)
        }.array()
        val header = byteArrayOf(-1, -40, -1, -31, 31, -4, 69, 120, 105, 102, 0, 0) + tiff
        simulation(false, {
            command(0x1004, 2)
            data(2, le(8).putInt(1).putInt(card).array())
            command(0x1007, 3, card, 0, 0)
            data(3, le(8).putInt(1).putInt(id).array())
            command(0x1008, 4, id)
            response(4, 0x200f)
            command(0x9421, 5, id)
            data(5, le(8).putLong(4_000_000L).array())
            command(0x9431, 6, id, 0, 0, 4096, 0)
            data(6, header.copyOf(4096))
            command(0x100a, 7, id)
            response(7, 0x200f)
            command(0x9431, 8, id, 0, 0, 8192, 0)
            data(8, header)
        }, listOf(0x1007, 0x9421, 0x9431), sta = true) { camera ->
            assertEquals(id, camera.handles().single())
            val media = requireNotNull(camera.info(id))
            assertArrayEquals(thumb, camera.visibleThumbnail(media, true))
            assertEquals(6, camera.knownOrientation(id))
        }
    }

    @Test fun staVerifiesCachedRawWithLateExifWithoutLoadingRawForTheGrid() {
        val id = 0x09190073
        val jpeg = id xor 0x20000000
        val card = 0x10001
        val header = le(65536).apply {
            putShort(0x4949).putShort(42).putInt(8)
            putShort(1).putShort(34665.toShort()).putShort(4).putInt(1).putInt(4800)
            position(4800)
            putShort(1).putShort(36867.toShort()).putShort(2).putInt(20).putInt(5200)
            position(5200)
            put("2026:10:05 18:34:13".toByteArray())
        }.array()
        val cached = Photo(id.toLong(), "DSC_0100.NEF", 24100000L, 5568, 3712,
            "20261005T183414", true, card, 110)
        simulation(false, {
            command(0x1004, 2)
            data(2, le(8).putInt(1).putInt(card).array())
            command(0x1007, 3, card, 0, 0)
            data(3, le(12).putInt(2).putInt(jpeg).putInt(id).array())
            command(0x1008, 4, id)
            response(4, 0x200f)
            for (tx in listOf(5, 7, 10, 13, 16)) {
                command(0x9421, tx, id)
                data(tx, le(8).putLong(cached.size).array())
                command(0x9431, tx + 1, id, 0, 0, 4096, 0)
                data(tx + 1, header.copyOf(4096))
                if (tx != 5) {
                    command(0x9431, tx + 2, id, 4096, 0, header.size - 4096, 0)
                    data(tx + 2, header.copyOfRange(4096, header.size))
                }
            }
        }, operations = listOf(0x1007, 0x9421, 0x9431), sta = true) { camera ->
            assertEquals(2, camera.handles().size)
            val undated = requireNotNull(camera.info(id))
            assertTrue(undated.taken.isEmpty())
            assertEquals(cached, camera.info(id, cached))
            val different = cached.copy(taken = "20261005T183424")
            val actual = requireNotNull(camera.info(id, different))
            assertNotEquals(different, actual)
            assertEquals("20261005T183413", actual.taken)
            val mate = Photo(jpeg.toLong(), "DSC_0100.JPG", 7_123_456L, 5568, 3712,
                "20261005T183414", false, card, 110)
            assertSame(undated, camera.info(id, undated, mate))
            val wrongMate = mate.copy(taken = "20261005T183424")
            assertEquals("20261005T183413", camera.info(id, undated, wrongMate)?.taken)
        }
    }

    @Test fun staCancellingBetweenPreviewReadsKeepsTheNextRequestInSync() {
        val id = 0x29190073
        val jpeg = id xor 0x20000000
        val card = 0x10001
        val bytes = le(440 * 1024).apply {
            putShort(0x4949).putShort(42).putInt(8)
            putShort(2)
            putShort(306).putShort(2).putInt(20).putInt(80)
            putShort(330).putShort(4).putInt(1).putInt(130)
            position(80)
            put("2026:10:05 18:34:13".toByteArray())
            position(130)
            putShort(2)
            putShort(513).putShort(4).putInt(1).putInt(380 * 1024)
            putShort(514).putShort(4).putInt(1).putInt(60 * 1024)
            position(380 * 1024)
            putShort(0xd8ff.toShort())
            putShort(capacity() - 2, 0xd9ff.toShort())
        }.array()
        val prefix = 384 * 1024
        val rawSize = 24_100_000L
        simulation(false, {
            command(0x1004, 2)
            data(2, le(8).putInt(1).putInt(card).array())
            command(0x1007, 3, card, 0, 0)
            data(3, le(12).putInt(2).putInt(jpeg).putInt(id).array())
            command(0x1008, 4, id)
            response(4, 0x200f)
            for ((tx, count) in listOf(5 to 4096, 7 to prefix, 9 to prefix)) {
                command(0x9421, tx, id)
                data(tx, le(8).putLong(rawSize).array())
                command(0x9431, tx + 1, id, 0, 0, count, 0)
                data(tx + 1, bytes.copyOf(count))
            }
            command(0x9431, 11, id, prefix, 0, bytes.size - prefix, 0)
            data(11, bytes.copyOfRange(prefix, bytes.size))
        }, operations = listOf(0x1007, 0x9421, 0x9431), sta = true) { camera ->
            assertEquals(2, camera.handles().size)
            val raw = requireNotNull(camera.info(id))
            val cover = Photo(jpeg.toLong(), "DSC_0100.JPG", 7_123_456L, 5568, 3712,
                "20261005T183414", false, card, 110)
            val shot = Shot(cover.id, cover, raw)
            assertNull(camera.pairedPreview(shot.copy(cover = cover.copy(storageId = card + 1))) {})
            var reads = 0
            assertThrows(kotlinx.coroutines.CancellationException::class.java) {
                camera.pairedPreview(shot) {
                    if (++reads == 2) throw kotlinx.coroutines.CancellationException("photo changed")
                }
            }
            assertFalse(camera.isClosed)
            val preview = requireNotNull(camera.pairedPreview(shot) {})
            assertArrayEquals(bytes.copyOfRange(380 * 1024, bytes.size), preview.bytes)
        }
    }

    @Test fun visibleStaPhotoWithoutEmbeddedPreviewUsesTailOnly() {
        val id = 0x09000100
        val bytes = ByteArray(101_200).apply {
            this[0] = -1
            this[1] = -40
            this[2] = -1
            this[3] = -37
            this[lastIndex - 1] = -1
            this[lastIndex] = -39
        }
        val head = 96 * 1024
        simulation(false, {
            command(0x1004, 2)
            data(2, le(8).putInt(1).putInt(65537).array())
            command(0x1007, 3, 65537, 0, 0)
            data(3, le(8).putInt(1).putInt(id).array())
            command(0x1008, 4, id)
            response(4, 0x200f)
            command(0x9421, 5, id)
            data(5, le(8).putLong(bytes.size.toLong()).array())
            command(0x9431, 6, id, 0, 0, 4096, 0)
            data(6, bytes.copyOf(4096))
            command(0x100a, 7, id)
            response(7, 0x200f)
            command(0x9431, 8, id, 0, 0, head, 0)
            data(8, bytes.copyOf(head))
            command(0x9431, 9, id, head, 0, bytes.size - head, 0)
            data(9, bytes.copyOfRange(head, bytes.size))
        }, operations = listOf(0x1007, 0x9421, 0x9431), sta = true) { camera ->
            val photo = requireNotNull(camera.info(camera.handles().single()))
            assertNull(camera.thumbnail(id, dense = true))
            assertArrayEquals(bytes, camera.visibleThumbnail(photo, false))
        }
    }

    @Test fun apOrUnsupportedStaDoesNotUseNikonExtendedReads() {
        for (sta in listOf(false, true)) {
            simulation(false, {
                command(0x1008, 2, 1)
                response(2, 0x200f)
            }, operations = if (sta) listOf(0x1007) else listOf(0x9421, 0x9431), sta = sta) { camera ->
                assertEquals(0x200f, assertThrows(CameraResponse::class.java) { camera.info(1) }.code)
            }
        }
    }

    @Test fun foregroundResumeKeepsAHealthySession() {
        simulation(false, {
            command(0x1001, 2)
            data(2, byteArrayOf())
        }) { original ->
            assertNull(original.resumeConnection())
            assertFalse(original.isClosed)
        }
    }

    @Test fun foregroundResumeReopensOnlyTheSameDevice() {
        simulation(false, {}, resumeSerial = "123") { original ->
            original.close()
            requireNotNull(original.resumeConnection()).use {
                assertEquals(original.identity, it.identity)
                assertFalse(it.isClosed)
            }
        }
        simulation(false, {}, resumeSerial = "456") { original ->
            original.close()
            assertThrows(IOException::class.java) { original.resumeConnection() }
        }
    }

    @Test fun backgroundRecoveryWaitsForRouteAndRejectsAnotherCamera() {
        var notices = 0
        simulation(false, {}, resumeSerial = "123", interruptReconnect = true) { first ->
            first.close()
            val recovered = runBlocking { first.recoverConnection { notices++ } }
            requireNotNull(recovered).use {
                assertEquals(first.identity, it.identity)
                assertFalse(it.isClosed)
            }
        }
        assertEquals(1, notices)
        simulation(false, {}, resumeSerial = "456") { first ->
            first.close()
            assertThrows(IOException::class.java) { runBlocking { first.recoverConnection { notices++ } } }
        }
        assertEquals(1, notices)
    }

    @Test fun fullAndDensePreviewUseDifferentNikonSizes() {
        val jpeg = byteArrayOf(-1, -40, 2, -1, -39)
        simulation(false, {
            command(0x920f, 2, 8)
            data(2, jpeg)
            command(0x90c4, 3, 8)
            data(3, jpeg)
            command(0x920f, 4, 9)
            response(4, 0x2005)
            command(0x90c4, 5, 9)
            data(5, byteArrayOf())
            command(0x100a, 6, 9)
            data(6, jpeg)
        }, listOf(0x920f, 0x90c4)) { camera ->
            assertTrue(camera.canUpgradeThumbnail)
            assertArrayEquals(jpeg, camera.thumbnail(8))
            assertArrayEquals(jpeg, camera.thumbnail(8, true))
            assertArrayEquals(jpeg, camera.thumbnail(9))
            assertFalse(camera.canUpgradeThumbnail)
        }
    }

    @Test fun fullTileToViewerReusesOnlyTheFhdJpegAndInvalidatesOnRefresh() {
        val full = byteArrayOf(-1, -40, 1, -1, -39)
        val medium = byteArrayOf(-1, -40, 2, -1, -39)
        val changed = byteArrayOf(-1, -40, 3, -1, -39)
        simulation(false, {
            command(0x920f, 2, 7)
            send(9, le(12).putInt(2).putLong(full.size.toLong()).array())
            send(10, le(4).putInt(2).array() + full.take(2))
            send(12, le(4).putInt(2).array() + full.drop(2))
            response(2)
            command(0x90c4, 3, 7)
            data(3, medium)
            command(0x1004, 4)
            data(4, le(4).putInt(0).array())
            command(0x920f, 5, 7)
            data(5, changed)
        }, listOf(0x90c4, 0x920f)) { camera ->
            assertArrayEquals(full, camera.thumbnail(7))
            assertArrayEquals(full, camera.largeThumbnail(7))
            assertArrayEquals(medium, camera.thumbnail(7, true))
            assertArrayEquals(full, camera.largeThumbnail(7))
            assertTrue(camera.handles().isEmpty())
            assertArrayEquals(changed, camera.largeThumbnail(7))
        }
    }

    @Test fun overviewDoesNotRequestFhdWhenMediumIsUnsupported() {
        val jpeg = byteArrayOf(-1, -40, 2, -1, -39)
        simulation(false, {
            command(0x90c4, 2, 7)
            response(2, 0x2005)
            command(0x100a, 3, 7)
            data(3, jpeg)
        }, listOf(0x920f, 0x90c4)) { camera ->
            assertArrayEquals(jpeg, camera.thumbnail(7, true))
        }
    }

    @Test fun sizedAndUnknownLengthPreviewsKeepAllBytes() {
        val jpeg = ByteArray(690_501) { (it * 5).toByte() }.apply {
            set(0, -1)
            set(1, -40)
        }
        simulation(false, {
            command(0x920f, 2, 1)
            data(2, jpeg)
            command(0x920f, 3, 2)
            send(9, le(12).putInt(3).putLong(-1).array())
            send(12, le(4).putInt(3).array() + jpeg)
            response(3)
        }, listOf(0x920f)) { camera ->
            assertArrayEquals(jpeg, camera.thumbnail(1))
            assertArrayEquals(jpeg, camera.thumbnail(2))
        }
    }

    @Test fun staRegistersOnlyAfterUserEntersDisplayedDigits() {
        simulation(false, {
            command(0x952b, 2)
            data(2, le(8).putInt(4).put(byteArrayOf(0, 2, 0, 8)).array())
            command(0x935a, 3, 0x2001)
            response(3)
        }, listOf(0x952b, 0x935a)) { camera ->
            assertTrue(camera.requiresPairing)
            runBlocking {
                camera.registerHost { request ->
                    assertEquals(PairRequest("Z 30", 4), request)
                    "0208"
                }
            }
        }
    }

    @Test fun staIncorrectCodeNeverConfirms() {
        simulation(false, {
            command(0x952b, 2)
            data(2, le(8).putInt(4).put("8091".toByteArray()).array())
            assertEquals(-1, input.read())
        }, listOf(0x952b, 0x935a)) { camera ->
            assertThrows(IOException::class.java) { runBlocking { camera.registerHost { "8092" } } }
        }
    }

    @Test fun rejectsMalformedStaChallengeAndKeepsReadSessions() {
        assertFalse(setOf(0x952b, 0x935a, 0x1007, 0x1008, 0x1009).isStaPairingProfile())
        assertFalse(setOf(0x952b).isStaPairingProfile())
        assertThrows(IOException::class.java) { pairingDigits(byteArrayOf(4, 0, 0, 0, 1)) }
        assertThrows(IOException::class.java) { pairingDigits(byteArrayOf(4, 0, 0, 0, 1, 2, 3, 14)) }
    }

    @Test fun busyRetryUnsignedHandlesAndFullObject() {
        val bytes = "hello world".toByteArray()
        simulation(false, {
            command(0x1004, 2)
            response(2, 0x2019)
            command(0x1004, 3)
            data(3, le(8).putInt(1).putInt(0x10001).array())
            command(0x1007, 4, 0x10001, 0, 0)
            data(4, le(8).putInt(1).putInt(photo.id.toInt()).array())
            command(0x1009, 5, photo.id.toInt())
            data(5, bytes)
        }) { camera ->
            assertEquals("Z 30", camera.model)
            assertEquals(photo.id.toInt(), camera.handles().single())
            val output = ByteArrayOutputStream()
            val progress = mutableListOf<Long>()
            camera.copy(photo, output) { progress.add(it) }
            assertArrayEquals(bytes, output.toByteArray())
            assertEquals(11L, progress.last())
        }
    }

    @Test fun tinyPacketsAreWrittenInBoundedBlocksAndEmptyEndFlushesTheTail() {
        val bytes = ByteArray(581_509) { (it * 19).toByte() }
        val origin = photo.copy(size = bytes.size.toLong())
        simulation(false, {
            command(0x1009, 2, origin.id.toInt())
            send(9, le(12).putInt(2).putLong(origin.size).array())
            for (from in bytes.indices step 8191) {
                send(10, le(4).putInt(2).array() + bytes.copyOfRange(from, minOf(bytes.size, from + 8191)))
            }
            send(12, le(4).putInt(2).array())
            response(2)
        }) { camera ->
            val output = ByteArrayOutputStream()
            val progress = mutableListOf<Long>()
            camera.copy(origin, output) { progress.add(it) }
            assertArrayEquals(bytes, output.toByteArray())
            assertEquals(listOf(262144L, 524288L, origin.size), progress)
        }
    }

    @Test fun foregroundSaveReusesOnlyTheAlreadyReadPrefixOnTheWire() {
        val start = VisibleJpeg.STEP.toInt()
        val bytes = ByteArray(start + 360_000) { (it % 251).toByte() }
        val original = photo.copy(size = bytes.size.toLong())
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, start)
            data(2, bytes.copyOfRange(0, start))
            command(0x101b, 3, photo.id.toInt(), start, bytes.size - start)
            data(3, bytes.copyOfRange(start, bytes.size))
        }) { camera ->
            assertTrue(camera.canReadRanges)
            val out = ByteArrayOutputStream()
            out.write(camera.part(photo.id.toInt(), 0, start)!!)
            val reports = mutableListOf<Long>()
            camera.copyFrom(original, out, start.toLong()) { reports.add(it) }
            assertTrue(reports.all { it > start })
            assertEquals(original.size, reports.last())
            assertArrayEquals(bytes, out.toByteArray())
        }
    }

    @Test fun cannotAppendNonRangeTransfersOrInvalidOffsets() {
        simulation(false, {}) { camera ->
            assertFalse(camera.canReadRanges)
            for (start in listOf(-1L, 1L, photo.size + 1L)) {
                assertThrows(IllegalArgumentException::class.java) {
                    camera.copyFrom(photo, ByteArrayOutputStream(), start) {}
                }
            }
        }
    }

    @Test fun partialProgressReflectsWrittenBytesAcrossRequests() {
        val block = 2 * 1024 * 1024
        val step = 256 * 1024
        val bytes = ByteArray(block + step + 17) { (it % 251).toByte() }
        val original = photo.copy(size = bytes.size.toLong())
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, block)
            data(2, bytes.copyOfRange(0, block))
            command(0x101b, 3, photo.id.toInt(), block, bytes.size - block)
            data(3, bytes.copyOfRange(block, bytes.size))
        }) { camera ->
            val output = ByteArrayOutputStream()
            val progress = mutableListOf<Long>()
            camera.copy(original, output) {
                assertEquals(output.size().toLong(), it)
                progress.add(it)
            }
            assertArrayEquals(bytes, output.toByteArray())
            assertEquals((1L..9L).map { it * step } + original.size, progress)
        }
    }

    @Test fun pipedFileWritesFinishInOrderBeforeProgressAndIncludeTheTail() {
        val block = 2 * 1024 * 1024
        val bytes = ByteArray(block + 1024 * 1024 + 19) { ((it * 23) % 251).toByte() }
        val original = photo.copy(size = bytes.size.toLong())
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, block)
            data(2, bytes.copyOfRange(0, block))
            command(0x101b, 3, photo.id.toInt(), block, bytes.size - block)
            data(3, bytes.copyOfRange(block, bytes.size))
        }) { camera ->
            val target = File.createTempFile("rollport", ".jpg")
            try {
                val reports = mutableListOf<Long>()
                target.outputStream().use { file ->
                    camera.copy(original, file) {
                        assertEquals(file.channel.size(), it)
                        reports.add(it)
                    }
                }
                assertEquals((1..12).map { it * 256L * 1024 } + original.size, reports)
                assertArrayEquals(bytes, target.readBytes())
            } finally {
                target.delete()
            }
        }
    }

    @Test fun lastBlockWriteFailureIsReportedAndCannotPublishSuccess() {
        val size = 1024 * 1024
        val original = photo.copy(size = size.toLong())
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, size)
            data(2, ByteArray(size))
        }) { camera ->
            val target = File.createTempFile("rollport", ".jpg")
            try {
                val reports = mutableListOf<Long>()
                object : FileOutputStream(target) {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        if (channel.size() == 0L) Thread.sleep(3)
                        if (channel.size() + len == original.size) throw IOException("storage full")
                        super.write(b, off, len)
                    }
                }.use { file ->
                    val error = assertThrows(IOException::class.java) {
                        camera.copy(original, file) { reports.add(it) }
                    }
                    assertEquals("storage full", error.message)
                }
                assertEquals(3 * 256L * 1024, target.length())
                assertEquals(target.length(), reports.last())
                assertTrue(camera.isClosed)
            } finally {
                target.delete()
            }
        }
    }

    @Test fun cancellingInsidePartialReadDrainsOnlyThisRequestAndKeepsSession() {
        val block = 2 * 1024 * 1024
        val original = photo.copy(size = block * 2L)
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, block)
            data(2, ByteArray(block))
            command(0x101b, 3, photo.id.toInt(), 0, 1)
            data(3, byteArrayOf(42))
        }) { camera ->
            val progress = mutableListOf<Long>()
            val output = ByteArrayOutputStream()
            assertThrows(CancellationException::class.java) {
                camera.copy(original, output) {
                    progress.add(it)
                    throw CancellationException("test interrupted save")
                }
            }
            assertEquals(block, output.size())
            assertFalse(camera.isClosed)
            assertArrayEquals(byteArrayOf(42), camera.part(photo.id.toInt(), 0, 1))
            assertEquals(listOf(256L * 1024), progress)
        }
    }

    @Test fun rejectedLargerReadRetriesSameOffsetWithoutDuplicatingBytesOrClosingSession() {
        val block = 2 * 1024 * 1024
        val original = photo.copy(size = 3L * block + 7)
        val bytes = ByteArray(original.size.toInt()) { (it % 239).toByte() }
        simulation(true, {
            var offset = 0
            var tx = 2
            var rejected = false
            while (offset < bytes.size) {
                val p = receive(6)
                assertEquals(1, p.int)
                assertEquals(0x101b, p.u16())
                assertEquals(tx, p.int)
                assertEquals(original.id.toInt(), p.int)
                assertEquals(offset, p.int)
                val size = p.int
                if (size > block) {
                    assertFalse(rejected)
                    rejected = true
                    response(tx++, 0x201d)
                } else {
                    assertEquals(minOf(block, bytes.size - offset), size)
                    data(tx++, bytes.copyOfRange(offset, offset + size))
                    offset += size
                }
            }
            command(0x101b, tx, original.id.toInt(), 3, 1)
            data(tx, byteArrayOf(bytes[3]))
        }) { camera ->
            val result = ByteArrayOutputStream()
            var last = 0L
            camera.copy(original, result) {
                assertTrue(it > last)
                assertEquals(result.size().toLong(), it)
                last = it
            }
            assertEquals(original.size, last)
            assertArrayEquals(bytes, result.toByteArray())
            assertArrayEquals(byteArrayOf(bytes[3]), camera.part(original.id.toInt(), 3, 1))
        }
    }

    @Test fun partialObjectContinuesShortChunks() {
        val bytes = "hello world".toByteArray()
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, 11)
            data(2, bytes.copyOfRange(0, 4))
            command(0x101b, 3, photo.id.toInt(), 4, 7)
            data(3, bytes.copyOfRange(4, 11))
        }) { camera ->
            val output = ByteArrayOutputStream()
            val progress = mutableListOf<Long>()
            camera.copy(photo, output) { progress.add(it) }
            assertArrayEquals(bytes, output.toByteArray())
            assertEquals(listOf(4L, 11L), progress)
        }
    }

    @Test fun fallbackOnUnsupportedPartialRead() {
        simulation(true, {
            command(0x101b, 2, photo.id.toInt(), 0, 11)
            response(2, 0x2005)
            command(0x1009, 3, photo.id.toInt())
            data(3, ByteArray(11))
        }) { camera ->
            val out = ByteArrayOutputStream()
            camera.copy(photo, out) {}
            assertEquals(11, out.size())
        }
    }

    @Test fun incorrectTransactionIdAbortsStream() {
        simulation(false, {
            command(0x1009, 2, photo.id.toInt())
            send(9, le(12).putInt(55).putLong(11).array())
        }) { camera ->
            assertThrows(IOException::class.java) { camera.copy(photo, ByteArrayOutputStream()) {} }
            assertTrue(camera.isClosed)
        }
    }

    @Test fun oversizedOrTruncatedDataCannotSucceed() {
        simulation(false, {
            command(0x1009, 2, photo.id.toInt())
            send(9, le(12).putInt(2).putLong(Int.MAX_VALUE.toLong()).array())
        }) { camera ->
            assertThrows(IOException::class.java) { camera.copy(photo, ByteArrayOutputStream()) {} }
        }
        simulation(false, {
            command(0x1009, 2, photo.id.toInt())
            send(9, le(12).putInt(2).putLong(11).array())
            send(12, le(5).putInt(2).put(9).array())
            response(2)
        }) { camera ->
            assertThrows(IOException::class.java) { camera.copy(photo, ByteArrayOutputStream()) {} }
        }
    }
}
