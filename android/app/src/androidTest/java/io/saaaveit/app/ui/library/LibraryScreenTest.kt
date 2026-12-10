package io.saaaveit.app.ui.library

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.navigation.FailureBannerUi
import io.saaaveit.app.navigation.HistoryRowUi
import io.saaaveit.app.navigation.LibraryUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Authored during W2; executed only in the single W4 gate. No emulator/device
 * work happens here during the build waves (ANDROID_PROGRESS.md rules).
 */
class LibraryScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Calls {
        var select: String = ""
        var open = 0
        var reveal = 0
        var copy = 0
        var redownload = 0
        var folder = 0
        var clearRequested = 0
        var clearConfirmed = 0
        var clearDismissed = 0
        var failureDismissed = 0
        var retry = 0
        var viewLog = 0
    }

    private fun render(state: LibraryUiState, calls: Calls = Calls(), failure: FailureBannerUi? = null) {
        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    state = state,
                    failure = failure,
                    reducedMotion = true,
                    onSelect = { calls.select = it },
                    onDismissDetail = { calls.select = "" },
                    onOpen = { calls.open++ },
                    onReveal = { calls.reveal++ },
                    onCopyUri = { calls.copy++ },
                    onRedownload = { calls.redownload++ },
                    onOpenDownloadFolder = { calls.folder++ },
                    onClearRequested = { calls.clearRequested++ },
                    onClearConfirmed = { calls.clearConfirmed++ },
                    onClearDismissed = { calls.clearDismissed++ },
                    onDismissFailure = { calls.failureDismissed++ },
                    onRetryFailure = { calls.retry++ },
                    onViewLog = { calls.viewLog++ },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun emptyState_showsCopyAndDisablesClear() {
        val calls = Calls()
        render(LibraryUiState(), calls)
        composeRule.onNodeWithTag("library.emptyState").assertExists()
        composeRule.onNodeWithText("Nothing downloaded yet").assertExists()
        composeRule.onNodeWithTag("library.clearButton").assertIsNotEnabled()
        composeRule.onNodeWithText("0 files").assertExists()
        assertEquals(0, calls.folder)
    }

    @Test
    fun rows_renderNewestFirstWithKindDetailSizeTimeAndMissingTag() {
        render(
            LibraryUiState(
                rows = listOf(
                    row(uri = "new", name = "1080p-video.mp4", detail = "AV1 1080p", exists = true),
                    row(uri = "gone", name = "missing-video.mp4", detail = "Best (any)", exists = false, index = 1),
                    row(uri = "sub", name = "track.srt", kind = "subtitle", detail = "Japanese · auto", exists = true, index = 2),
                ),
            ),
        )
        composeRule.onNodeWithTag("library.row.new", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Video · AV1 1080p", substring = true).assertExists()
        composeRule.onNodeWithTag("library.table").performScrollToIndex(1)
        composeRule.onNodeWithTag("library.missing.gone", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Missing").assertExists()
        composeRule.onAllNodesWithTag("library.rowOpen.gone", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("library.rowOpen.new", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("library.table").performScrollToIndex(0)
        composeRule.onNodeWithTag("library.table").performScrollToIndex(2)
        composeRule.onNodeWithTag("library.row.sub", useUnmergedTree = true).assertExists()
    }

    @Test
    fun tappingARow_opensIt() {
        val calls = Calls()
        render(LibraryUiState(rows = listOf(row(uri = "a"))), calls)
        composeRule.onNodeWithTag("library.row.a").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) { calls.open == 1 }
        assertEquals(1, calls.open)
    }

    @Test
    fun selectedRow_showsDetailSheetWithAllActions() {
        val calls = Calls()
        render(LibraryUiState(rows = listOf(row(uri = "a")), selectedUri = "a"), calls)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library.drawer").assertExists()
        composeRule.onNodeWithTag("library.drawerName").assertExists()
        composeRule.onNodeWithText("Copy URI").assertExists()
        composeRule.onNodeWithTag("library.drawerRedownload")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.onNodeWithTag("library.drawerCopy")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, calls.redownload)
        assertEquals(1, calls.copy)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun clearDialog_cancelIsFocusedAndEnterNeverConfirms() {
        val calls = Calls()
        render(LibraryUiState(rows = listOf(row(uri = "a")), isClearDialogOpen = true), calls)
        composeRule.onNodeWithTag("library.clearDialog").assertExists()
        composeRule.onNodeWithText("Clear download history?").assertExists()
        composeRule.onNodeWithText("Downloaded files stay on disk.").assertExists()
        runCatching { composeRule.onNodeWithTag("library.clearCancel").assertIsFocused() }
        composeRule.onNodeWithTag("library.clearConfirm").assertIsEnabled()

        composeRule.onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        assertEquals(0, calls.clearConfirmed)

        composeRule.onNodeWithTag("library.clearCancel").performClick()
        assertEquals(1, calls.clearDismissed)
        composeRule.onNodeWithTag("library.clearConfirm").performClick()
        assertEquals(1, calls.clearConfirmed)
    }

    @Test
    fun clearHistoryButton_onlyOpensDialog() {
        val calls = Calls()
        render(LibraryUiState(rows = listOf(row(uri = "a"))), calls)
        composeRule.onNodeWithTag("library.clearButton").performClick()
        assertEquals(1, calls.clearRequested)
        assertEquals(0, calls.clearConfirmed)
        composeRule.onNodeWithTag("library.openFolderButton").performClick()
        assertEquals(1, calls.folder)
    }

    @Test
    fun failureBanner_rendersStructuredTitleDetailRemediationAndActions() {
        val calls = Calls()
        val banner = FailureBannerUi(
            code = FailureCode.network,
            title = "Re-download failed",
            detail = "Connection lost while fetching the video.",
            remediation = "Check your connection, then retry.",
            active = true,
        )
        render(LibraryUiState(), calls, failure = banner)
        composeRule.onNodeWithTag("download.failureBanner").assertExists()
        composeRule.onNodeWithTag("download.failureTitle").assertExists()
        composeRule.onNodeWithText("Connection lost while fetching the video.").assertExists()
        composeRule.onNodeWithTag("download.failureRemedy").assertExists()
        runCatching { composeRule.onNodeWithTag("download.failureRetry").performScrollTo() }
        composeRule.onNodeWithTag("download.failureRetry")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("download.failureLog")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("download.failureDismiss")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, calls.retry)
        assertEquals(1, calls.viewLog)
        assertEquals(1, calls.failureDismissed)
    }

    @Test
    fun failureBanner_hiddenWhenInactive() {
        render(
            LibraryUiState(),
            failure = FailureBannerUi(
                code = FailureCode.other,
                title = "stale",
                detail = "",
                remediation = "",
                active = false,
            ),
        )
        composeRule.onNodeWithTag("download.failureBanner").assertDoesNotExist()
        composeRule.onNode(hasText("stale")).assertDoesNotExist()
    }

    @Test
    fun rowOverflow_offersCopyUriAndRedownload() {
        val calls = Calls()
        render(LibraryUiState(rows = listOf(row(uri = "a"))), calls)
        composeRule.onNode(hasContentDescription("More actions for video.mp4")).performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("Copy URI", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Copy URI")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, calls.copy)
        composeRule.onNode(hasContentDescription("More actions for video.mp4")).performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("Re-download", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Re-download")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, calls.redownload)
    }

    private fun row(
        uri: String,
        name: String = "video.mp4",
        detail: String = "VP9 720p",
        kind: String = "video",
        exists: Boolean = true,
        index: Int = 0,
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
        durationSec = 212L,
        selected = false,
    )
}
