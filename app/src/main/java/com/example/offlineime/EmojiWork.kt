package com.example.offlineime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.Future
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** One background lane owns the catalog, native index and per-panel row caches. */
internal object EmojiWork {
    private val main = Handler(Looper.getMainLooper())
    private val worker =
        ScheduledThreadPoolExecutor(1) { task ->
                Thread(
                        {
                            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                            task.run()
                        },
                        "ime-emoji",
                    )
                    .apply { isDaemon = true }
            }
            .apply {
                removeOnCancelPolicy = true
                setKeepAliveTime(20, TimeUnit.SECONDS)
                allowCoreThreadTimeOut(true)
            }
    private var warmup: Future<*>? = null

    @JvmStatic
    fun warmLater(context: Context) {
        if (warmup?.isDone == false) return
        val app = context.applicationContext
        warmup =
            worker.schedule(
                {
                    attempt {
                        if (!EmojiSearch.ready()) EmojiSearch.ensureIndex(EmojiCatalog.load(app))
                    }
                },
                1200,
                TimeUnit.MILLISECONDS,
            )
    }

    @JvmStatic
    fun cancelWarmup() {
        warmup?.cancel(false)
        warmup = null
    }

    @JvmStatic
    fun trim() {
        cancelWarmup()
        EmojiCatalog.releaseMemory()
    }

    private fun <T> attempt(task: () -> T): T? =
        try {
            task()
        } catch (_: LinkageError) {
            null
        } catch (_: RuntimeException) {
            null
        }

    /** Only the current view request can publish. A transient failure gets one delayed retry. */
    class Request {
        private var revision = 0L
        private var pending: Future<*>? = null

        fun cancel() {
            revision++
            pending?.cancel(false)
            pending = null
        }

        fun <T : Any> submit(task: () -> T, deliver: (T?) -> Unit) {
            cancel()
            val ticket = revision
            fun enqueue(delay: Long) {
                pending =
                    worker.schedule(
                        {
                            val result = attempt(task)
                            main.post {
                                if (ticket != revision) return@post
                                if (result == null && delay == 0L) enqueue(180)
                                else {
                                    pending = null
                                    deliver(result)
                                }
                            }
                        },
                        delay,
                        TimeUnit.MILLISECONDS,
                    )
            }
            enqueue(0)
        }
    }
}
