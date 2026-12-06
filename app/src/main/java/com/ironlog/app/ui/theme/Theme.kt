package com.ironlog.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Orange = Color(0xFFFF7A3D)
private val OrangeDark = Color(0xFFD9602A)

private val LightColors = lightColorScheme(
    primary = OrangeDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3D4),
    onPrimaryContainer = Color(0xFF3A1600),
    secondary = Color(0xFF4A5B78),
    background = Color(0xFFF6F7F9),
    surface = Color.White,
    surfaceVariant = Color(0xFFE8EAEE),
    onSurfaceVariant = Color(0xFF4B515C)
)

private val DarkColors = darkColorScheme(
    primary = Orange,
    onPrimary = Color(0xFF2B0F00),
    primaryContainer = Color(0xFF5C2A0C),
    onPrimaryContainer = Color(0xFFFFE3D4),
    secondary = Color(0xFF9FB0CC),
    background = Color(0xFF121418),
    surface = Color(0xFF1B1F25),
    surfaceVariant = Color(0xFF2A3038),
    onSurfaceVariant = Color(0xFFC3C8D2)
)

private val IronTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun IronLogTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = IronTypography,
        content = content
    )
}
