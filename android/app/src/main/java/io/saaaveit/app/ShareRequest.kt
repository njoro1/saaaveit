package io.saaaveit.app

/** A link handed to the app from the system share sheet. */
data class ShareRequest(
    val url: String,
    val quickDownload: Boolean,
)
