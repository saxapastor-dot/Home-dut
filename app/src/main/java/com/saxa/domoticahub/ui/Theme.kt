package com.saxa.domoticahub.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Background = Color(0xFF0A0A0D)
val Surface = Color(0xFF121216)
val Neon = Color(0xFF00FF88)
val Fuchsia = Color(0xFFFF2E93)
val Violet = Color(0xFF8B5CF6)
val TextMuted = Color(0xFF9A9AA8)

private val colors = darkColorScheme(
    primary = Neon,
    onPrimary = Color.Black,
    secondary = Fuchsia,
    onSecondary = Color.White,
    tertiary = Violet,
    background = Background,
    onBackground = Color.White,
    surface = Surface,
    onSurface = Color.White,
    onSurfaceVariant = TextMuted,
    surfaceVariant = Color(0xFF1C1C23),
    surfaceContainer = Surface,
    surfaceContainerLow = Surface,
    surfaceContainerHigh = Color(0xFF18181E),
    surfaceContainerHighest = Color(0xFF1F1F27),
    secondaryContainer = Color(0xFF173D2C),
    onSecondaryContainer = Neon
)

@Composable
fun HubTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
