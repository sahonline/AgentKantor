package com.agentkantor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.agentkantor.agent.AgentId
import com.agentkantor.agent.AgentResult
import com.agentkantor.agent.AgentStatus
import com.agentkantor.agent.OverallStatus
import com.agentkantor.agent.TaskMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun TaskMode.label(): String = when (this) {
    TaskMode.RISET -> "Riset"
    TaskMode.CODING -> "Coding"
    TaskMode.KONTEN -> "Konten"
}

fun TaskMode.placeholder(): String = when (this) {
    TaskMode.RISET ->
        "Contoh: Bandingkan kelebihan dan kekurangan API langsung dibanding server perantara, lalu beri rekomendasi."
    TaskMode.CODING ->
        "Contoh: Buat fungsi Kotlin untuk memvalidasi API key dan memetakan pesan error ke Bahasa Indonesia."
    TaskMode.KONTEN ->
        "Contoh: Buat naskah Shorts 45 detik, gaya santai, hook 3 detik pertama dan CTA di akhir."
}

fun AgentId.label(): String = when (this) {
    AgentId.KOORDINATOR -> "Koordinator"
    AgentId.PERISET -> "Periset"
    AgentId.PENULIS_CODING -> "Penulis / Coding"
    AgentId.REVIEWER -> "Reviewer"
    AgentId.PERANGKUM -> "Perangkum"
}

fun AgentId.tugasSingkat(): String = when (this) {
    AgentId.KOORDINATOR -> "Membuat brief, tujuan, dan rencana kerja"
    AgentId.PERISET -> "Menyusun konteks, asumsi, dan risiko"
    AgentId.PENULIS_CODING -> "Membuat draf utama"
    AgentId.REVIEWER -> "Memeriksa draf dan memberi koreksi"
    AgentId.PERANGKUM -> "Membuat hasil akhir siap pakai"
}

fun AgentStatus.label(): String = when (this) {
    AgentStatus.MENUNGGU -> "Menunggu"
    AgentStatus.BERJALAN -> "Berjalan"
    AgentStatus.SELESAI -> "Selesai"
    AgentStatus.GAGAL -> "Gagal"
    AgentStatus.DILEWATI -> "Dilewati"
}

fun OverallStatus.label(): String = when (this) {
    OverallStatus.BERJALAN -> "Berjalan"
    OverallStatus.SELESAI -> "Selesai"
    OverallStatus.GAGAL -> "Gagal"
    OverallStatus.DIBATALKAN -> "Dibatalkan"
}

private fun AgentStatus.icon(): ImageVector = when (this) {
    AgentStatus.MENUNGGU -> Icons.Filled.HourglassEmpty
    AgentStatus.BERJALAN -> Icons.Filled.PlayCircle
    AgentStatus.SELESAI -> Icons.Filled.CheckCircle
    AgentStatus.GAGAL -> Icons.Filled.Error
    AgentStatus.DILEWATI -> Icons.Filled.SkipNext
}

/** Status selalu teks + ikon, tidak hanya warna (fitur-v1 §6 butir 10). */
@Composable
fun StatusChip(status: AgentStatus) {
    val colors = when (status) {
        AgentStatus.SELESAI -> MaterialTheme.colorScheme.primaryContainer to
            MaterialTheme.colorScheme.onPrimaryContainer
        AgentStatus.GAGAL -> MaterialTheme.colorScheme.errorContainer to
            MaterialTheme.colorScheme.onErrorContainer
        AgentStatus.BERJALAN -> MaterialTheme.colorScheme.secondaryContainer to
            MaterialTheme.colorScheme.onSecondaryContainer
        AgentStatus.DILEWATI -> MaterialTheme.colorScheme.tertiaryContainer to
            MaterialTheme.colorScheme.onTertiaryContainer
        AgentStatus.MENUNGGU -> MaterialTheme.colorScheme.surfaceVariant to
            MaterialTheme.colorScheme.onSurfaceVariant
    }
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(status.label()) },
        leadingIcon = {
            if (status == AgentStatus.BERJALAN) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.second,
                )
            } else {
                Icon(
                    status.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        },
        colors = AssistChipDefaults.assistChipColors(
            disabledContainerColor = colors.first,
            disabledLabelColor = colors.second,
            disabledLeadingIconContentColor = colors.second,
        ),
        border = null,
    )
}

@Composable
fun AgentCard(
    index: Int,
    result: AgentResult,
    isRunning: Boolean,
    onRetry: (AgentId) -> Unit,
    onSkip: (AgentId) -> Unit,
) {
    var expanded by rememberSaveable(result.agent, result.status) {
        mutableStateOf(false)
    }
    val output = result.displayText()
    val canExpand = !output.isNullOrBlank() || !result.pesanErrorAman.isNullOrBlank()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${index + 1}. ${result.agent.label()}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = result.agent.tugasSingkat(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusChip(result.status)
            }

            val meta = buildList {
                if (result.jumlahPercobaan > 0) {
                    add("Percobaan: ${result.jumlahPercobaan}")
                }
                val duration = durationText(result.waktuMulai, result.waktuSelesai)
                if (duration != null) add("Durasi: $duration")
                if (result.tokenInput != null || result.tokenOutput != null) {
                    add(
                        "Token: masuk ${result.tokenInput ?: "-"}, " +
                            "keluar ${result.tokenOutput ?: "-"}",
                    )
                }
            }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = meta.joinToString("  •  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (result.status == AgentStatus.GAGAL &&
                !result.pesanErrorAman.isNullOrBlank()
            ) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = result.pesanErrorAman,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { onRetry(result.agent) },
                        enabled = !isRunning,
                    ) { Text("Ulangi agent ini") }
                    if (result.agent == AgentId.PERISET ||
                        result.agent == AgentId.REVIEWER
                    ) {
                        TextButton(
                            onClick = { onSkip(result.agent) },
                            enabled = !isRunning,
                        ) { Text("Lanjut tanpa agent ini") }
                    }
                }
            }

            if (!result.catatan.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = result.catatan,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (canExpand) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Sembunyikan output" else "Lihat output")
                }
                if (expanded && !output.isNullOrBlank()) {
                    MarkdownText(output)
                }
            }
        }
    }
}

/**
 * Renderer Markdown sederhana untuk kerangka v1: judul, bullet, dan
 * **tebal**. Bukan parser Markdown lengkap; hasil Copy tetap Markdown asli.
 */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var inCodeBlock = false
        markdown.lines().forEach { rawLine ->
            val line = rawLine.trimEnd()
            when {
                line.startsWith("```") -> inCodeBlock = !inCodeBlock
                inCodeBlock -> Text(
                    text = line.ifBlank { " " },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                line.startsWith("### ") -> Text(
                    text = inlineBold(line.removePrefix("### ")),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                line.startsWith("## ") -> Text(
                    text = inlineBold(line.removePrefix("## ")),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                line.startsWith("# ") -> Text(
                    text = inlineBold(line.removePrefix("# ")),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                line.startsWith("- ") || line.startsWith("* ") -> Row {
                    Text("•  ")
                    Text(
                        text = inlineBold(line.drop(2)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                line.isBlank() -> Spacer(Modifier.height(4.dp))
                else -> Text(
                    text = inlineBold(line),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private fun inlineBold(text: String): AnnotatedString = buildAnnotatedString {
    val parts = text.split("**")
    parts.forEachIndexed { index, part ->
        if (index % 2 == 1) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
        } else {
            append(part)
        }
    }
}

fun formatDateTime(epochMillis: Long): String =
    SimpleDateFormat("d MMM yyyy, HH:mm", Locale("id", "ID"))
        .format(Date(epochMillis))

private fun durationText(start: Long?, end: Long?): String? {
    if (start == null || end == null || end < start) return null
    val seconds = (end - start) / 1000
    return if (seconds < 60) "$seconds detik" else "${seconds / 60} mnt ${seconds % 60} dtk"
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
fun InfoBanner(text: String, container: Color, content: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = content,
        )
    }
}
