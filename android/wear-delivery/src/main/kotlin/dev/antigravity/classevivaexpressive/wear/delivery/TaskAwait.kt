package dev.antigravity.classevivaexpressive.wear.delivery

import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Un `Task` di Play services come sospensione, senza `kotlinx-coroutines-play-services` (come fa `engine-wear-sync`,
 * che pero' la tiene interna). Per i moduli della consegna; un `Task` annullato da solo lancia una
 * `CancellationException` che chi chiama tratta come un errore qualunque.
 */
internal suspend fun <T> Task<T>.awaitResult(): T {
  if (isComplete) {
    exception?.let { throw it }
    if (isCanceled) throw kotlinx.coroutines.CancellationException("Task annullato")
    @Suppress("UNCHECKED_CAST")
    return result as T
  }
  return suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
      val error = task.exception
      when {
        error != null -> continuation.resumeWithException(error)
        task.isCanceled -> continuation.cancel()
        else -> {
          @Suppress("UNCHECKED_CAST")
          continuation.resume(task.result as T)
        }
      }
    }
  }
}
