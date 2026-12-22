package it.telecomando.tv.net

import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Looks for TVs by knocking on the remote-control ports of each address of the local network. */
class TvScanner(private val lan: Lan, private val http: TvHttp) {

    data class Result(val tvs: List<TvInfo>, val oldTvHosts: List<String>)

    private val dispatcher = Dispatchers.IO.limitedParallelism(100)

    suspend fun scan(hosts: List<String> = lan.hosts()): Result = coroutineScope {
        val found = hosts.map { host ->
            async(dispatcher) {
                when {
                    isOpen(host, TvInfo.SECURE_PORT) || isOpen(host, TvInfo.PLAIN_PORT) -> http.info(host)
                    isOpen(host, LEGACY_PORT) -> host
                    else -> null
                }
            }
        }.awaitAll()
        Result(
            tvs = found.filterIsInstance<TvInfo>().distinctBy { it.id }.sortedBy { it.name },
            oldTvHosts = found.filterIsInstance<String>(),
        )
    }

    private fun isOpen(host: String, port: Int): Boolean = runCatching {
        (lan.network?.socketFactory?.createSocket() ?: Socket()).use {
            it.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        }
    }.isSuccess

    private companion object {
        const val CONNECT_TIMEOUT_MS = 600

        /** Remote-control port of the sets made before 2014. */
        const val LEGACY_PORT = 55000
    }
}
