package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShareViewModelTest {
    private val info = MediaInfo(
        "vid1", "標題", "頻道", 60, "http://t/x.jpg",
        listOf(VideoOption(1080, 60, false, 1000), VideoOption(720, 30, false, 500)),
        listOf(AudioOption(AudioPreset.M4A_AAC, 100)),
    )

    private class Deps(
        var probe: Outcome<MediaInfo>,
        initial: Settings = Settings(),
        var completed: List<DownloadRecord> = emptyList(),
        var enqueueError: Exception? = null,
    ) : ShareDependencies {
        val settingsFlow = MutableStateFlow(initial)
        val enqueued = mutableListOf<Pair<DownloadRequest, MediaSnapshot>>()
        override val engine = object : MediaEngine {
            override suspend fun probe(url: SourceUrl, auth: AuthContext) = probe
            override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = emptyFlow()
            override suspend fun version(): Outcome<String> = error("unused")
            override suspend fun update(): Outcome<EngineUpdate> = error("unused")
        }
        override val settings = object : SettingsStore {
            override val settings: Flow<Settings> = settingsFlow
            override suspend fun update(transform: (Settings) -> Settings) { settingsFlow.value = transform(settingsFlow.value) }
        }
        override val store = object : DownloadStore {
            override fun observeActive(): Flow<List<DownloadRecord>> = emptyFlow()
            override fun observeCompleted(): Flow<List<DownloadRecord>> = emptyFlow()
            override fun observeFailed(): Flow<List<DownloadRecord>> = emptyFlow()
            override suspend fun get(id: DownloadId): DownloadRecord? = null
            override suspend fun insert(record: DownloadRecord) {}
            override suspend fun transition(id: DownloadId, event: DownloadEvent): DownloadState? = null
            override suspend fun findCompleted(mediaId: String) = completed
            override suspend fun delete(id: DownloadId) {}
        }
        override val controller = object : DownloadController {
            override suspend fun enqueue(request: DownloadRequest, media: MediaSnapshot): DownloadId {
                enqueueError?.let { throw it }
                enqueued += request to media
                return DownloadId("d1")
            }
            override suspend fun retry(id: DownloadId) {}
            override suspend fun cancel(id: DownloadId) {}
            override suspend fun remove(id: DownloadId) {}
        }
    }

    private val url = "看這個 https://youtu.be/abc"
    private fun record() = DownloadRecord(
        DownloadId("old"), SourceUrl.parse(url)!!, FormatChoice.Audio(AudioPreset.M4A_AAC),
        MediaSnapshot("vid1", "標題", null, null, null, null),
        DownloadState.Completed(SavedMedia("content://x", "x.m4a", 1)), 0,
    )

    @BeforeEach fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterEach fun tearDown() = Dispatchers.resetMain()

    @Test fun `text without a link is invalid`() {
        assertEquals(ShareUiState.Invalid, ShareViewModel(Deps(Outcome.Ok(info)), "hello").state.value)
    }

    @Test fun `probe error is shown`() {
        val f = Failure(FailureKind.GEO_BLOCKED, null, false)
        assertEquals(ShareUiState.Error(FailureKind.GEO_BLOCKED), ShareViewModel(Deps(Outcome.Err(f)), url).state.value)
    }

    @Test fun `menu highlights the last choice`() {
        val last = FormatChoice.Video(720, 30, false)
        val s = ShareViewModel(Deps(Outcome.Ok(info), Settings(MediaKind.VIDEO, last)), url).state.value as ShareUiState.Menu
        val hi = s.menu.sections.flatMap { it.rows }.single { it.highlighted }
        assertEquals(last, hi.choice)
    }

    @Test fun `picking a row remembers it and enqueues`() {
        val d = Deps(Outcome.Ok(info))
        val vm = ShareViewModel(d, url)
        val row = (vm.state.value as ShareUiState.Menu).menu.sections.first().rows.first()
        vm.pick(row)
        assertEquals(ShareUiState.Done, vm.state.value)
        assertEquals(Settings(MediaKind.VIDEO, FormatChoice.Video(1080, 60, false), null), d.settingsFlow.value)
        val (req, snap) = d.enqueued.single()
        assertEquals(FormatChoice.Video(1080, 60, false), req.choice)
        assertEquals(MediaSnapshot("vid1", "標題", "頻道", "http://t/x.jpg", 60, 1000), snap)
    }

    @Test fun `audio pick stores the preset`() {
        val d = Deps(Outcome.Ok(info))
        val vm = ShareViewModel(d, url)
        vm.pick((vm.state.value as ShareUiState.Menu).menu.sections.last().rows.first())
        assertEquals(MediaKind.AUDIO, d.settingsFlow.value.lastKind)
        assertEquals(AudioPreset.M4A_AAC, d.settingsFlow.value.lastAudio)
    }

    @Test fun `already downloaded asks first, again enqueues`() {
        val d = Deps(Outcome.Ok(info), completed = listOf(record()))
        val vm = ShareViewModel(d, url)
        vm.pick((vm.state.value as ShareUiState.Menu).menu.sections.first().rows.first())
        assertTrue(vm.state.value is ShareUiState.AlreadyDownloaded)
        assertTrue(d.enqueued.isEmpty())
        vm.downloadAgain()
        assertEquals(ShareUiState.Done, vm.state.value)
        assertEquals(1, d.enqueued.size)
    }

    @Test fun `already downloaded cancel enqueues nothing`() {
        val d = Deps(Outcome.Ok(info), completed = listOf(record()))
        val vm = ShareViewModel(d, url)
        vm.pick((vm.state.value as ShareUiState.Menu).menu.sections.first().rows.first())
        vm.cancel()
        assertEquals(ShareUiState.Done, vm.state.value)
        assertTrue(d.enqueued.isEmpty())
    }

    @Test fun `enqueue failure becomes UNKNOWN`() {
        val d = Deps(Outcome.Ok(info), enqueueError = IllegalStateException("boom"))
        val vm = ShareViewModel(d, url)
        vm.pick((vm.state.value as ShareUiState.Menu).menu.sections.first().rows.first())
        assertEquals(ShareUiState.Error(FailureKind.UNKNOWN), vm.state.value)
    }
}
