package com.framewall.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framewall.app.R

/**
 * Bundled editorial Plus Jakarta Sans font family across all Studio weights.
 */
val PixlooFontFamily: FontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

@Immutable
data class PixlooExtendedColors(
    val canvas: Color,
    val surfaceElevated: Color,
    val surfaceRoseMist: Color,
    val coralStart: Color,
    val coralEnd: Color,
    val coralAccent: Color,
    val softHighlight: Color,
    val softApricot: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val mutedSand: Color,
    val hairlineBorder: Color,
    val appliedContainer: Color,
    val appliedContent: Color,
    val shadowAmbient: Color,
    val shadowSpot: Color,
    val coralGradient: Brush,
)

private val WarmPorcelainColors = PixlooExtendedColors(
    canvas = Color(0xFFFAF3EE),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceRoseMist = Color(0xFFF3E8E2),
    coralStart = Color(0xFFFF8360),
    coralEnd = Color(0xFFE65C3B),
    coralAccent = Color(0xFFE86A4A),
    softHighlight = Color(0xFFFFF0EA),
    softApricot = Color(0xFFF7A072),
    inkPrimary = Color(0xFF1E1715),
    inkSecondary = Color(0xFF7D6D68),
    mutedSand = Color(0xFFB5A59F),
    hairlineBorder = Color(0xFFF1E5DE),
    appliedContainer = Color(0xFFE6F6EE),
    appliedContent = Color(0xFF1F8A56),
    shadowAmbient = Color(0x1AE86A4A),
    shadowSpot = Color(0x22E86A4A),
    coralGradient = Brush.linearGradient(
        colors = listOf(Color(0xFFFF8360), Color(0xFFE65C3B)),
    ),
)

private val PixlooLightColorScheme = lightColorScheme(
    primary = Color(0xFFE65C3B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFF0EA),
    onPrimaryContainer = Color(0xFF47160A),
    secondary = Color(0xFFFF8360),
    onSecondary = Color(0xFF2E170B),
    secondaryContainer = Color(0xFFF3E8E2),
    onSecondaryContainer = Color(0xFF1E1715),
    tertiary = Color(0xFF9C5E4D),
    background = Color(0xFFFAF3EE),
    onBackground = Color(0xFF1E1715),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1E1715),
    surfaceVariant = Color(0xFFF3E8E2),
    onSurfaceVariant = Color(0xFF7D6D68),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFCF7F4),
    surfaceContainer = Color(0xFFF3E8E2),
    surfaceContainerHigh = Color(0xFFEEE0D8),
    surfaceContainerHighest = Color(0xFFE8D7CE),
    outline = Color(0xFFD9C5BE),
    outlineVariant = Color(0xFFF1E5DE),
)

private val PixlooTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.15).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    labelMedium = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = PixlooFontFamily,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)

val PixlooTabularNumberStyle = TextStyle(
    fontFamily = PixlooFontFamily,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
)

private val PixlooShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val LocalPixlooColors = staticCompositionLocalOf { WarmPorcelainColors }

object PixlooTheme {
    val colors: PixlooExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalPixlooColors.current
}

@Composable
fun PixlooStudioTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPixlooColors provides WarmPorcelainColors) {
        MaterialTheme(
            colorScheme = PixlooLightColorScheme,
            typography = PixlooTypography,
            shapes = PixlooShapes,
            content = content,
        )
    }
}

/**
 * Luminous Warm Porcelain canvas (#FAF3EE) painted with subtle sunlit ambient peach-blush washes.
 */
@Composable
fun PixlooPorcelainBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WarmPorcelainColors.canvas),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topRightCenter = Offset(size.width * 0.90f, size.height * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x6BFFE3D4), // #FFE3D4 at 42% alpha
                        Color.Transparent,
                    ),
                    center = topRightCenter,
                    radius = size.maxDimension * 0.62f,
                ),
                center = topRightCenter,
                radius = size.maxDimension * 0.62f,
            )

            val bottomLeftCenter = Offset(size.width * 0.12f, size.height * 0.88f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x4DFDECE4), // #FDECE4 at 30% alpha
                        Color.Transparent,
                    ),
                    center = bottomLeftCenter,
                    radius = size.maxDimension * 0.56f,
                ),
                center = bottomLeftCenter,
                radius = size.maxDimension * 0.56f,
            )
        }
        content()
    }
}
