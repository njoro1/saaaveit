@file:Suppress("MaxLineLength")

package io.saaaveit.app.engine.native.contract

import org.junit.Test

/**
 * JUnit wrapper for workstream A's engine contract checks (AUTHORED, NOT RUN).
 *
 * [EngineContractChecks] intentionally has no JUnit dependency so it can live
 * beside the engine code while JUnit remains a `testImplementation` only. This
 * class is the bridge that registers those plain-Kotlin checks in the JVM unit
 * suite for the single W4 verification gate (`ANDROID_PLAN.md` §9, §11.6/§11.8).
 *
 * Everything runs against the read-only `fixtures/` oracle — no live URL, no
 * emulator, no physical device. Nothing executes until W4.
 */
class EngineContractChecksTest {
    @Test
    fun `engine contract checks pass against the frozen fixtures`() {
        EngineContractChecks.runAll()
    }
}
