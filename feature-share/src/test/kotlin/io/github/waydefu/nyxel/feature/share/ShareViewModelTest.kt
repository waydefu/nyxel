package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.*
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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
        active: List<DownloadRecord> = emptyList(),
    ) : ShareDependencies {
        var onUpdate: () -> EngineUpdate = { error("unused") }
        var quick: Outcome<MediaInfo>? = null
        var quickGate: CompletableDeferred<Unit>? = null
        var fullGate: CompletableDeferred<Unit>? = null
        var quickCancelled = false
        var fullCancelled = false
        val settingsFlow = MutableStateFlow(initial)
        val enqueued = mutableListOf<Pair<DownloadRequest, MediaSnapshot>>()
        override val engine = object : MediaEngine {
            override suspend fun probe(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo> {
                try { fullGate?.await() } catch (e: CancellationException) { fullCancelled = true; throw e }
                return probe
            }
            override suspend fun probeQuick(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo>? {
                try { quickGate?.await() } catch (e: CancellationException) { quickCancelled = true; throw e }
                return quick
            }
            override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = emptyFlow()
            override suspend fun version(): Outcome<String> = error("unused")
            override suspend fun update(): Outcome<EngineUpdate> = Outcome.Ok(onUpdate())
        }
        override val settings = object : SettingsStore {
            override val settings: Flow<Settings> = settingsFlow
            override suspend fun update(transform: (Settings) -> Settings) { settingsFlow.value = transform(settingsFlow.value) }
        }
        override val store = object : DownloadStore {
            override fun observeActive(): Flow<List<DownloadRecord>> = flowOf(active)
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
        assertEquals(ShareUiState.Enqueued, vm.state.value)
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
        vm.downloadAgain() // double tap
        assertEquals(ShareUiState.Enqueued, vm.state.value)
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
        assertEquals(ShareUiState.Error(FailureKind.UNKNOWN, canRetry = true), vm.state.value)
        d.enqueueError = null
        vm.retry()
        vm.pick((vm.state.value as ShareUiState.Menu).menu.sections.first().rows.first())
        assertEquals(ShareUiState.Enqueued, vm.state.value)
    }

    @Test fun `double tap downloads once`() = runTest {
        val d = Deps(Outcome.Ok(info))
        Dispatchers.setMain(StandardTestDispatcher(testScheduler)) // so that the first tap has not finished yet
        val vm = ShareViewModel(d, url)
        advanceUntilIdle()
        val rows = (vm.state.value as ShareUiState.Menu).menu.sections.first().rows
        vm.pick(rows[0]); vm.pick(rows[1])
        advanceUntilIdle()
        assertEquals(1, d.enqueued.size)
    }

    @Test fun `retry reads the site again`() {
        val d = Deps(Outcome.Err(Failure(FailureKind.NETWORK, null, true)))
        val vm = ShareViewModel(d, url)
        assertEquals(ShareUiState.Error(FailureKind.NETWORK, canRetry = true), vm.state.value)
        d.probe = Outcome.Ok(info)
        vm.retry()
        assertTrue(vm.state.value is ShareUiState.Menu)
    }

    private val outdated = Outcome.Err(Failure(FailureKind.ENGINE_OUTDATED, null, false))

    @Test fun `outdated engine is updated and the site read again`() {
        val d = Deps(outdated)
        d.onUpdate = { d.probe = Outcome.Ok(info); EngineUpdate("1", "2", true) }
        assertTrue(ShareViewModel(d, url).state.value is ShareUiState.Menu)
    }

    @Test fun `nothing newer is not blamed on the user`() {
        val d = Deps(outdated)
        d.onUpdate = { EngineUpdate("2", "2", false) }
        assertEquals(ShareUiState.Error(FailureKind.SITE_FAILED, canRetry = true), ShareViewModel(d, url).state.value)
    }

    @Test fun `engine is not updated under a running download`() {
        val d = Deps(outdated, active = listOf(record().copy(state = DownloadState.Running())))
        assertEquals(ShareUiState.Error(FailureKind.ENGINE_OUTDATED), ShareViewModel(d, url).state.value) // onUpdate throws
    }

    private val early = info.copy(video = listOf(VideoOption(1080, 60, false, 900)))
    private fun ShareViewModel.menu() = state.value as ShareUiState.Menu
    private fun twoSteps(full: Outcome<MediaInfo>) = Deps(full).apply { quick = Outcome.Ok(early); fullGate = CompletableDeferred() }

    @Test fun `the quick list is shown first and completed later`() {
        val d = twoSteps(Outcome.Ok(info))
        val vm = ShareViewModel(d, url)
        assertEquals(Rest.READING, vm.menu().rest)
        assertEquals(emptyList<FormatMenu.Row>(), vm.menu().menu.late)
        d.fullGate!!.complete(Unit)
        assertEquals(Rest.READ, vm.menu().rest)
        assertEquals(listOf(FormatChoice.Video(720, 30, false)), vm.menu().menu.late.map { it.choice })
    }

    @Test fun `picking from the quick list downloads it and stops reading`() {
        val d = twoSteps(Outcome.Ok(info))
        val vm = ShareViewModel(d, url)
        vm.pick(vm.menu().menu.sections.first().rows.first())
        assertEquals(ShareUiState.Enqueued, vm.state.value)
        assertTrue(d.fullCancelled)
        assertEquals(FormatChoice.Video(1080, 60, false), d.enqueued.single().first.choice)
    }

    @Test fun `a full list that is faster wins and stops the quick one`() {
        val d = twoSteps(Outcome.Ok(info)).apply { quickGate = CompletableDeferred() }
        val vm = ShareViewModel(d, url)
        assertEquals(ShareUiState.Loading, vm.state.value)
        d.fullGate!!.complete(Unit)
        assertTrue(d.quickCancelled)
        assertEquals(Rest.NOT_EXPECTED, vm.menu().rest)
        assertEquals(2, vm.menu().menu.sections.first().rows.size)
    }

    @Test fun `a failed quick list is not shown to the user`() {
        val d = twoSteps(Outcome.Ok(info)).apply { quick = Outcome.Err(Failure(FailureKind.NETWORK, null, true)) }
        val vm = ShareViewModel(d, url)
        assertEquals(ShareUiState.Loading, vm.state.value)
        d.fullGate!!.complete(Unit)
        assertEquals(Rest.NOT_EXPECTED, vm.menu().rest)
    }

    @Test fun `the quick list stays when the full one fails, and yt-dlp is left alone`() {
        val d = twoSteps(outdated)
        val vm = ShareViewModel(d, url)
        d.fullGate!!.complete(Unit) // onUpdate throws
        assertEquals(Rest.READ, vm.menu().rest)
        assertEquals(early, vm.menu().info)
    }

    @Test fun `a full list that fails first waits for the quick one`() {
        val d = Deps(outdated).apply { quick = Outcome.Ok(early); quickGate = CompletableDeferred() }
        val vm = ShareViewModel(d, url)
        assertEquals(ShareUiState.Loading, vm.state.value)
        d.quickGate!!.complete(Unit)
        assertEquals(early, vm.menu().info)
    }
}
