package it.telecomando.tv

import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.robolectric.shadows.ShadowLooper

/** A 2016+ Samsung TV: self-signed TLS on 8002, on-screen consent, token, standby. */
class FakeTv : AutoCloseable {
    enum class Consent { ALLOW, DENY, IGNORE, PENDING }

    var power: String? = "on"
    var frame = false
    var model = "UE55AU7170UXZT"
    var consent = Consent.ALLOW
    var token = "11112222"
    val installedApps = mutableSetOf("3201907018807", "111299001912")

    val keys = CopyOnWriteArrayList<String>()
    val launched = CopyOnWriteArrayList<String>()
    val channelRequests = CopyOnWriteArrayList<String>()
    @Volatile var channel: WebSocket? = null

    private val server = MockWebServer().apply {
        val certificate = HeldCertificate.Builder().commonName("SmartViewSDK").build()
        useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request)
        }
        start(InetAddress.getByName(HOST), 8002)
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        return when {
            path == "/api/v2/" -> MockResponse(body = info())
            path.startsWith("/api/v2/applications/") && request.method == "POST" -> {
                val id = path.substringAfterLast('/')
                if (id in installedApps) MockResponse(body = "true").also { launched += id } else MockResponse(code = 404)
            }
            path == "/api/v2/channels/samsung.remote.control" -> {
                channelRequests += request.url.encodedQuery.orEmpty()
                MockResponse.Builder().webSocketUpgrade(channelListener(request.url.queryParameter("token"))).build()
            }
            else -> MockResponse(code = 404)
        }
    }

    private fun info() = JSONObject().put(
        "device",
        JSONObject().put("id", "uuid:fake").put("name", "[TV] Salotto").put("modelName", model)
            .put("type", "Samsung SmartTV").put("wifiMac", "a0:b1:c2:d3:e4:f5")
            .put("FrameTVSupport", frame.toString()).apply { power?.let { put("PowerState", it) } },
    ).toString()

    private fun channelListener(given: String?) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            channel = webSocket
            when {
                given == token -> accept(webSocket)
                given != null || consent == Consent.DENY -> webSocket.send("""{"event":"ms.channel.unauthorized"}""")
                consent == Consent.IGNORE -> webSocket.send("""{"event":"ms.channel.timeOut"}""")
                consent == Consent.ALLOW -> accept(webSocket)
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val params = JSONObject(text).getJSONObject("params")
            val key = params.getString("DataOfCmd")
            keys += if (params.getString("Cmd") == "Click") key else "${params.getString("Cmd")} $key"
            if (key == "KEY_POWER" && params.getString("Cmd") != "Press") power = if (power == "on") "standby" else "on"
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, reason)
        }
    }

    fun accept(webSocket: WebSocket = channel!!) {
        webSocket.send("""{"event":"ed.edenTV.update","data":{"update_type":"ed.edenApp.update"}}""")
        webSocket.send("""{"event":"ms.channel.connect","data":{"id":"c1","token":"$token","clients":[]}}""")
    }

    override fun close() = server.close()

    companion object {
        const val HOST = "127.0.0.1"
    }
}

fun waitUntil(what: String, timeoutMs: Long = 8000, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMs
    while (!condition()) {
        check(System.currentTimeMillis() < end) { "Timed out waiting for: $what" }
        // Robolectric's clock only moves when told to: keep it in step with the real one.
        ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
        Thread.sleep(10)
    }
}
