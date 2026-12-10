// All plugin versions live in gradle/libs.versions.toml (Wave 0 frozen contract).
// Shared build files are frozen after Wave 0: changes are a contract patch to C0,
// not a direct edit from a workstream branch (ANDROID_PLAN.md §11.4).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
    // Snapshot harness (SNAPSHOT_SETUP.md). Applied in :app only; its tasks are
    // W4-only and are never invoked by the W0-W3 compile/lint CI cadence.
    alias(libs.plugins.roborazzi) apply false
}

tasks.register<Delete>("clean") {
    delete(layout.buildDirectory)
}

// The CI workflow calls `licenceCheck` as its third static-analysis step. It is
// a file-based check only: no tests, no device and no network access. This keeps
// the W0-W3 cadence compile/lint/licence-only (ANDROID_PLAN.md §9, §11.5).
tasks.register("licenceCheck") {
    group = "verification"
    description = "Static licence-register check for the W0-W3 CI cadence (no tests)."
    val licenceFile = rootProject.file("LICENSE")
    val registerFile = rootProject.file("THIRD_PARTY.md")
    inputs.files(licenceFile, registerFile)
    doLast {
        check(licenceFile.isFile) { "android/LICENSE is missing" }
        check(registerFile.isFile) { "android/THIRD_PARTY.md is missing" }
        val register = registerFile.readText()
        check("GPL-3.0" in register) {
            "android/THIRD_PARTY.md must record the GPLv3 application licence"
        }
        check("LGPL" in register && "ffmpeg" in register) {
            "android/THIRD_PARTY.md must record the pinned LGPL ffmpeg build"
        }
    }
}

// Gradle wrapper is pinned to 8.13 (AGP 8.11.1 minimum/default) in
// gradle/wrapper/gradle-wrapper.properties. Run builds with ./gradlew, not a
// locally installed Gradle: 9.6 removes internal APIs that AGP 8.11 still uses.
