package io.saaaveit.app.data.repository

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.db.HistoryEntity
import io.saaaveit.app.data.prefs.DEFAULT_FILENAME_TEMPLATE
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fakes other workstreams test against must obey the real invariants. */
class RepositoryFakesTest {
    @Test
    fun `history fake caps at 200, dedupes by uri and keeps newest first`() = runTest {
        val repo = FakeHistoryRepository()
        repeat(205) { index ->
            repo.record(entry("uri:$index", whenEpoch = index.toLong()))
        }

        val all = repo.snapshot()
        assertEquals(HistoryEntity.MAX_ENTRIES, all.size)
        assertEquals("uri:204", all.first().uri)
        assertEquals("uri:5", all.last().uri)

        repo.record(entry("uri:100", whenEpoch = 1_000L))
        val afterResave = repo.snapshot()
        assertEquals(HistoryEntity.MAX_ENTRIES, afterResave.size)
        assertEquals("uri:100", afterResave.first().uri)
        assertEquals(1, afterResave.count { it.uri == "uri:100" })
        assertEquals("uri:5", afterResave.last().uri)
    }

    @Test
    fun `queue fake returns oldest queued job and assigns fresh ids`() = runTest {
        val older = DownloadJobEntity(
            id = 9L,
            videoId = "one",
            formatSelector = "best",
            createdAt = 10L,
        )
        val newer = DownloadJobEntity(
            id = 3L,
            videoId = "two",
            formatSelector = "best",
            createdAt = 20L,
        )
        val repo = FakeDownloadRepository(listOf(newer, older))

        assertEquals(9L, repo.nextQueued()?.id)
        assertEquals(2, repo.observePendingCount().first())
        val id = repo.enqueue(older.copy(id = 0L))
        assertTrue(id > 9L)
        assertEquals(3, repo.snapshot().size)
    }

    @Test
    fun `duplicate guard only sees pending or running rows`() = runTest {
        val active = DownloadJobEntity(
            id = 1L,
            videoId = "abc",
            formatSelector = "v:401+a:140",
            subtitleLang = "ja",
            state = DownloadJobEntity.STATE_RUNNING,
        )
        val terminal = active.copy(id = 2L, state = DownloadJobEntity.STATE_FAILED)
        val repo = FakeDownloadRepository(listOf(active, terminal))

        assertEquals(1L, repo.findActiveDuplicate("abc", "v:401+a:140", "ja")?.id)
        assertEquals(
            null,
            repo.findActiveDuplicate("abc", "v:401+a:140", "en"),
        )
    }

    @Test
    fun `preferences fake starts at documented defaults and round trips`() = runTest {
        val repo = FakePreferencesRepository()
        val defaults = repo.snapshot()
        assertEquals("", defaults.downloadTreeUri)
        assertEquals(DEFAULT_FILENAME_TEMPLATE, defaults.filenameTemplate)
        assertEquals(DefaultSubtitleMode.NONE, defaults.defaultSubtitleMode)
        assertEquals(AppTheme.DARK, defaults.theme)
        assertEquals(AccentName.COBALT, defaults.accent)
        assertEquals(false, defaults.comfortable)
        assertEquals(false, defaults.reducedMotion)

        repo.setDownloadTreeUri("content://tree")
        repo.setFilenameTemplate("%(title)s")
        repo.setDefaultSubtitleMode(DefaultSubtitleMode.ORIGINAL)
        repo.setTheme(AppTheme.LIGHT)
        repo.setAccent(AccentName.ROSE)
        repo.setComfortable(true)
        repo.setReducedMotion(true)

        assertEquals("content://tree", repo.downloadTreeUri.first())
        assertEquals("%(title)s", repo.filenameTemplate.first())
        assertEquals(DefaultSubtitleMode.ORIGINAL, repo.defaultSubtitleMode.first())
        assertEquals(AppTheme.LIGHT, repo.theme.first())
        assertEquals(AccentName.ROSE, repo.accent.first())
        assertEquals(true, repo.comfortable.first())
        assertEquals(true, repo.reducedMotion.first())

        repo.clearAll()
        assertEquals(DEFAULT_FILENAME_TEMPLATE, repo.filenameTemplate.first())
        assertEquals(AccentName.COBALT, repo.accent.first())
    }

    @Test
    fun `preferences wire mapping accepts all six accents and cobalt fallback`() {
        val values = io.saaaveit.app.data.prefs.PreferencesWire
        AccentName.entries.forEach { accent ->
            assertEquals(accent, values.accent(accent.wireValue))
        }
        assertEquals(6, AccentName.entries.size)
        assertEquals(AccentName.COBALT, values.accent(null))
        assertEquals(AccentName.COBALT, values.accent("unknown"))
        assertEquals(AppTheme.DARK, values.theme("unknown"))
        assertEquals(DefaultSubtitleMode.NONE, values.subtitleMode("unknown"))
        assertEquals(DEFAULT_FILENAME_TEMPLATE, values.filenameTemplate(""))
    }

    private fun entry(uri: String, whenEpoch: Long): HistoryEntity = HistoryEntity(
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
