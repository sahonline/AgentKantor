package com.agentkantor.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Tema pastel 2D AgentKantor v1 (fitur-v1.md §2, §6 butir 10).
 * Warna pastel hanya untuk permukaan/aksen; teks memakai warna gelap
 * (mode terang) atau terang (mode gelap) agar kontras tetap terbaca.
 * Identitas visual final masih keputusan terbuka §10 butir 6 untuk Akun 1.
 */
private val PastelLight = lightColorScheme(
    primary = Color(0xFF2F6F6A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEAE4),
    onPrimaryContainer = Color(0xFF123B37),
    secondary = Color(0xFF8A5A2B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE3C5),
    onSecondaryContainer = Color(0xFF4A2E12),
    tertiary = Color(0xFF5B5FA6),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDEDEF5),
    onTertiaryContainer = Color(0xFF2B2D5C),
    background = Color(0xFFFFF8EF),
    onBackground = Color(0xFF2B2118),
    surface = Color(0xFFFFFCF7),
    onSurface = Color(0xFF2B2118),
    surfaceVariant = Color(0xFFF3E7D8),
    onSurfaceVariant = Color(0xFF57493A),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF5F1410),
    outline = Color(0xFF8A7A68),
)

private val PastelDark = darkColorScheme(
    primary = Color(0xFF8FD8CC),
    onPrimary = Color(0xFF0B3531),
    primaryContainer = Color(0xFF1E4F4A),
    onPrimaryContainer = Color(0xFFCDEAE4),
    secondary = Color(0xFFF2C894),
    onSecondary = Color(0xFF4A2E12),
    secondaryContainer = Color(0xFF5C3D1E),
    onSecondaryContainer = Color(0xFFFBE3C5),
    tertiary = Color(0xFFB9BBE8),
    onTertiary = Color(0xFF2B2D5C),
    tertiaryContainer = Color(0xFF3D3F73),
    onTertiaryContainer = Color(0xFFDEDEF5),
    background = Color(0xFF1D1917),
    onBackground = Color(0xFFF3E9DC),
    surface = Color(0xFF28211D),
    onSurface = Color(0xFFF3E9DC),
    surfaceVariant = Color(0xFF3A312B),
    onSurfaceVariant = Color(0xFFD8C7B2),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF5F1410),
    errorContainer = Color(0xFF6E1B16),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFFA08D78),
)

@Composable
fun AgentKantorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) PastelDark else PastelLight,
        content = content,
    )
}
