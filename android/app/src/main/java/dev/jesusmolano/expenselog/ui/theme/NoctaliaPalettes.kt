package dev.jesusmolano.expenselog.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.model.AppTheme
import dev.jesusmolano.expenselog.core.model.CategoryTone

/**
 * Tokens cromáticos y geométricos de cada una de las 9 paletas oficiales Noctalia.
 * `borderHairline` separa filas y secciones; `borderControl` garantiza ≥ 3:1 en inputs/foco.
 */
@Immutable
data class InstrumentPalette(
    val theme: AppTheme,
    val displayName: String,
    val isLight: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceHover: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val borderHairline: Color,
    val borderControl: Color,
    val statusPaid: Color,
    val statusWarning: Color,
    val statusError: Color,
    val statusInfo: Color,
    val radiusBaseDp: Int,
) {
    val radiusBase: Dp get() = radiusBaseDp.dp
    val radiusSheet: Dp get() = (radiusBaseDp + 8).dp
    val radiusSmall: Dp get() = maxOf(radiusBaseDp - 2, 2).dp

    /** Tonos mate calibrados por categoría para barras cromáticas mínimas de 3 dp. */
    fun categoryToneColor(tone: CategoryTone): Color = when (tone) {
        CategoryTone.GREEN -> statusPaid
        CategoryTone.BLUE -> statusInfo
        CategoryTone.ORANGE -> statusWarning
        CategoryTone.ROSE -> statusError
        CategoryTone.VIOLET -> if (isLight) Color(0xFF6B4E8E) else Color(0xFF9F86C0)
        CategoryTone.SLATE -> borderControl
    }
}

object NoctaliaPalettes {
    val FieldInstrument =
        InstrumentPalette(
            theme = AppTheme.FIELD_INSTRUMENT,
            displayName = "Field Instrument",
            isLight = false,
            bg = Color(0xFF11110F),
            surface = Color(0xFF161614),
            surfaceVariant = Color(0xFF1F1F1C),
            surfaceHover = Color(0xFF2A2924),
            textPrimary = Color(0xFFECEAE4),
            textSecondary = Color(0xFFB5B2A8),
            textMuted = Color(0xFF9E9B92),
            accent = Color(0xFFFF4F00),
            onAccent = Color(0xFF0F0A06),
            accentText = Color(0xFFFF7A3E),
            borderHairline = Color(0xFF3C3B35),
            borderControl = Color(0xFF727067),
            statusPaid = Color(0xFF7AB88C),
            statusWarning = Color(0xFFD9A84E),
            statusError = Color(0xFFE85D5D),
            statusInfo = Color(0xFF749DB8),
            radiusBaseDp = 6,
        )

    val WashiPaper =
        InstrumentPalette(
            theme = AppTheme.WASHI_PAPER,
            displayName = "Washi Paper",
            isLight = true,
            bg = Color(0xFFF4F0E8),
            surface = Color(0xFFFAF7F2),
            surfaceVariant = Color(0xFFEAE4D8),
            surfaceHover = Color(0xFFDFD8CA),
            textPrimary = Color(0xFF1D1A16),
            textSecondary = Color(0xFF474036),
            textMuted = Color(0xFF5B5348),
            accent = Color(0xFFB93D25),
            onAccent = Color(0xFFFAF7F2),
            // Oscurecido sobre mSurfaceVariant (#eae4d8) para superar 4,5:1 WCAG AA.
            accentText = Color(0xFF9A2F1A),
            borderHairline = Color(0xFFC7BFB0),
            borderControl = Color(0xFF7D7466),
            statusPaid = Color(0xFF3A6133),
            statusWarning = Color(0xFF85611D),
            statusError = Color(0xFFB52D2D),
            statusInfo = Color(0xFF2D5363),
            radiusBaseDp = 8,
        )

    val SumiInk =
        InstrumentPalette(
            theme = AppTheme.SUMI_INK,
            displayName = "Sumi Ink",
            isLight = false,
            bg = Color(0xFF0A0908),
            surface = Color(0xFF0E0C0B),
            surfaceVariant = Color(0xFF171412),
            surfaceHover = Color(0xFF241F1C),
            textPrimary = Color(0xFFF2EDE4),
            textSecondary = Color(0xFFC0B8AB),
            textMuted = Color(0xFFA89F91),
            accent = Color(0xFFE8523A),
            onAccent = Color(0xFF160705),
            accentText = Color(0xFFF27863),
            borderHairline = Color(0xFF403830),
            borderControl = Color(0xFF72695E),
            statusPaid = Color(0xFF89A87A),
            statusWarning = Color(0xFFDEB464),
            statusError = Color(0xFFE66770),
            statusInfo = Color(0xFF7FB0BA),
            radiusBaseDp = 4,
        )

    val ObsidianAmber =
        InstrumentPalette(
            theme = AppTheme.OBSIDIAN_AMBER,
            displayName = "Obsidian Amber",
            isLight = false,
            bg = Color(0xFF070604),
            surface = Color(0xFF0A0907),
            surfaceVariant = Color(0xFF181510),
            surfaceHover = Color(0xFF262117),
            textPrimary = Color(0xFFF5F1E8),
            textSecondary = Color(0xFFD6CEBE),
            textMuted = Color(0xFFC8C0AE),
            accent = Color(0xFFFFC857),
            onAccent = Color(0xFF241600),
            accentText = Color(0xFFFFC857),
            borderHairline = Color(0xFF635945),
            borderControl = Color(0xFF80755F),
            statusPaid = Color(0xFF9CCF70),
            statusWarning = Color(0xFFFF9F1C),
            statusError = Color(0xFFFF6B6B),
            statusInfo = Color(0xFF8DC6B0),
            radiusBaseDp = 12,
        )

    val JadeTerrace =
        InstrumentPalette(
            theme = AppTheme.JADE_TERRACE,
            displayName = "Jade Terrace",
            isLight = false,
            bg = Color(0xFF070C0A),
            surface = Color(0xFF0A110E),
            surfaceVariant = Color(0xFF121C17),
            surfaceHover = Color(0xFF1A2821),
            textPrimary = Color(0xFFE9F0EC),
            textSecondary = Color(0xFFB4C5BC),
            textMuted = Color(0xFF94A99E),
            accent = Color(0xFF3FD49B),
            onAccent = Color(0xFF041A12),
            accentText = Color(0xFF3FD49B),
            borderHairline = Color(0xFF31443A),
            borderControl = Color(0xFF60786B),
            statusPaid = Color(0xFF6CE0B3),
            statusWarning = Color(0xFFD8B46C),
            statusError = Color(0xFFE87070),
            statusInfo = Color(0xFF7AB8A8),
            radiusBaseDp = 12,
        )

    val KuroiCarbon =
        InstrumentPalette(
            theme = AppTheme.KUROI_CARBON,
            displayName = "Kuroi Carbon",
            isLight = false,
            bg = Color(0xFF070709),
            surface = Color(0xFF0B0B0D),
            surfaceVariant = Color(0xFF141418),
            surfaceHover = Color(0xFF1E1E24),
            textPrimary = Color(0xFFF2F3F6),
            textSecondary = Color(0xFFC6CCD8),
            textMuted = Color(0xFF9B9EA8),
            accent = Color(0xFFFF4260),
            onAccent = Color(0xFF1A0408),
            accentText = Color(0xFFFF7087),
            borderHairline = Color(0xFF383942),
            borderControl = Color(0xFF6D707D),
            statusPaid = Color(0xFF72C99D),
            statusWarning = Color(0xFFF2A93B),
            statusError = Color(0xFFFF6B6B),
            statusInfo = Color(0xFF7EA2D4),
            radiusBaseDp = 6,
        )

    val MeridianIslands =
        InstrumentPalette(
            theme = AppTheme.MERIDIAN_ISLANDS,
            displayName = "Meridian Islands",
            isLight = false,
            bg = Color(0xFF090C10),
            surface = Color(0xFF0D1015),
            surfaceVariant = Color(0xFF151A22),
            surfaceHover = Color(0xFF1E2633),
            textPrimary = Color(0xFFEEF2F7),
            textSecondary = Color(0xFFB5C0D1),
            textMuted = Color(0xFF919EB2),
            accent = Color(0xFF5ED3E6),
            onAccent = Color(0xFF07171B),
            accentText = Color(0xFF5ED3E6),
            borderHairline = Color(0xFF303A4B),
            borderControl = Color(0xFF607087),
            statusPaid = Color(0xFF6AC49E),
            statusWarning = Color(0xFFE6B450),
            statusError = Color(0xFFF06E78),
            statusInfo = Color(0xFF7EA4E8),
            radiusBaseDp = 12,
        )

    val Atlas =
        InstrumentPalette(
            theme = AppTheme.ATLAS,
            displayName = "Atlas",
            isLight = false,
            bg = Color(0xFF090A0D),
            surface = Color(0xFF14171C),
            surfaceVariant = Color(0xFF1B1F26),
            surfaceHover = Color(0xFF222731),
            textPrimary = Color(0xFFF1F3F5),
            textSecondary = Color(0xFFC2C8D1),
            textMuted = Color(0xFFA8AFBA),
            accent = Color(0xFFFF5B4D),
            onAccent = Color(0xFF180A08),
            accentText = Color(0xFFFF7A6E),
            borderHairline = Color(0xFF454B57),
            borderControl = Color(0xFF6E7685),
            statusPaid = Color(0xFF73BD8A),
            statusWarning = Color(0xFFC4A663),
            statusError = Color(0xFFD86F91),
            statusInfo = Color(0xFF83A7C4),
            radiusBaseDp = 10,
        )

    val ViceAfterglow =
        InstrumentPalette(
            theme = AppTheme.VICE_AFTERGLOW,
            displayName = "Vice Afterglow",
            isLight = false,
            bg = Color(0xFF070810),
            surface = Color(0xFF0C0D1B),
            surfaceVariant = Color(0xFF18182D),
            surfaceHover = Color(0xFF252644),
            textPrimary = Color(0xFFFDFBFF),
            // Mezcla de #9b89f5 con #fdfbff para evitar texto secundario completamente violeta.
            textSecondary = Color(0xFFC7BEE8),
            textMuted = Color(0xFFACA2D6),
            accent = Color(0xFFF77E9C),
            onAccent = Color(0xFF070810),
            accentText = Color(0xFFF77E9C),
            borderHairline = Color(0xFF5A5589),
            borderControl = Color(0xFF7872AD),
            statusPaid = Color(0xFF89F5E3),
            statusWarning = Color(0xFFFFDF80),
            statusError = Color(0xFFF4717C),
            statusInfo = Color(0xFF9B89F5),
            radiusBaseDp = 12,
        )

    val all: List<InstrumentPalette> =
        listOf(
            FieldInstrument,
            WashiPaper,
            SumiInk,
            ObsidianAmber,
            JadeTerrace,
            KuroiCarbon,
            MeridianIslands,
            Atlas,
            ViceAfterglow,
        )

    fun of(theme: AppTheme): InstrumentPalette = all.firstOrNull { it.theme == theme } ?: FieldInstrument
}
