package dev.jesusmolano.expenselog.core.model

enum class AppTheme(
    val id: String,
) {
    FIELD_INSTRUMENT("field-instrument"),
    WASHI_PAPER("washi-paper"),
    SUMI_INK("sumi-ink"),
    OBSIDIAN_AMBER("obsidian-amber"),
    JADE_TERRACE("jade-terrace"),
    KUROI_CARBON("kuroi-carbon"),
    MERIDIAN_ISLANDS("meridian-islands"),
    ATLAS("atlas"),
    VICE_AFTERGLOW("vice-afterglow"),
    ;

    companion object {
        val DEFAULT: AppTheme = FIELD_INSTRUMENT

        fun normalize(value: String?): AppTheme =
            when (value) {
                "nord", "tokyo-night" -> MERIDIAN_ISLANDS
                "catppuccin", "rose-pine", "dracula", "dark", "light" -> VICE_AFTERGLOW
                else -> entries.firstOrNull { it.id == value } ?: DEFAULT
            }
    }
}
