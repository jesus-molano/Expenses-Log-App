package dev.jesusmolano.expenselog.ui.theme

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.jesusmolano.expenselog.R
import dev.jesusmolano.expenselog.core.model.AppTheme
import dev.jesusmolano.expenselog.data.HapticLevel
import dev.jesusmolano.expenselog.data.MotionStyle
import android.graphics.Color as AndroidColor

val LocalInstrumentPalette = compositionLocalOf { NoctaliaPalettes.FieldInstrument }

val IbmPlexSans = FontFamily(
    Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
)

val MonoHeroStyle = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = FontWeight.SemiBold,
    fontSize = 36.sp,
    lineHeight = 42.sp,
    letterSpacing = (-0.8).sp,
    fontFeatureSettings = "tnum",
)

val MonoDualHeroStyle = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = FontWeight.Medium,
    fontSize = 24.sp,
    lineHeight = 28.sp,
    letterSpacing = (-0.5).sp,
    fontFeatureSettings = "tnum",
)

/** Colores de `DatePicker` alineados con la paleta Noctalia activa (sin tonos morados base de M3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun instrumentDatePickerColors(): DatePickerColors {
    val palette = LocalInstrumentPalette.current
    return DatePickerDefaults.colors(
        containerColor = palette.surface,
        titleContentColor = palette.textMuted,
        headlineContentColor = palette.textPrimary,
        weekdayContentColor = palette.textMuted,
        subheadContentColor = palette.textSecondary,
        navigationContentColor = palette.textPrimary,
        yearContentColor = palette.textSecondary,
        currentYearContentColor = palette.accentText,
        selectedYearContentColor = palette.onAccent,
        selectedYearContainerColor = palette.accent,
        dayContentColor = palette.textPrimary,
        disabledDayContentColor = palette.textMuted.copy(alpha = 0.38f),
        selectedDayContentColor = palette.onAccent,
        selectedDayContainerColor = palette.accent,
        todayContentColor = palette.accentText,
        todayDateBorderColor = palette.accentText,
        dayInSelectionRangeContentColor = palette.textPrimary,
        dayInSelectionRangeContainerColor = palette.surfaceVariant,
        dividerColor = palette.borderHairline,
    )
}

val MonoMediumStyle = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = FontWeight.Medium,
    fontSize = 18.sp,
    lineHeight = 24.sp,
    letterSpacing = (-0.2).sp,
    fontFeatureSettings = "tnum",
)

val MonoBodyStyle = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = FontWeight.Medium,
    fontSize = 14.sp,
    lineHeight = 20.sp,
    fontFeatureSettings = "tnum",
)

val MonoCaptionStyle = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontFeatureSettings = "tnum",
)

private val InstrumentTypography = Typography(
    displaySmall = MonoHeroStyle,
    headlineSmall = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = IbmPlexSans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = MonoCaptionStyle,
)

@Composable
fun InstrumentTheme(
    theme: AppTheme = AppTheme.FIELD_INSTRUMENT,
    hapticLevel: HapticLevel = HapticLevel.NORMAL,
    motionStyle: MotionStyle = MotionStyle.SERENE,
    content: @Composable () -> Unit,
) {
    val targetPalette = NoctaliaPalettes.of(theme)
    InstrumentHaptics.level = hapticLevel
    InstrumentMotion.style = motionStyle
    val animationsOn = InstrumentMotion.animationsOn()
    val palette = animatedPalette(targetPalette, animationsOn)

    // Sincroniza los iconos de la barra de estado/navegación solo al cambiar entre modo claro y oscuro.
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(targetPalette.isLight) {
            val activity = view.context as? ComponentActivity ?: (view.context as? Activity as? ComponentActivity)
            activity?.enableEdgeToEdge(
                statusBarStyle = if (targetPalette.isLight) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                },
                navigationBarStyle = if (targetPalette.isLight) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                },
            )
        }
    }

    val colorScheme = remember(targetPalette) {
        if (targetPalette.isLight) {
            lightColorScheme(
                primary = targetPalette.accent,
                onPrimary = targetPalette.onAccent,
                primaryContainer = targetPalette.surfaceVariant,
                onPrimaryContainer = targetPalette.accentText,
                secondary = targetPalette.statusInfo,
                onSecondary = targetPalette.onAccent,
                secondaryContainer = targetPalette.surfaceHover,
                onSecondaryContainer = targetPalette.textPrimary,
                tertiary = targetPalette.statusWarning,
                onTertiary = targetPalette.onAccent,
                tertiaryContainer = targetPalette.surfaceVariant,
                onTertiaryContainer = targetPalette.textPrimary,
                background = targetPalette.bg,
                onBackground = targetPalette.textPrimary,
                surface = targetPalette.surface,
                onSurface = targetPalette.textPrimary,
                surfaceVariant = targetPalette.surfaceVariant,
                onSurfaceVariant = targetPalette.textSecondary,
                surfaceDim = targetPalette.bg,
                surfaceBright = targetPalette.surface,
                surfaceContainerLowest = targetPalette.bg,
                surfaceContainerLow = targetPalette.surface,
                surfaceContainer = targetPalette.surface,
                surfaceContainerHigh = targetPalette.surfaceVariant,
                surfaceContainerHighest = targetPalette.surfaceHover,
                outline = targetPalette.borderControl,
                outlineVariant = targetPalette.borderHairline,
                error = targetPalette.statusError,
                onError = targetPalette.onAccent,
            )
        } else {
            darkColorScheme(
                primary = targetPalette.accent,
                onPrimary = targetPalette.onAccent,
                primaryContainer = targetPalette.surfaceVariant,
                onPrimaryContainer = targetPalette.accentText,
                secondary = targetPalette.statusInfo,
                onSecondary = targetPalette.bg,
                secondaryContainer = targetPalette.surfaceHover,
                onSecondaryContainer = targetPalette.textPrimary,
                tertiary = targetPalette.statusWarning,
                onTertiary = targetPalette.bg,
                tertiaryContainer = targetPalette.surfaceVariant,
                onTertiaryContainer = targetPalette.textPrimary,
                background = targetPalette.bg,
                onBackground = targetPalette.textPrimary,
                surface = targetPalette.surface,
                onSurface = targetPalette.textPrimary,
                surfaceVariant = targetPalette.surfaceVariant,
                onSurfaceVariant = targetPalette.textSecondary,
                surfaceDim = targetPalette.bg,
                surfaceBright = targetPalette.surfaceHover,
                surfaceContainerLowest = targetPalette.bg,
                surfaceContainerLow = targetPalette.surface,
                surfaceContainer = targetPalette.surface,
                surfaceContainerHigh = targetPalette.surfaceVariant,
                surfaceContainerHighest = targetPalette.surfaceHover,
                outline = targetPalette.borderControl,
                outlineVariant = targetPalette.borderHairline,
                error = targetPalette.statusError,
                onError = targetPalette.bg,
            )
        }
    }

    val shapes = remember(targetPalette.radiusBaseDp) {
        Shapes(
            small = RoundedCornerShape(targetPalette.radiusSmall),
            medium = RoundedCornerShape(targetPalette.radiusBase),
            large = RoundedCornerShape(targetPalette.radiusSheet),
        )
    }

    CompositionLocalProvider(
        LocalInstrumentPalette provides palette,
        LocalAnimationsOn provides animationsOn,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = InstrumentTypography,
            shapes = shapes,
            content = content,
        )
    }
}

@Composable
private fun animatedPalette(
    target: InstrumentPalette,
    animationsOn: Boolean,
): InstrumentPalette {
    val spec = if (animationsOn) InstrumentMotion.colorSpec() else snap()
    val bg = animateColorAsState(target.bg, spec, label = "themeBg").value
    val surface = animateColorAsState(target.surface, spec, label = "themeSurface").value
    val surfaceVariant = animateColorAsState(target.surfaceVariant, spec, label = "themeSurfaceVar").value
    val surfaceHover = animateColorAsState(target.surfaceHover, spec, label = "themeSurfaceHover").value
    val textPrimary = animateColorAsState(target.textPrimary, spec, label = "themeTextPri").value
    val textSecondary = animateColorAsState(target.textSecondary, spec, label = "themeTextSec").value
    val textMuted = animateColorAsState(target.textMuted, spec, label = "themeTextMuted").value
    val accent = animateColorAsState(target.accent, spec, label = "themeAccent").value
    val onAccent = animateColorAsState(target.onAccent, spec, label = "themeOnAccent").value
    val accentText = animateColorAsState(target.accentText, spec, label = "themeAccentText").value
    val borderHairline = animateColorAsState(target.borderHairline, spec, label = "themeHairline").value
    val borderControl = animateColorAsState(target.borderControl, spec, label = "themeControl").value
    val statusPaid = animateColorAsState(target.statusPaid, spec, label = "themePaid").value
    val statusWarning = animateColorAsState(target.statusWarning, spec, label = "themeWarn").value
    val statusError = animateColorAsState(target.statusError, spec, label = "themeError").value
    val statusInfo = animateColorAsState(target.statusInfo, spec, label = "themeInfo").value

    return target.copy(
        bg = bg,
        surface = surface,
        surfaceVariant = surfaceVariant,
        surfaceHover = surfaceHover,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        accent = accent,
        onAccent = onAccent,
        accentText = accentText,
        borderHairline = borderHairline,
        borderControl = borderControl,
        statusPaid = statusPaid,
        statusWarning = statusWarning,
        statusError = statusError,
        statusInfo = statusInfo,
    )
}
