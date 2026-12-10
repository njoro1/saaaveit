package io.saaaveit.app.ui.download

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.util.ThumbnailCache
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Hilt entry point for the Download screen.
 *
 * All dependencies are now bound by `EngineModule`, `DataModule`, `AppBindings`
 * and `WorkModule`, so `DownloadRoute` can call `hiltViewModel()` instead of
 * building a `DownloadViewModelFactory` by hand. The base class stays open and
 * directly constructible for Compose/JUnit tests and previews.
 *
 * This subclass is also where inspection's remote thumbnail is folded into the
 * one state flow: [ThumbnailCache] fetches/caps/crops it locally and the path is
 * published through [DownloadViewModel.onCachedThumbnail]. No remote URL ever
 * reaches Compose.
 */
@HiltViewModel
class HiltDownloadViewModel
    @Inject
    constructor(
        engine: MediaEngine,
        preferences: PreferencesRepository,
        jobs: DownloadRepository,
        controller: DownloadJobController,
        private val thumbnails: ThumbnailCache,
    ) : DownloadViewModel(engine, preferences, jobs, controller) {
        init {
            viewModelScope.launch {
                var cachedFor = ""
                state.collect { s ->
                    val info = s.inspection
                    val videoId = info?.videoId.orEmpty()
                    if (videoId.isBlank()) {
                        cachedFor = ""
                        return@collect
                    }
                    if (videoId == cachedFor || s.cachedThumbnailPath.isNotBlank()) return@collect
                    cachedFor = videoId
                    val local =
                        thumbnails.cachedThumbnail(videoId).ifBlank {
                            thumbnails.cacheThumbnail(videoId, info?.thumbnail.orEmpty())
                        }
                    if (local.isNotBlank()) onCachedThumbnail(local)
                }
            }
        }
    }
