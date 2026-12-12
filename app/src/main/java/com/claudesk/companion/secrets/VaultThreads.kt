package com.claudesk.companion.secrets

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * The app's [FlowThreads]: one process-wide background thread for vault work, and the main looper.
 * Neither belongs to a screen, so a task posted before a sheet closes still runs, and the flow's
 * cleanup (zeroing, abandoning a session) always happens. One thread also keeps vault calls in order.
 */
object VaultThreads : FlowThreads {
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vault").apply { isDaemon = true } }
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun background(task: () -> Unit) {
        worker.execute(task)
    }

    override fun main(task: () -> Unit) {
        mainHandler.post(task)
    }
}
