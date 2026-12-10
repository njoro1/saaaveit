package io.saaaveit.app.engine.native

import android.content.Context
import android.os.Build
import java.io.File

/**
 * Unpacks the pinned LGPL `ffmpeg`/`ffprobe` executables from APK assets into
 * `filesDir/ffmpeg`, which is the directory the engine launches them from.
 *
 * Assets cannot be executed in place, so this runs once per install (and again
 * after an app update, tracked by a stamp file). Extraction is idempotent and
 * cheap (~10 MB on first launch); subsequent calls are a single directory read.
 *
 * When the binaries are not packaged (a build without the self-built artefact),
 * this returns the target directory unchanged and the engine surfaces a clear
 * `ffmpeg binary missing at ...` error rather than failing at startup.
 */
object BundledFfmpeg {
    private const val ASSET_ROOT = "ffmpeg"
    private const val STAMP = ".version"
    private val BINARIES = listOf("ffmpeg", "ffprobe")

    fun directory(context: Context): File =
        File(context.applicationContext.filesDir, "ffmpeg")

    /** Returns the directory that contains the executables, extracting on first use. */
    fun prepare(context: Context): File {
        val dir = directory(context)
        val abi = pickAbi(context)
        if (abi != null) {
            synchronized(this) {
                val stamp = File(dir, STAMP)
                val current = runCatching { stamp.readText() }.getOrNull()
                val upToDate = current == versionStamp(context) && hasAllBinaries(dir)
                if (!upToDate) {
                    if (!dir.isDirectory) dir.mkdirs()
                    for (name in BINARIES) {
                        val assetPath = "$ASSET_ROOT/$abi/$name"
                        val target = File(dir, name)
                        if (!assetExists(context, assetPath)) continue
                        context.assets.open(assetPath).use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                        target.setReadable(true, false)
                        target.setExecutable(true, false)
                    }
                    stamp.writeText(versionStamp(context))
                }
            }
        }
        return dir
    }

    private fun hasAllBinaries(dir: File): Boolean =
        BINARIES.all { File(dir, it).let { f -> f.isFile && f.length() > 0L } }

    private fun versionStamp(context: Context): String {
        val app = context.applicationContext
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        return info.lastUpdateTime.toString()
    }

    private fun pickAbi(context: Context): String? {
        val available = runCatching {
            context.assets.list(ASSET_ROOT)?.toSet() ?: emptySet()
        }.getOrDefault(emptySet())
        return Build.SUPPORTED_ABIS.firstOrNull { it in available }
    }

    private fun assetExists(context: Context, path: String): Boolean =
        runCatching { context.assets.open(path).close() }.isSuccess
}
