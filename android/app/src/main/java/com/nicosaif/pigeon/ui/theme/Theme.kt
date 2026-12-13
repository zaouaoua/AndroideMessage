package com.nicosaif.pigeon.ui.theme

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

private val PigeonBlue = Color(0xFF3A5BA0)
private val PigeonBlueLight = Color(0xFFB1C5FF)
private val PigeonSlate = Color(0xFF5A5F71)
private val PigeonTeal = Color(0xFF3D6A64)

private val LightColors = lightColorScheme(
    primary = PigeonBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E2FF),
    onPrimaryContainer = Color(0xFF001944),
    secondary = PigeonSlate,
    tertiary = PigeonTeal,
)

private val DarkColors = darkColorScheme(
    primary = PigeonBlueLight,
    onPrimary = Color(0xFF002C6F),
    primaryContainer = Color(0xFF214287),
    onPrimaryContainer = Color(0xFFD9E2FF),
    secondary = Color(0xFFC2C6DC),
    tertiary = Color(0xFFA2D0C8),
)

/** Thème Material 3 clair/sombre, avec les couleurs dynamiques d'Android 12 et plus. */
@Composable
fun PigeonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
