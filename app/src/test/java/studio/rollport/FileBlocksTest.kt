package studio.rollport

import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class FileBlocksTest {
    @Test fun slowStorageUsesOnlyTwoBlocksAndNeverReportsPendingBytes() {
        val started = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val worker = Executors.newSingleThreadExecutor()
        val output = object : ByteArrayOutputStream() {
            override fun write(bytes: ByteArray, offset: Int, len: Int) {
                when (size()) {
                    0 -> Thread.sleep(3)
                    4 -> {
                        started.countDown()
                        check(proceed.await(4, TimeUnit.SECONDS))
                    }
                }
                super.write(bytes, offset, len)
            }
        }
        val reports = mutableListOf<Long>()
        val reader = Thread.currentThread()
        val first = ByteArray(4) { 1 }
        val second = ByteArray(4)
        try {
            FileBlocks(output, lazy { second }, worker) {
                assertSame(reader, Thread.currentThread())
                assertEquals(it, output.size().toLong())
                reports.add(it)
            }.use { sink ->
                assertSame(first, sink.submit(first, 4))
                first.fill(2)
                val next = sink.submit(first, 8)
                try {
                    assertSame(second, next)
                    assertTrue(started.await(4, TimeUnit.SECONDS))
                    next.fill(3)
                    assertEquals(listOf(4L), reports)
                } finally {
                    proceed.countDown()
                }
                assertSame(first, sink.submit(next, 12))
                sink.finish()
            }
        } finally {
            proceed.countDown()
            worker.shutdownNow()
        }
        assertEquals(listOf(4L, 8L, 12L), reports)
        assertArrayEquals(ByteArray(12) { (it / 4 + 1).toByte() }, output.toByteArray())
    }
}
