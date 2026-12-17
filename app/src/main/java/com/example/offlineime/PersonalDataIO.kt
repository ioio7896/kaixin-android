package com.example.offlineime

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ScheduledThreadPoolExecutor

/** One process-wide lane orders personal-data writes and explicit deletion. */
internal object PersonalDataIO {
    private val GENERATION: java.util.concurrent.atomic.AtomicLong =
        java.util.concurrent.atomic.AtomicLong()

    @JvmStatic fun generation(): Long = GENERATION.get()

    @JvmStatic
    fun beginClear() {
        GENERATION.incrementAndGet()
    }

    @JvmField val MAIN: Handler = Handler(Looper.getMainLooper())
    @JvmField
    val EXECUTOR: ScheduledThreadPoolExecutor =
        ScheduledThreadPoolExecutor(
            1,
            createWorker@{ runnable ->
                val thread =
                    Thread(
                        {
                            android.os.Process.setThreadPriority(
                                android.os.Process.THREAD_PRIORITY_BACKGROUND
                            )
                            runnable.run()
                        },
                        "ime-personal-data",
                    )
                thread.setDaemon(true)
                return@createWorker thread
            },
        )

    init {
        EXECUTOR.setRemoveOnCancelPolicy(true)
    }
}
