package com.ovsplay.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ovsplay.app.core.preferences.AppThemeMode

private val DestructiveRed = Color(0xFFFF5252)

val OvsBlack = Color(0xFF000000)
val OvsSurfaceCard = Color(0xFF0B0D12)
val OvsSurfaceElevated = Color(0xFF141821)
val OvsElectricBlue = Color(0xFF2F80FF)
val OvsHairline = Color(0xFF1C2230)

val OVSPlayShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

val OVSPlayTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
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
        letterSpacing = 0.4.sp
    )
)

@Composable
fun OVSPlayTheme(
    themeMode: AppThemeMode = AppThemeMode.AMOLED,
    accentColorHex: Long = 0xFF2F80FF,
    content: @Composable () -> Unit
) {
    val accent = Color(accentColorHex)

    val colorScheme = when (themeMode) {
        AppThemeMode.AMOLED -> darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = OvsBlack,
            surface = OvsBlack,
            surfaceContainer = OvsSurfaceCard,
            surfaceContainerHigh = OvsSurfaceElevated,
            onBackground = Color(0xFFF4F6FA),
            onSurface = Color(0xFFF4F6FA),
            onSurfaceVariant = Color(0xFF98A1B3),
            outline = OvsHairline,
            error = DestructiveRed
        )

        AppThemeMode.DARK -> darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = OvsSurfaceCard,
            surface = OvsSurfaceCard,
            surfaceContainer = OvsSurfaceElevated,
            surfaceContainerHigh = Color(0xFF1D2330),
            onBackground = Color(0xFFF2F3F5),
            onSurface = Color(0xFFF2F3F5),
            onSurfaceVariant = Color(0xFFA0A8B8),
            outline = Color(0xFF262E3F),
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
        shapes = OVSPlayShapes,
        content = content
    )
}
