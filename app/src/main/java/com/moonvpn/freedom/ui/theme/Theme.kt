package com.moonvpn.freedom.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Purple40,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8DDFF),
    onPrimaryContainer = Color(0xFF211047),
    secondary = PurpleGrey40,
    onSecondary = Color.White,
    onSurface = Color(0xFF1D1B20),
    onSurfaceVariant = Color(0xFF49454F),
    outline = Color(0xFF716B76),
    background = Color(0xFFFFFBFF),
    surface = Color(0xFFFFFBFF)
)

private val DarkColors = darkColorScheme(
    primary = Purple80,
    onPrimary = Color(0xFF2C145F),
    primaryContainer = Color(0xFF43257A),
    onPrimaryContainer = Color(0xFFEBDCFF),
    secondary = PurpleGrey80,
    onSecondary = Color(0xFF332D3C),
    onSurface = Color(0xFFF4EFF7),
    onSurfaceVariant = Color(0xFFD1C9D6),
    outline = Color(0xFFAAA1AF),
    background = DarkBackground,
    surface = DarkSurface
)

@Composable
fun MoonGateTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) {
        DarkColors
    } else {
        LightColors
    }

    MaterialTheme(
        colorScheme = colors,
        typography = Typography
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.background,
            content = content
        )
    }
}
