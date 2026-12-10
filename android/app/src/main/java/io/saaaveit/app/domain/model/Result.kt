package io.saaaveit.app.domain.model

/**
 * Failure vocabulary for the structured failure banner and `LegResult.Error`.
 *
 * Constant names are deliberately lowercase so they match the desktop banner
 * codes and the recorded engine fixtures without a translation step. The
 * engine maps extractor/transfer exceptions to these codes (plan §5.2):
 * age/login gates -> [restricted], removed/private -> [unavailable],
 * 429/bot-check -> [throttled], connection loss -> [network], a bad or
 * vanished stream -> [format], anything unclassified -> [other].
 */
enum class FailureCode {
    restricted,
    unavailable,
    throttled,
    network,
    format,
    other,
}

/**
 * Persisted per-leg outcome words (`"" | ok | failed | cancelled | skipped`).
 *
 * A skipped leg is not an error: for a subtitle-only job the video leg is
 * skipped, and when no subtitle is selected the subtitle leg is skipped.
 */
enum class LegOutcome(val wireValue: String) {
    NONE(""),
    OK("ok"),
    FAILED("failed"),
    CANCELLED("cancelled"),
    SKIPPED("skipped"),
}

/**
 * The three outcomes of one download leg. No string parsing: the desktop's
 * `DONE/CANCEL/ERROR` payload protocol becomes this sealed type (plan §4).
 */
sealed class LegResult {
    /** Leg finished and the staged file is at [path] (still app-private). */
    data class Ok(val path: String) : LegResult()

    /** `cancel()` returned true; no file should be published for this leg. */
    object Cancelled : LegResult()

    /** Leg failed with a classified [code] and a human-readable [message]. */
    data class Error(val code: FailureCode, val message: String) : LegResult()
}
