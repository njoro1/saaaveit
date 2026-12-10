package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.HistoryRepository
import io.saaaveit.app.domain.model.JobKind
import kotlinx.coroutines.flow.first
import javax.inject.Inject

sealed interface RedownloadResult {
    data class Enqueued(val id: Long) : RedownloadResult

    data class Duplicate(val id: Long) : RedownloadResult

    data class Missing(val uri: String) : RedownloadResult
}

/**
 * Library row → fresh committed job (the v1 history re-download surface).
 *
 * `HistoryEntity` stores the saved-file facts but not the original stream key,
 * so this use case recovers committed picks from the most recent job row for
 * the same video and only falls back to `best` when that row has been deleted.
 * The SAF tree and output basename come from the caller (Settings + filename
 * template), because history rows cannot carry a persistable URI permission.
 */
class RedownloadHistoryEntry
    @Inject
    constructor(
        private val history: HistoryRepository,
        private val jobs: DownloadRepository,
        private val enqueue: EnqueueJob,
    ) {
        suspend operator fun invoke(
            uri: String,
            saveTreeUri: String,
            outBaseName: String = "",
        ): RedownloadResult {
            val entry = history.get(uri) ?: return RedownloadResult.Missing(uri)
            val prior =
                jobs.observeJobs().first()
                    .filter { it.videoId == entry.videoId && it.url == entry.url }
                    .maxByOrNull { it.createdAt }

            val kind =
                when (entry.kind) {
                    JobKind.SUBTITLE.wireValue -> JobKind.SUBTITLE
                    else -> JobKind.VIDEO
                }
            val wantsSubtitle = prior?.subtitleLegWanted ?: (kind == JobKind.SUBTITLE)
            val job =
                DownloadJobEntity(
                    url = entry.url,
                    videoId = entry.videoId,
                    title = entry.title,
                    durationSec = entry.durationSec,
                    kind = kind.wireValue,
                    codec = prior?.codec ?: "best",
                    resolution = prior?.resolution ?: "best",
                    formatSelector = prior?.formatSelector ?: "best",
                    formatLabel = prior?.formatLabel ?: entry.detail,
                    expectJson = prior?.expectJson.orEmpty(),
                    outBaseName = outBaseName,
                    saveTreeUri = saveTreeUri,
                    subtitleLang = prior?.subtitleLang.orEmpty(),
                    subtitleKind = prior?.subtitleKind.orEmpty(),
                    subtitleLabel =
                        prior?.subtitleLabel
                            ?: if (kind == JobKind.SUBTITLE) entry.detail else "",
                    subtitleLegWanted = wantsSubtitle,
                )
            return when (val result = enqueue(job)) {
                is EnqueueResult.Inserted -> RedownloadResult.Enqueued(result.id)
                is EnqueueResult.Duplicate -> RedownloadResult.Duplicate(result.existingId)
            }
        }
    }
