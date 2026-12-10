package io.saaaveit.app.ui.library

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.navigation.FailureBannerUi
import io.saaaveit.app.navigation.HistoryRowUi
import io.saaaveit.app.navigation.LibraryUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Snapshot producers for the W4 gate. Authored now, never executed during
 * W0–W3. W4 stores each `captureToImage()` bitmap as the golden for the
 * matching page × theme × width × state (plan §9).
 */
class LibrarySnapshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(state: LibraryUiState, failure: FailureBannerUi? = null) {
        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    state = state,
                    failure = failure,
                    reducedMotion = true,
                    onSelect = {},
                    onDismissDetail = {},
                    onOpen = {},
                    onReveal = {},
                    onCopyUri = {},
                    onRedownload = {},
                    onOpenDownloadFolder = {},
                    onClearRequested = {},
                    onClearConfirmed = {},
                    onClearDismissed = {},
                    onDismissFailure = {},
                    onRetryFailure = {},
                    onViewLog = {},
                )
            }
        }
    }

    private fun captureAndCheck(name: String) {
        val bitmap = composeRule.onAllNodes(isRoot()).onFirst().captureToImage()
        assertTrue("$name produced no width", bitmap.width > 0)
        assertTrue("$name produced no height", bitmap.height > 0)
    }

    @Test
    fun snapshot_emptyState() {
        render(LibraryUiState())
        captureAndCheck("library-empty")
    }

    @Test
    fun snapshot_populatedRowsIncludingMissing() {
        render(
            LibraryUiState(
                rows = listOf(
                    row("a", "clip-2026-11-27.mp4", "AV1 1080p", true, 0),
                    row("b", "clip-older.mp4", "VP9 720p", false, 1),
                    row("c", "japanese-auto.srt", "Japanese · auto", true, 2, "subtitle"),
                ),
                statusMessage = "URI copied.",
            ),
        )
        captureAndCheck("library-rows")
    }

    @Test
    fun snapshot_selectedDetailSheet() {
        render(
            LibraryUiState(
                rows = listOf(row("a", "clip-2026-11-27.mp4", "AV1 1080p", true, 0)),
                selectedUri = "a",
            ),
        )
        captureAndCheck("library-detail")
    }

    @Test
    fun snapshot_clearHistoryDialog() {
        render(
            LibraryUiState(
                rows = listOf(row("a")),
                isClearDialogOpen = true,
            ),
        )
        captureAndCheck("library-clear-dialog")
    }

    @Test
    fun snapshot_failureBanner() {
        render(
            LibraryUiState(rows = listOf(row("a"))),
            failure = FailureBannerUi(
                code = FailureCode.throttled,
                title = "Re-download failed",
                detail = "The host asked us to slow down.",
                remediation = "Wait a moment, then retry.",
                active = true,
            ),
        )
        captureAndCheck("library-failure-banner")
    }

    private fun row(
        uri: String,
        name: String = "video.mp4",
        detail: String = "Best (any)",
        exists: Boolean = true,
        index: Int = 0,
        kind: String = "video",
    ): HistoryRowUi = HistoryRowUi(
        index = index,
        uri = uri,
        name = name,
        folder = "content://tree/Videos",
        kind = kind,
        kindLabel = if (kind == "subtitle") "Subtitle" else "Video",
        detail = detail,
        sizeText = "2.4 MB",
        whenText = "2026-11-27 09:41",
        exists = exists,
        thumbnailPath = "",
        durationSec = 0L,
        selected = false,
    )
}
