package com.agentkantor.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.agentkantor.agent.AgentId
import com.agentkantor.agent.BuilderProfilesPlaceholder
import com.agentkantor.agent.GeminiModels
import com.agentkantor.agent.TaskRun

/** Halaman Riwayat (fitur-v1.md §3.2). Data masih dummy + sesi ini. */
@Composable
fun HistoryScreen(state: AgentKantorUiState, actions: AgentKantorActions) {
    val selected = state.selectedHistory
    if (selected != null) {
        HistoryDetail(run = selected, onBack = { actions.onSelectHistory(null) })
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Riwayat",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        InfoBanner(
            text = "Kerangka v1: daftar ini berisi data contoh dan hasil sesi ini. " +
                "Penyimpanan riwayat permanen di perangkat menyusul.",
            container = MaterialTheme.colorScheme.tertiaryContainer,
            content = MaterialTheme.colorScheme.onTertiaryContainer,
        )

        if (state.history.isEmpty()) {
            Text("Belum ada riwayat. Jalankan tugas pertama dari halaman Tugas.")
        } else {
            state.history
                .sortedByDescending { it.waktuMulai }
                .forEach { run ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { actions.onSelectHistory(run.id) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = run.judul.ifBlank { "(Tanpa judul)" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${run.mode.label()}  •  " +
                                    "${formatDateTime(run.waktuMulai)}  •  " +
                                    run.statusKeseluruhan.label(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Model: ${run.modelId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
        }
    }
}

@Composable
private fun HistoryDetail(run: TaskRun, onBack: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by rememberSaveable(run.id) { mutableStateOf(false) }
    val copyable = run.hasilAkhirMarkdown
        ?: run.resultFor(AgentId.PENULIS_CODING)?.outputMarkdown

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("‹ Kembali ke Riwayat") }
        Text(
            text = run.judul.ifBlank { "(Tanpa judul)" },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "${run.mode.label()}  •  ${formatDateTime(run.waktuMulai)}  •  " +
                "${run.statusKeseluruhan.label()}  •  Model: ${run.modelId}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("Tugas asli")
        Text(run.tugasPengguna)

        SectionTitle("Status agent")
        AgentId.PIPELINE_ORDER.forEachIndexed { index, agentId ->
            run.resultFor(agentId)?.let { result ->
                AgentCard(
                    index = index,
                    result = result,
                    isRunning = true,
                    onRetry = {},
                    onSkip = {},
                )
            }
        }

        if (!run.hasilAkhirMarkdown.isNullOrBlank()) {
            SectionTitle("Hasil akhir")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                MarkdownText(
                    markdown = run.hasilAkhirMarkdown,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        if (!copyable.isNullOrBlank()) {
            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(copyable))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (copied) "Hasil disalin" else "Copy Hasil")
            }
        }
    }
}

/** Halaman Pengaturan (fitur-v1.md §3.3). Key tidak pernah ditampilkan utuh. */
@Composable
fun SettingsScreen(state: AgentKantorUiState, actions: AgentKantorActions) {
    var apiKeyInput by rememberSaveable { mutableStateOf("") }
    var showApiKey by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { actions.onRefreshSettings() }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus API key?") },
            text = {
                Text(
                    "API key akan dihapus dari perangkat ini. Riwayat tidak ikut terhapus. " +
                        "Kamu perlu mengisi key lagi untuk menjalankan agent.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        apiKeyInput = ""
                        actions.onClearApiKey()
                    },
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Batal") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Pengaturan",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )

        SectionTitle("API key Gemini")
        Text(
            text = if (state.hasApiKey) {
                "Tersimpan: ${state.maskedApiKey ?: "••••"}"
            } else {
                "Belum ada API key tersimpan."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (state.hasApiKey) "Ganti API key" else "API key Gemini") },
            placeholder = { Text("Tempel API key milikmu di sini") },
            singleLine = true,
            visualTransformation = if (showApiKey) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                TextButton(onClick = { showApiKey = !showApiKey }) {
                    Text(if (showApiKey) "Sembunyi" else "Tampil")
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    actions.onSaveApiKey(apiKeyInput)
                    apiKeyInput = ""
                    showApiKey = false
                },
                enabled = apiKeyInput.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text("Simpan API Key") }
            OutlinedButton(
                onClick = { confirmDelete = true },
                enabled = state.hasApiKey,
                modifier = Modifier.weight(1f),
            ) { Text("Hapus API Key") }
        }
        Text(
            text = "API key diisi sendiri oleh pengguna dan disimpan terenkripsi di " +
                "perangkat ini. Pemakaian mengikuti kuota/biaya akun Gemini pengguna. " +
                "Jangan bagikan API key ke orang lain.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("Model Gemini")
        GeminiModels.OPTIONS.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = state.selectedModelId == option.modelId,
                        onClick = { actions.onSelectModel(option.modelId) },
                        role = Role.RadioButton,
                    )
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = state.selectedModelId == option.modelId,
                    onClick = { actions.onSelectModel(option.modelId) },
                )
                Column(modifier = Modifier.padding(start = 8.dp)) {
                    Text(option.label, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = option.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Button(
            onClick = actions.onTestConnection,
            enabled = state.testConnectionState != TestConnectionState.BERJALAN,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.testConnectionState == TestConnectionState.BERJALAN) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Text("Tes Koneksi")
        }
        state.testConnectionMessage?.let { message ->
            val isSuccess = state.testConnectionState == TestConnectionState.BERHASIL
            val isFailure = state.testConnectionState == TestConnectionState.GAGAL
            InfoBanner(
                text = message,
                container = when {
                    isSuccess -> MaterialTheme.colorScheme.primaryContainer
                    isFailure -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                content = when {
                    isSuccess -> MaterialTheme.colorScheme.onPrimaryContainer
                    isFailure -> MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Halaman Akun (fitur-v1.md §3.4): profil + shortcut saja.
 * Bukan login Muse: tidak ada field password dan tidak ada WebView.
 */
@Composable
fun AccountScreen() {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Akun",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Profil tim pembangun dan shortcut prompt. Halaman ini bukan " +
                "login Muse; login tetap dilakukan sendiri di browser.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InfoBanner(
            text = BuilderProfilesPlaceholder.PLACEHOLDER_NOTICE,
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        feedback?.let { message ->
            InfoBanner(
                text = message,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }

        BuilderProfilesPlaceholder.profiles.forEach { profile ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = profile.role,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    // Email placeholder kosong sengaja tidak ditampilkan
                    // sebagai data sungguhan (§10 butir 1–3).
                    Text(
                        text = if (profile.email.isBlank()) {
                            "Email: belum dikunci Akun 1"
                        } else {
                            "Email: ${profile.email}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Status terakhir: ${profile.statusTerakhir}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                clipboard.setText(
                                    AnnotatedString(profile.promptTemplate),
                                )
                                feedback = "Prompt ${profile.role} disalin. " +
                                    "Tempel prompt itu di Muse di browser."
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Copy Prompt") }
                        OutlinedButton(
                            onClick = {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://muse.ai"),
                                        ),
                                    )
                                } catch (e: ActivityNotFoundException) {
                                    feedback = "Tidak ada browser yang dapat dibuka. " +
                                        "Buka https://muse.ai secara manual."
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Buka Muse") }
                    }
                }
            }
        }
    }
}
