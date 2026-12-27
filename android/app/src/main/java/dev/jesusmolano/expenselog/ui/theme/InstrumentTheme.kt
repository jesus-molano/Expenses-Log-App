package dev.jesusmolano.expenselog.ui.theme

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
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

val LocalInstrumentPalette = staticCompositionLocalOf { NoctaliaPalettes.FieldInstrument }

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
    val palette = NoctaliaPalettes.of(theme)
    InstrumentHaptics.level = hapticLevel
    InstrumentMotion.style = motionStyle
    val animationsOn = InstrumentMotion.animationsOn()

    // Sincroniza los iconos de la barra de estado/navegación con el modo claro u oscuro del tema.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? ComponentActivity ?: (view.context as? Activity as? ComponentActivity)
            activity?.enableEdgeToEdge(
                statusBarStyle = if (palette.isLight) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                },
                navigationBarStyle = if (palette.isLight) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                },
            )
        }
    }

    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.surfaceVariant,
            onPrimaryContainer = palette.accentText,
            secondary = palette.statusInfo,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.surfaceHover,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.statusWarning,
            onTertiary = palette.onAccent,
            tertiaryContainer = palette.surfaceVariant,
            onTertiaryContainer = palette.textPrimary,
            background = palette.bg,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            surfaceDim = palette.bg,
            surfaceBright = palette.surface,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceVariant,
            surfaceContainerHighest = palette.surfaceHover,
            outline = palette.borderControl,
            outlineVariant = palette.borderHairline,
            error = palette.statusError,
            onError = palette.onAccent,
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.surfaceVariant,
            onPrimaryContainer = palette.accentText,
            secondary = palette.statusInfo,
            onSecondary = palette.bg,
            secondaryContainer = palette.surfaceHover,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.statusWarning,
            onTertiary = palette.bg,
            tertiaryContainer = palette.surfaceVariant,
            onTertiaryContainer = palette.textPrimary,
            background = palette.bg,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            surfaceDim = palette.bg,
            surfaceBright = palette.surfaceHover,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceVariant,
            surfaceContainerHighest = palette.surfaceHover,
            outline = palette.borderControl,
            outlineVariant = palette.borderHairline,
            error = palette.statusError,
            onError = palette.bg,
        )
    }

    val shapes = Shapes(
        small = RoundedCornerShape(palette.radiusSmall),
        medium = RoundedCornerShape(palette.radiusBase),
        large = RoundedCornerShape(palette.radiusSheet),
    )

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
