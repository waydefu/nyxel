package io.github.waydefu.nyxel.testing

import io.github.waydefu.nyxel.core.AppLog
import java.io.File

class RecordingAppLog : AppLog {
    val lines = mutableListOf<String>()
    override fun info(tag: String, message: String) { lines += "I/$tag: $message" }
    override fun error(tag: String, message: String, cause: Throwable?) { lines += "E/$tag: $message" }
    override suspend fun export(): File = File.createTempFile("applog", ".txt").also { it.writeText(lines.joinToString("\n")) }
}
