package io.saaaveit.app.ui.download

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * Compose UI coverage for every state in UI_FUNCTIONAL_SURFACES.md §5.
 * Authored in W2, executed only in the W4 gate (ANDROID_PLAN.md §11.8).
 * Every state is injected through [DownloadViewModel]'s seed state, so no
 * test touches a device, an emulator, a live URL or a real repository.
 */
class DownloadScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun tag(value: String) = hasTestTag(value)

    /** Nodes merge child text, so most screen assertions match a substring. */
    private fun partial(value: String) = hasText(value, substring = true)

    private fun render(
        state: DownloadUiState,
        jobs: NoopJobs = NoopJobs(),
        configure: (DownloadViewModel, NoopJobs) -> Unit = { _, _ -> },
    ) {
        val vm = uiViewModel(state, jobs)
        compose.setContent {
            MaterialTheme {
                DownloadScreen(viewModel = vm)
            }
        }
        configure(vm, jobs)
        compose.waitForIdle()
    }

    // ------------------------------------------------------------ 5.1 Video

    @Test
    fun video_empty_state_shows_URL_field_helper_and_no_hero() {
        render(DownloadUiState())
        compose.onNodeWithTag(DownloadTestTags.URL_FIELD).assertExists()
        compose.onAllNodesWithTag(DownloadTestTags.HERO).assertCountEquals(0)
        compose.onNodeWithTag(DownloadTestTags.URL_ACTION_BUTTON).assertExists()
        compose.onNodeWithContentDescription("Paste link").assertExists()
        compose.onAllNodesWithTag(DownloadTestTags.INSPECT_BUTTON).assertCountEquals(0)
        compose.onAllNodesWithTag(DownloadTestTags.CLEAR_BUTTON).assertCountEquals(0)
    }

    @Test
    fun video_loading_renders_skeleton_with_inspection_semantics() {
        render(DownloadUiState(url = "https://host/v", isInspecting = true))
        compose.onNodeWithTag(DownloadTestTags.INSPECT_LOADING).assertExists()
        compose.onNodeWithContentDescription("Inspecting").assertExists()
        compose.onAllNodesWithTag(DownloadTestTags.HERO).assertCountEquals(0)
        compose.onNodeWithContentDescription("Clear").assertExists()
    }

    @Test
    fun video_hero_shows_title_duration_channel_and_offered_codec_chips() {
        render(inspectedState())
        compose.onNodeWithTag(DownloadTestTags.HERO).assertExists()
        compose.onNodeWithTag(DownloadTestTags.HERO_TITLE).assert(hasText("Fixture video"))
        compose.onNodeWithTag(DownloadTestTags.HERO_CHANNEL).assert(hasText("Fixture channel"))
        compose.onNodeWithTag(DownloadTestTags.HERO_DURATION).assert(hasText("6:12"))
        compose.onNodeWithText("Japanese · original").assertExists()
        compose.onAllNodesWithText("AV1").onFirst().assertExists()
        compose.onAllNodesWithText("VP9").onFirst().assertExists()
        compose.onAllNodesWithText("H.264").onFirst().assertExists()
    }

    @Test
    fun video_error_line_is_rendered() {
        render(DownloadUiState(url = "https://host/v", infoError = "Paste a video URL first."))
        compose.onNodeWithTag(DownloadTestTags.INFO_ERROR)
            .assertExists()
            .assert(hasText("Paste a video URL first."))
    }

    @Test
    fun remote_thumbnail_is_never_rendered_as_an_image() {
        // inspection.thumbnail is https://… and no local cached path is supplied.
        render(inspectedState())
        compose.onNodeWithTag(DownloadTestTags.HERO_THUMB).assertExists()
        compose.onAllNodesWithContentDescription("Video thumbnail").assertCountEquals(0)
    }

    // ----------------------------------------------------------- 5.2 Format

    @Test
    fun format_card_is_hidden_before_inspection() {
        render(DownloadUiState())
        compose.onAllNodesWithTag(DownloadTestTags.FORMAT_CARD).assertCountEquals(0)
        compose.onAllNodesWithTag(DownloadTestTags.FORMAT_EMPTY).assertCountEquals(0)
    }

    @Test
    fun format_card_is_hidden_while_inspecting() {
        render(DownloadUiState(isInspecting = true))
        compose.onAllNodesWithTag(DownloadTestTags.FORMAT_CARD).assertCountEquals(0)
    }

    @Test
    fun format_chips_show_best_codec_and_quality_choices() {
        render(inspectedState())
        compose.onAllNodesWithTag(DownloadTestTags.FORMAT_TABLE).assertCountEquals(0)
        compose.onNodeWithTag(DownloadTestTags.CODEC_CHIP_PREFIX + "best").assertExists()
        compose.onNodeWithTag(DownloadTestTags.CODEC_CHIP_PREFIX + "av1").assertExists()
        compose.onNodeWithTag(DownloadTestTags.CODEC_CHIP_PREFIX + "vp9").assertExists()
        compose.onNodeWithTag(DownloadTestTags.CODEC_CHIP_PREFIX + "h264").assertExists()
        compose.onNodeWithTag(DownloadTestTags.QUALITY_CHIP_PREFIX + "0").assertExists()
        compose.onNodeWithTag(DownloadTestTags.QUALITY_CHIP_PREFIX + "1080").assertExists()
        compose.onNodeWithTag(DownloadTestTags.QUALITY_CHIP_PREFIX + "720").assertExists()
        compose.onNodeWithTag(DownloadTestTags.SELECTION_LINE).assert(partial("Best available"))
    }

    @Test
    fun codec_chip_selection_updates_selection_line() {
        render(inspectedState())
        compose.onNodeWithTag(DownloadTestTags.CODEC_CHIP_PREFIX + "vp9").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(DownloadTestTags.SELECTION_LINE).assert(partial("VP9 720p"))
        compose.onNodeWithTag(DownloadTestTags.SELECTION_LINE).assert(partial("114 MB"))
    }

    @Test
    fun selection_error_line_is_rendered() {
        render(inspectedState().copy(selectionError = "This codec has no stream at that resolution."))
        compose.onNodeWithTag(DownloadTestTags.SELECTION_ERROR)
            .assertExists()
            .assert(hasText("This codec has no stream at that resolution."))
    }

    // ---------------------------------------------------------- 5.3 Subtitle

    @Test
    fun subtitle_picker_shows_none_english_row_more_dropdown_and_disabled_fetch() {
        render(inspectedState())
        compose.onNodeWithTag(DownloadTestTags.TRACK_NONE).assertExists()
        compose.onNodeWithTag(DownloadTestTags.TRACK_ENGLISH).assertExists()
        compose.onNodeWithTag(DownloadTestTags.TRACK_MORE).assertExists()
        compose.onNodeWithTag(DownloadTestTags.TRACK_SUMMARY).assert(partial("None — video only"))
        compose.onAllNodesWithTag(DownloadTestTags.FETCH_SUBTITLE_ONLY).assertCountEquals(0)
    }

    @Test
    fun subtitle_selected_summary_enables_fetch_subtitle_only() {
        val state = inspectedState().copy(
            selectedTrackId = "en|manual",
            selectedTrack = uiInspection().subtitleTracks[2],
        )
        render(state)
        compose.onNodeWithTag(DownloadTestTags.TRACK_SUMMARY).assert(partial("English · manual"))
        compose.onNodeWithTag(DownloadTestTags.FETCH_SUBTITLE_ONLY).assertExists()
    }

    @Test
    fun subtitle_no_tracks_state_is_rendered() {
        render(inspectedState().copy(inspection = uiInspection(subtitleCount = 0)))
        compose.onNodeWithTag(DownloadTestTags.TRACK_NO_TRACKS)
            .assertExists()
            .assert(partial("No subtitle tracks available."))
        compose.onAllNodesWithTag(DownloadTestTags.TRACK_MORE).assertCountEquals(0)
        compose.onNodeWithTag(DownloadTestTags.TRACK_NONE).assertExists()
    }

    // ------------------------------------------------------------- 5.4 Save

    @Test
    fun save_folder_row_progress_stage_and_percent_are_rendered() {
        render(
            inspectedState().copy(
                isDownloading = true,
                activeJobId = 1L,
                stage = DownloadJobEntity.STAGE_VIDEO,
                percent = 42,
            ),
        )
        compose.onNodeWithTag(DownloadTestTags.SAVE_HEADER).performScrollTo().performClick()
        compose.onNodeWithTag(DownloadTestTags.FOLDER_ROW).assertExists()
        compose.onNodeWithTag(DownloadTestTags.FOLDER_CHANGE).assertExists()
        compose.onNodeWithTag(DownloadTestTags.FOLDER_OPEN).assertExists()
        compose.onNodeWithTag(DownloadTestTags.PROGRESS).assertExists()
        compose.onNodeWithTag(DownloadTestTags.STAGE_LINE).assert(hasText("Downloading video…"))
        compose.onNodeWithTag(DownloadTestTags.PERCENT).assert(hasText("42%"))
        compose.onAllNodesWithTag(DownloadTestTags.SAVE_EMPTY).assertCountEquals(0)
    }

    @Test
    fun indeterminate_stage_shows_ellipsis_instead_of_a_number() {
        render(
            inspectedState().copy(
                isDownloading = true,
                activeJobId = 1L,
                stage = DownloadJobEntity.STAGE_MERGING,
                indeterminate = true,
            ),
        )
        compose.onNodeWithTag(DownloadTestTags.STAGE_LINE).assert(hasText("Merging audio and video…"))
        compose.onNodeWithTag(DownloadTestTags.PERCENT).assert(hasText("…"))
    }

    @Test
    fun save_has_no_idle_empty_state_when_no_job_has_run() {
        render(DownloadUiState())
        compose.onAllNodesWithTag(DownloadTestTags.SAVE_EMPTY).assertCountEquals(0)
    }

    @Test
    fun per_leg_outcomes_open_actions_and_notice_are_rendered() {
        render(
            inspectedState().copy(
                videoOutcome = LegOutcome.OK.wireValue,
                subtitleOutcome = LegOutcome.FAILED.wireValue,
                savedVideoUri = "content://tree/video.mp4",
                notice = "Codec fallback used",
            ),
        )
        compose.onNodeWithTag(DownloadTestTags.SAVE_HEADER).performScrollTo().performClick()
        compose.onNodeWithText("ok", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(DownloadTestTags.OUTCOME_SUBTITLE).assert(partial("failed"))
        compose.onNodeWithTag(DownloadTestTags.OPEN_VIDEO).assertExists()
        compose.onAllNodesWithTag(DownloadTestTags.OPEN_SUBTITLE).assertCountEquals(0)
        compose.onNodeWithTag(DownloadTestTags.NOTICE).assert(hasText("Codec fallback used"))
    }

    @Test
    fun skipped_subtitle_leg_hides_its_outcome_row() {
        render(
            inspectedState().copy(
                videoOutcome = LegOutcome.OK.wireValue,
                subtitleOutcome = LegOutcome.SKIPPED.wireValue,
            ),
        )
        compose.onNodeWithTag(DownloadTestTags.SAVE_HEADER).performScrollTo().performClick()
        compose.onNodeWithTag(DownloadTestTags.OUTCOME_VIDEO).assertExists()
        compose.onAllNodesWithTag(DownloadTestTags.OUTCOME_SUBTITLE).assertCountEquals(0)
    }

    // --------------------------------------------------------- 5.5 Actions

    @Test
    fun blocked_reason_is_shown_beside_a_disabled_primary_button() {
        render(inspectedState().copy(blockedReason = "Choose a download folder before downloading."))
        compose.onNodeWithTag(DownloadTestTags.BLOCKED_REASON)
            .assertExists()
            .assert(hasText("Choose a download folder before downloading."))
        compose.onNodeWithTag(DownloadTestTags.PRIMARY_ACTION).assertIsNotEnabled()
    }

    @Test
    fun download_action_is_enabled_when_picks_resolve() {
        render(inspectedState())
        compose.onNodeWithTag(DownloadTestTags.PRIMARY_ACTION)
            .assert(hasText("Download"))
        compose.onAllNodesWithTag(DownloadTestTags.CANCEL_ACTION).assertCountEquals(0)
    }

    @Test
    fun queue_action_and_cancel_appear_while_a_job_runs() {
        render(
            inspectedState().copy(
                isDownloading = true,
                activeJobId = 7L,
                activeVideoId = "other-video",
                stage = DownloadJobEntity.STAGE_VIDEO,
                percent = 20,
            ),
        )
        compose.onNodeWithTag(DownloadTestTags.PRIMARY_ACTION).assert(hasText("Add to queue"))
        compose.onNodeWithTag(DownloadTestTags.CANCEL_ACTION).assertExists()
    }

    @Test
    fun downloading_the_shown_video_hides_primary_and_keeps_cancel() {
        render(
            inspectedState().copy(
                isDownloading = true,
                activeJobId = 7L,
                activeVideoId = "vid-001",
                stage = DownloadJobEntity.STAGE_VIDEO,
                percent = 20,
            ),
        )
        compose.onAllNodesWithTag(DownloadTestTags.PRIMARY_ACTION).assertCountEquals(0)
        compose.onNodeWithTag(DownloadTestTags.CANCEL_ACTION).assertExists()
    }

    @Test
    fun start_action_appears_when_queued_work_is_idle() {
        render(inspectedState()) { _, jobs -> jobs.pending.value = 1 }
        compose.onNodeWithTag(DownloadTestTags.PRIMARY_ACTION).assert(hasText("Start queue"))
    }

    @Test
    fun completed_action_appears_when_the_last_job_matches_the_form() {
        val state = inspectedState()
        render(state) { _, jobs ->
            jobs.emit(
                DownloadJobEntity(
                    id = 11,
                    url = state.url,
                    videoId = state.inspection!!.videoId,
                    kind = DownloadViewModel.KIND_VIDEO,
                    codec = state.selectedCodec,
                    resolution = state.selectedResolution.toString(),
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.SKIPPED.wireValue,
                    saveTreeUri = state.saveTreeUri,
                ),
            )
        }
        compose.onNodeWithTag(DownloadTestTags.PRIMARY_ACTION).assert(hasText("Completed"))
        compose.onNodeWithTag(DownloadTestTags.PRIMARY_ACTION).assertIsNotEnabled()
    }

    @Test
    fun structured_failure_banner_is_rendered() {
        render(
            inspectedState().copy(
                failure = FailureBannerUi(
                    code = FailureCode.throttled,
                    title = "Download failed",
                    detail = "429 too many requests",
                    remediation = "Wait a moment and retry the failed leg.",
                    active = true,
                ),
            ),
        )
        compose.onNodeWithTag(DownloadTestTags.FAILURE_BANNER).assertExists()
        compose.onNodeWithText("Wait a moment and retry the failed leg.").assertExists()
    }

    @Test
    fun status_narration_banner_is_not_rendered_above_the_action_bar() {
        render(inspectedState().copy(statusMessage = "Saved video and subtitle (ja)."))
        compose.onAllNodesWithTag(DownloadTestTags.STATUS_BANNER).assertCountEquals(0)
    }

    // --------------------------------------------------------- Responsive

    @Test
    fun wide_screens_lay_the_cards_out_in_two_columns() {
        val screenWidthDp =
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation()
                .targetContext
                .resources
                .configuration
                .screenWidthDp
        org.junit.Assume.assumeTrue("Requires wide screen", screenWidthDp >= 600)
        val vm = uiViewModel(inspectedState())
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(900.dp).height(1400.dp)) {
                    DownloadScreen(viewModel = vm, modifier = Modifier.fillMaxSize())
                }
            }
        }
        val video = compose.onNodeWithTag(DownloadTestTags.VIDEO_CARD).fetchSemanticsNode().boundsInRoot.left
        val subtitle = compose.onNodeWithTag(DownloadTestTags.SUBTITLE_CARD).fetchSemanticsNode().boundsInRoot.left
        assertTrue("Subtitle card should start to the right of Video on wide screens", subtitle > video)
    }

    @Test
    fun phone_width_keeps_a_single_column() {
        val vm = uiViewModel(inspectedState())
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(360.dp).height(1400.dp)) {
                    DownloadScreen(viewModel = vm, modifier = Modifier.fillMaxSize())
                }
            }
        }
        val video = compose.onNodeWithTag(DownloadTestTags.VIDEO_CARD).fetchSemanticsNode().boundsInRoot.left
        val subtitle = compose.onNodeWithTag(DownloadTestTags.SUBTITLE_CARD).fetchSemanticsNode().boundsInRoot.left
        assertTrue(
            "Cards should be in single column on phones (video=$video subtitle=$subtitle)",
            video < 200f && subtitle < 200f,
        )
    }
}
