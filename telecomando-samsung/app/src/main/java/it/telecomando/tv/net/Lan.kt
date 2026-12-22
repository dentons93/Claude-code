package it.telecomando.tv.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

/**
 * The local network the phone is on. [network] is used to bind sockets, so that commands reach the
 * TV even when Android prefers mobile data or a VPN as its default route.
 */
data class Lan(val network: Network?, val address: Inet4Address?, val prefix: Int) {

    /** Every other host of the subnet, limited to the phone's own /24 on larger networks. */
    fun hosts(): List<String> {
        val own = address?.toBits() ?: return emptyList()
        val bits = 32 - prefix.coerceIn(24, 30)
        val base = own and (-1 shl bits)
        return (1 until (1 shl bits) - 1).map { base or it }.filter { it != own }.map { it.toAddress().hostAddress!! }
    }

    fun broadcast(): InetAddress? {
        val own = address?.toBits() ?: return null
        return (own or (-1 ushr prefix.coerceIn(1, 31))).toAddress()
    }

    companion object {
        private fun Inet4Address.toBits() = address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }

        private fun Int.toAddress(): InetAddress =
            InetAddress.getByAddress(ByteArray(4) { (this ushr (24 - 8 * it)).toByte() })

        @Suppress("DEPRECATION") // allNetworks has no synchronous replacement
        fun current(context: Context): Lan {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val lan = cm.allNetworks.firstOrNull { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@firstOrNull false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            } ?: return Lan(null, null, 24)
            val link = cm.getLinkProperties(lan)?.linkAddresses?.firstOrNull { it.address is Inet4Address }
            return Lan(lan, link?.address as? Inet4Address, link?.prefixLength ?: 24)
        }
    }
}
