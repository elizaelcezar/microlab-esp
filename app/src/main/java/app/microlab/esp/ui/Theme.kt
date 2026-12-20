package app.microlab.esp.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF07110E)
val BgElevated = Color(0xFF0B1814)
val Surface1 = Color(0xFF10211C)
val Surface2 = Color(0xFF162C26)
val Surface3 = Color(0xFF1D3831)
val Stroke = Color(0xFF244038)
val StrokeSoft = Color(0xFF1A302A)
val Mint = Color(0xFF4DE0A8)
val MintDeep = Color(0xFF0F3D2F)
val MintSoft = Color(0xFF1B5846)
val Sky = Color(0xFF74C7FF)
val SkyDeep = Color(0xFF123349)
val Amber = Color(0xFFFFC857)
val AmberDeep = Color(0xFF3D3014)
val Red = Color(0xFFFF7A7A)
val RedDeep = Color(0xFF3D1A1C)
val Violet = Color(0xFFB39DFF)
val VioletDeep = Color(0xFF2A2347)
val TextPrimary = Color(0xFFE9F5F1)
val TextSecondary = Color(0xFF9CB8AF)
val TextMuted = Color(0xFF6D8981)
val TerminalBg = Color(0xFF05100D)
val TerminalText = Color(0xFFD4EFE5)

private val LabColors = darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF04241A),
    primaryContainer = MintDeep,
    onPrimaryContainer = Mint,
    secondary = Sky,
    onSecondary = Color(0xFF04202F),
    secondaryContainer = SkyDeep,
    onSecondaryContainer = Sky,
    tertiary = Amber,
    onTertiary = Color(0xFF2A1E00),
    tertiaryContainer = AmberDeep,
    onTertiaryContainer = Amber,
    background = Bg,
    onBackground = TextPrimary,
    surface = Surface1,
    onSurface = TextPrimary,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextSecondary,
    outline = Stroke,
    outlineVariant = StrokeSoft,
    error = Red,
    onError = Color(0xFF2A0608),
    errorContainer = RedDeep,
    onErrorContainer = Red,
    scrim = Color(0xCC000000),
)

private val LabTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

private val LabShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 19.sp,
)

@Composable
fun MicroLabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LabColors,
        typography = LabTypography,
        shapes = LabShapes,
        content = content,
    )
}
