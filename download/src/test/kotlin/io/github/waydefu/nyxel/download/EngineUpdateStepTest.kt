package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.EngineUpdate
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.testing.RecordingAppLog
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EngineUpdateStepTest {
    private val log = RecordingAppLog()
    private val network = Outcome.Err(Failure(FailureKind.NETWORK, "UnknownHostException", retryable = true))

    @Test fun `new version is logged with old and new`() {
        assertEquals(UpdateStep.DONE, engineUpdateStep(Outcome.Ok(EngineUpdate("2025.11.12", "2026.12.06", true)), 0, log))
        assertEquals(listOf("I/EngineUpdate: weekly update: 2025.11.12 -> 2026.12.06"), log.lines)
    }

    @Test fun `already up to date`() {
        assertEquals(UpdateStep.DONE, engineUpdateStep(Outcome.Ok(EngineUpdate("2026.12.06", "2026.12.06", false)), 0, log))
        assertEquals(listOf("I/EngineUpdate: weekly update: already 2026.12.06"), log.lines)
    }

    @Test fun `network failure retries, then waits for next week`() {
        assertEquals(UpdateStep.RETRY, engineUpdateStep(network, 0, log))
        assertEquals(UpdateStep.RETRY, engineUpdateStep(network, 1, log))
        assertEquals(UpdateStep.DONE, engineUpdateStep(network, 2, log))
        assertEquals("E/EngineUpdate: weekly update failed (attempt 3): NETWORK UnknownHostException", log.lines.last())
    }

    @Test fun `broken engine is not retried`() {
        val broken = Outcome.Err(Failure(FailureKind.ENGINE_BROKEN, null, retryable = false))
        assertEquals(UpdateStep.DONE, engineUpdateStep(broken, 0, log))
        assertEquals(listOf("E/EngineUpdate: weekly update failed (attempt 1): ENGINE_BROKEN"), log.lines)
    }
}
