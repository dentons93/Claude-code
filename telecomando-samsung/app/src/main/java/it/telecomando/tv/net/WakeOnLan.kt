package it.telecomando.tv.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

object WakeOnLan {
    fun parseMac(mac: String): ByteArray? {
        val hex = mac.filter { it != ':' && it != '-' }
        if (hex.length != 12 || hex.any { it.digitToIntOrNull(16) == null }) return null
        val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return bytes.takeIf { b -> b.any { it != 0.toByte() } }
    }

    fun magicPacket(mac: ByteArray): ByteArray =
        ByteArray(6) { 0xFF.toByte() } + (1..16).fold(ByteArray(0)) { acc, _ -> acc + mac }

    fun send(mac: String, targets: List<InetAddress>, lan: Lan, port: Int = 9) {
        val packet = magicPacket(parseMac(mac) ?: return)
        DatagramSocket().use { socket ->
            socket.broadcast = true
            lan.network?.let { runCatching { it.bindSocket(socket) } }
            for (target in targets) {
                runCatching { socket.send(DatagramPacket(packet, packet.size, target, port)) }
            }
        }
    }
}
