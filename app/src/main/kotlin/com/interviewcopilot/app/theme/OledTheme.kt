package com.interviewcopilot.app.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OledColorScheme = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color.Black,
    secondary = Color(0xFF38BDF8),
    onSecondary = Color.Black,
    tertiary = Color(0xFFF59E0B),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF050505),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF1F2937)
)

@Composable
fun InterviewCopilotOledTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OledColorScheme,
        content = content
    )
}
