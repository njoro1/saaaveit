package io.saaaveit.app.data.staging

import java.io.File

/**
 * Real-filesystem staging store rooted at `filesDir/staging` (plan §6.4).
 *
 * One directory per job id keeps the two legs independent: the video leg and
 * the subtitle leg can each own a staged file without racing the other, and a
 * retry gets a fresh directory rather than overwriting a committed file.
 */
class StagingFileStore(private val filesDir: File) : StagingRepository {
    private fun stagingRoot(): File = File(filesDir, DIRECTORY).apply { mkdirs() }

    override fun stagingDir(jobId: Long): File = File(stagingRoot(), jobId.toString())

    override fun prepareStaging(jobId: Long): File {
        val dir = stagingDir(jobId)
        if (dir.exists() && !dir.deleteRecursively()) {
            error("Could not clear staging directory: ${dir.path}")
        }
        if (!dir.mkdirs() && !dir.isDirectory) {
            error("Could not create staging directory: ${dir.path}")
        }
        return dir
    }

    private fun ensureStaging(jobId: Long): File {
        val dir = stagingDir(jobId)
        if (!dir.mkdirs() && !dir.isDirectory) {
            error("Could not create staging directory: ${dir.path}")
        }
        return dir
    }

    override fun stagedPath(
        jobId: Long,
        fileName: String,
    ): File {
        require(fileName.isNotBlank()) { "Staging filename must not be blank" }
        require(
            !fileName.contains('/') &&
                !fileName.contains('\\') &&
                fileName != "." &&
                fileName != "..",
        ) { "Staging filename must be a single path segment: $fileName" }
        return File(ensureStaging(jobId), fileName)
    }

    override fun stagedFiles(jobId: Long): List<File> =
        stagingDir(jobId).listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name }
            ?: emptyList()

    override fun discardStaging(jobId: Long) {
        val dir = stagingDir(jobId)
        if (dir.exists() && !dir.deleteRecursively()) {
            error("Could not delete staging directory: ${dir.path}")
        }
    }

    companion object {
        const val DIRECTORY = "staging"
    }
}
