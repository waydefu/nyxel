package io.github.waydefu.nyxel

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.waydefu.nyxel.feature.settings.EngineSection
import io.github.waydefu.nyxel.feature.settings.EngineViewModel
import io.github.waydefu.nyxel.ui.NyxelTheme

class MainActivity : ComponentActivity() {
    private val engineVm: EngineViewModel by viewModels {
        viewModelFactory { initializer { EngineViewModel((application as NyxelApp).graph.engine) } }
    }

    // Download progress and results are notifications (SPEC §6); without the grant downloads still run, silently.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            NyxelTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // shortcut: phase-1 spike shows only the engine section; the library screen replaces this.
                    val state by engineVm.state.collectAsStateWithLifecycle()
                    EngineSection(state, onUpdate = engineVm::update, modifier = Modifier.safeDrawingPadding())
                }
            }
        }
    }
}
