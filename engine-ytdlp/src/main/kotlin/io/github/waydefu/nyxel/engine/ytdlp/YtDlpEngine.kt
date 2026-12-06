package io.github.waydefu.nyxel.engine.ytdlp

import android.content.Context
import io.github.waydefu.nyxel.core.EngineUpdate
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.Outcome
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class YtDlpEngine(context: Context) : MediaEngine {
    private val runner = YtDlpRunner(context)

    override suspend fun version(): Outcome<String> = guard { runner.version() }

    override suspend fun update(): Outcome<EngineUpdate> = guard {
        val from = runCatching { runner.version() }.getOrNull()
        val changed = runner.updateStable()
        EngineUpdate(from = from, to = runner.version(), changed = changed)
    }

    private inline fun <T> guard(block: () -> T): Outcome<T> = try {
        Outcome.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Err(classify(e))
    }

    // shortcut: coarse split for engine self-management only; per-download errors go through YtDlpErrorMapper.
    private fun classify(e: Exception): Failure {
        val network = generateSequence<Throwable>(e) { it.cause }.any { it is IOException }
        return if (network) Failure(FailureKind.NETWORK, e.javaClass.simpleName, retryable = true)
        else Failure(FailureKind.ENGINE_BROKEN, e.javaClass.simpleName, retryable = false)
    }
}
