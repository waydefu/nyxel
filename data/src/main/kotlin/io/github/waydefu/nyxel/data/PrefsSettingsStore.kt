package io.github.waydefu.nyxel.data

import android.content.Context
import android.content.SharedPreferences
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.Settings
import io.github.waydefu.nyxel.core.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Settings as string key/values; a missing or unreadable key means "default". Pure, so JVM tests cover it. */
internal object SettingsCodec {
    fun encode(s: Settings): Map<String, String> = buildMap {
        s.lastKind?.let { put("lastKind", it.name) }
        s.lastVideo?.let {
            put("lastVideoHeight", it.height.toString())
            put("lastVideoFps", it.fps.toString())
            put("lastVideoHdr", it.hdr.toString())
        }
        s.lastAudio?.let { put("lastAudio", it.name) }
    }

    fun decode(m: Map<String, String>): Settings {
        val h = m["lastVideoHeight"]?.toIntOrNull()
        val f = m["lastVideoFps"]?.toIntOrNull()
        val hdr = m["lastVideoHdr"]?.toBooleanStrictOrNull()
        return Settings(
            lastKind = MediaKind.entries.firstOrNull { it.name == m["lastKind"] },
            lastVideo = if (h != null && f != null && hdr != null) FormatChoice.Video(h, f, hdr) else null,
            lastAudio = AudioPreset.entries.firstOrNull { it.name == m["lastAudio"] },
        )
    }
}

class PrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences("nyxel_settings", Context.MODE_PRIVATE)
    private val lock = Mutex()

    private fun read() = SettingsCodec.decode(prefs.all.mapNotNull { (k, v) -> v?.let { k to it.toString() } }.toMap())

    override val settings: Flow<Settings> = callbackFlow {
        // SharedPreferences holds listeners weakly; awaitClose's lambda keeps this one alive.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    override suspend fun update(transform: (Settings) -> Settings) {
        lock.withLock {
            withContext(Dispatchers.IO) {
                val e = prefs.edit().clear()
                SettingsCodec.encode(transform(read())).forEach { (k, v) -> e.putString(k, v) }
                e.commit()
            }
        }
    }
}
