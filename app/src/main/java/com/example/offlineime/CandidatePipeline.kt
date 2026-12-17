package com.example.offlineime

import android.content.Context
import com.example.offlineime.CandidateQueryCoordinator.Ticket
import com.example.offlineime.PinyinDictionary.Entry
import java.util.function.IntFunction
import java.util.function.UnaryOperator

/** One request, one ticket. Both stages use the same lookup and display transformations. */
internal class CandidatePipeline(
    private val context: Context,
    private val queries: CandidateQueryCoordinator,
    private val dictionary: PinyinDictionary,
    private val plan: CandidateLookup.Plan,
    private val nine: Boolean,
    private val requestedAt: Long
) {
    fun interface Publisher {
        fun publish(ticket: Ticket, entries: List<Entry>, complete: Boolean)
    }

    fun start(lookup: IntFunction<LookupResult>, display: UnaryOperator<List<Entry>>, publisher: Publisher) {
        val ticket = queries.next()
        queries.submit(ticket) {
            ImePerformanceMonitor.stage(context, "queue_wait", requestedAt, 0, nine)
            // Refresh changed or deleted personal words before publishing a selectable row.
            dictionary.reloadManagedWords()
            QueryWork.check()
            val started = ImePerformanceMonitor.start()
            val result = lookup.apply(plan.initialLimit)
            val found = result.entries
            ImePerformanceMonitor.stage(context, "lookup", started, found.size, nine)
            QueryWork.check()
            val more = plan.needsMore(found.size, result.mayHaveMore)
            val first = if (plan.rankOnce && more) found.subList(0, plan.first) else found
            val ready = display.apply(first)
            QueryWork.check()
            if (!more) {
                ImePerformanceMonitor.query(context, started, ready.size, nine)
                publisher.publish(ticket, ready, true)
                return@submit
            }
            ImePerformanceMonitor.fastCandidates(context, started, ready.size, nine)
            if (ready.isNotEmpty()) publisher.publish(ticket, ready, false)
            if (!queries.isCurrent(ticket)) return@submit
            queries.submitSupplement(ticket, plan.delay(ready.isNotEmpty())) {
                val fullStarted = ImePerformanceMonitor.start()
                val all = if (plan.rankOnce) found else lookup.apply(plan.full).entries
                QueryWork.check()
                val full = display.apply(all)
                QueryWork.check()
                ImePerformanceMonitor.query(context, fullStarted, full.size, nine)
                publisher.publish(ticket, full, true)
            }
        }
    }
}
