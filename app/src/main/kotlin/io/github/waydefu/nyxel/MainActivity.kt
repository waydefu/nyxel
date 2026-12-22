package io.github.waydefu.nyxel

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.waydefu.nyxel.feature.library.LibraryScreen
import io.github.waydefu.nyxel.feature.library.LibraryViewModel
import io.github.waydefu.nyxel.feature.library.pastedLink
import io.github.waydefu.nyxel.feature.settings.EngineViewModel
import io.github.waydefu.nyxel.feature.settings.LogExportViewModel
import io.github.waydefu.nyxel.feature.settings.SettingsScreen
import io.github.waydefu.nyxel.feature.share.ShareActivity
import io.github.waydefu.nyxel.ui.BilingualText
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.NyxelTheme
import io.github.waydefu.nyxel.ui.R as UiR
import io.github.waydefu.nyxel.ui.nyxelBackdrop
import java.io.File

/** Two screens, switched with `when` and BackHandler (docs/ARCHITECTURE.md §9: no navigation library). */
private enum class Screen { LIBRARY, SETTINGS }

class MainActivity : ComponentActivity() {
    private val app get() = application as NyxelApp

    private val engineVm: EngineViewModel by viewModels { viewModelFactory { initializer { EngineViewModel(app.engine) } } }
    private val exportVm: LogExportViewModel by viewModels { viewModelFactory { initializer { LogExportViewModel(app.log) } } }
    private val libraryVm: LibraryViewModel by viewModels { LibraryViewModel.factory(application as NyxelApp) }

    // Download progress and results are notifications (SPEC §6); without the grant downloads still run, silently.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always dark (SPEC §9), so the bars must not follow a light system theme: black icons would vanish.
        val overDark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = overDark, navigationBarStyle = overDark)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val version = appVersion()
        setContent {
            NyxelTheme {
                Surface(Modifier.fillMaxSize().nyxelBackdrop(), color = Color.Transparent, contentColor = NyxelColors.Text) {
                    var screen by rememberSaveable { mutableStateOf(Screen.LIBRARY) }
                    Crossfade(screen, label = "screen") { shown -> when (shown) {
                        Screen.LIBRARY -> Column(Modifier.safeDrawingPadding()) {
                            TopBar(onSettings = { screen = Screen.SETTINGS })
                            val library by libraryVm.state.collectAsStateWithLifecycle()
                            LibraryScreen(
                                library, libraryVm::onEvent, onOpen = ::open, onShare = ::share, onPaste = ::paste,
                                modifier = Modifier.weight(1f), thumbnail = libraryVm::thumbnail,
                            )
                        }
                        Screen.SETTINGS -> {
                            BackHandler { screen = Screen.LIBRARY }
                            val engine by engineVm.state.collectAsStateWithLifecycle()
                            val export by exportVm.state.collectAsStateWithLifecycle()
                            SettingsScreen(
                                engine, engineVm::update,
                                export, exportVm::export, onShare = ::shareLog, onShared = exportVm::consumed,
                                appVersion = version,
                                onBack = { screen = Screen.LIBRARY },
                                modifier = Modifier.safeDrawingPadding(),
                            )
                        }
                    } }
                }
            }
        }
    }

    private fun appVersion(): String =
        runCatching { packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).versionName }
            .getOrNull() ?: "?"

    private fun open(contentUri: String, mimeHint: String?) {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(contentUri.toUri(), mimeHint ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { startActivity(intent) }.onFailure { app.log.error("MainActivity", "no app to open media", it) }
    }

    private fun share(contentUri: String, mimeHint: String?) {
        runCatching { send(contentUri.toUri(), mimeHint ?: "*/*", R.string.share_media_title) }
            .onFailure { app.log.error("MainActivity", "media share failed", it) }
    }

    /**
     * Opens the format menu for the link in the clipboard, as if it had been shared; false when there is none. Runs only
     * when the user taps the button (Android tells them that the app read it), and what it reads is never logged.
     */
    private fun paste(): Boolean {
        // Android also answers null to a window without focus: a second tap while the menu opens is not "no link".
        val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return !hasWindowFocus()
        val link = pastedLink((0 until clip.itemCount).map { i -> clip.getItemAt(i).run { text ?: uri?.toString() } }) ?: return false
        startActivity(
            Intent(this, ShareActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, link.value)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), // a double tap must not open two menus
        )
        return true
    }

    /** SPEC §8: the user chooses where the log goes; the zip is readable only through this one-time grant. */
    private fun shareLog(zip: File) {
        runCatching {
            send(FileProvider.getUriForFile(this, "$packageName.files", zip), "application/zip", R.string.share_log_title)
        }.onFailure { app.log.error("MainActivity", "log share failed", it) }
    }

    /** Lets the user pick an app, which may then read this one file. */
    private fun send(uri: Uri, type: String, @StringRes title: Int) {
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri) // carries the grant through the chooser
        startActivity(Intent.createChooser(send, getString(title)))
    }
}

@Composable
private fun TopBar(onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(UiR.drawable.nyxel_mark), contentDescription = null, Modifier.size(28.dp), tint = NyxelColors.TextMuted)
        BilingualText(
            stringResource(R.string.app_name), stringResource(R.string.app_name_en),
            Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, MaterialTheme.typography.titleLarge,
        )
        val cd = stringResource(R.string.open_settings_cd)
        TextButton(onSettings, Modifier.heightIn(min = 48.dp).semantics { contentDescription = cd }) {
            Text(stringResource(R.string.open_settings), color = NyxelColors.TextMuted)
        }
    }
}
