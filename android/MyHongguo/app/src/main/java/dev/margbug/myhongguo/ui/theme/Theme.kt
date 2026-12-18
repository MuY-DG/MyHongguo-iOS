package dev.margbug.myhongguo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object MuYbabyColors {
    val Coral = Color(0xFFCF2E1F)
    val Warm = Color(0xFFFF4D3D)
    val AccentOrange = Color(0xFFFA8026)
    val Violet = Color(0xFFBA9EFF)
    val Mint = Color(0xFF05BFA3)
    val PortraitBackdrop = Color(0xFF171A1B)
    val LightSurface = Color(0xFFFAF7F5)
}

private val DarkColors = darkColorScheme(
    primary = MuYbabyColors.Warm,
    onPrimary = Color.White,
    secondary = MuYbabyColors.Violet,
    tertiary = MuYbabyColors.Mint,
    background = Color(0xFF0B0C0E),
    surface = Color(0xFF14161A),
    surfaceVariant = Color(0xFF20232A),
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFB4B9C4),
)

private val LightColors = lightColorScheme(
    primary = MuYbabyColors.Coral,
    onPrimary = Color.White,
    secondary = MuYbabyColors.Violet,
    tertiary = MuYbabyColors.Mint,
    background = MuYbabyColors.LightSurface,
    surface = Color.White,
    surfaceVariant = Color(0xFFF1ECE8),
    onBackground = Color(0xFF1A1A1D),
    onSurface = Color(0xFF1A1A1D),
    onSurfaceVariant = Color(0xFF666670),
)

@Composable
fun MuYbabyTheme(
    appearance: String = "system",
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
