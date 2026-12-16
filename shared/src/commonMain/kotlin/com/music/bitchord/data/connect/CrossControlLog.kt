package com.music.bitchord.data.connect

/**
 * Structured, credential-safe event log for Cross Control.
 *
 * Stores a bounded ring buffer of recent events for diagnostic export ("Copy Network Diagnostics")
 * without retaining sensitive tokens, PINs, or credentials.
 */
object CrossControlLog {
    const val CAT_DISCOVERY = "Discovery"
    const val CAT_CONNECTION = "Connection"
    const val CAT_AUTH = "Authentication"
    const val CAT_SESSION = "Session"
    const val CAT_PLAYBACK = "Playback"
    const val CAT_OWNERSHIP = "Ownership"
    const val CAT_SYNC = "Sync"
    const val CAT_RECONNECT = "Reconnect"
    const val CAT_FIREWALL = "Firewall"
    const val CAT_LIFECYCLE = "Lifecycle"

    private const val MAX_EVENTS = 120

    private val lock = Any()
    private val events = ArrayDeque<String>(MAX_EVENTS)

    @Volatile
    var sink: ((String) -> Unit)? = null

    fun record(category: String, message: String, sessionId: String? = null) {
        val sanitized = sanitize(message)
        val corr = sessionId?.take(8)?.takeIf { it.isNotBlank() }?.let { " [sid=$it]" }.orEmpty()
        val line = "[CrossControl][$category]$corr $sanitized"
        synchronized(lock) {
            if (events.size >= MAX_EVENTS) {
                events.removeFirst()
            }
            events.addLast(line)
        }
        sink?.invoke(line)
    }

    fun recentEvents(limit: Int = 50): List<String> = synchronized(lock) {
        if (limit <= 0) return emptyList()
        val start = (events.size - limit).coerceAtLeast(0)
        events.drop(start)
    }

    fun clear() = synchronized(lock) {
        events.clear()
    }

    internal fun sanitize(raw: String): String =
        raw.replace(TOKEN_REGEX, "$1=[REDACTED]")
            .replace(PIN_REGEX, "$1=[REDACTED]")
            .replace(BEARER_REGEX, "Bearer [REDACTED]")

    private val TOKEN_REGEX = Regex("""(token|secret|password|cookie|authorization)\s*[=:]\s*\S+""", RegexOption.IGNORE_CASE)
    private val PIN_REGEX = Regex("""(pin)\s*[=:]\s*\d+""", RegexOption.IGNORE_CASE)
    private val BEARER_REGEX = Regex("""Bearer\s+[A-Za-z0-9._\-]+""", RegexOption.IGNORE_CASE)
}
