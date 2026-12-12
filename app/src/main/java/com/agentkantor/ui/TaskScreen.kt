package com.agentkantor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agentkantor.agent.AgentId
import com.agentkantor.agent.AgentStatus
import com.agentkantor.agent.GeminiLimits
import com.agentkantor.agent.OverallStatus
import com.agentkantor.agent.TaskMode

/** Halaman Tugas (fitur-v1.md §3.1 dan alur §4.2–§4.3). */
@Composable
fun TaskScreen(
    state: AgentKantorUiState,
    actions: AgentKantorActions,
    onOpenSettings: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copied by rememberSaveable { mutableStateOf(false) }
    val run = state.currentRun
    val finalMarkdown = run.hasilAkhirMarkdown
    val draftMarkdown = run.resultFor(AgentId.PENULIS_CODING)?.outputMarkdown
    val showDraftAsTemporary = finalMarkdown.isNullOrBlank() &&
        !draftMarkdown.isNullOrBlank() &&
        run.statusKeseluruhan == OverallStatus.GAGAL
    val copyableResult = finalMarkdown ?: if (showDraftAsTemporary) draftMarkdown else null

    LaunchedEffect(Unit) { actions.onRefreshSettings() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "AgentKantor",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Satu tugas dikerjakan 5 agent berurutan sampai jadi hasil akhir.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.mode == mode,
                    onClick = { actions.onModeChange(mode) },
                    enabled = !state.isRunning,
                    label = { Text(mode.label()) },
                )
            }
        }

        OutlinedTextField(
            value = state.taskText,
            onValueChange = actions.onTaskTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp),
            enabled = !state.isRunning,
            label = { Text("Tugas") },
            placeholder = { Text(state.mode.placeholder()) },
            supportingText = {
                Text(
                    text = if (state.taskTooLong) {
                        "${state.taskText.length} / ${GeminiLimits.MAX_TASK_CHARS} karakter — " +
                            "terlalu panjang, persingkat atau bagi tugasnya."
                    } else {
                        "${state.taskText.length} / ${GeminiLimits.MAX_TASK_CHARS} karakter"
                    },
                    color = if (state.taskTooLong) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            },
            isError = state.taskTooLong,
            minLines = 5,
        )

        if (!state.hasApiKey) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Isi API key Gemini di Pengaturan untuk mulai.",
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    TextButton(onClick = onOpenSettings) {
                        Text("Buka Pengaturan")
                    }
                }
            }
        }

        Button(
            onClick = {
                copied = false
                if (!state.hasApiKey) onOpenSettings() else actions.onRun()
            },
            enabled = state.canRun,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.isRunning) "Agent sedang berjalan…" else "Jalankan 5 Agent")
        }

        if (state.isRunning) {
            OutlinedButton(
                onClick = actions.onCancel,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Batalkan")
            }
        }

        SectionTitle("Proses agent")
        AgentId.PIPELINE_ORDER.forEachIndexed { index, agentId ->
            val result = run.resultFor(agentId)
            if (result != null) {
                AgentCard(
                    index = index,
                    result = result,
                    isRunning = state.isRunning,
                    onRetry = actions.onRetryAgent,
                    onSkip = actions.onSkipAgent,
                )
            }
        }

        if (run.labelHasil.isNotEmpty()) {
            InfoBanner(
                text = run.labelHasil.joinToString(separator = " • "),
                container = MaterialTheme.colorScheme.tertiaryContainer,
                content = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }

        if (!copyableResult.isNullOrBlank()) {
            SectionTitle(
                if (showDraftAsTemporary) {
                    "Hasil sementara (draf Penulis / Coding)"
                } else {
                    "Hasil akhir"
                },
            )
            if (showDraftAsTemporary) {
                Text(
                    text = "Perangkum belum berhasil. Draf ini tetap bisa di-copy, " +
                        "atau ulangi Perangkum di kartu agent di atas.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                MarkdownText(
                    markdown = copyableResult,
                    modifier = Modifier.padding(16.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(copyableResult))
                        copied = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (copied) "Hasil disalin" else "Copy Hasil")
                }
                OutlinedButton(
                    onClick = {
                        copied = false
                        actions.onNewTask()
                    },
                    enabled = !state.isRunning,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Tugas Baru")
                }
            }
        } else if (run.isFinished() &&
            run.statusKeseluruhan != OverallStatus.SELESAI
        ) {
            val failed = run.daftarHasilAgent
                .firstOrNull { it.status == AgentStatus.GAGAL }
            InfoBanner(
                text = failed?.pesanErrorAman
                    ?: "Tugas belum selesai. Ulangi agent yang gagal atau buat tugas baru.",
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer,
            )
            OutlinedButton(
                onClick = actions.onNewTask,
                enabled = !state.isRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Tugas Baru")
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}
