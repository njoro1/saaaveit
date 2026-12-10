package io.saaaveit.app.work

import android.content.Context
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import io.mockk.every
import io.mockk.mockk
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.db.HistoryEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.HistoryRepository
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.SubtitleRequest
import io.saaaveit.app.domain.model.VideoProbe
import io.saaaveit.app.domain.model.VideoRequest
import io.saaaveit.app.engine.MediaEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException
import java.io.InputStream

class FakeDownloadRepository(initial: List<DownloadJobEntity> = emptyList()) : DownloadRepository {
    val state = MutableStateFlow(initial.map { it.copy() })
    val updates = mutableListOf<DownloadJobEntity>()
    private var nextId = initial.maxOfOrNull { it.id }?.plus(1) ?: 1L

    override fun observeJobs(): Flow<List<DownloadJobEntity>> = state

    override fun observeJob(id: Long): Flow<DownloadJobEntity?> =
        state.map { jobs -> jobs.firstOrNull { it.id == id } }

    override suspend fun getJob(id: Long): DownloadJobEntity? =
        state.value.firstOrNull { it.id == id }

    override suspend fun enqueue(job: DownloadJobEntity): Long {
        val id = nextId++
        state.value = state.value + job.copy(id = id)
        return id
    }

    override suspend fun update(job: DownloadJobEntity) {
        updates += job
        state.value = state.value.map { if (it.id == job.id) job else it }
    }

    override suspend fun delete(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun nextQueued(): DownloadJobEntity? =
        state.value.firstOrNull { it.state == DownloadJobEntity.STATE_QUEUED }

    override fun observePendingCount(): Flow<Int> =
        state.map { jobs -> jobs.count { it.state in DownloadJobEntity.ACTIVE_STATES } }

    override suspend fun findActiveDuplicate(
        videoIdOrUrl: String,
        formatSelector: String,
        subtitleLang: String,
    ): DownloadJobEntity? = state.value.firstOrNull { job ->
        job.state in DownloadJobEntity.ACTIVE_STATES &&
            DownloadJobEntity.duplicateKey(job) ==
            listOf(videoIdOrUrl, formatSelector, subtitleLang).joinToString("|")
    }

    fun current(id: Long): DownloadJobEntity = state.value.first { it.id == id }

    fun seed(job: DownloadJobEntity): Long {
        val id = if (job.id > 0L) job.id else nextId++
        if (id >= nextId) nextId = id + 1
        state.value = state.value + job.copy(id = id)
        return id
    }
}

class FakeHistoryRepository : HistoryRepository {
    val records = mutableListOf<HistoryEntity>()

    override fun observeAll(): Flow<List<HistoryEntity>> = MutableStateFlow(records.toList())

    override suspend fun get(uri: String): HistoryEntity? = records.firstOrNull { it.uri == uri }

    override suspend fun record(entry: HistoryEntity) {
        records.removeAll { it.uri == entry.uri }
        records += entry
    }

    override suspend fun recordAll(entries: List<HistoryEntity>) {
        entries.forEach { record(it) }
    }

    override suspend fun remove(uri: String) {
        records.removeAll { it.uri == uri }
    }

    override suspend fun clear() = records.clear()
}

class FakeMediaEngine : MediaEngine {
    val videoRequests = mutableListOf<VideoRequest>()
    val subtitleRequests = mutableListOf<SubtitleRequest>()
    val cancelled = mutableListOf<String>()

    /** Return a custom outcome; the default writes a real staged file and succeeds. */
    var videoResult: (VideoRequest, String, () -> Boolean) -> LegResult =
        { _, path, _ -> LegResult.Ok(path) }
    var subtitleResult: (SubtitleRequest, String, () -> Boolean) -> LegResult =
        { _, path, _ -> LegResult.Ok(path) }
    var emitVideoProgress: Boolean = true
    var videoLines: List<String> = listOf("[download] Downloading video")
    var subtitleLines: List<String> = listOf("[info] Writing subtitles to: staged")

    override suspend fun inspect(url: String, cancel: () -> Boolean): InspectionResult =
        error("inspect is not used by the queue worker")

    override suspend fun downloadVideo(
        req: VideoRequest,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): LegResult {
        videoRequests += req
        val path = File(req.stagingDir, "video.mp4").also {
            it.parentFile?.mkdirs()
            it.writeBytes("video-bytes".toByteArray())
        }.absolutePath
        videoLines.forEach(onLine)
        if (emitVideoProgress) {
            onPercent(0)
            onPercent(50)
            onPercent(100)
        }
        val result = videoResult(req, path, cancel)
        if (result is LegResult.Cancelled) cancelled += "video"
        return result
    }

    override suspend fun downloadSubtitle(
        req: SubtitleRequest,
        onLine: (String) -> Unit,
        cancel: () -> Boolean,
    ): LegResult {
        subtitleRequests += req
        val path = File(req.stagingDir, "subtitle.srt").also {
            it.parentFile?.mkdirs()
            it.writeBytes("1\n00:00:00,000 --> 00:00:01,000\nhi\n".toByteArray())
        }.absolutePath
        subtitleLines.forEach(onLine)
        val result = subtitleResult(req, path, cancel)
        if (result is LegResult.Cancelled) cancelled += "subtitle"
        return result
    }

    override fun probeVideo(path: String): VideoProbe? = null

    override fun version(): String = "fake"
}

class FakeSafOperations : SafOperations {
    var granted = true
    var failCreate = false
    var failWrite = false
    var throwSecurityOnWrite = false
    val created = mutableListOf<Pair<String, String>>()
    val written = mutableMapOf<String, ByteArray>()
    val deleted = mutableListOf<String>()

    override fun hasWritePermission(treeUri: String): Boolean = granted

    override fun createDocument(treeUri: String, mimeType: String, displayName: String): String? {
        if (failCreate) return null
        val uri = "content://doc/${created.size + 1}"
        created += uri to displayName
        return uri
    }

    override fun writeDocument(documentUri: String, source: InputStream): Long {
        if (throwSecurityOnWrite) throw SecurityException("permission gone")
        if (failWrite) throw IOException("disk full")
        val bytes = source.readBytes()
        written[documentUri] = bytes
        return bytes.size.toLong()
    }

    override fun deleteDocument(documentUri: String): Boolean = deleted.add(documentUri)
}

class FakeNotifier : Notifier {
    val foregroundJobs = mutableListOf<DownloadJobEntity>()
    val completions = mutableListOf<DownloadJobEntity>()
    val failures = mutableListOf<DownloadJobEntity>()

    override fun foregroundInfo(job: DownloadJobEntity): ForegroundInfo {
        foregroundJobs += job
        return mockk(relaxed = true)
    }

    override fun completion(job: DownloadJobEntity): Boolean {
        completions += job
        return true
    }

    override fun failure(job: DownloadJobEntity): Boolean {
        failures += job
        return true
    }
}

class FakeScheduler : DownloadQueueScheduler {
    var starts = 0
        private set
    var cancels = 0
        private set

    override fun start() {
        starts++
    }

    override fun cancel() {
        cancels++
    }
}

fun workerContext(filesDir: File): Context = mockk<Context>(relaxed = true).also { context ->
    every { context.applicationContext } returns context
    every { context.filesDir } returns filesDir
}

fun buildWorker(context: Context, deps: WorkerDeps): DownloadQueueWorker =
    TestListenableWorkerBuilder<DownloadQueueWorker>(context)
        .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = DownloadQueueWorker(appContext, workerParameters, deps)
        })
        .build() as DownloadQueueWorker

fun testDeps(
    repository: FakeDownloadRepository,
    filesDir: File,
    engine: FakeMediaEngine = FakeMediaEngine(),
    safOperations: FakeSafOperations = FakeSafOperations(),
    history: FakeHistoryRepository = FakeHistoryRepository(),
    notifier: FakeNotifier = FakeNotifier(),
): WorkerDeps = WorkerDeps(
    repository = repository,
    history = history,
    engine = engine,
    saf = SafCopy(safOperations, kotlinx.coroutines.test.UnconfinedTestDispatcher()),
    notifier = notifier,
    io = kotlinx.coroutines.test.UnconfinedTestDispatcher(),
    clock = WorkClock { 1_700_000_000_000L },
)

fun testJob(
    id: Long = 0L,
    state: String = DownloadJobEntity.STATE_QUEUED,
    kind: String = "video",
    url: String = "https://video.example/watch?v=$id",
    videoId: String = "id$id",
    subtitleWanted: Boolean = true,
    videoOutcome: String = "",
    subtitleOutcome: String = "",
    savedVideoUri: String = "",
    progress: Int = 0,
): DownloadJobEntity = DownloadJobEntity(
    id = id,
    url = url,
    videoId = videoId,
    title = "Title $id",
    durationSec = 120,
    kind = kind,
    formatSelector = "v:401+a:140",
    formatLabel = "VP9 720p",
    outBaseName = "Title $id [id$id]",
    saveTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload",
    subtitleLang = "ja",
    subtitleKind = "auto",
    subtitleLabel = "Japanese · auto",
    subtitleLegWanted = subtitleWanted,
    state = state,
    stage = "",
    progress = progress,
    videoOutcome = videoOutcome,
    subtitleOutcome = subtitleOutcome,
    savedVideoUri = savedVideoUri,
    createdAt = id,
)
