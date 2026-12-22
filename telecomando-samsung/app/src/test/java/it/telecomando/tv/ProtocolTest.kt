package it.telecomando.tv

import it.telecomando.tv.net.Lan
import it.telecomando.tv.net.TvInfo
import it.telecomando.tv.net.TvSession
import it.telecomando.tv.net.WakeOnLan
import java.net.Inet4Address
import java.net.InetAddress
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Expected strings were produced by samsungtvws 3.0.7 and wakeonlan, not by this app. */
@RunWith(RobolectricTestRunner::class)
class ProtocolTest {
    private val tv = TvInfo("id", "192.168.1.50", 8002, "TV", "UE55AU7170", null, "on", false)

    @Test fun channelUrlMatchesReferenceLibrary() {
        assertEquals(
            "https://192.168.1.50:8002/api/v2/channels/samsung.remote.control?name=VGVsZWNvbWFuZG8%3D&token=12345678",
            TvSession.channelUrl(tv, "12345678").toString(),
        )
        assertEquals(
            "http://192.168.1.50:8001/api/v2/channels/samsung.remote.control?name=VGVsZWNvbWFuZG8%3D",
            TvSession.channelUrl(tv.copy(port = 8001), null).toString(),
        )
    }

    @Test fun keyMessageMatchesReferenceLibrary() {
        val expected = """{"method": "ms.remote.control", "params": {"Cmd": "Click", "DataOfCmd": "KEY_VOLUP", "Option": "false", "TypeOfRemote": "SendRemoteKey"}}"""
        assertEquals(JSONObject(expected).toString(), TvSession.keyMessage("Click", "KEY_VOLUP"))
    }

    @Test fun magicPacketMatchesReferenceLibrary() {
        val packet = WakeOnLan.magicPacket(WakeOnLan.parseMac("a0:b1:c2:d3:e4:f5")!!)
        assertEquals("ffffffffffff" + "a0b1c2d3e4f5".repeat(16), packet.joinToString("") { "%02x".format(it) })
    }

    @Test fun unusableMacIsRejected() {
        for (mac in listOf("none", "", "00:00:00:00:00:00", "a0:b1:c2:d3:e4", "zz:b1:c2:d3:e4:f5")) {
            assertNull(mac, WakeOnLan.parseMac(mac))
        }
    }

    @Test fun parsesDeviceInfo() {
        val info = TvInfo.parse(
            """{"device":{"id":"uuid:1","name":"[TV] Cucina","modelName":"QE43LS03","wifiMac":"a0:b1:c2:d3:e4:f5","PowerState":"standby","FrameTVSupport":"true"}}""",
            "10.0.0.2", 8002,
        )!!
        assertEquals("Cucina", info.name)
        assertEquals("standby", info.powerState)
        assertTrue(info.isFrame && info.secure)
        assertFalse(info.needsPinProtocol)
        assertTrue(info.copy(model = "UE40J5000").needsPinProtocol)
        assertNull(TvInfo.parse("<html>router</html>", "10.0.0.1", 8001))
        assertNull(TvInfo.parse("""{"device":{"type":"printer"}}""", "10.0.0.1", 8001))
    }

    @Test fun scansOnlyTheLocalSubnet() {
        val own = InetAddress.getByName("192.168.1.37") as Inet4Address
        val hosts = Lan(null, own, 24).hosts()
        assertEquals(253, hosts.size)
        assertEquals("192.168.1.1", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertFalse("192.168.1.37" in hosts)
        // A /16 is narrowed to the phone's /24, but Wake-on-LAN still uses the real broadcast.
        assertEquals(253, Lan(null, own, 16).hosts().size)
        assertEquals("192.168.255.255", Lan(null, own, 16).broadcast()!!.hostAddress)
        assertEquals(listOf("192.168.1.33", "192.168.1.34", "192.168.1.35", "192.168.1.36", "192.168.1.38"), Lan(null, own, 29).hosts())
    }
}
