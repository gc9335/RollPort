package studio.rollport

import java.io.Closeable
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor

/** One PTP transaction, two reusable blocks. Only the reader may call these methods. */
internal class FileBlocks(
    private val destination: OutputStream,
    private val alternate: Lazy<ByteArray>,
    private val executor: Executor,
    private val progress: (Long) -> Unit
) : Closeable {
    private var pending: CompletableFuture<Void>? = null
    private var position = 0L
    private var spare: ByteArray? = null

    fun submit(full: ByteArray, received: Long): ByteArray {
        // Normal phone storage often accepts a full 256 KiB block in less time
        // than two context switches. Sample again at the next PTP boundary.
        if (spare == null) {
            val started = System.nanoTime()
            destination.write(full, 0, full.size)
            if (System.nanoTime() - started >= 1_000_000L) spare = alternate.value
            progress(received)
            return full
        }
        finish()
        val next = checkNotNull(spare)
        spare = full
        position = received
        pending = CompletableFuture.runAsync({ destination.write(full, 0, full.size) }, executor)
        return next
    }

    fun finish() {
        if (pending == null) return
        awaitWrite()
        progress(position)
    }

    // On a socket failure the output must remain open until the in-flight write
    // stops. join also waits through thread interruption and never publishes a file.
    override fun close() = awaitWrite()

    private fun awaitWrite() {
        val write = pending ?: return
        pending = null
        try {
            write.join()
        } catch (e: CompletionException) {
            throw e.cause ?: e
        }
    }
}
