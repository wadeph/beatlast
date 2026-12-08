package com.ironlog.app.sync

/**
 * Turns a sync failure into a message a user can act on.
 *
 * The original code wrote `e.message ?: "Sync failed."`. Several exceptions that really do
 * occur during sync carry a null message — a bare `NullPointerException`, a `CancellationException`
 * — so the UI showed "Sync failed." with nothing to go on. Reporting the exception type and the
 * whole cause chain keeps the diagnosis instead of discarding it.
 */
object SyncDiagnostics {

    /** How many causes to walk before giving up; guards against a cyclic chain. */
    private const val MAX_CAUSE_DEPTH = 5

    /**
     * A single line naming the exception type, its message when present, and each cause.
     *
     * Example: `DriveUnavailableException: Drive request failed (403): ... <- IOException: ...`
     */
    fun describe(throwable: Throwable): String {
        val parts = mutableListOf<String>()
        var current: Throwable? = throwable
        var depth = 0
        val seen = mutableSetOf<Throwable>()

        while (current != null && depth < MAX_CAUSE_DEPTH && seen.add(current)) {
            val name = current::class.java.simpleName.ifEmpty { "Throwable" }
            val message = current.message?.takeIf { it.isNotBlank() }
            parts += if (message == null) name else "$name: $message"
            current = current.cause
            depth++
        }

        return parts.joinToString(" <- ")
    }

    /**
     * True when the throwable is a coroutine cancellation rather than a sync failure.
     *
     * Cancellation must be rethrown: recording it as an error would show a failure the user
     * did not cause, and swallowing it breaks structured concurrency.
     */
    fun isCancellation(throwable: Throwable): Boolean =
        throwable is kotlinx.coroutines.CancellationException
}
