package io.github.waydefu.nyxel.feature.share

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.viewmodel.initializer
import io.github.waydefu.nyxel.ui.NyxelTheme

/** The system share target (ACTION_SEND, text/plain). Translucent: only the bottom sheet is visible. */
class ShareActivity : ComponentActivity() {
    private val vm: ShareViewModel by viewModels {
        viewModelFactory {
            initializer { ShareViewModel(application as ShareDependencies, sharedText(intent)) }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NyxelTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(state) {
                    if (state == ShareUiState.Enqueued) {
                        // Notifications may be off, and the app the user shared from covers everything else.
                        Toast.makeText(applicationContext, R.string.share_enqueued, Toast.LENGTH_SHORT).show()
                    }
                    if (state == ShareUiState.Enqueued || state == ShareUiState.Done) finish()
                }
                // Straight to full height: half open would hide formats that SPEC §3 wants listed at once.
                ModalBottomSheet(onDismissRequest = { finish() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                    FormatSheet(
                        state, onPick = vm::pick, onDownloadAgain = vm::downloadAgain, onRetry = vm::retry, onCancel = vm::cancel,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        thumbnail = (application as ShareDependencies).thumbnails::fromUrl,
                    )
                }
            }
        }
    }

    private fun sharedText(i: Intent): String =
        if (i.action != Intent.ACTION_SEND) "" else
            i.getStringExtra(Intent.EXTRA_TEXT) ?: i.getStringExtra(Intent.EXTRA_SUBJECT) ?: ""
}
