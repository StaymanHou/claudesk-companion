package com.claudesk.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Dark only: no light scheme and no isSystemInDarkTheme() branching (CLAUDE.md, matching Claudesk).
private val CompanionColors =
    darkColorScheme(
        primary = Color(0xFFE8E6E3),
        onPrimary = Color(0xFF1C1B1F),
        secondary = Color(0xFFD9534F),
        background = Color(0xFF121214),
        onBackground = Color(0xFFE8E6E3),
        surface = Color(0xFF121214),
        onSurface = Color(0xFFE8E6E3),
        surfaceVariant = Color(0xFF26262B),
        onSurfaceVariant = Color(0xFFB8B6B3),
    )

@Composable
fun CompanionTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = CompanionColors, content = content)
}
