package com.firetv.hapanel

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

/**
 * Private settings storage for HA Panel (SharedPreferences, MODE_PRIVATE).
 * Holds the dashboard URL and the long-lived access token.
 * Nothing is hardcoded. The token is never written to logs.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var dashboardUrl: String
        get() = prefs.getString(KEY_URL, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_URL, value).apply()
        }

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_TOKEN, value).apply()
        }

    fun save(url: String, token: String) {
        prefs.edit()
            .putString(KEY_URL, url)
            .putString(KEY_TOKEN, token)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "ha_panel_settings"
        private const val KEY_URL = "dashboard_url"
        private const val KEY_TOKEN = "access_token"

        /** Adds http:// when the user types only host:port/... . Returns "" for blank input. */
        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }

        fun isValidUrl(url: String): Boolean {
            return try {
                val uri = Uri.parse(url)
                (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
            } catch (_: Exception) {
                false
            }
        }

        /** scheme://host:port for a valid http(s) URL, or null. */
        fun originOf(url: String): String? {
            return try {
                val uri = Uri.parse(url)
                val scheme = uri.scheme?.lowercase()
                val host = uri.host?.lowercase()
                if ((scheme != "http" && scheme != "https") || host.isNullOrEmpty()) return null
                val defaultPort = if (scheme == "https") 443 else 80
                val port = if (uri.port != -1) uri.port else defaultPort
                if (port == defaultPort) "$scheme://$host" else "$scheme://$host:$port"
            } catch (_: Exception) {
                null
            }
        }
    }
}
