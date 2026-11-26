package com.ovsplay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ovsplay.app.core.preferences.AppThemeMode

private val DestructiveRed = Color(0xFFFF5252)

val OVSPlayTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun OVSPlayTheme(
    themeMode: AppThemeMode = AppThemeMode.AMOLED,
    accentColorHex: Long = 0xFF2979FF,
    content: @Composable () -> Unit
) {
    val accent = Color(accentColorHex)

    val colorScheme = when (themeMode) {
        AppThemeMode.AMOLED -> darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent.copy(alpha = 0.8f),
            background = Color(0xFF000000),
            surface = Color(0xFF000000),
            surfaceContainer = Color(0xFF101012),
            surfaceContainerHigh = Color(0xFF18181B),
            onBackground = Color(0xFFF4F4F6),
            onSurface = Color(0xFFF4F4F6),
            onSurfaceVariant = Color(0xFF9E9EA8),
            outline = Color(0xFF242429),
            error = DestructiveRed
        )

        AppThemeMode.DARK -> darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent.copy(alpha = 0.8f),
            background = Color(0xFF111215),
            surface = Color(0xFF111215),
            surfaceContainer = Color(0xFF1A1C20),
            surfaceContainerHigh = Color(0xFF23262C),
            onBackground = Color(0xFFF2F3F5),
            onSurface = Color(0xFFF2F3F5),
            onSurfaceVariant = Color(0xFFA0A4B0),
            outline = Color(0xFF2E323B),
            error = DestructiveRed
        )

        AppThemeMode.LIGHT -> lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = Color(0xFFF7F8FA),
            surface = Color(0xFFF7F8FA),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFEEF0F4),
            onBackground = Color(0xFF111318),
            onSurface = Color(0xFF111318),
            onSurfaceVariant = Color(0xFF5A606E),
            outline = Color(0xFFDCE0E8),
            error = DestructiveRed
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OVSPlayTypography,
        content = content
    )
}