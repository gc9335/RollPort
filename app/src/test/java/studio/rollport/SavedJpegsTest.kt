package studio.rollport

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedJpegsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val photo = requireNotNull(makePhoto(9, "DSC_7125.JPG", 6, 2, 1, "20261224T173300"))
    private val data = byteArrayOf(1, 2, 3, 4, 5, 6)
    private val receipts = SavedJpegs()

    @Test fun exactPublishedSourceCanBeStagedButNotAnotherHandleOrSession() {
        val dest = ByteArrayOutputStream()
        receipts.remember(photo, dest) { it.write(data) }
        assertArrayEquals(data, dest.toByteArray())
        val target = tmp.newFile()
        assertTrue(receipts.restore(photo, target, { data.inputStream() }) {})
        assertArrayEquals(data, target.readBytes())
        assertFalse(receipts.restore(photo.copy(id = 10), target, { error("wrong photo") }) {})
        receipts.clear()
        assertFalse(receipts.restore(photo, target, { error("session closed") }) {})
    }

    @Test fun missingTruncatedLongerOrEditedSourceFallsBackToCamera() {
        val target = tmp.newFile()
        receipts.remember(photo, ByteArrayOutputStream()) { it.write(data) }
        assertFalse(receipts.restore(photo, target, { null }) {})
        assertFalse(receipts.restore(photo, target, { throw SecurityException() }) {})
        assertFalse(receipts.restore(photo, target, { throw IOException() }) {})
        for (wrong in listOf(data.copyOf(5), data.copyOf(7), data.reversedArray())) {
            assertFalse(receipts.restore(photo, target, { wrong.inputStream() }) {})
        }
        assertThrows(CancellationException::class.java) {
            receipts.restore(photo, target, { data.inputStream() }) { throw CancellationException() }
        }
    }

    @Test fun failedDownloadsAndRawFilesHaveNoJpegReceipt() {
        val target = tmp.newFile()
        assertThrows(IOException::class.java) {
            receipts.remember(photo, ByteArrayOutputStream()) { throw IOException("interrupted") }
        }
        assertFalse(receipts.restore(photo, target, { error("download failed") }) {})
        val raw = photo.copy(raw = true)
        val dest = ByteArrayOutputStream()
        receipts.remember(raw, dest) { assertSame(dest, it); it.write(data) }
        assertArrayEquals(data, dest.toByteArray())
        assertFalse(receipts.restore(raw, target, { error("not a JPEG") }) {})
    }
}
