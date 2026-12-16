package com.music.bitchord.data.connect

/**
 * Shared pairing rate-limiter and single-slot prompt guard for Desktop and Android hosts.
 *
 * Protects against:
 * - Local/distributed PIN brute-forcing (per-IP exponential backoff + global failure budget with
 *   automatic PIN rotation callback).
 * - Prompt-pairing UI spam and prompt-hijacking (only one active approval dialog at a time;
 *   concurrent attempts receive `pair_busy`, and declined IPs incur a cooldown).
 */
class PairingGuard(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onGlobalLockout: (() -> Unit)? = null,
) {
    enum class PromptAcquireResult {
        ACQUIRED,
        BUSY,
        RATE_LIMITED,
    }

    private data class IpRecord(
        val pinFailTimes: ArrayDeque<Long> = ArrayDeque(),
        var pinLockedUntilMs: Long = 0L,
        val promptTimes: ArrayDeque<Long> = ArrayDeque(),
        var promptCooldownUntilMs: Long = 0L,
    )

    private val lock = Any()
    private val byIp = HashMap<String, IpRecord>()
    private val globalPinFailTimes = ArrayDeque<Long>()
    private var globalLockedUntilMs: Long = 0L
    private var activePromptRequestId: String? = null

    /** Returns remaining retry-after seconds if [remoteIp] or global PIN pairing is rate-limited, or `null` if allowed. */
    fun checkPinAllowed(remoteIp: String): Int? = synchronized(lock) {
        val now = clockMs()
        if (globalLockedUntilMs > now) {
            return@synchronized remainingSec(globalLockedUntilMs, now)
        }
        val rec = byIp[remoteIp] ?: return@synchronized null
        if (rec.pinLockedUntilMs > now) {
            return@synchronized remainingSec(rec.pinLockedUntilMs, now)
        }
        null
    }

    /** Records a failed PIN attempt for [remoteIp] and applies exponential backoff / global lockout if thresholds are crossed. */
    fun recordPinFailure(remoteIp: String) {
        var triggerRotation = false
        synchronized(lock) {
            val now = clockMs()
            prune(globalPinFailTimes, now - GLOBAL_WINDOW_MS)
            globalPinFailTimes.addLast(now)
            if (globalPinFailTimes.size >= GLOBAL_MAX_FAILURES) {
                globalLockedUntilMs = now + GLOBAL_LOCKOUT_MS
                globalPinFailTimes.clear()
                triggerRotation = true
            }

            val rec = byIp.getOrPut(remoteIp) { IpRecord() }
            prune(rec.pinFailTimes, now - PER_IP_WINDOW_MS)
            rec.pinFailTimes.addLast(now)
            val backoffMs = when {
                rec.pinFailTimes.size >= 10 -> 300_000L
                rec.pinFailTimes.size >= 8 -> 120_000L
                rec.pinFailTimes.size >= 5 -> 30_000L
                else -> 0L
            }
            if (backoffMs > 0L) {
                rec.pinLockedUntilMs = maxOf(rec.pinLockedUntilMs, now + backoffMs)
            }
            trimStaleIps(now)
        }
        if (triggerRotation) {
            onGlobalLockout?.invoke()
        }
    }

    fun recordPinSuccess(remoteIp: String) = synchronized(lock) {
        byIp[remoteIp]?.let {
            it.pinFailTimes.clear()
            it.pinLockedUntilMs = 0L
        }
    }

    /**
     * Attempts to acquire the single active prompt-pairing slot for [requestId].
     * Returns [PromptAcquireResult.BUSY] if another prompt is already waiting for user approval,
     * or [PromptAcquireResult.RATE_LIMITED] if [remoteIp] is in cooldown or exceeded its prompt quota.
     */
    fun tryAcquirePromptSlot(remoteIp: String, requestId: String): Pair<PromptAcquireResult, Int?> = synchronized(lock) {
        val now = clockMs()
        val rec = byIp.getOrPut(remoteIp) { IpRecord() }
        if (rec.promptCooldownUntilMs > now) {
            return@synchronized PromptAcquireResult.RATE_LIMITED to remainingSec(rec.promptCooldownUntilMs, now)
        }
        prune(rec.promptTimes, now - PROMPT_WINDOW_MS)
        if (rec.promptTimes.size >= MAX_PROMPTS_PER_WINDOW) {
            val oldest = rec.promptTimes.first()
            return@synchronized PromptAcquireResult.RATE_LIMITED to remainingSec(oldest + PROMPT_WINDOW_MS, now)
        }
        if (activePromptRequestId != null) {
            return@synchronized PromptAcquireResult.BUSY to null
        }
        rec.promptTimes.addLast(now)
        activePromptRequestId = requestId
        trimStaleIps(now)
        PromptAcquireResult.ACQUIRED to null
    }

    fun releasePromptSlot(remoteIp: String, requestId: String, declined: Boolean) = synchronized(lock) {
        if (activePromptRequestId == requestId) {
            activePromptRequestId = null
        }
        if (declined) {
            val now = clockMs()
            val rec = byIp.getOrPut(remoteIp) { IpRecord() }
            rec.promptCooldownUntilMs = maxOf(rec.promptCooldownUntilMs, now + PROMPT_DECLINE_COOLDOWN_MS)
        }
    }

    fun hasActivePrompt(): Boolean = synchronized(lock) { activePromptRequestId != null }

    private fun prune(queue: ArrayDeque<Long>, cutoffMs: Long) {
        while (queue.isNotEmpty() && queue.first() < cutoffMs) {
            queue.removeFirst()
        }
    }

    private fun remainingSec(untilMs: Long, nowMs: Long): Int =
        (((untilMs - nowMs).coerceAtLeast(1_000L) + 999L) / 1_000L).toInt()

    private fun trimStaleIps(now: Long) {
        if (byIp.size <= MAX_TRACKED_IPS) return
        val iter = byIp.entries.iterator()
        while (iter.hasNext() && byIp.size > MAX_TRACKED_IPS / 2) {
            val rec = iter.next().value
            if (rec.pinLockedUntilMs <= now && rec.promptCooldownUntilMs <= now &&
                rec.pinFailTimes.isEmpty() && rec.promptTimes.isEmpty()
            ) {
                iter.remove()
            }
        }
    }

    companion object {
        const val PER_IP_WINDOW_MS = 5 * 60_000L
        const val GLOBAL_WINDOW_MS = 5 * 60_000L
        const val GLOBAL_MAX_FAILURES = 15
        const val GLOBAL_LOCKOUT_MS = 60_000L
        const val PROMPT_WINDOW_MS = 60_000L
        const val MAX_PROMPTS_PER_WINDOW = 3
        const val PROMPT_DECLINE_COOLDOWN_MS = 15_000L
        private const val MAX_TRACKED_IPS = 256
    }
}
