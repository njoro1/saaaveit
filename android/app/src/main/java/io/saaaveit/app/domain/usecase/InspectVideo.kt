package io.saaaveit.app.domain.usecase

import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.engine.MediaEngine
import javax.inject.Inject

/**
 * Thin boundary around [MediaEngine.inspect]. The generation/stale-result token
 * stays in DownloadViewModel (plan §7 rule 6); passing [cancel] through lets the
 * UI drop an in-flight inspection when the URL changes.
 *
 * The use case deliberately does not catch engine errors: the ViewModel maps a
 * thrown extractor failure to its structured failure banner, and silently
 * returning null would lose the failure code.
 */
class InspectVideo
    @Inject
    constructor(
        private val engine: MediaEngine,
    ) {
        suspend operator fun invoke(
            url: String,
            cancel: () -> Boolean = { false },
        ): InspectionResult = engine.inspect(url.trim(), cancel)
    }
