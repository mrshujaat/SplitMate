package com.splitmate.app.drive

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.splitmate.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps every phone in step with the shared Drive file:
 *
 *  1. PUSH — after every local change, [requestSync] runs a debounced sync so
 *     the edit lands on Drive within ~a second.
 *  2. PULL — while the app is on screen, [startPolling] re-syncs every few
 *     seconds so changes made on OTHER phones appear here by themselves.
 *     The UI updates automatically because Repository.state is Compose state.
 *
 * Polling is tied to the Activity's onStart/onStop, not to the composition,
 * so it keeps running regardless of dialogs, sheets or tab changes, and it
 * stops cleanly when the app goes to the background.
 *
 * [lastSyncStatus] is shown in Settings so sync problems are visible instead
 * of failing silently.
 */
object SyncManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scheduled = AtomicBoolean(false)
    private var pollJob: Job? = null

    /** Human-readable result of the most recent sync attempt. */
    var lastSyncStatus by mutableStateOf("Not synced yet")
        private set

    private fun stamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    private suspend fun syncOnce(appContext: Context) {
        if (Repository.state.driveFileId == null) return
        if (Repository.currentUserEmail == null) return
        DriveSync.sync(appContext).fold(
            onSuccess = { lastSyncStatus = "Synced at ${stamp()}" },
            onFailure = { lastSyncStatus = "Failed at ${stamp()}: ${it.message}" }
        )
    }

    /** Debounced push after a local edit. */
    fun requestSync(context: Context, debounceMs: Long = 800) {
        val app = context.applicationContext
        if (Repository.state.driveFileId == null) return
        if (!scheduled.compareAndSet(false, true)) return
        scope.launch {
            delay(debounceMs)
            scheduled.set(false)
            syncOnce(app)
        }
    }

    /** Start the foreground pull loop. Safe to call repeatedly. */
    fun startPolling(context: Context, intervalMs: Long = 6_000) {
        if (pollJob?.isActive == true) return
        val app = context.applicationContext
        pollJob = scope.launch {
            while (isActive) {
                syncOnce(app)
                delay(intervalMs)
            }
        }
    }

    /** Stop pulling when the app leaves the screen (saves battery/data). */
    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }
}
