import buildlogic.PatchJavaNetTransform

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
    // Snapshot harness; its record/verify tasks run in W4 only (SNAPSHOT_SETUP.md).
    alias(libs.plugins.roborazzi)
}

// Signing material is out of tree (ANDROID_PLAN.md §10). CI supplies these as
// secrets; a local build without them still compiles but produces an unsigned
// release APK. Hilt is chosen over Koin; no Koin dependency is declared.
fun releaseProperty(name: String): String? =
    providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull

val releaseStoreFile = releaseProperty("SAAAVEIT_RELEASE_STORE_FILE")
val releaseSigningConfigured = listOf(
    "SAAAVEIT_RELEASE_STORE_FILE",
    "SAAAVEIT_RELEASE_STORE_PASSWORD",
    "SAAAVEIT_RELEASE_KEY_ALIAS",
    "SAAAVEIT_RELEASE_KEY_PASSWORD",
).all { releaseProperty(it) != null }

android {
    namespace = "io.saaaveit.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.saaaveit.app"
        minSdk = 26
        targetSdk = 36
        // versionName tracks the desktop APP_VERSION (1.0.0); versionCode is
        // the Android build number and is bumped per release.
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (releaseSigningConfigured) {
                storeFile = releaseStoreFile?.let { rootProject.file(it) }
                storePassword = releaseProperty("SAAAVEIT_RELEASE_STORE_PASSWORD")
                keyAlias = releaseProperty("SAAAVEIT_RELEASE_KEY_ALIAS")
                keyPassword = releaseProperty("SAAAVEIT_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
        }
        getByName("release") {
            // One release variant: a signed APK for GitHub Releases and F-Droid.
            // No AAB, no product flavours, no in-app update SDK.
            isMinifyEnabled = true
            isShrinkResources = true
            // Keep rules for NewPipeExtractor, OkHttp, kotlinx.serialization,
            // Room and native ffmpeg loading live in app/proguard-rules.pro.
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = false
    }

    testOptions {
        // Robolectric must resolve res/font for the authored snapshot suites.
        // Exactly as specified in ui/theme/qa/SNAPSHOT_SETUP.md.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Native graphics are required by Roborazzi PNG capture. The test
            // classes also carry @GraphicsMode(Mode.NATIVE).
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
        }
    }
}

detekt {
    buildUponDefaultConfig = true
    // Existing findings from the initial build are captured in the baseline so
    // the gate reports regressions, not the starting debt. Regenerate with
    // `./gradlew :app:detektBaseline` after intentionally resolving or
    // accepting new patterns.
    baseline = file("detekt-baseline.xml")
}

ktlint {
    android.set(true)
}

// Room annotation options (KSP arg form): B declared exportSchema = true, so the
// schema location must be explicit or the compiler warns/breaks the CI build.
ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
}

// Native ffmpeg (LGPL) is self-built — there is no usable LGPL Maven artefact.
// The engine launches `ffmpeg`/`ffprobe` from a directory supplied by DI:
// `di/EngineModule.kt` reads System.getProperty("saaaveit.ffmpeg.dir") and falls
// back to filesDir/ffmpeg. Override locally with -Dsaaaveit.ffmpeg.dir=<dir>.
// Source, licence and the artefact verification are in android/THIRD_PARTY.md.

// NewPipeExtractor calls Java 10's java.net charset overloads, which Android
// only exposes from API 33. Core library desugaring does not cover java.net, so
// resolve the extractor through an artifact transform (buildSrc) that retargets
// those calls to engine/compat/JavaNetCompat for API 26-32 devices.
val javaNetPatchedExtractor: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    // Compile-only annotations, already provided elsewhere; having the file
    // collection copy as well would duplicate the classes during packaging.
    exclude(group = "com.google.code.findbugs", module = "jsr305")
    attributes {
        attribute(
            ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE,
            "saaaveit-java-net-patched-jar",
        )
    }
}

dependencies {
    registerTransform(PatchJavaNetTransform::class) {
        from.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "jar")
        to.attribute(
            ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE,
            "saaaveit-java-net-patched-jar",
        )
    }
    javaNetPatchedExtractor(libs.newpipe.extractor)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)

    // Dependency injection — Hilt (Koin was considered and not adopted).
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Persistence and background work.
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Engine, media and serialisation (engine implementation owned by A).
    implementation(javaNetPatchedExtractor.incoming.artifactView {}.files)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Authored now, executed only in the W4 gate (ANDROID_PLAN.md §9).
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.androidx.work.testing)

    // Roborazzi + Robolectric + native graphics wiring for the authored
    // snapshot suites (ui/theme/qa/SNAPSHOT_SETUP.md). No test task runs in
    // W0-W3: test, testDebugUnitTest, connectedAndroidTest and the Roborazzi
    // record/verify tasks belong to the single W4 gate only.
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation("androidx.compose.ui:ui-test")
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
