package io.github.waydefu.nyxel.feature.settings

import io.github.waydefu.nyxel.core.AppLog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LogExportViewModelTest {
    private class FakeLog(val result: suspend () -> File) : AppLog {
        val errors = mutableListOf<String>()
        var exports = 0
        override fun info(tag: String, message: String) {}
        override fun error(tag: String, message: String, cause: Throwable?) { errors += message }
        override suspend fun export(): File { exports++; return result() }
    }

    @BeforeEach fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterEach fun tearDown() = Dispatchers.resetMain()

    @Test fun `export hands the zip over once`() {
        val zip = File("nyxel-log.zip")
        val vm = LogExportViewModel(FakeLog { zip })
        vm.export()
        assertEquals(ExportUiState(ready = zip), vm.state.value)
        vm.consumed()
        assertEquals(ExportUiState(), vm.state.value)
    }

    @Test fun `failure is shown and logged`() {
        val log = FakeLog { throw IOException("disk") }
        val vm = LogExportViewModel(log)
        vm.export()
        assertEquals(ExportUiState(failed = true), vm.state.value)
        assertEquals(listOf("log export failed"), log.errors)
    }

    @Test fun `a second tap while exporting is ignored`() {
        val gate = CompletableDeferred<File>()
        val log = FakeLog { gate.await() }
        val vm = LogExportViewModel(log)
        vm.export()
        vm.export()
        assertTrue(vm.state.value.busy)
        assertEquals(1, log.exports)
        gate.complete(File("z.zip"))
        assertEquals(File("z.zip"), vm.state.value.ready)
    }
}
