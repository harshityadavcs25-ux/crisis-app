package app.crisis.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE63946),
    onPrimary = Color(0xFF1A0608),
    primaryContainer = Color(0xFF7A1D27),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFF7AC4FF),
    onSecondary = Color(0xFF003355),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF121821),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1B2330),
    onSurfaceVariant = Color(0xFFB7C2CC),
    outline = Color(0xFF394150),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF1A0000),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB42432),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD6),
    onPrimaryContainer = Color(0xFF410005),
    secondary = Color(0xFF005FAA),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F9FB),
    onBackground = Color(0xFF0B0F14),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B0F14),
    surfaceVariant = Color(0xFFEAEEF2),
    onSurfaceVariant = Color(0xFF42505E),
    outline = Color(0xFFB7C2CC),
)

@Composable
fun CrisisTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = MaterialTheme.typography,
        content = content,
    )
}
