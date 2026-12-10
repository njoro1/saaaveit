package io.saaaveit.app.util

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Prints to logcat and appends to `filesDir/saaaveit.log` — the file Settings
 * reads for View/Export log. Initialized once from `SaaaveitApplication`.
 * Writes are best-effort and serialized; the file is truncated past
 * [MAX_BYTES] so a chatty engine cannot grow it without bound.
 */
object AppLogger {
    @Volatile
    private var logFile: File? = null

    private val lock = Any()
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun init(file: File) {
        logFile = file
    }

    fun i(
        tag: String,
        message: String,
        throwable: Throwable? = null,
    ) = write(Log.INFO, tag, message, throwable)

    fun w(
        tag: String,
        message: String,
        throwable: Throwable? = null,
    ) = write(Log.WARN, tag, message, throwable)

    fun e(
        tag: String,
        message: String,
        throwable: Throwable? = null,
    ) = write(Log.ERROR, tag, message, throwable)

    private fun write(
        level: Int,
        tag: String,
        message: String,
        throwable: Throwable?,
    ) {
        when (level) {
            Log.ERROR -> Log.e(tag, message, throwable)
            Log.WARN -> Log.w(tag, message, throwable)
            else -> Log.i(tag, message, throwable)
        }
        val file = logFile ?: return
        val line =
            buildString {
                append(stamp.format(Date()))
                append(' ')
                append(levelName(level))
                append('/')
                append(tag)
                append(": ")
                append(message)
                if (throwable != null) {
                    append(" (")
                    append(throwable.javaClass.simpleName)
                    append(": ")
                    append(throwable.message.orEmpty())
                    append(')')
                }
                append('\n')
            }
        synchronized(lock) {
            runCatching {
                if (file.length() > MAX_BYTES) file.writeText("")
                file.appendText(line)
            }
        }
    }

    private fun levelName(level: Int): String =
        when (level) {
            Log.ERROR -> "ERROR"
            Log.WARN -> "WARN"
            else -> "INFO"
        }

    private const val MAX_BYTES = 512L * 1024L
}
