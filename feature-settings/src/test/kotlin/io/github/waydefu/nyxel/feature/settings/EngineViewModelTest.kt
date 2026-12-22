package io.github.waydefu.nyxel.feature.settings

import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.DownloadRequest
import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.EngineUpdate
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.SourceUrl
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EngineViewModelTest {
    private class FakeEngine(var version: Outcome<String>, var update: Outcome<EngineUpdate>) : MediaEngine {
        override suspend fun version() = version
        override suspend fun update() = update
        override suspend fun probe(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo> = error("unused")
        override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = error("unused")
    }

    @BeforeEach fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterEach fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `shows the running version on start`() {
        val vm = EngineViewModel(FakeEngine(Outcome.Ok("2025.11.12"), Outcome.Ok(EngineUpdate(null, "x", false))))
        assertEquals(EngineUiState(version = "2025.11.12"), vm.state.value)
    }

    @Test
    fun `update reports old and new version`() {
        val vm = EngineViewModel(FakeEngine(Outcome.Ok("2025.11.12"), Outcome.Ok(EngineUpdate("2025.11.12", "2026.12.06", true))))
        vm.update()
        val s = vm.state.value
        assertEquals("2026.12.06", s.version)
        assertEquals(EngineNotice.Updated("2025.11.12", "2026.12.06"), s.notice)
        assertFalse(s.busy)
    }

    @Test
    fun `already up to date is not an error`() {
        val vm = EngineViewModel(FakeEngine(Outcome.Ok("2026.12.06"), Outcome.Ok(EngineUpdate("2026.12.06", "2026.12.06", false))))
        vm.update()
        assertEquals(EngineNotice.UpToDate("2026.12.06"), vm.state.value.notice)
        assertNull(vm.state.value.failure)
    }

    @Test
    fun `network failure keeps the old version and shows the failure`() {
        val vm = EngineViewModel(
            FakeEngine(Outcome.Ok("2025.11.12"), Outcome.Err(Failure(FailureKind.NETWORK, "UnknownHostException", true))),
        )
        vm.update()
        val s = vm.state.value
        assertEquals("2025.11.12", s.version)
        assertEquals(FailureKind.NETWORK, s.failure)
        assertFalse(s.busy)
    }
}
