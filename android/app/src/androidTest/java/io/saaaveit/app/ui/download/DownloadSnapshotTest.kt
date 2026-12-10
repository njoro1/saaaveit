package io.saaaveit.app.ui.download

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.navigation.DownloadUiState
import io.saaaveit.app.navigation.FailureBannerUi
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Snapshot cases authored for W4's Roborazzi/Paparazzi baseline pass.
 *
 * No snapshot library is present in the frozen version catalog, so these
 * cases use Compose's own `captureToImage()` and only assert that a stable,
 * non-empty frame is produced. Workstream H records the baselines and wires
 * the comparison harness; the cases themselves stay here with workstream E.
 * Nothing here executes during the build waves.
 */
class DownloadSnapshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun snapshot(state: DownloadUiState) {
        val vm = uiViewModel(state)
        compose.setContent {
            MaterialTheme {
                DownloadScreen(viewModel = vm)
            }
        }
        val image = compose.onNodeWithTag(DownloadTestTags.SCREEN).captureToImage()
        assertTrue("Snapshot should have a width", image.width > 0)
        assertTrue("Snapshot should have a height", image.height > 0)
    }

    @Test
    fun snapshot_empty_video_state() = snapshot(DownloadUiState())

    @Test
    fun snapshot_inspecting_skeleton_state() =
        snapshot(DownloadUiState(url = "https://host/v", isInspecting = true))

    @Test
    fun snapshot_inspection_error_state() =
        snapshot(DownloadUiState(url = "https://host/v", infoError = "Paste a video URL first."))

    @Test
    fun snapshot_hero_with_chips_state() = snapshot(inspectedState())

    @Test
    fun snapshot_format_table_with_a_selected_row() =
        snapshot(
            inspectedState().copy(
                selectedCodec = "vp9",
                selectedResolution = 720,
                selectedFormat = uiInspection().formats[2],
            ),
        )

    @Test
    fun snapshot_format_selection_error_state() =
        snapshot(inspectedState().copy(selectionError = "This codec has no stream at that resolution."))

    @Test
    fun snapshot_subtitle_picker_with_english_and_more_tracks() = snapshot(inspectedState())

    @Test
    fun snapshot_no_subtitle_tracks_state() =
        snapshot(inspectedState().copy(inspection = uiInspection(subtitleCount = 0)))

    @Test
    fun snapshot_determinate_progress_state() =
        snapshot(
            inspectedState().copy(
                isDownloading = true,
                activeJobId = 3L,
                stage = DownloadJobEntity.STAGE_VIDEO,
                percent = 42,
            ),
        )

    @Test
    fun snapshot_indeterminate_merging_state() =
        snapshot(
            inspectedState().copy(
                isDownloading = true,
                activeJobId = 3L,
                stage = DownloadJobEntity.STAGE_MERGING,
                indeterminate = true,
            ),
        )

    @Test
    fun snapshot_partial_success_with_notice_and_open_actions() =
        snapshot(
            inspectedState().copy(
                videoOutcome = LegOutcome.OK.wireValue,
                subtitleOutcome = LegOutcome.FAILED.wireValue,
                savedVideoUri = "content://tree/video.mp4",
                notice = "Codec fallback used",
            ),
        )

    @Test
    fun snapshot_blocked_with_structured_failure_banner() =
        snapshot(
            inspectedState().copy(
                blockedReason = "Retry the failed leg, or pick a different format.",
                failure = FailureBannerUi(
                    code = FailureCode.throttled,
                    title = "Download failed",
                    detail = "429 too many requests",
                    remediation = "Wait a moment and retry the failed leg.",
                    active = true,
                ),
            ),
        )

    @Test
    fun snapshot_wide_two_column_layout() {
        val vm = uiViewModel(inspectedState())
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(900.dp).height(1400.dp)) {
                    DownloadScreen(viewModel = vm, modifier = Modifier.fillMaxSize())
                }
            }
        }
        val image = compose.onNodeWithTag(DownloadTestTags.SCREEN).captureToImage()
        assertTrue(image.width > 0)
        assertTrue(image.height > 0)
    }
}
