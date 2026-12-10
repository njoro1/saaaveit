@file:Suppress("MaxLineLength")

package io.saaaveit.app.engine.native

import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.LegResult

/**
 * Human-facing failure banner detail, frozen by the `fixtures/failures` JSON files.
 *
 * The strings are constants rather than formatted from exception messages: the
 * structured banner must never show a raw stack trace or an upstream error line
 * in place of remediation text.
 */
data class FailureInfo(
    val code: FailureCode,
    val title: String,
    val detail: String,
    val remediation: String,
    val sourceLine: String = "",
)

/**
 * Classifies NewPipeExtractor / OkHttp / ffmpeg failures into the desktop
 * failure vocabulary and produces the structured banner fields
 * (ANDROID_PLAN.md §5.2, §9).
 */
object ErrorMapper {
    const val HTTP_FORBIDDEN = 403

    private val THROTTLED =
        FailureInfo(
            code = FailureCode.throttled,
            title = "The service is rate-limiting requests",
            detail = "HTTP Error 429: Too Many Requests while fetching subtitle tracks.",
            remediation =
                "Wait a few minutes before retrying. Repeated 429s mean this network is being " +
                    "throttled — retry just the failed leg instead of the whole job, and avoid " +
                    "starting several downloads at once.",
        )

    private val RESTRICTED =
        FailureInfo(
            code = FailureCode.restricted,
            title = "This video is gated",
            detail = "The host asked for credentials we do not have. Sign-in, age and bot checks all land here.",
            remediation =
                "It may need a sign-in, an older-age check, or a premium account. " +
                    "Open the link in your browser to confirm; this app never stores accounts.",
        )

    private val UNAVAILABLE =
        FailureInfo(
            code = FailureCode.unavailable,
            title = "This video is not available",
            detail = "This video is unavailable or private. The host says it is gone.",
            remediation = "It may be private, deleted, or region-locked. Double-check the URL, then try a video you know is public.",
        )

    private val NETWORK =
        FailureInfo(
            code = FailureCode.network,
            title = "The network gave up",
            detail = "HTTP Error 503 while fetching the video. The connection dropped mid-request.",
            remediation = "Check your connection (or proxy) and retry. A part-fetched file resumes where it stopped.",
        )

    private val FORMAT =
        FailureInfo(
            code = FailureCode.format,
            title = "The requested format is unavailable",
            detail = "The committed stream key no longer matches a stream served by the host.",
            remediation =
                "Inspect the video again, pick a format, and retry. The committed pick is " +
                    "replayed verbatim, so a fresh inspection is needed when the host changes " +
                    "its stream ids.",
        )

    private val OTHER =
        FailureInfo(
            code = FailureCode.other,
            title = "Something went wrong",
            detail = "The engine could not complete this leg.",
            remediation = "Retry the leg. If it keeps failing, inspect the video again and check the exported log.",
        )

    private fun template(code: FailureCode): FailureInfo =
        when (code) {
            FailureCode.throttled -> THROTTLED
            FailureCode.restricted -> RESTRICTED
            FailureCode.unavailable -> UNAVAILABLE
            FailureCode.network -> NETWORK
            FailureCode.format -> FORMAT
            FailureCode.other -> OTHER
        }

    /** Canonical title/detail/remediation for a code (fixture-exact where recorded). */
    fun failureFor(
        code: FailureCode,
        sourceLine: String = "",
    ): FailureInfo = template(code).copy(sourceLine = sourceLine)

    /** Classifies a raw recorded engine line, e.g. a fixture's `sourceLine`. */
    fun classifyLine(line: String): FailureCode =
        when {
            line.contains("429", true) ||
                line.contains("too many requests", true) ||
                line.contains("rate limit", true) ||
                line.contains("throttl", true) -> FailureCode.throttled

            line.contains("sign in", true) ||
                line.contains("not a bot", true) ||
                line.contains("bot check", true) ||
                line.contains("captcha", true) ||
                line.contains("age restriction", true) ||
                line.contains("age-restricted", true) ||
                line.contains("underage", true) ||
                line.contains("premium", true) ||
                line.contains("login", true) ||
                line.contains("logged in", true) -> FailureCode.restricted

            line.contains("unavailable", true) ||
                line.contains("not available", true) ||
                line.contains("private", true) ||
                line.contains("removed", true) ||
                line.contains("deleted", true) ||
                line.contains("gone", true) -> FailureCode.unavailable

            line.contains("unexpected end of stream", true) ||
                line.contains("connection", true) ||
                line.contains("connect", true) ||
                line.contains("reset by peer", true) ||
                line.contains("network", true) ||
                line.contains("socket", true) ||
                line.contains("timeout", true) ||
                line.contains("timed out", true) ||
                line.contains("503", true) ||
                line.contains("502", true) ||
                line.contains("504", true) ||
                line.contains("500", true) -> FailureCode.network

            line.contains("format", true) ||
                line.contains("mux", true) ||
                line.contains("codec", true) ||
                line.contains("stream", true) -> FailureCode.format

            else -> FailureCode.other
        }

    /** HTTP status → code; 403/429 are the throttled branches (§5.2). */
    fun classifyHttp(httpCode: Int): FailureCode =
        when (httpCode) {
            // googlevideo answers throttled segment fetches with 403; that is
            // a transient rate-limit rejection, not a missing format.
            HTTP_FORBIDDEN, 429 -> FailureCode.throttled
            in 400..499 -> FailureCode.format
            in 500..599 -> FailureCode.network
            else -> FailureCode.other
        }

    /**
     * Maps a throwable (and optionally a known HTTP code) to a failure code.
     * Exception *class names* are inspected without importing upstream types,
     * so an extractor upgrade cannot break compilation of this mapper.
     */
    fun classify(
        throwable: Throwable,
        httpCode: Int? = null,
        sourceLine: String? = null,
    ): FailureCode {
        val explicitCode = httpCode ?: (throwable as? TransferHttpException)?.httpCode
        if (explicitCode != null) return classifyHttp(explicitCode)

        val line = sourceLine ?: throwable.message.orEmpty()
        if (line.contains("no space left", true)) return FailureCode.other
        if (line.isNotBlank()) {
            val fromLine = classifyLine(line)
            if (fromLine != FailureCode.other) return fromLine
        }

        var cause: Throwable? = throwable
        while (cause != null) {
            val name = cause.javaClass.simpleName
            val fromType =
                when {
                    name.contains("RateLimit", true) || name.contains("Throttl", true) ->
                        FailureCode.throttled
                    name.contains("AgeRestricted", true) ||
                        name.contains("SignIn", true) ||
                        name.contains("Captcha", true) ||
                        name.contains("Bot", true) -> FailureCode.restricted
                    name.contains("GeoRestriction", true) ||
                        name.contains("Gone", true) -> FailureCode.unavailable
                    name.contains("ContentNotAvailable", true) ||
                        name.contains("NotAvailable", true) -> {
                        val msg = cause.message.orEmpty()
                        when {
                            msg.contains("private", true) ||
                                msg.contains("removed", true) ||
                                msg.contains("deleted", true) ||
                                msg.contains("unavailable", true) ||
                                msg.contains("does not exist", true) -> FailureCode.unavailable
                            msg.contains("sign in", true) ||
                                msg.contains("bot", true) ||
                                msg.contains("age", true) -> FailureCode.restricted
                            else -> FailureCode.other
                        }
                    }
                    name.contains("IOException", true) ||
                        name.contains("Protocol", true) ||
                        name.contains("Socket", true) ||
                        name.contains("Connect", true) ||
                        name.contains("UnknownHost", true) -> FailureCode.network
                    name.contains("BadFormat", true) -> FailureCode.format
                    // Merge failures (ffmpeg exit, e.g. out of space during
                    // mux) are not format problems; never blame the pick.
                    name.contains("Mux", true) -> FailureCode.other
                    else -> FailureCode.other
                }
            if (fromType != FailureCode.other) return fromType
            cause = cause.cause
        }
        return FailureCode.other
    }

    /** Leg-result form used by both download legs. */
    fun map(
        throwable: Throwable,
        httpCode: Int? = null,
        sourceLine: String? = null,
    ): LegResult.Error {
        val line = sourceLine ?: throwable.message.orEmpty()
        val code = classify(throwable, httpCode, line)
        return LegResult.Error(code, failureFor(code, line).detail)
    }
}
