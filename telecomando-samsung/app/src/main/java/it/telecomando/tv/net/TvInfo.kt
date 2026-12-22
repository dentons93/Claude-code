package it.telecomando.tv.net

import org.json.JSONObject

/** What the TV says about itself on `/api/v2/`. */
data class TvInfo(
    val id: String,
    val host: String,
    val port: Int,
    val name: String,
    val model: String,
    val mac: String?,
    /** "on", "standby", or null on TVs that do not report it. */
    val powerState: String?,
    val isFrame: Boolean,
) {
    val secure: Boolean get() = port == SECURE_PORT

    /** 2014 (H) and 2015 (J) sets use an older protocol with a PIN: UE40**J**5000. */
    val needsPinProtocol: Boolean get() = model.length > 4 && model[4] in "HJ"

    companion object {
        const val PLAIN_PORT = 8001
        const val SECURE_PORT = 8002

        /** Returns null when the answer does not come from a Samsung TV. */
        fun parse(json: String, host: String, port: Int): TvInfo? {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val device = root.optJSONObject("device") ?: return null
            val model = device.optString("modelName")
            if (model.isEmpty() && !device.optString("type").contains("Samsung", true)) return null
            val mac = device.optString("wifiMac").takeIf { WakeOnLan.parseMac(it) != null }
            return TvInfo(
                id = device.optString("id").ifEmpty { mac ?: host },
                host = host,
                port = port,
                name = device.optString("name").removePrefix("[TV] ").ifEmpty { "TV Samsung" },
                model = model,
                mac = mac,
                powerState = device.optString("PowerState").ifEmpty { null },
                isFrame = device.optString("FrameTVSupport") == "true",
            )
        }
    }
}
