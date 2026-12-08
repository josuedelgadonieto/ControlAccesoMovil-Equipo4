package com.controlacceso.appmovil.data

import android.content.Context
import androidx.core.content.edit
import com.controlacceso.appmovil.BuildConfig

/**
 * Address of Team 3's central server (#41). The server's IP depends on the Wi-Fi network,
 * so the user can change it on the phone without building a new APK. It is saved on the
 * phone and every request uses the current value.
 */
class ServerSettings(context: Context) {
    private val prefs = context.getSharedPreferences("server_settings", Context.MODE_PRIVATE)

    /** Base URL in use, for example `https://192.168.1.50:8443/`. */
    var address: String
        get() = prefs.getString(KEY_ADDRESS, null) ?: ApiClient.normalizeUrl(BuildConfig.API_URL_CENTRAL)
        private set(value) {
            prefs.edit { putString(KEY_ADDRESS, value) }
        }

    /** Saves what the user typed. Returns false, and keeps the old address, if it is not valid. */
    fun change(text: String): Boolean {
        val url = fromUserInput(text) ?: return false
        address = url
        return true
    }

    companion object {
        private const val KEY_ADDRESS = "address"
        const val DEFAULT_PORT = 8443

        /**
         * Turns what the user typed into a base URL: `192.168.1.50`, `192.168.1.50:8443`
         * and `https://192.168.1.50:8443` all give `https://192.168.1.50:8443/`.
         * Returns null for an empty text, `http://` (the server only speaks HTTPS) or a
         * text that is not a host name or IP.
         */
        fun fromUserInput(text: String): String? {
            var rest = text.trim().removeSuffix("/")
            if (rest.startsWith("https://", ignoreCase = true)) rest = rest.substring("https://".length)
            if (rest.isEmpty() || rest.contains("://") || rest.contains('/')) return null

            val host: String
            val port: Int
            val colon = rest.lastIndexOf(':')
            if (colon >= 0) {
                host = rest.substring(0, colon)
                port = rest.substring(colon + 1).toIntOrNull() ?: return null
            } else {
                host = rest
                port = DEFAULT_PORT
            }
            if (port !in 1..65535) return null
            if (!HOST.matches(host)) return null
            return "https://${host.lowercase()}:$port/"
        }

        private val HOST = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?")
    }
}
