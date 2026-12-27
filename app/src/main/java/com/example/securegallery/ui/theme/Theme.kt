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

// Soft neutral slate-grey dark palette (not harsh pure black)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF7DD3FC),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF2E3C4A),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF9AA3AF),
    background = Color(0xFF1E2024),
    surface = Color(0xFF26292E),
    surfaceVariant = Color(0xFF32363D),
    onBackground = Color(0xFFE8EAED),
    onSurface = Color(0xFFE8EAED),
    onSurfaceVariant = Color(0xFFB5BCC4),
    inverseSurface = Color(0xFFE8EAED),
    inverseOnSurface = Color(0xFF1E2024)
)

// Soft neutral light-grey palette (not harsh pure white)
private val LightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBF5),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF5A6472),
    background = Color(0xFFECEEF1),
    surface = Color(0xFFF5F6F8),
    surfaceVariant = Color(0xFFE2E5EA),
    onBackground = Color(0xFF1F242B),
    onSurface = Color(0xFF1F242B),
    onSurfaceVariant = Color(0xFF535B66),
    inverseSurface = Color(0xFF26292E),
    inverseOnSurface = Color(0xFFF5F6F8)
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
