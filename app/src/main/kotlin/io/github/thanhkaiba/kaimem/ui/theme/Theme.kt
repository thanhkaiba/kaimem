package io.github.thanhkaiba.kaimem.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.thanhkaiba.kaimem.R

/*
 * Paper and ink, with one colour: the red of a pen tick. The app sits next to a paper notebook
 * and should feel like part of it, calm enough to open without bracing.
 */
private val Light = lightColorScheme(
    primary = Color(0xFFC8452C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF8DFD6),
    onPrimaryContainer = Color(0xFF5A1A0C),
    secondary = Color(0xFF22252B),
    onSecondary = Color(0xFFF6F1E7),
    secondaryContainer = Color(0xFFE9E2D3),
    onSecondaryContainer = Color(0xFF22252B),
    tertiary = Color(0xFF3E7D5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD9ECDF),
    onTertiaryContainer = Color(0xFF12381F),
    background = Color(0xFFF6F1E7),
    onBackground = Color(0xFF22252B),
    surface = Color(0xFFF6F1E7),
    onSurface = Color(0xFF22252B),
    surfaceVariant = Color(0xFFECE5D7),
    onSurfaceVariant = Color(0xFF5E6470),
    surfaceContainerLowest = Color(0xFFFFFDF8),
    surfaceContainerLow = Color(0xFFFBF7EE),
    surfaceContainer = Color(0xFFF3EDE1),
    surfaceContainerHigh = Color(0xFFEEE7D9),
    surfaceContainerHighest = Color(0xFFE8E0D0),
    outline = Color(0xFF8E8778),
    outlineVariant = Color(0xFFDDD5C6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF08A6F),
    onPrimary = Color(0xFF3B0E03),
    primaryContainer = Color(0xFF5A2415),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFFECE6DA),
    onSecondary = Color(0xFF17181B),
    secondaryContainer = Color(0xFF34363B),
    onSecondaryContainer = Color(0xFFECE6DA),
    tertiary = Color(0xFF8CC9A4),
    onTertiary = Color(0xFF0B2E18),
    tertiaryContainer = Color(0xFF1F4530),
    onTertiaryContainer = Color(0xFFC9EAD4),
    background = Color(0xFF17181B),
    onBackground = Color(0xFFECE6DA),
    surface = Color(0xFF17181B),
    onSurface = Color(0xFFECE6DA),
    surfaceVariant = Color(0xFF2B2D31),
    onSurfaceVariant = Color(0xFFA9A49A),
    surfaceContainerLowest = Color(0xFF222428),
    surfaceContainerLow = Color(0xFF1D1F22),
    surfaceContainer = Color(0xFF222428),
    surfaceContainerHigh = Color(0xFF2B2D31),
    surfaceContainerHighest = Color(0xFF34363B),
    outline = Color(0xFF8C887F),
    outlineVariant = Color(0xFF3A3C41),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
)

/** Be Vietnam Pro is drawn for Vietnamese: its stacked accents stay clear at every size. */
val BeVietnam = FontFamily(
    Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = BeVietnam,
    fontWeight = weight,
    fontSize = size.sp,
    // Vietnamese stacks two accents on capitals; lines need more room than Latin defaults give.
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

private val KaiTypography = Typography(
    displayLarge = style(52, 60, FontWeight.SemiBold, -0.5),
    displayMedium = style(44, 52, FontWeight.SemiBold, -0.5),
    displaySmall = style(36, 46, FontWeight.SemiBold, -0.25),
    headlineLarge = style(30, 40, FontWeight.SemiBold, -0.25),
    headlineMedium = style(26, 36, FontWeight.SemiBold),
    headlineSmall = style(22, 32, FontWeight.SemiBold),
    titleLarge = style(20, 30, FontWeight.SemiBold),
    titleMedium = style(17, 26, FontWeight.SemiBold),
    titleSmall = style(15, 22, FontWeight.SemiBold),
    bodyLarge = style(17, 27, FontWeight.Normal),
    bodyMedium = style(15, 24, FontWeight.Normal),
    bodySmall = style(13, 20, FontWeight.Normal),
    labelLarge = style(16, 22, FontWeight.SemiBold),
    labelMedium = style(13, 18, FontWeight.Medium, 0.2),
    labelSmall = style(12, 16, FontWeight.Medium, 0.4),
)

private val KaiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun KaiMemTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = KaiTypography,
        shapes = KaiShapes,
        content = content,
    )
}
