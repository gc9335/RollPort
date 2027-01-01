package studio.rollport

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicLong

/**
 * One explicit original-import request. Only the list is persisted, never photo bytes.
 * Callers reconcile it against the destination after a restart, so a late commit is
 * credited even if Android stopped us before the next UI progress update.
 */
internal class ImportJournal(directory: File) {
    private val file = AtomicFile(File(directory, "unfinished-import.bin"))
    private val generation = AtomicLong()
    val version: Long get() = generation.get()

    fun begin(): Long = generation.incrementAndGet()

    @Synchronized
    fun write(version: Long, batch: ImportBatch) {
        if (version != generation.get()) return
        val stream = file.startWrite()
        try {
            batch.writeTo(stream)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    @Synchronized
    fun read(): ImportBatch? = try {
        file.openRead().use { ImportBatch.readFrom(it) }
    } catch (_: FileNotFoundException) {
        null
    }

    @Synchronized
    fun clear(version: Long) {
        if (generation.compareAndSet(version, version + 1)) file.delete()
    }
}
