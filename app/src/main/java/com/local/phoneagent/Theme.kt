package com.local.phoneagent

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Lavender palette taken from the launcher icon (cat cursor on a lavender → periwinkle gradient). */
private val Light = lightColorScheme(
    primary = Color(0xFF5E52C9), onPrimary = Color.White,
    primaryContainer = Color(0xFFE4DFFF), onPrimaryContainer = Color(0xFF1A0E63),
    secondary = Color(0xFF5F5C71), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5DFF9), onSecondaryContainer = Color(0xFF1B192C),
    tertiary = Color(0xFF8A4F64), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9E3), onTertiaryContainer = Color(0xFF36101F),
    background = Color(0xFFFBF8FF), onBackground = Color(0xFF1C1B20),
    surface = Color(0xFFFBF8FF), onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFE5E0EC), onSurfaceVariant = Color(0xFF48464F),
    outline = Color(0xFF79767F), outlineVariant = Color(0xFFCAC5D1),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF5F2FB),
    surfaceContainer = Color(0xFFEFECF6), surfaceContainerHigh = Color(0xFFEAE6F1),
    surfaceContainerHighest = Color(0xFFE4E0EB),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFC6BFFF), onPrimary = Color(0xFF2E2295),
    primaryContainer = Color(0xFF3D3577), onPrimaryContainer = Color(0xFFE4DFFF),
    secondary = Color(0xFFC8C3DC), onSecondary = Color(0xFF302E41),
    secondaryContainer = Color(0xFF474459), onSecondaryContainer = Color(0xFFE5DFF9),
    tertiary = Color(0xFFF2B5C9), onTertiary = Color(0xFF512234),
    tertiaryContainer = Color(0xFF6C384B), onTertiaryContainer = Color(0xFFFFD9E3),
    background = Color(0xFF131218), onBackground = Color(0xFFE5E1E9),
    surface = Color(0xFF131218), onSurface = Color(0xFFE5E1E9),
    surfaceVariant = Color(0xFF48464F), onSurfaceVariant = Color(0xFFCAC5D1),
    outline = Color(0xFF938F9A), outlineVariant = Color(0xFF48464F),
    surfaceContainerLowest = Color(0xFF0E0D13), surfaceContainerLow = Color(0xFF1C1A22),
    surfaceContainer = Color(0xFF201E27), surfaceContainerHigh = Color(0xFF2A2831),
    surfaceContainerHighest = Color(0xFF35333C),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
)

/** Colours Material 3 has no slot for. */
data class ExtraColors(val success: Color, val successContainer: Color, val onSuccessContainer: Color, val warning: Color)

private val LightExtra = ExtraColors(Color(0xFF2E7D4F), Color(0xFFD5F3DF), Color(0xFF0B3A20), Color(0xFFB4690E))
private val DarkExtra = ExtraColors(Color(0xFF8FD9A8), Color(0xFF1E4A31), Color(0xFFD5F3DF), Color(0xFFF2B866))

val LocalExtraColors = staticCompositionLocalOf { LightExtra }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val base = Typography()
private val AppTypography = base.copy(
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.copy(lineHeight = 24.sp),
)

val MonoStyle = TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp)

@Composable
fun AgentTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    androidx.compose.runtime.CompositionLocalProvider(LocalExtraColors provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
