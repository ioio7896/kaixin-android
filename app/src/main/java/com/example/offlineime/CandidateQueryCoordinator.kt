package com.example.offlineime

import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.function.LongSupplier

/** A new ticket invalidates both worker lanes, delayed callbacks and native searches. */
internal class CandidateQueryCoordinator : AutoCloseable {
    class Ticket(val cancelGen: Long) {
        @JvmField val cancellation = CancellationSignal()
    }

    private fun lane(name: String, priority: Int) =
        ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>(1)) { runnable ->
            Thread({
                Process.setThreadPriority(priority)
                runnable.run()
            }, name).apply { isDaemon = true }
        }.apply { allowCoreThreadTimeOut(true) }

    private val screen = lane("offline-candidate-screen", Process.THREAD_PRIORITY_DISPLAY)
    private val supplement = lane("offline-candidate-supplement", Process.THREAD_PRIORITY_BACKGROUND)
    private val main = Handler(Looper.getMainLooper())
    private var delayed: Runnable? = null
    private var firstTask: Future<*>? = null
    private var fullTask: Future<*>? = null
    @Volatile private var active: Ticket? = null
    @Volatile var nativeCanceler: LongSupplier? = null

    @Synchronized fun next(): Ticket = Ticket(cancelInternal()).also { active = it }

    fun isCurrent(ticket: Ticket) =
        ticket === active && !ticket.cancellation.isCanceled && !screen.isShutdown

    @Synchronized fun submit(ticket: Ticket, work: Runnable) {
        if (isCurrent(ticket)) firstTask = screen.submit { QueryWork.run(ticket, work) }
    }

    @Synchronized fun submitSupplement(ticket: Ticket, delay: Long, work: Runnable) {
        if (!isCurrent(ticket)) return
        val callback = Runnable {
            synchronized(this) {
                if (!isCurrent(ticket)) return@Runnable
                delayed = null
                fullTask = supplement.submit { QueryWork.run(ticket, work) }
            }
        }
        delayed = callback
        main.postDelayed(callback, delay)
    }

    @Synchronized fun cancel() {
        if (active != null) cancelInternal()
    }

    private fun cancelInternal(): Long {
        val previous = active
        active = null
        val generation = nativeCanceler?.asLong ?: 0L
        previous?.cancellation?.cancel()
        firstTask?.cancel(true)
        fullTask?.cancel(true)
        screen.queue.clear()
        supplement.queue.clear()
        delayed?.let { main.removeCallbacks(it) }
        delayed = null
        firstTask = null
        fullTask = null
        return generation
    }

    @Synchronized override fun close() {
        cancel()
        screen.shutdownNow()
        supplement.shutdownNow()
    }
}
