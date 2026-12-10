package io.saaaveit.app.engine.native

/**
 * Engine version reported by `MediaEngine.version()` and the Diagnostics card.
 *
 * The frozen build file sets `buildConfig = false`
 * (`android/app/build.gradle.kts`), so no generated `BuildConfig` class exists.
 * This constant mirrors `versionName = "1.0.0"` from `defaultConfig`. If the
 * coordinator enables BuildConfig, replace the return of `version()` with
 * `BuildConfig.VERSION_NAME`; no other engine code needs to change.
 */
const val ENGINE_VERSION: String = "1.0.0"
