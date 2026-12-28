package studio.rollport

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive

/**
 * Each operation signals when its output is closed and its length is verified.
 * Only then can the next camera read start. At most one earlier MediaStore
 * publication is outstanding, and the final publication is part of the job.
 */
internal suspend fun <T> downloadInOrder(
    items: List<T>, overlap: Boolean,
    save: suspend (index: Int, item: T, beforePublish: suspend () -> Unit) -> Unit
) = coroutineScope {
    if (!overlap || items.size < 2) {
        items.forEachIndexed { index, item ->
            ensureActive()
            save(index, item) {}
        }
        return@coroutineScope
    }
    var previous: Deferred<Unit>? = null
    items.forEachIndexed { index, item ->
        ensureActive()
        val prior = previous
        val ready = CompletableDeferred<Unit>()
        val task = async {
            save(index, item) {
                prior?.await()
                ready.complete(Unit)
            }
        }
        // A failed or cancelled write may never reach beforePublish.
        task.invokeOnCompletion { error ->
            if (error != null) ready.completeExceptionally(error)
            else ready.complete(Unit)
        }
        ready.await()
        previous = task
    }
    previous?.await()
    Unit
}
