package com.music.bitchord.desktop

import kotlinx.serialization.Serializable
import java.util.prefs.Preferences

/**
 * Exports and imports non-secret Desktop preferences across Java [Preferences] nodes
 * using typed [PrefValue]s compatible with Android's `Backup` format.
 */
internal object DesktopSettingsBackup {

    internal const val MAIN_NODE = "com.music.bitchord.desktop"
    internal const val PIP_NODE = "com.music.bitchord.desktop/pip-v2"
    internal const val WINDOW_NODE = "com.music.bitchord.desktop/window"

    private const val PIP_PREFIX = "desktop_pip/"
    private const val WINDOW_PREFIX = "desktop_window/"

    private val SECRET_OR_LOCAL_KEYS = setOf(
        "google_accounts_v1",
        "active_google_account_v1",
        "active_google_profile_v1",
        "lastfm_session_key",
        "lastfm_username",
        "listenbrainz_token",
        "resonance_api_key",
        "custom_scrobble_token",
        "proxy_global_config_v1",
        "listen_together_token",
        "listen_together_pseudonym_secret",
        "listen_together_device",
        "listen_together_code",
        "discord_token",
        "spotify_cookie",
        "connect_host_id",
        "connect_paired_clients",
        "connect_pin_hash",
    )

    private val SECRET_OR_LOCAL_PREFIXES = listOf(
        "google_cookie_",
        "first_run_install_v2_",
        "connect_",
        "drive_backup_",
    )

    @Serializable
    data class PrefValue(
        val type: String,
        val value: String? = null,
        val values: List<String> = emptyList(),
    ) {
        fun decoded(): Any? = when (type) {
            BOOLEAN -> value?.toBooleanStrictOrNull()
            INT -> value?.toIntOrNull()
            LONG -> value?.toLongOrNull()
            FLOAT -> value?.toFloatOrNull()
            STRING -> value
            STRING_SET -> values.toSet()
            else -> null
        }

        companion object {
            fun of(value: Any?): PrefValue? = when (value) {
                is Boolean -> PrefValue(BOOLEAN, value.toString())
                is Int -> PrefValue(INT, value.toString())
                is Long -> PrefValue(LONG, value.toString())
                is Float -> PrefValue(FLOAT, value.toString())
                is String -> PrefValue(STRING, value)
                is Set<*> -> PrefValue(STRING_SET, values = value.filterIsInstance<String>())
                else -> null
            }

            private const val BOOLEAN = "bool"
            private const val INT = "int"
            private const val LONG = "long"
            private const val FLOAT = "float"
            private const val STRING = "string"
            private const val STRING_SET = "stringSet"
        }
    }

    internal fun isExcludedKey(key: String): Boolean {
        if (key in SECRET_OR_LOCAL_KEYS) return true
        val lastDot = key.lastIndexOf('.')
        if (lastDot > 0) {
            val suffix = key.substring(lastDot + 1)
            if (suffix.isNotEmpty() && suffix.all(Char::isDigit)) {
                if (key.substring(0, lastDot) in SECRET_OR_LOCAL_KEYS) return true
            }
        }
        return SECRET_OR_LOCAL_PREFIXES.any { key.startsWith(it) }
    }

    fun exportPrefs(
        mainPrefs: Preferences = Preferences.userRoot().node(MAIN_NODE),
        pipPrefs: Preferences = Preferences.userRoot().node(PIP_NODE),
        windowPrefs: Preferences = Preferences.userRoot().node(WINDOW_NODE),
    ): Map<String, PrefValue> {
        val out = LinkedHashMap<String, PrefValue>()
        exportNode(mainPrefs, "", out) { !isExcludedKey(it) }
        exportNode(pipPrefs, PIP_PREFIX, out) { true }
        exportNode(windowPrefs, WINDOW_PREFIX, out) { true }
        return out
    }

    fun importPrefs(
        values: Map<String, PrefValue>,
        mainPrefs: Preferences = Preferences.userRoot().node(MAIN_NODE),
        pipPrefs: Preferences = Preferences.userRoot().node(PIP_NODE),
        windowPrefs: Preferences = Preferences.userRoot().node(WINDOW_NODE),
    ) {
        val mainKeys = runCatching { mainPrefs.keys() }.getOrDefault(emptyArray())
        for (key in mainKeys) {
            if (!isExcludedKey(key)) {
                mainPrefs.remove(key)
            }
        }
        runCatching { pipPrefs.clear() }
        runCatching { windowPrefs.clear() }

        values.forEach { (rawKey, prefValue) ->
            val decoded = prefValue.decoded() ?: return@forEach
            when {
                rawKey.startsWith(PIP_PREFIX) ->
                    putDecoded(pipPrefs, rawKey.removePrefix(PIP_PREFIX), decoded)
                rawKey.startsWith(WINDOW_PREFIX) ->
                    putDecoded(windowPrefs, rawKey.removePrefix(WINDOW_PREFIX), decoded)
                !isExcludedKey(rawKey) ->
                    putDecoded(mainPrefs, rawKey, decoded)
            }
        }
        runCatching { mainPrefs.flush() }
        runCatching { pipPrefs.flush() }
        runCatching { windowPrefs.flush() }
        DesktopArtistFacts.reloadFromPrefs()
    }

    private fun exportNode(
        prefs: Preferences,
        prefix: String,
        out: MutableMap<String, PrefValue>,
        include: (String) -> Boolean,
    ) {
        val keys = runCatching { prefs.keys() }.getOrDefault(emptyArray())
        for (key in keys) {
            if (!include(key)) continue
            val raw = prefs.get(key, null) ?: continue
            val typed = inferPrefValue(raw)
            out["$prefix$key"] = typed
        }
    }

    /**
     * Java [Preferences] stores all primitives as strings internally; infer boolean/number
     * types cleanly while falling back to string.
     */
    private fun inferPrefValue(raw: String): PrefValue {
        if (raw == "true" || raw == "false") return PrefValue.of(raw.toBooleanStrict())!!
        raw.toIntOrNull()?.let { return PrefValue.of(it)!! }
        raw.toLongOrNull()?.let { return PrefValue.of(it)!! }
        return PrefValue.of(raw)!!
    }

    private fun putDecoded(prefs: Preferences, key: String, value: Any) {
        when (value) {
            is Boolean -> prefs.putBoolean(key, value)
            is Int -> prefs.putInt(key, value)
            is Long -> prefs.putLong(key, value)
            is Float -> prefs.putFloat(key, value)
            is String -> prefs.put(key, value)
        }
    }
}
