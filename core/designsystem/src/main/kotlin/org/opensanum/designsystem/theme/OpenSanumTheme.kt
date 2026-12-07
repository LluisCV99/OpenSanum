@file:OptIn(ExperimentalTextApi::class)

package org.opensanum.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opensanum.designsystem.R
import org.opensanum.domain.common.ThemeMode

val EditorialSerif: FontFamily = FontFamily(
    Font(
        resId = R.font.lora,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.lora,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.lora,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.lora,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

val UiSans: FontFamily = FontFamily(
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

val ClinicalMono: FontFamily = FontFamily(
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
)

object ObsidianColors {
    // Dark: "Obsidian Slate"
    val BackgroundDark = Color(0xFF0B0D0E)
    val SurfaceDark = Color(0xFF131618)
    val SurfaceVariantDark = Color(0xFF1B1F22)
    val AccentMint = Color(0xFF68C7B0)
    val OnAccentMint = Color(0xFF06211B)
    val SecondaryTeal = Color(0xFF83ABA1)
    val ForegroundDark = Color(0xFFF2F0EB)
    val MutedDark = Color(0xFF8D9491)
    val OutlineDark = Color(0xFF2B3135)
    val ErrorDark = Color(0xFFE8847B)
    val OnErrorDark = Color(0xFF390B08)
    val WarningAmber = Color(0xFFE6B765)

    // Light: "Warm Clinical Linen"
    val BackgroundLight = Color(0xFFF6F4EF)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceVariantLight = Color(0xFFECE9E1)
    val PrimaryLight = Color(0xFF0F5C4E)
    val OnPrimaryLight = Color(0xFFFFFFFF)
    val SecondaryLight = Color(0xFF47635D)
    val ForegroundLight = Color(0xFF161A19)
    val MutedLight = Color(0xFF5E6663)
    val OutlineLight = Color(0xFFD5D1C8)
    val ErrorLight = Color(0xFFB93B32)
}

@Immutable
data class OpenSanumExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val pdfAccent: Color,
    val pdfContainer: Color,
    val imageAccent: Color,
    val imageContainer: Color,
    val textAccent: Color,
    val textContainer: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val userBubbleBorder: Color,
    val chartGradientTop: Color,
    val chartGradientBottom: Color,
    val subtleBorder: Color,
    val heroGlow: Color,
)

private val LightExtendedColors = OpenSanumExtendedColors(
    success = Color(0xFF1F6E56),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFE0F0E9),
    warning = Color(0xFFA6631B),
    warningContainer = Color(0xFFFAEBDA),
    pdfAccent = Color(0xFFB6453A),
    pdfContainer = Color(0xFFF8E6E4),
    imageAccent = Color(0xFF355E88),
    imageContainer = Color(0xFFE4ECF5),
    textAccent = Color(0xFF0F5C4E),
    textContainer = Color(0xFFDFEFEA),
    userBubble = Color(0xFF162C27),
    onUserBubble = Color(0xFFF6F4EF),
    userBubbleBorder = Color(0xFF213F38),
    chartGradientTop = Color(0x3D0F5C4E),
    chartGradientBottom = Color(0x000F5C4E),
    subtleBorder = Color(0xFFE2DFD7),
    heroGlow = Color(0x1A0F5C4E),
)

private val DarkExtendedColors = OpenSanumExtendedColors(
    success = Color(0xFF68C7B0),
    onSuccess = Color(0xFF06211B),
    successContainer = Color(0xFF15322C),
    warning = Color(0xFFE6B765),
    warningContainer = Color(0xFF342713),
    pdfAccent = Color(0xFFE8847B),
    pdfContainer = Color(0xFF371E1C),
    imageAccent = Color(0xFF83B1DF),
    imageContainer = Color(0xFF1A2B3C),
    textAccent = Color(0xFF68C7B0),
    textContainer = Color(0xFF15322C),
    userBubble = Color(0xFF192724),
    onUserBubble = Color(0xFFEDF3F1),
    userBubbleBorder = Color(0xFF273D38),
    chartGradientTop = Color(0x4268C7B0),
    chartGradientBottom = Color(0x0068C7B0),
    subtleBorder = Color(0xFF252A2E),
    heroGlow = Color(0x1C68C7B0),
)

@Immutable
data class OpenSanumSpacingTokens(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
)

val LocalOpenSanumColors = staticCompositionLocalOf { LightExtendedColors }
val LocalOpenSanumSpacing = staticCompositionLocalOf { OpenSanumSpacingTokens() }

private val ObsidianDarkColorScheme = darkColorScheme(
    primary = ObsidianColors.AccentMint,
    onPrimary = ObsidianColors.OnAccentMint,
    primaryContainer = Color(0xFF15322C),
    onPrimaryContainer = Color(0xFFBDEEE2),
    secondary = ObsidianColors.SecondaryTeal,
    onSecondary = ObsidianColors.OnAccentMint,
    secondaryContainer = Color(0xFF1A2624),
    onSecondaryContainer = ObsidianColors.ForegroundDark,
    tertiary = Color(0xFFD98A6C),
    onTertiary = Color(0xFF35170D),
    tertiaryContainer = Color(0xFF42241A),
    onTertiaryContainer = Color(0xFFFAD8CC),
    background = ObsidianColors.BackgroundDark,
    onBackground = ObsidianColors.ForegroundDark,
    surface = ObsidianColors.SurfaceDark,
    onSurface = ObsidianColors.ForegroundDark,
    surfaceVariant = ObsidianColors.SurfaceVariantDark,
    onSurfaceVariant = ObsidianColors.MutedDark,
    surfaceContainerLowest = Color(0xFF080A0B),
    surfaceContainerLow = Color(0xFF131618),
    surfaceContainer = Color(0xFF181C1E),
    surfaceContainerHigh = Color(0xFF1E2326),
    surfaceContainerHighest = Color(0xFF262C30),
    outline = ObsidianColors.OutlineDark,
    outlineVariant = Color(0xFF1E2327),
    error = ObsidianColors.ErrorDark,
    onError = ObsidianColors.OnErrorDark,
    errorContainer = Color(0xFF3F1A18),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val ObsidianLightColorScheme = lightColorScheme(
    primary = ObsidianColors.PrimaryLight,
    onPrimary = ObsidianColors.OnPrimaryLight,
    primaryContainer = Color(0xFFD8EDE7),
    onPrimaryContainer = Color(0xFF072A23),
    secondary = ObsidianColors.SecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5ECE9),
    onSecondaryContainer = ObsidianColors.ForegroundLight,
    tertiary = Color(0xFFB85D43),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF8E3DC),
    onTertiaryContainer = Color(0xFF3E180D),
    background = ObsidianColors.BackgroundLight,
    onBackground = ObsidianColors.ForegroundLight,
    surface = ObsidianColors.SurfaceLight,
    onSurface = ObsidianColors.ForegroundLight,
    surfaceVariant = ObsidianColors.SurfaceVariantLight,
    onSurfaceVariant = ObsidianColors.MutedLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1EFE9),
    surfaceContainer = Color(0xFFECE9E1),
    surfaceContainerHigh = Color(0xFFE5E1D7),
    surfaceContainerHighest = Color(0xFFDCD8CD),
    outline = ObsidianColors.OutlineLight,
    outlineVariant = Color(0xFFE6E3DB),
    error = ObsidianColors.ErrorLight,
    onError = Color.White,
    errorContainer = Color(0xFFF9E5E3),
    onErrorContainer = Color(0xFF47120E),
)

object OpenSanumSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

private val OpenSanumShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

private val OpenSanumTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = EditorialSerif,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = EditorialSerif,
        fontSize = 27.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = EditorialSerif,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = UiSans,
        fontSize = 18.5.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = UiSans,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = UiSans,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontFamily = UiSans,
        fontSize = 15.5.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.05.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = UiSans,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontFamily = UiSans,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontFamily = UiSans,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontFamily = UiSans,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontFamily = UiSans,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.25.sp,
    ),
)

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

fun TextStyle.mono(): TextStyle = copy(fontFamily = ClinicalMono, fontFeatureSettings = "tnum")

fun TextStyle.eyebrow(): TextStyle = copy(
    fontFamily = UiSans,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 1.1.sp,
)

object OpenSanumTheme {
    val colors: OpenSanumExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalOpenSanumColors.current

    val spacing: OpenSanumSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalOpenSanumSpacing.current
}

@Composable
fun OpenSanumTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val extendedColors = if (dark) DarkExtendedColors else LightExtendedColors
    CompositionLocalProvider(
        LocalOpenSanumColors provides extendedColors,
        LocalOpenSanumSpacing provides OpenSanumSpacingTokens(),
    ) {
        MaterialTheme(
            colorScheme = if (dark) ObsidianDarkColorScheme else ObsidianLightColorScheme,
            shapes = OpenSanumShapes,
            typography = OpenSanumTypography,
            content = content,
        )
    }
}
