package it.telecomando.tv

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.telecomando.tv.net.Lan
import it.telecomando.tv.net.TvHttp
import it.telecomando.tv.net.TvInfo
import it.telecomando.tv.net.TvScanner
import it.telecomando.tv.net.TvSession
import it.telecomando.tv.net.WakeOnLan
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Status {
    CONNECTING, WAITING_APPROVAL, CONNECTED, STANDBY, OFF, WAKING, DENIED, NOT_ANSWERED, UNSUPPORTED
}

data class UiState(
    val tv: TvInfo? = null,
    val status: Status = Status.CONNECTING,
    val choosing: Boolean = false,
    val scanning: Boolean = false,
    val scanned: Boolean = false,
    val found: List<TvInfo> = emptyList(),
    val message: Int? = null,
)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = TvStore(app)
    private val _state = MutableStateFlow(store.current.let { UiState(tv = it, choosing = it == null) })
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var lan = Lan.current(app)
    private var http = TvHttp(lan)
    private var session = newSession()

    /** The one connection-related task under way: starting another replaces it. */
    private var task: Job? = null
    private var connectedAt = 0L

    fun onStart() {
        val now = Lan.current(getApplication())
        if (now != lan) {
            session.close()
            lan = now
            http = TvHttp(lan)
            session = newSession()
        }
        if (_state.value.choosing) scan() else connect()
    }

    fun onStop() {
        task?.cancel()
        session.close()
    }

    fun connect() = replaceTask {
        val tv = _state.value.tv ?: return@replaceTask
        setStatus(Status.CONNECTING)
        val info = http.info(tv.host)
        when {
            info == null -> setStatus(Status.OFF)
            // Opening the channel can switch some TVs on, so a sleeping one is left alone.
            info.isAsleep -> setStatus(Status.STANDBY)
            else -> open(info)
        }
    }

    fun key(key: String) {
        session.click(key)
    }

    fun power() = replaceTask {
        val tv = _state.value.tv ?: return@replaceTask
        val info = http.info(tv.host)
        when {
            info == null || info.isAsleep -> wake(tv)
            _state.value.status != Status.CONNECTED -> open(info)
            else -> {
                if (info.isFrame) {
                    // On The Frame a short press only switches to Art Mode.
                    session.press("KEY_POWER")
                    delay(3000)
                    session.release("KEY_POWER")
                } else {
                    session.click("KEY_POWER")
                }
                delay(500)
                session.close()
                setStatus(Status.STANDBY)
            }
        }
    }

    fun launchApp(app: StreamingApp) {
        val tv = _state.value.tv ?: return
        viewModelScope.launch {
            if (!http.launch(tv, app.ids)) showMessage(R.string.msg_app_failed)
        }
    }

    fun openChooser() {
        _state.update { it.copy(choosing = true) }
        scan()
    }

    fun closeChooser() {
        if (_state.value.tv == null) return
        _state.update { it.copy(choosing = false) }
        connect()
    }

    fun scan() = replaceTask {
        session.close()
        _state.update { it.copy(scanning = true, scanned = false, found = emptyList()) }
        try {
            if (lan.address == null) {
                showMessage(R.string.msg_no_wifi)
                return@replaceTask
            }
            val result = TvScanner(lan, http).scan()
            _state.update { it.copy(found = result.tvs, scanned = true) }
            if (result.tvs.isEmpty() && result.oldTvHosts.isNotEmpty()) showMessage(R.string.msg_old_tv)
        } finally {
            _state.update { it.copy(scanning = false) }
        }
    }

    fun addByAddress(host: String) = replaceTask {
        val info = runCatching { http.info(host.trim()) }.getOrNull()
        if (info == null) showMessage(R.string.msg_no_tv_at_address) else select(info)
    }

    fun select(tv: TvInfo) {
        if (tv.needsPinProtocol) return showMessage(R.string.msg_old_tv)
        store.current = tv
        _state.update { it.copy(tv = tv, choosing = false, message = null) }
        connect()
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Replaces the stored details, which may have changed since the TV was chosen, and connects. */
    private fun open(info: TvInfo) {
        store.current = info
        _state.update { it.copy(tv = info, status = Status.CONNECTING) }
        session.connect(info)
    }

    private suspend fun wake(tv: TvInfo) {
        session.close()
        setStatus(Status.WAKING)
        for (attempt in 1..WAKE_ATTEMPTS) {
            if (tv.mac != null) withContext(Dispatchers.IO) { WakeOnLan.send(tv.mac, wakeTargets(tv), lan) }
            delay(1500)
            val info = http.info(tv.host) ?: continue
            if (!info.isAsleep) return open(info)
            // Still reachable but the packet did nothing: send the power key instead.
            if (attempt == WAKE_KEY_ATTEMPT) wakeByKey(info)
        }
        setStatus(Status.OFF)
        showMessage(R.string.msg_wake_failed)
    }

    private suspend fun wakeByKey(info: TvInfo) {
        session.connect(info)
        val connected = withTimeoutOrNull(5000) { session.state.first { it == TvSession.State.CONNECTED } }
        delay(1500)
        // Connecting may have been enough, and a second "on" would switch the TV off again.
        if (connected != null && http.info(info.host)?.isAsleep == true) session.click("KEY_POWER")
        delay(500)
        session.close()
    }

    private fun wakeTargets(tv: TvInfo): List<InetAddress> = listOfNotNull(
        InetAddress.getByName("255.255.255.255"),
        lan.broadcast(),
        runCatching { InetAddress.getByName(tv.host) }.getOrNull(),
    )

    private fun newSession() = TvSession(http.client, store::token, store::saveToken).also { session ->
        viewModelScope.launch { session.state.collect { onSession(session, it) } }
    }

    private fun onSession(from: TvSession, state: TvSession.State) {
        // While waking the TV up, connections are attempts and wake() reports the outcome.
        if (from !== session || _state.value.status == Status.WAKING) return
        when (state) {
            TvSession.State.IDLE -> Unit
            TvSession.State.CONNECTING -> setStatus(Status.CONNECTING)
            TvSession.State.WAITING_APPROVAL -> setStatus(Status.WAITING_APPROVAL)
            TvSession.State.CONNECTED -> {
                connectedAt = System.currentTimeMillis()
                setStatus(Status.CONNECTED)
            }
            // Reconnect once, unless the TV drops every connection straight away.
            TvSession.State.LOST ->
                if (System.currentTimeMillis() - connectedAt > 5000) connect() else setStatus(Status.OFF)
            TvSession.State.DENIED -> setStatus(Status.DENIED)
            TvSession.State.NOT_ANSWERED -> setStatus(Status.NOT_ANSWERED)
            TvSession.State.UNREACHABLE -> setStatus(Status.OFF)
            TvSession.State.UNSUPPORTED -> setStatus(Status.UNSUPPORTED)
        }
    }

    private fun replaceTask(block: suspend () -> Unit) {
        task?.cancel()
        task = viewModelScope.launch { block() }
    }

    private fun setStatus(status: Status) = _state.update { it.copy(status = status) }

    private fun showMessage(id: Int) = _state.update { it.copy(message = id) }

    override fun onCleared() = session.close()

    private val TvInfo.isAsleep get() = powerState != null && powerState != "on"

    private companion object {
        const val WAKE_ATTEMPTS = 14
        const val WAKE_KEY_ATTEMPT = 4
    }
}
