package com.waeasysticker.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val WhatsAppGreen = Color(0xFF25D366)
val WhatsAppTeal = Color(0xFF128C7E)
val WhatsAppDarkTeal = Color(0xFF075E54)
val GlowCyan = Color(0xFF34E89E)

private val DarkColors = darkColorScheme(
    primary = WhatsAppGreen,
    onPrimary = Color(0xFF003919),
    primaryContainer = WhatsAppDarkTeal,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF5EEAD4),
    onSecondary = Color(0xFF003731),
    background = Color(0xFF0B141A),
    surface = Color(0xFF111B21),
    surfaceVariant = Color(0xFF1F2C34),
    onBackground = Color(0xFFE9EDEF),
    onSurface = Color(0xFFE9EDEF),
    onSurfaceVariant = Color(0xFFAEBAC1)
)

private val LightColors = lightColorScheme(
    primary = WhatsAppTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = WhatsAppDarkTeal,
    secondary = WhatsAppGreen,
    onSecondary = Color(0xFF003919),
    background = Color(0xFFF6F9F8),
    surface = Color.White,
    surfaceVariant = Color(0xFFE9F2EF),
    onBackground = Color(0xFF111B21),
    onSurface = Color(0xFF111B21),
    onSurfaceVariant = Color(0xFF54656F)
)

@Composable
fun WAEasyStickerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
