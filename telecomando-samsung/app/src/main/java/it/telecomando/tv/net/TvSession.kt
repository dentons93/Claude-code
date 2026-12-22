package it.telecomando.tv.net

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject

/** The remote-control channel of 2016+ (Tizen) TVs. */
class TvSession(
    client: OkHttpClient,
    private val loadToken: (TvInfo) -> String?,
    private val saveToken: (TvInfo, String?) -> Unit,
) {
    enum class State { IDLE, CONNECTING, WAITING_APPROVAL, CONNECTED, LOST, DENIED, NOT_ANSWERED, UNREACHABLE, UNSUPPORTED }

    // Without pings a TV that loses power leaves the socket looking alive.
    private val client = client.newBuilder()
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private var socket: WebSocket? = null

    @Synchronized
    fun connect(tv: TvInfo) {
        close()
        val token = if (tv.secure) loadToken(tv) else null
        _state.value = State.CONNECTING
        socket = client.newWebSocket(Request.Builder().url(channelUrl(tv, token)).build(), Listener(tv, token))
    }

    @Synchronized
    fun close() {
        socket?.close(1000, null)
        socket = null
        _state.value = State.IDLE
    }

    fun click(key: String) = send("Click", key)
    fun press(key: String) = send("Press", key)
    fun release(key: String) = send("Release", key)

    @Synchronized
    private fun send(cmd: String, key: String): Boolean {
        if (_state.value != State.CONNECTED) return false
        return socket?.send(keyMessage(cmd, key)) ?: false
    }

    @Synchronized
    private fun update(from: WebSocket, state: State) {
        // Late callbacks of a replaced connection must not touch the current one.
        if (from !== socket) return
        _state.value = state
        if (state !in LIVE) {
            socket = null
            from.cancel()
        }
    }

    private inner class Listener(val tv: TvInfo, val token: String?) : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (token == null) update(webSocket, State.WAITING_APPROVAL)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = runCatching { JSONObject(text) }.getOrNull() ?: return
            when (message.optString("event")) {
                "ms.channel.connect" -> {
                    message.optJSONObject("data")?.optString("token")
                        ?.takeIf { it.isNotEmpty() }?.let { saveToken(tv, it) }
                    update(webSocket, State.CONNECTED)
                }
                "ms.channel.unauthorized" -> {
                    // A stale token is refused too: forgetting it makes the TV ask again.
                    saveToken(tv, null)
                    update(webSocket, State.DENIED)
                }
                "ms.channel.timeOut" -> update(webSocket, State.NOT_ANSWERED)
                "ms.error" -> if (message.toString().contains("unrecognized method value")) {
                    update(webSocket, State.UNSUPPORTED)
                }
            }
        }

        // Closing the channel while the prompt is on screen is how some TVs say no.
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) =
            ended(webSocket, State.DENIED)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
            ended(webSocket, State.UNREACHABLE)

        private fun ended(webSocket: WebSocket, ifNotConnected: State) =
            update(webSocket, if (_state.value == State.CONNECTED) State.LOST else ifNotConnected)
    }

    companion object {
        /** Shown in the TV's "allow this device?" prompt and in its device list. */
        const val REMOTE_NAME = "Telecomando"

        private val LIVE = setOf(State.CONNECTING, State.WAITING_APPROVAL, State.CONNECTED)

        fun channelUrl(tv: TvInfo, token: String?): HttpUrl = HttpUrl.Builder()
            .scheme(if (tv.secure) "https" else "http")
            .host(tv.host).port(tv.port)
            .encodedPath("/api/v2/channels/samsung.remote.control")
            .addQueryParameter("name", REMOTE_NAME.encodeUtf8().base64())
            .apply { if (token != null) addQueryParameter("token", token) }
            .build()

        fun keyMessage(cmd: String, key: String): String = JSONObject()
            .put("method", "ms.remote.control")
            .put(
                "params",
                JSONObject().put("Cmd", cmd).put("DataOfCmd", key)
                    .put("Option", "false").put("TypeOfRemote", "SendRemoteKey"),
            )
            .toString()
    }
}
