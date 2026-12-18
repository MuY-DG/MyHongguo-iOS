package dev.margbug.myhongguo.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

object MuYbabyColors {
    val Coral = Color(0xFFCF2E1F)
    val Warm = Color(0xFFFF4D3D)
    val AccentOrange = Color(0xFFFA8026)
    val FlameAmber = Color(0xFFFFAD5C)
    val FlameScore = Color(0xFFED6E29)
    val Violet = Color(0xFFBA9EFF)
    val Mint = Color(0xFF05BFA3)
    val MintLight = Color(0xFF57EDD1)
    val MintInk = Color(0xFF008773)
    val UpcomingIndigo = Color(0xE65C6BD9)
    val PortraitBackdrop = Color(0xFF171A1B)
    val DarkPage = Color(0xFF141416)
    val DarkCanvas = Color(0xFF0A0A0C)
    val LightPage = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFFAF7F5)
    val LightGroupBg = Color(0xFFF3F4F7)

    // Warm peach active filter chip (exact match to iOS BrowseView/RankingsView/LibraryView)
    val ActiveChipFillLight = Color(0xFFFFF0E6)
    val ActiveChipInkLight = Color(0xFFE05929)
    val ActiveChipFillDark = Coral.copy(alpha = 0.24f)
    val ActiveChipInkDark = Warm

    // Subtle amber rank tag chip (exact match to iOS RankingsView)
    val RankTagFillLight = Color(0xFFFAF2E8)
    val RankTagInkLight = Color(0xFFA17040)
    val RankTagFillDark = Color(0x14FFFFFF)
    val RankTagInkDark = Color(0xFFEBC79E)
}

val LocalIsDarkTheme = compositionLocalOf { false }

private val DarkColors = darkColorScheme(
    primary = MuYbabyColors.Warm,
    onPrimary = Color.White,
    secondary = MuYbabyColors.Violet,
    tertiary = MuYbabyColors.Mint,
    background = MuYbabyColors.DarkCanvas,
    surface = MuYbabyColors.DarkPage,
    surfaceVariant = Color(0xFF1E2026),
    onBackground = Color(0xFFF5F6F8),
    onSurface = Color(0xFFF5F6F8),
    onSurfaceVariant = Color(0xFF9498A3),
    outline = Color(0xFF2B2E36),
    outlineVariant = Color(0x1AFFFFFF),
)

private val LightColors = lightColorScheme(
    primary = MuYbabyColors.Coral,
    onPrimary = Color.White,
    secondary = MuYbabyColors.Violet,
    tertiary = MuYbabyColors.Mint,
    background = MuYbabyColors.LightSurface,
    surface = Color.White,
    surfaceVariant = Color(0xFFF2F2F5),
    onBackground = Color(0xFF16171A),
    onSurface = Color(0xFF16171A),
    onSurfaceVariant = Color(0xFF737680),
    outline = Color(0xFFDCDDE3),
    outlineVariant = Color(0x12000000),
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
    CompositionLocalProvider(LocalIsDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            content = content,
        )
    }
}

/**
 * Dynamically keeps Android status bar and navigation bar icon contrast crisp
 * across dark video surfaces (Home/Player) and light/dark UI screens.
 */
@Composable
fun SystemBarStyleEffect(darkSurface: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkSurface
            controller.isAppearanceLightNavigationBars = !darkSurface
        }
    }
}
