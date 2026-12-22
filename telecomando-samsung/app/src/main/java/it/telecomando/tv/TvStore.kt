package it.telecomando.tv

import android.content.Context
import androidx.core.content.edit
import it.telecomando.tv.net.TvInfo
import org.json.JSONObject

/** Remembers the chosen TV and the pairing token each TV has issued. */
class TvStore(context: Context) {
    private val prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE)

    fun token(tv: TvInfo): String? = prefs.getString("token:${tv.id}", null)

    fun saveToken(tv: TvInfo, token: String?) = prefs.edit { putString("token:${tv.id}", token) }

    var current: TvInfo?
        get() = prefs.getString("current", null)?.let {
            val o = JSONObject(it)
            TvInfo(
                id = o.getString("id"),
                host = o.getString("host"),
                port = o.getInt("port"),
                name = o.getString("name"),
                model = o.getString("model"),
                mac = o.optString("mac").ifEmpty { null },
                powerState = null,
                isFrame = o.getBoolean("frame"),
            )
        }
        set(tv) = prefs.edit {
            putString(
                "current",
                tv?.let {
                    JSONObject().put("id", it.id).put("host", it.host).put("port", it.port).put("name", it.name)
                        .put("model", it.model).put("mac", it.mac).put("frame", it.isFrame).toString()
                },
            )
        }
}
