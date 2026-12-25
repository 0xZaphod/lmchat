package dev.lmchat.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColors = darkColorScheme(
    primary = LMPrimary,
    onPrimary = LMOnPrimary,
    primaryContainer = LMPrimaryContainer,
    onPrimaryContainer = LMOnPrimaryContainer,
    secondary = LMSecondary,
    onSecondary = LMOnSecondary,
    secondaryContainer = LMSecondaryContainer,
    onSecondaryContainer = LMOnSecondaryContainer,
    background = LMBackground,
    onBackground = LMOnSurface,
    surface = LMSurface,
    onSurface = LMOnSurface,
    surfaceVariant = LMSurfaceVariant,
    onSurfaceVariant = LMOnSurfaceVariant,
    // Keep M3 cards, menus, sheets, and dialogs in our blue-dark family rather than default purple-grey.
    surfaceContainerLowest = Color(0xFF0D1015),
    surfaceContainerLow = Color(0xFF151A22),
    surfaceContainer = Color(0xFF1A202A),
    surfaceContainerHigh = Color(0xFF202834),
    surfaceContainerHighest = Color(0xFF283140),
    outline = LMOutline,
    outlineVariant = LMOutlineVariant,
    error = LMError,
    onError = LMOnError,
    inverseSurface = LMOnSurface,
    inverseOnSurface = LMBackground,
    inversePrimary = LMPrimaryContainer,
)

/** The app is intentionally always-dark (user preference). */
@Composable
fun LMChatTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = DarkColors,
        typography = Typography,
        content = content,
    )
}
