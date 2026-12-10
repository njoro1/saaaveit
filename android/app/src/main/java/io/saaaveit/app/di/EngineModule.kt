package io.saaaveit.app.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.engine.native.BundledFfmpeg
import io.saaaveit.app.engine.native.YouTubeEngine
import javax.inject.Singleton

/**
 * The one Hilt binding for [MediaEngine]. Nothing above the engine layer knows
 * which implementation is installed.
 *
 * The pinned LGPL ffmpeg executables are unpacked from assets into
 * `filesDir/ffmpeg` by [BundledFfmpeg.prepare]. A test JVM can point at a local
 * directory with `-Dsaaaveit.ffmpeg.dir=/absolute/path` instead.
 */
@Module
@InstallIn(SingletonComponent::class)
object EngineModule {
    @Provides
    @Singleton
    fun provideMediaEngine(
        @ApplicationContext context: Context,
    ): MediaEngine = YouTubeEngine(ffmpegDir = ffmpegDirectory(context))

    private fun ffmpegDirectory(context: Context): String =
        System.getProperty("saaaveit.ffmpeg.dir")
            ?: BundledFfmpeg.prepare(context).absolutePath
}
