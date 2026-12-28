package studio.rollport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DownloadPipelineTest {
    @Test fun readsOnlyOneAheadAndAwaitsFinalPublication() = runBlocking {
        withTimeout(3000) {
            val events = mutableListOf<String>()
            val secondRead = CompletableDeferred<Unit>()
            val lastCommit = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val task = async {
                downloadInOrder(listOf(1, 2, 3), overlap = true) { index, n, ready ->
                    assertEquals(n - 1, index)
                    events.add("read$n")
                    if (n == 2) secondRead.complete(Unit)
                    ready()
                    if (n == 1) secondRead.await()
                    if (n == 3) {
                        lastCommit.complete(Unit)
                        finish.await()
                    }
                    events.add("commit$n")
                }
            }
            lastCommit.await()
            assertFalse(task.isCompleted)
            assertEquals(listOf("read1", "read2", "commit1", "commit2", "read3"), events)
            finish.complete(Unit)
            task.await()
            assertEquals("commit3", events.last())
        }
    }

    @Test fun serialProvidersAndSingleFilesDoNotForkWrites() = runBlocking {
        for (items in listOf(emptyList(), listOf(1), listOf(1, 2, 3))) {
            val order = mutableListOf<Int>()
            downloadInOrder(items, overlap = items.size < 2) { _, n, ready ->
                order.add(n)
                ready()
                kotlinx.coroutines.yield()
                order.add(-n)
            }
            assertEquals(items.flatMap { listOf(it, -it) }, order)
        }
    }

    @Test fun publicationFailureDoesNotCommitSubsequentFile() = runBlocking {
        val second = CompletableDeferred<Unit>()
        val started = mutableListOf<Int>()
        var cleaned = false
        val error = runCatching {
            withTimeout(3000) {
                downloadInOrder(listOf(1, 2, 3), overlap = true) { _, n, ready ->
                    started.add(n)
                    if (n == 1) {
                        ready()
                        second.await()
                        throw IOException("publish")
                    }
                    try {
                        second.complete(Unit)
                        ready()
                        fail("Must not publish after predecessor failure")
                    } finally {
                        cleaned = true
                    }
                }
            }
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(listOf(1, 2), started)
        assertTrue(cleaned)
    }

    @Test fun cancellationBeforeReadyCannotHangOrStartAnotherRead() = runBlocking {
        val started = mutableListOf<Int>()
        val error = runCatching {
            withTimeout(3000) {
                downloadInOrder(listOf(1, 2), overlap = true) { _, n, _ ->
                    started.add(n)
                    throw CancellationException("cancelled by user")
                }
            }
        }.exceptionOrNull()
        assertEquals("cancelled by user", error?.message)
        assertEquals(listOf(1), started)
    }

    @Test fun cancellationClosesBothPendingFiles() = runBlocking {
        withTimeout(3000) {
            val second = CompletableDeferred<Unit>()
            val closed = mutableSetOf<Int>()
            val job = launch {
                downloadInOrder(listOf(1, 2, 3), overlap = true) { _, n, ready ->
                    try {
                        if (n == 2) second.complete(Unit)
                        ready()
                        awaitCancellation()
                    } finally {
                        closed.add(n)
                    }
                }
            }
            second.await()
            job.cancelAndJoin()
            assertEquals(setOf(1, 2), closed)
        }
    }
}
