package dev.jesusmolano.expenselog.core.model

enum class AppTheme(
    val id: String,
) {
    FIELD_INSTRUMENT("field-instrument"),
    OBSIDIAN_AMBER("obsidian-amber"),
    JADE_TERRACE("jade-terrace"),
    MERIDIAN_ISLANDS("meridian-islands"),
    WASHI_PAPER("washi-paper"),
    NORDIC_DAY("nordic-day"),
    ;

    companion object {
        val DEFAULT: AppTheme = FIELD_INSTRUMENT
        const val LEGACY_WEB_DEFAULT_ID: String = "vice-afterglow"

        fun normalize(value: String?): AppTheme = when (value) {
            "sumi-ink", "atlas" -> FIELD_INSTRUMENT
            "kuroi-carbon" -> OBSIDIAN_AMBER
            "nord", "tokyo-night", "vice-afterglow", "catppuccin", "rose-pine", "dracula", "dark" -> MERIDIAN_ISLANDS
            "light" -> WASHI_PAPER
            else -> entries.firstOrNull { it.id == value } ?: DEFAULT
        }
    }
}
