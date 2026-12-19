package com.kkabi.workcam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WorkCamColors = darkColorScheme(
    primary = Color(0xFF5EEAD4),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF115E59),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFFFCD34D),
    onSecondary = Color(0xFF422C00),
    secondaryContainer = Color(0xFF5B4300),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = Color(0xFF93C5FD),
    onTertiary = Color(0xFF0B2948),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5C0A0A),
    errorContainer = Color(0xFF7A1D18),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1419),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF161C24),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF232B36),
    onSurfaceVariant = Color(0xFFB7C2CF),
    surfaceContainer = Color(0xFF1B222C),
    surfaceContainerHigh = Color(0xFF212A35),
    outline = Color(0xFF3B4654),
    outlineVariant = Color(0xFF2A333F)
)

@Composable
fun WorkCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WorkCamColors,
        typography = Typography(),
        content = content
    )
}
