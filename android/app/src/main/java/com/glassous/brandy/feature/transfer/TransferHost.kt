package com.glassous.brandy.feature.transfer

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.glassous.brandy.AppContainer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal data class Destination(val id: String, val label: String, val detail: String)
internal data class TransferState(
    val deviceName: String = "", val nickname: String = "",
    val online: Boolean = false, val standby: Boolean = false,
    val targets: List<Destination> = emptyList(), val selected: String? = null,
    val files: List<TransferFile> = emptyList(), val rows: List<TransferRow> = emptyList(),
    val notice: String = "", val sending: Boolean = false,
)

// UI and notification commands share one session. Switching pages never restarts it.
class TransferHost(private val app: AppContainer) {
    private val context = app.appContext
    private val prefs = context.getSharedPreferences("transfer", Context.MODE_PRIVATE)
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    private var session: TransferSession? = null
    private var foreground = false
    private var running = false
    private var lastNotification = ""
    private var lastStatus: Pair<Boolean, Int>? = null
    private val mutable = MutableStateFlow(TransferState())
    internal val state: StateFlow<TransferState> = mutable
    val invitations = MutableStateFlow(0)
    val openPage = MutableStateFlow(false)

    fun start(account: String) {
        if (session?.account == account) return
        shutdown()
        val worker = TransferSession(app, account, dispatcher) { owner, snapshot ->
            app.scope.launch(Dispatchers.Main.immediate) {
                if (session === owner) {
                    mutable.value = snapshot
                    updateService()
                }
            }
        }
        session = worker
        worker.start(prefs.getBoolean("standby:$account", false))
    }

    fun shutdown() {
        session?.shutdown()
        session = null
        mutable.value = TransferState()
        updateService()
    }

    fun foreground(value: Boolean) {
        foreground = value
        updateService()
    }

    fun command(action: String, id: String? = null) {
        if (action == "disable") standby(false)
        else session?.command(action, id)
    }

    fun standby(enabled: Boolean) {
        val current = session ?: return
        prefs.edit().putBoolean("standby:${current.account}", enabled).apply()
        current.setStandby(enabled)
    }

    fun refresh() = session?.refresh()
    fun rename(name: String) = session?.rename(name)
    fun removeFile(index: Int) = session?.removeFile(index)
    fun select(target: String) = session?.select(target)
    fun files(uris: List<Uri>) = session?.pick(uris)
    fun send() = session?.sendFiles()

    private fun updateService() {
        val ui = mutable.value
        val busy = ui.rows.filter { it.phase.busy }
        val paused = busy.isEmpty() && ui.rows.any { it.phase == Phase.Paused }
        val pending = ui.rows.count { it.phase == Phase.Invite }
        invitations.value = pending
        val status = (paused && !ui.standby) to pending
        if (status != lastStatus) {
            TransferService.showStatus(context, status.first, pending)
            lastStatus = status
        }
        val intent = Intent(context, TransferService::class.java)
        if (ui.standby || busy.isNotEmpty()) {
            val percent = (busy.sumOf { it.loaded.toDouble() } * 100 /
                busy.sumOf { it.total.toDouble() }.coerceAtLeast(1.0)).toInt()
            val signature = "${busy.size}:$percent:${ui.standby}:$paused"
            if (!running || lastNotification != signature) {
                intent.putExtra("progress", percent).putExtra("moving", busy.size)
                    .putExtra("standby", ui.standby).putExtra("paused", paused)
                try {
                    if (running) context.startService(intent) else context.startForegroundService(intent)
                    running = true
                    lastNotification = signature
                } catch (_: IllegalStateException) {
                    running = false
                    if (!foreground && busy.isNotEmpty()) command("pause")
                }
            }
        } else if (running) {
            context.stopService(intent)
            running = false
        }
        session?.enable(foreground || running)
    }
}
