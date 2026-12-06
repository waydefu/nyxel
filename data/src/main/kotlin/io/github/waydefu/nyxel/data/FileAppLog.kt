package io.github.waydefu.nyxel.data

import android.content.Context
import io.github.waydefu.nyxel.core.AppLog
import io.github.waydefu.nyxel.core.Redactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object LogRetention {
    const val KEEP_DAYS = 3

    /** Names of `yyyy-MM-dd.log` files older than the last [keepDays] days (today counts as one). Other names are left alone. */
    fun expired(names: List<String>, today: LocalDate, keepDays: Int = KEEP_DAYS): List<String> {
        val oldest = today.minusDays(keepDays - 1L)
        return names.filter { n ->
            val d = runCatching { LocalDate.parse(n.removeSuffix(".log")) }.getOrNull()
            n.endsWith(".log") && d != null && d.isBefore(oldest)
        }
    }
}

class FileAppLog(context: Context) : AppLog {
    private val logDir = File(context.filesDir, "logs")
    private val exportDir = File(context.cacheDir, "exports")
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "nyxel-log").apply { isDaemon = true } }
    private var prunedOn: LocalDate? = null // only touched on [executor]

    override fun info(tag: String, message: String) = write("I", tag, message)

    override fun error(tag: String, message: String, cause: Throwable?) {
        val trace = cause?.let { StringWriter().also { w -> it.printStackTrace(PrintWriter(w)) }.toString() }
        write("E", tag, if (trace == null) message else "$message\n$trace")
    }

    private fun write(level: String, tag: String, text: String) {
        val now = LocalDateTime.now()
        val line = "${now.format(STAMP)} $level/$tag ${Redactor.redact(text)}\n"
        executor.execute {
            runCatching {
                logDir.mkdirs()
                File(logDir, "${now.toLocalDate()}.log").appendText(line)
                if (prunedOn != now.toLocalDate()) {
                    prunedOn = now.toLocalDate()
                    LogRetention.expired(logDir.list()?.toList().orEmpty(), now.toLocalDate()).forEach { File(logDir, it).delete() }
                }
            } // a failing log must never crash the app
        }
    }

    override suspend fun export(): File = withContext(Dispatchers.IO) {
        executor.submit<File> { // same thread as the writers, so no line is half-written in the zip
            exportDir.mkdirs()
            val zip = File(exportDir, "nyxel-log-${LocalDate.now()}.zip")
            ZipOutputStream(zip.outputStream().buffered()).use { z ->
                logDir.listFiles { f -> f.name.endsWith(".log") }?.sortedBy { it.name }?.forEach { f ->
                    z.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
            zip
        }.get()
    }

    private companion object {
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    }
}
