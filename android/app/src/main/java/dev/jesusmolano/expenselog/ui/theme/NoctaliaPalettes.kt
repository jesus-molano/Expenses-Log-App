package dev.jesusmolano.expenselog.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.model.AppTheme
import dev.jesusmolano.expenselog.core.model.CategoryTone

enum class TabIndicatorStyle { TOP_BAR, FLOATING_PILL }

enum class SegmentedStyle { UNDERLINE_TICK, TONAL_PILL }

/**
 * Tokens cromáticos y geométricos de las 6 paletas Noctalia diferenciadas.
 * Además del color, cada tema define radios, forma de controles, filetes e indicadores.
 */
@Immutable
data class InstrumentPalette(
    val theme: AppTheme,
    val displayName: String,
    val subtitle: String,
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
    val checkboxCornerDp: Int,
    val switchCornerDp: Int,
    val dividerThicknessDp: Float,
    val dividerAlpha: Float,
    val tabIndicatorStyle: TabIndicatorStyle,
    val segmentedStyle: SegmentedStyle,
) {
    val radiusBase: Dp get() = radiusBaseDp.dp
    val radiusSheet: Dp get() = (radiusBaseDp + 8).dp
    val radiusSmall: Dp get() = maxOf(radiusBaseDp - 2, 2).dp
    val checkboxCorner: Dp get() = checkboxCornerDp.dp
    val switchCorner: Dp get() = switchCornerDp.dp
    val dividerThickness: Dp get() = dividerThicknessDp.dp

    /** Tonos mate calibrados por categoría para barras cromáticas mínimas de 3 dp. */
    fun categoryToneColor(tone: CategoryTone): Color = when (tone) {
        CategoryTone.GREEN -> statusPaid
        CategoryTone.BLUE -> statusInfo
        CategoryTone.ORANGE -> statusWarning
        CategoryTone.ROSE -> statusError
        CategoryTone.VIOLET -> if (isLight) Color(0xFF6B4E8E) else Color(0xFFB39AD6)
        CategoryTone.SLATE -> borderControl
    }
}

object NoctaliaPalettes {
    val FieldInstrument =
        InstrumentPalette(
            theme = AppTheme.FIELD_INSTRUMENT,
            displayName = "Field Instrument",
            subtitle = "Grafito · 4 dp",
            isLight = false,
            bg = Color(0xFF141412),
            surface = Color(0xFF1B1B18),
            surfaceVariant = Color(0xFF252420),
            surfaceHover = Color(0xFF31302A),
            textPrimary = Color(0xFFF0EEE8),
            textSecondary = Color(0xFFBEBBAE),
            textMuted = Color(0xFFA39F95),
            accent = Color(0xFFFF5500),
            onAccent = Color(0xFF120904),
            accentText = Color(0xFFFF8447),
            borderHairline = Color(0xFF3E3D37),
            borderControl = Color(0xFF7B786F),
            statusPaid = Color(0xFF7EC291),
            statusWarning = Color(0xFFE5B454),
            statusError = Color(0xFFF06E6E),
            statusInfo = Color(0xFF7EAAC7),
            radiusBaseDp = 4,
            checkboxCornerDp = 3,
            switchCornerDp = 6,
            dividerThicknessDp = 0.75f,
            dividerAlpha = 0.85f,
            tabIndicatorStyle = TabIndicatorStyle.TOP_BAR,
            segmentedStyle = SegmentedStyle.UNDERLINE_TICK,
        )

    val ObsidianAmber =
        InstrumentPalette(
            theme = AppTheme.OBSIDIAN_AMBER,
            displayName = "Obsidian Amber",
            subtitle = "OLED · 14 dp",
            isLight = false,
            bg = Color(0xFF000000),
            surface = Color(0xFF0A0907),
            surfaceVariant = Color(0xFF16130E),
            surfaceHover = Color(0xFF241F15),
            textPrimary = Color(0xFFF7F3EA),
            textSecondary = Color(0xFFD6CEBE),
            textMuted = Color(0xFFB9B09D),
            accent = Color(0xFFFFC857),
            onAccent = Color(0xFF241600),
            accentText = Color(0xFFFFC857),
            borderHairline = Color(0xFF383226),
            borderControl = Color(0xFF7D725D),
            statusPaid = Color(0xFF9CCF70),
            statusWarning = Color(0xFFFFAE38),
            statusError = Color(0xFFFF7373),
            statusInfo = Color(0xFF8DC6B0),
            radiusBaseDp = 14,
            checkboxCornerDp = 8,
            switchCornerDp = 14,
            dividerThicknessDp = 0.5f,
            dividerAlpha = 0.58f,
            tabIndicatorStyle = TabIndicatorStyle.FLOATING_PILL,
            segmentedStyle = SegmentedStyle.TONAL_PILL,
        )

    val JadeTerrace =
        InstrumentPalette(
            theme = AppTheme.JADE_TERRACE,
            displayName = "Jade Terrace",
            subtitle = "Bosque · 16 dp",
            isLight = false,
            bg = Color(0xFF0E1713),
            surface = Color(0xFF14211B),
            surfaceVariant = Color(0xFF1D2F27),
            surfaceHover = Color(0xFF273E34),
            textPrimary = Color(0xFFECF4EF),
            textSecondary = Color(0xFFBDD0C6),
            textMuted = Color(0xFF9DB6A9),
            accent = Color(0xFF3FD49B),
            onAccent = Color(0xFF041A12),
            accentText = Color(0xFF4CE0A7),
            borderHairline = Color(0xFF2F463B),
            borderControl = Color(0xFF6E8B7D),
            statusPaid = Color(0xFF6CE0B3),
            statusWarning = Color(0xFFE2BE74),
            statusError = Color(0xFFF68888),
            statusInfo = Color(0xFF86C9B8),
            radiusBaseDp = 16,
            checkboxCornerDp = 13,
            switchCornerDp = 14,
            dividerThicknessDp = 0.5f,
            dividerAlpha = 0.68f,
            tabIndicatorStyle = TabIndicatorStyle.FLOATING_PILL,
            segmentedStyle = SegmentedStyle.TONAL_PILL,
        )

    val MeridianSlate =
        InstrumentPalette(
            theme = AppTheme.MERIDIAN_ISLANDS,
            displayName = "Meridian Slate",
            subtitle = "Noche · 10 dp",
            isLight = false,
            bg = Color(0xFF0F1724),
            surface = Color(0xFF162133),
            surfaceVariant = Color(0xFF202F47),
            surfaceHover = Color(0xFF2A3E5C),
            textPrimary = Color(0xFFEFF4FA),
            textSecondary = Color(0xFFBCC9DC),
            textMuted = Color(0xFF9EB0CA),
            accent = Color(0xFF5ED3E6),
            onAccent = Color(0xFF06171C),
            accentText = Color(0xFF6EDBF0),
            borderHairline = Color(0xFF314461),
            borderControl = Color(0xFF738AA8),
            statusPaid = Color(0xFF74D4AB),
            statusWarning = Color(0xFFECC062),
            statusError = Color(0xFFFA8E97),
            statusInfo = Color(0xFF8DB4F0),
            radiusBaseDp = 10,
            checkboxCornerDp = 6,
            switchCornerDp = 12,
            dividerThicknessDp = 0.5f,
            dividerAlpha = 0.72f,
            tabIndicatorStyle = TabIndicatorStyle.FLOATING_PILL,
            segmentedStyle = SegmentedStyle.TONAL_PILL,
        )

    val WashiPaper =
        InstrumentPalette(
            theme = AppTheme.WASHI_PAPER,
            displayName = "Washi Paper",
            subtitle = "Papel · 6 dp",
            isLight = true,
            bg = Color(0xFFF4EFE5),
            surface = Color(0xFFFCF9F3),
            surfaceVariant = Color(0xFFEAE2D3),
            surfaceHover = Color(0xFFDFD6C5),
            textPrimary = Color(0xFF1D1915),
            textSecondary = Color(0xFF463E34),
            textMuted = Color(0xFF595045),
            accent = Color(0xFFB93D25),
            onAccent = Color(0xFFFAF7F2),
            accentText = Color(0xFF962C18),
            borderHairline = Color(0xFFC8BFAF),
            borderControl = Color(0xFF7A7061),
            statusPaid = Color(0xFF2F5E2B),
            statusWarning = Color(0xFF7C5613),
            statusError = Color(0xFFAE2828),
            statusInfo = Color(0xFF264F61),
            radiusBaseDp = 6,
            checkboxCornerDp = 4,
            switchCornerDp = 8,
            dividerThicknessDp = 0.75f,
            dividerAlpha = 0.85f,
            tabIndicatorStyle = TabIndicatorStyle.TOP_BAR,
            segmentedStyle = SegmentedStyle.UNDERLINE_TICK,
        )

    val NordicDay =
        InstrumentPalette(
            theme = AppTheme.NORDIC_DAY,
            displayName = "Nordic Day",
            subtitle = "Día · 14 dp",
            isLight = true,
            bg = Color(0xFFEDF2F7),
            surface = Color(0xFFF9FBFD),
            surfaceVariant = Color(0xFFDFE7F0),
            surfaceHover = Color(0xFFD2DDEA),
            textPrimary = Color(0xFF101B29),
            textSecondary = Color(0xFF36485E),
            textMuted = Color(0xFF495C73),
            accent = Color(0xFF0B6B82),
            onAccent = Color(0xFFF5FAFC),
            accentText = Color(0xFF095B6E),
            borderHairline = Color(0xFFBCC9D8),
            borderControl = Color(0xFF687B91),
            statusPaid = Color(0xFF1D6344),
            statusWarning = Color(0xFF7C540E),
            statusError = Color(0xFFB22732),
            statusInfo = Color(0xFF1B4E7A),
            radiusBaseDp = 14,
            checkboxCornerDp = 13,
            switchCornerDp = 14,
            dividerThicknessDp = 0.5f,
            dividerAlpha = 0.7f,
            tabIndicatorStyle = TabIndicatorStyle.FLOATING_PILL,
            segmentedStyle = SegmentedStyle.TONAL_PILL,
        )

    val all: List<InstrumentPalette> =
        listOf(
            FieldInstrument,
            ObsidianAmber,
            JadeTerrace,
            MeridianSlate,
            WashiPaper,
            NordicDay,
        )

    fun of(theme: AppTheme): InstrumentPalette = all.firstOrNull { it.theme == theme } ?: FieldInstrument
}
