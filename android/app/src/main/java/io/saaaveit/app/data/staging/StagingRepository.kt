package io.saaaveit.app.data.staging

import java.io.File

/**
 * Bookkeeping for app-private staging files (plan §6.4).
 *
 * The engine writes into a real filesystem directory; the final copy to SAF is
 * done by the pipeline workstream. This interface deliberately exposes paths,
 * not `ContentResolver` operations, so a fake can model staging in memory and
 * JVM tests never touch the device filesystem.
 *
 * It is additive to the frozen [io.saaaveit.app.data.repository.DownloadRepository]
 * interface: [io.saaaveit.app.data.repository.RoomDownloadRepository] implements
 * both. Keeping it separate means the frozen contract stays untouched.
 */
interface StagingRepository {
    /** `filesDir/staging/<jobId>/` — created on demand, never a SAF URI. */
    fun stagingDir(jobId: Long): File

    /** Create an empty staging directory, discarding anything left by a prior attempt. */
    fun prepareStaging(jobId: Long): File

    /** Ensure the directory exists, then resolve a safe child filename inside it. */
    fun stagedPath(
        jobId: Long,
        fileName: String,
    ): File

    /** Files currently staged for [jobId], deterministic order for tests. */
    fun stagedFiles(jobId: Long): List<File>

    /** Delete the staging directory and everything in it. */
    fun discardStaging(jobId: Long)
}
