package com.music.bitchord.data.settings

/**
 * Stream bitrate ceiling on the YouTube fallback path — MEDIUM, HIGH and
 * LOSSLESS all mean "whatever the best available Opus format is" there; what
 * actually tells them apart is which other sources are allowed to answer
 * *before* YouTube gets asked. That part is [permits], and the rungs read:
 *
 * - [LOSSLESS] — the user's own addons and JioSaavn both asked.
 * - [HIGH] — the addons skipped, JioSaavn asked.
 * - [MEDIUM] and [LOW] — both skipped; YouTube's own Opus ladder is all there
 *   is, capped at [maxKbps].
 *
 * [hourly] is what the ceiling costs in data over an hour of listening, which
 * is the only part of this a user actually cares about on a metered plan.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · smallest download", "29 MB/hr"),
    MEDIUM(Int.MAX_VALUE, "Medium", "Best available · ~171 kbps Opus", "77 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "JioSaavn up to 320kbps, YouTube fallback", "144 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Your addons + JioSaavn, bit-exact where available", "300+ MB/hr"),
    ;
}

/** The backdrop style for the expanded player, matching BitChord mobile. */
enum class PlayerTheme {
    /** A CPU-prepared mesh continuing the cover's lower edge. */
    DEFAULT,
    /** The original animated four-colour gradient. */
    LEGACY,
    /** A small, pre-blurred copy of the cover stretched across the player. */
    SIMPLE,
}

/** The expanded landscape player arrangement on desktop. */
enum class PlayerLayout {
    /** Two-column split with controls on the right and a centered bottom dock. */
    CLASSIC,
    /** Centered player column that slides left when lyrics or queue open. */
    CENTERED,
}

/** The playback progress bar animation theme across the player and PiP scrubbers. */
enum class PlayAnimationTheme(val label: String) {
    /** Clean capsule progress bar in the player and centered dot bar in PiP. */
    DEFAULT("Default"),
    /** Fluid organic wavy progress bar inspired by Samsung One UI. */
    WAVY("Wavy"),
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}
