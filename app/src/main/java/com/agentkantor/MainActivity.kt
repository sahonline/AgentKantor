package com.agentkantor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.agentkantor.ui.AgentKantorApp
import com.agentkantor.ui.AgentKantorTheme
import com.agentkantor.ui.AgentKantorViewModel

/**
 * Entry point UI Akun 4. Wiring backend dilakukan di
 * [AgentKantorViewModel]; file ini hanya memasang tema dan kerangka UI.
 * AndroidManifest dan file Gradle belum ada di repo saat kerangka ini
 * dibuat, jadi keduanya perlu disediakan Akun 5/Akun 1 saat integrasi
 * (lihat catatan laporan serah terima).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AgentKantorTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val viewModel: AgentKantorViewModel = viewModel(
                        factory = AgentKantorViewModel.factory(applicationContext),
                    )
                    AgentKantorApp(
                        state = viewModel.uiState,
                        actions = viewModel.actions(),
                    )
                }
            }
        }
    }
}
