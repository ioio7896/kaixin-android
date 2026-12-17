package com.example.offlineime

import android.os.OperationCanceledException

/** Only the current worker owns this ticket. Always clear it when a pooled thread is reused. */
internal object QueryWork {
    private val current = ThreadLocal<CandidateQueryCoordinator.Ticket>()

    fun run(ticket: CandidateQueryCoordinator.Ticket, work: Runnable) {
        current.set(ticket)
        try {
            check()
            work.run()
        } catch (_: OperationCanceledException) {
            // Superseded by a newer composition.
        } finally {
            current.remove()
        }
    }

    @JvmStatic fun cancelGen(): Long = current.get()?.cancelGen ?: 0L

    @JvmStatic fun check() {
        if (Thread.currentThread().isInterrupted) throw OperationCanceledException()
        current.get()?.cancellation?.throwIfCanceled()
    }
}
