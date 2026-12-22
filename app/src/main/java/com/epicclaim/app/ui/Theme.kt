package com.epicclaim.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val EpicDarkColors = darkColorScheme(
    primary = Color(0xFF3EA6FF),
    onPrimary = Color(0xFF00243E),
    primaryContainer = Color(0xFF134B7A),
    onPrimaryContainer = Color(0xFFD6EAFF),
    secondary = Color(0xFF4CD99B),
    onSecondary = Color(0xFF003823),
    secondaryContainer = Color(0xFF124D35),
    onSecondaryContainer = Color(0xFFB9F6D8),
    tertiary = Color(0xFFFFB74D),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF151B23),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1E2631),
    onSurfaceVariant = Color(0xFFA7B4C4),
    error = Color(0xFFFF6B6B),
    errorContainer = Color(0xFF5A1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF303B4A)
)

@Composable
fun EpicClaimTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EpicDarkColors,
        content = content
    )
}
