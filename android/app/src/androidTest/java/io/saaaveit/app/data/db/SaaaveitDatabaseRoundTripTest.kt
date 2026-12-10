package io.saaaveit.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.saaaveit.app.data.repository.RoomDownloadRepository
import io.saaaveit.app.data.repository.RoomHistoryRepository
import io.saaaveit.app.data.staging.StagingFileStore
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.RetryMode
import io.saaaveit.app.domain.model.SubtitleKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-Room persistence round trip, authored in W1 and executed only in W4.
 *
 * It is an instrumented test because Room's builder requires an Android
 * context; the version catalog intentionally has no Robolectric dependency,
 * and Gradle files are owned by another workstream. No device is touched while
 * authoring. The same repository invariants are additionally asserted by the
 * pure-JVM `RepositoryFakesTest`.
 */
@RunWith(AndroidJUnit4::class)
class SaaaveitDatabaseRoundTripTest {
    private lateinit var context: Context
    private lateinit var database: SaaaveitDatabase

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, SaaaveitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun jobRoundTripPreservesCommittedPicksAndDerivesRetryMode() = runTest {
        val repo = RoomDownloadRepository(
            database.downloadJobDao(),
            StagingFileStore(context.filesDir),
        )
        val id = repo.enqueue(
            DownloadJobEntity(
                url = "https://example.invalid/watch?v=abc",
                videoId = "abc",
                title = "A title",
                formatSelector = "v:401+a:140",
                formatLabel = "VP9 720p",
                expectJson = "{\"expected\":true}",
                outBaseName = "A title [abc]",
                saveTreeUri = "content://tree",
                subtitleLang = "ja",
                subtitleKind = SubtitleKind.AUTO.wireValue,
                subtitleLabel = "Japanese · auto",
                subtitleLegWanted = true,
            ),
        )
        assertTrue(id > 0L)

        val loaded = repo.getJob(id)!!
        assertEquals("v:401+a:140", loaded.formatKey)
        assertEquals(SubtitleKind.AUTO.wireValue, loaded.subtitleKind)
        assertEquals(loaded, repo.observeJob(id).first())
        assertEquals(1, repo.observePendingCount().first())

        repo.update(
            loaded.copy(
                state = DownloadJobEntity.STATE_DONE,
                videoOutcome = LegOutcome.OK.wireValue,
                subtitleOutcome = LegOutcome.FAILED.wireValue,
                savedVideoUri = "content://saved-video",
            ),
        )
        val partial = repo.getJob(id)!!
        assertTrue(partial.partial)
        assertTrue(partial.retryable)
        assertEquals(RetryMode.SUBTITLE_ONLY, partial.retryMode)
        assertEquals(0, repo.observePendingCount().first())

        repo.delete(id)
        assertNull(repo.getJob(id))
    }

    @Test
    fun historyRoundTripDedupesByUriAndEnforcesTheCap() = runTest {
        val repo = RoomHistoryRepository(database.historyDao())
        repeat(205) { index ->
            repo.record(historyEntry("uri:$index", index.toLong()))
        }

        val all = repo.observeAll().first()
        assertEquals(HistoryEntity.MAX_ENTRIES, all.size)
        assertEquals("uri:204", all.first().uri)
        assertEquals("uri:5", all.last().uri)

        repo.record(historyEntry("uri:100", 1_000L))
        val afterResave = repo.observeAll().first()
        assertEquals(HistoryEntity.MAX_ENTRIES, afterResave.size)
        assertEquals("uri:100", afterResave.first().uri)
        assertEquals(1, afterResave.count { it.uri == "uri:100" })

        assertEquals("Title uri:100", repo.get("uri:100")?.title)
        repo.remove("uri:100")
        assertNull(repo.get("uri:100"))
        repo.clear()
        assertTrue(repo.observeAll().first().isEmpty())
    }

    @Test
    fun stagingRoundTripTracksOneDirectoryPerJob() = runTest {
        val repo = RoomDownloadRepository(
            database.downloadJobDao(),
            StagingFileStore(context.filesDir),
        )
        val dir = repo.prepareStaging(42L)
        val staged = repo.stagedPath(42L, "video.mp4")
        staged.writeText("staged")
        assertEquals(1, repo.stagedFiles(42L).size)
        assertEquals("staged", staged.readText())
        assertEquals(dir, staged.parentFile)

        repo.discardStaging(42L)
        assertTrue(repo.stagedFiles(42L).isEmpty())
    }

    private fun historyEntry(uri: String, whenEpoch: Long): HistoryEntity = HistoryEntity(
        uri = uri,
        kind = "video",
        title = "Title $uri",
        videoId = "abc",
        url = "https://example.invalid/watch?v=abc",
        detail = "VP9 720p",
        sizeBytes = 1_000L,
        durationSec = 42L,
        whenEpoch = whenEpoch,
    )
}
