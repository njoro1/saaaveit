package io.saaaveit.app.engine.native

/*
 * Internal control-flow exceptions for the native engine.
 *
 * These never cross the frozen [io.saaaveit.app.engine.MediaEngine] boundary:
 * every leg converts them into the sealed [io.saaaveit.app.domain.model.LegResult]
 * outcomes. Keeping them local means the rest of the app cannot accidentally
 * depend on an implementation detail of OkHttp, NewPipeExtractor or ffmpeg.
 */

/** Raised whenever a `cancel` callback observes cancellation. */
open class EngineCancelled(message: String = "cancelled") : Exception(message)

/** NewPipeExtractor inspection was cancelled before the result was published. */
class InspectionCancelled : EngineCancelled("inspection cancelled")

/** An HTTP transfer exhausted its bounded retry budget. */
class TransferHttpException(
    val httpCode: Int,
    message: String = "HTTP $httpCode",
    cause: Throwable? = null,
) : Exception(message, cause)

/** A committed format key could not be resolved to served streams. */
class BadFormatException(message: String) : Exception(message)

/** ffmpeg could not be launched or exited unsuccessfully. */
class MuxException(message: String) : Exception(message)

/**
 * `inspect` has no error variant in the frozen [io.saaaveit.app.engine.MediaEngine]
 * contract, so a classified failure is thrown. The [code] is a domain type the
 * UI can render without importing an engine implementation class.
 */
class InspectionFailureException(
    val code: io.saaaveit.app.domain.model.FailureCode,
    message: String,
) : Exception(message)
