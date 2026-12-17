package com.example.deckbridge.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = DbTeal,
    onPrimary = Color.White,
    secondary = DbSlateMuted,
    tertiary = Pink80,
    background = DbSurfaceDark,
    surface = DbSurfaceDark,
    surfaceVariant = DbSlate,
    onBackground = Color(0xFFE2E8F0),
    onSurface = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF94A3B8),
)

private val LightColorScheme = lightColorScheme(
    primary = DbTeal,
    onPrimary = Color.White,
    secondary = DbSlateMuted,
    tertiary = Pink40,
    background = DbSurfaceLight,
    surface = Color.White,
    surfaceVariant = Color(0xFFE2E8F0),
    onBackground = DbSlate,
    onSurface = DbSlate,
    onSurfaceVariant = DbSlateMuted,
)

private val DarkSettings = DarkColorScheme.copy(primary = Color(0xFF5EEAD4), onPrimary = Color(0xFF042F2E))
private val LightSettings = LightColorScheme.copy(onSurfaceVariant = Color(0xFF475569))

@Composable
internal fun SettingsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkSettings else LightSettings, content = content)
}

@Composable
fun DeckBridgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** Disabled by default so the product palette stays consistent on branded builds. */
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}