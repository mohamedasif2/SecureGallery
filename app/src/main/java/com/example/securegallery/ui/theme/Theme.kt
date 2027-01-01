package com.example.securegallery.ui.theme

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

// Google Photos–inspired soft slate-grey dark palette (comfortable, modern, not harsh black)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF284777),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFC4C7C5),
    onSecondary = Color(0xFF2E3135),
    secondaryContainer = Color(0xFF33363C),
    onSecondaryContainer = Color(0xFFE3E3E3),
    background = Color(0xFF1E1F22),
    surface = Color(0xFF23252A),
    surfaceContainer = Color(0xFF282A2F),
    surfaceContainerHigh = Color(0xFF2E3137),
    surfaceContainerLow = Color(0xFF212328),
    surfaceVariant = Color(0xFF32353B),
    onBackground = Color(0xFFE3E3E3),
    onSurface = Color(0xFFE3E3E3),
    onSurfaceVariant = Color(0xFFB5BBC2),
    outlineVariant = Color(0xFF3C4047),
    inverseSurface = Color(0xFFE3E3E3),
    inverseOnSurface = Color(0xFF1E1F22)
)

// Google Photos–inspired soft airy light-grey palette
private val LightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF5F6368),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E7EE),
    onSecondaryContainer = Color(0xFF1F242B),
    background = Color(0xFFF2F4F7),
    surface = Color(0xFFF6F8FA),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECEFF3),
    surfaceContainerLow = Color(0xFFF4F6F9),
    surfaceVariant = Color(0xFFE3E7ED),
    onBackground = Color(0xFF1F242B),
    onSurface = Color(0xFF1F242B),
    onSurfaceVariant = Color(0xFF535B66),
    outlineVariant = Color(0xFFD5DAE1),
    inverseSurface = Color(0xFF282A2F),
    inverseOnSurface = Color(0xFFF2F4F7)
)

@Composable
fun SecureGalleryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
