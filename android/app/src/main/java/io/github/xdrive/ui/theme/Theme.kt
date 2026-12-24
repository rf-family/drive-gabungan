package io.github.xdrive.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object XDriveColors {
    val Accent1 = Color(0xFF6D7CFF)
    val Accent2 = Color(0xFF35C7FF)
    val Error = Color(0xFFFF6B7A)

    val DarkBg = Color(0xFF0B0D12)
    val DarkSurface = Color(0xFF14171F)
    val DarkSurface2 = Color(0xFF1B1F2A)
    val DarkText = Color(0xFFEEF0F6)
    val DarkMuted = Color(0xFF8B91A3)
    val DarkOutline = Color(0x17FFFFFF)

    val LightBg = Color(0xFFF3F5FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurface2 = Color(0xFFEEF1F8)
    val LightText = Color(0xFF141824)
    val LightMuted = Color(0xFF6A7186)
    val LightOutline = Color(0x1A0A1432)
}

private val DarkScheme = darkColorScheme(
    primary = XDriveColors.Accent1,
    secondary = XDriveColors.Accent2,
    background = XDriveColors.DarkBg,
    surface = XDriveColors.DarkSurface,
    surfaceVariant = XDriveColors.DarkSurface2,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = XDriveColors.DarkText,
    onSurface = XDriveColors.DarkText,
    onSurfaceVariant = XDriveColors.DarkMuted,
    outline = XDriveColors.DarkOutline,
    error = XDriveColors.Error
)

private val LightScheme = lightColorScheme(
    primary = XDriveColors.Accent1,
    secondary = XDriveColors.Accent2,
    background = XDriveColors.LightBg,
    surface = XDriveColors.LightSurface,
    surfaceVariant = XDriveColors.LightSurface2,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = XDriveColors.LightText,
    onSurface = XDriveColors.LightText,
    onSurfaceVariant = XDriveColors.LightMuted,
    outline = XDriveColors.LightOutline,
    error = XDriveColors.Error
)

@Composable
fun XDriveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        content = content
    )
}
