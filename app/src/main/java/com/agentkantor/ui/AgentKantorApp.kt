package com.agentkantor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

enum class AppTab(val label: String, val icon: ImageVector) {
    TUGAS("Tugas", Icons.Filled.Assignment),
    RIWAYAT("Riwayat", Icons.Filled.History),
    AKUN("Akun", Icons.Filled.Groups),
    PENGATURAN("Pengaturan", Icons.Filled.Settings),
}

/**
 * Kerangka aplikasi: navigasi bawah 4 halaman (fitur-v1.md §3).
 * Stateless terhadap [state]/[actions] agar preview memakai data dummy
 * tanpa ViewModel, Keystore, atau jaringan.
 */
@Composable
fun AgentKantorApp(
    state: AgentKantorUiState,
    actions: AgentKantorActions,
) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.TUGAS) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        actions.onMessageShown()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                AppTab.TUGAS -> TaskScreen(
                    state = state,
                    actions = actions,
                    onOpenSettings = { selectedTab = AppTab.PENGATURAN },
                )
                AppTab.RIWAYAT -> HistoryScreen(state = state, actions = actions)
                AppTab.AKUN -> AccountScreen()
                AppTab.PENGATURAN -> SettingsScreen(state = state, actions = actions)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AgentKantorAppPreview() {
    AgentKantorTheme {
        AgentKantorApp(
            state = AgentKantorUiState(
                taskText = "Buat naskah Shorts 45 detik tentang aplikasi multi-agent.",
                mode = com.agentkantor.agent.TaskMode.KONTEN,
                currentRun = DummyData.previewRun(),
                isRunning = true,
                hasApiKey = true,
                maskedApiKey = "••••••••1234",
            ),
            actions = AgentKantorActions(),
        )
    }
}
