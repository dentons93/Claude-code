package it.telecomando.tv.net

import android.annotation.SuppressLint
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

/** HTTP client and REST calls for the TV. */
class TvHttp(lan: Lan) {

    // The TV presents a self-signed certificate, so there is no authority to check it against.
    // This client only ever talks to the TV's address on the local network.
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private val trustTv = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .apply {
            val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustTv), SecureRandom()) }
            sslSocketFactory(ssl.socketFactory, trustTv)
            hostnameVerifier { _, _ -> true }
            lan.network?.let { socketFactory(it.socketFactory) }
        }
        .build()

    /** Some firmwares refuse plain HTTP on 8001, others lack 8002: ask both, secure one first. */
    suspend fun info(host: String): TvInfo? =
        info(host, TvInfo.SECURE_PORT) ?: info(host, TvInfo.PLAIN_PORT)

    suspend fun info(host: String, port: Int): TvInfo? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url(host, port).build()).build()).execute().use {
                TvInfo.parse(it.body.string(), host, port)
            }
        }.getOrNull()
    }

    /** Starts the first installed app among [ids]: the same service has different ids by TV year. */
    suspend fun launch(tv: TvInfo, ids: List<String>): Boolean = withContext(Dispatchers.IO) {
        ids.any { id ->
            val url = url(tv.host, tv.port).setPathSegment(2, "applications").addPathSegment(id).build()
            val request = Request.Builder().url(url).post(RequestBody.EMPTY).build()
            runCatching { client.newCall(request).execute().use { it.isSuccessful } }.getOrDefault(false)
        }
    }

    private fun url(host: String, port: Int) = HttpUrl.Builder()
        .scheme(if (port == TvInfo.SECURE_PORT) "https" else "http")
        .host(host).port(port).encodedPath("/api/v2/")
}
