package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.TextFold
import java.text.Collator
import java.util.Locale

data class PresetExpenseCategory(
    val name: String,
    val icon: String,
    val tone: CategoryTone,
)

data class CategoryInput(
    val name: String,
    val tone: CategoryTone,
    val icon: String? = null,
)

enum class CategoryNameError { EMPTY, TOO_LONG, DUPLICATE }

data class CategoryOption(
    val name: String,
    val icon: String,
    val tone: CategoryTone,
    val id: String? = null,
    val custom: Boolean,
)

data class CategoryUsage(
    val templates: Int,
    val occurrences: Int,
)

object Categories {
    const val CUSTOM_CATEGORY_ICON = "Tag"
    const val CATEGORY_NAME_MAX_LENGTH = 30

    val PRESETS: List<PresetExpenseCategory> =
        listOf(
            PresetExpenseCategory("Casa", "Home", CategoryTone.GREEN),
            PresetExpenseCategory("Alimentacion", "Utensils", CategoryTone.ORANGE),
            PresetExpenseCategory("Servicios", "WalletCards", CategoryTone.BLUE),
            PresetExpenseCategory("Suscripciones", "Sparkles", CategoryTone.VIOLET),
            PresetExpenseCategory("Vehiculo", "Car", CategoryTone.ORANGE),
            PresetExpenseCategory("Transporte", "TrainFront", CategoryTone.BLUE),
            PresetExpenseCategory("Salud", "HeartPulse", CategoryTone.ROSE),
            PresetExpenseCategory("Deporte", "Dumbbell", CategoryTone.GREEN),
            PresetExpenseCategory("Deudas", "CreditCard", CategoryTone.ROSE),
            PresetExpenseCategory("Ahorro", "PiggyBank", CategoryTone.GREEN),
            PresetExpenseCategory("Ocio", "Gamepad2", CategoryTone.VIOLET),
            PresetExpenseCategory("Educacion/Trabajo", "BriefcaseBusiness", CategoryTone.BLUE),
            PresetExpenseCategory("Mascotas", "PawPrint", CategoryTone.GREEN),
            PresetExpenseCategory("Personal", "User", CategoryTone.GREEN),
            PresetExpenseCategory("General", "WalletCards", CategoryTone.SLATE),
        )

    private val esLabels =
        mapOf(
            "casa" to "Casa",
            "alimentacion" to "Alimentación",
            "servicios" to "Servicios",
            "suscripciones" to "Suscripciones",
            "vehiculo" to "Vehículo",
            "transporte" to "Transporte",
            "salud" to "Salud",
            "deporte" to "Deporte",
            "deudas" to "Deudas",
            "ahorro" to "Ahorro",
            "ocio" to "Ocio",
            "educacion/trabajo" to "Educación/Trabajo",
            "mascotas" to "Mascotas",
            "personal" to "Personal",
            "general" to "General",
        )

    private val enLabels =
        mapOf(
            "casa" to "Home",
            "alimentacion" to "Food",
            "servicios" to "Utilities",
            "suscripciones" to "Subscriptions",
            "vehiculo" to "Vehicle",
            "transporte" to "Transport",
            "salud" to "Health",
            "deporte" to "Sports",
            "deudas" to "Debt",
            "ahorro" to "Savings",
            "ocio" to "Leisure",
            "educacion/trabajo" to "Education/Work",
            "mascotas" to "Pets",
            "personal" to "Personal",
            "general" to "General",
        )

    fun label(
        name: String,
        language: AppLanguage = AppLanguage.ES,
    ): String {
        val folded = TextFold.fold(name)
        val map = if (language == AppLanguage.EN) enLabels else esLabels
        return map[folded] ?: name
    }

    fun findPreset(name: String): PresetExpenseCategory? {
        val folded = TextFold.fold(name)
        return PRESETS.firstOrNull { TextFold.fold(it.name) == folded }
    }

    fun resolvePreset(name: String): PresetExpenseCategory = findPreset(name) ?: PRESETS.last()

    fun newCategoryFields(
        name: String,
        tone: CategoryTone? = null,
        icon: String? = null,
    ): Triple<String, String, CategoryTone> {
        val preset = findPreset(name)
        return Triple(
            preset?.name ?: name.trim().take(CATEGORY_NAME_MAX_LENGTH),
            icon?.trim()?.takeIf { it.isNotEmpty() } ?: preset?.icon ?: CUSTOM_CATEGORY_ICON,
            tone ?: preset?.tone ?: CategoryTone.SLATE,
        )
    }

    fun validateName(
        categories: List<ExpenseCategory>,
        name: String,
        exceptId: String? = null,
    ): CategoryNameError? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return CategoryNameError.EMPTY
        if (trimmed.length > CATEGORY_NAME_MAX_LENGTH) return CategoryNameError.TOO_LONG
        val folded = TextFold.fold(trimmed)
        val taken = categories.any { it.id != exceptId && TextFold.fold(it.name) == folded }
        return if (taken) CategoryNameError.DUPLICATE else null
    }

    fun buildOptions(categories: List<ExpenseCategory>): List<CategoryOption> {
        val byName = categories.associateBy { TextFold.fold(it.name) }
        val presetOptions =
            PRESETS.map { preset ->
                val stored = byName[TextFold.fold(preset.name)]
                CategoryOption(
                    name = preset.name,
                    icon = preset.icon,
                    tone = stored?.tone ?: preset.tone,
                    id = stored?.id,
                    custom = false,
                )
            }
        val presetNames = PRESETS.map { TextFold.fold(it.name) }.toSet()
        val collator =
            Collator.getInstance(Locale.forLanguageTag("es-ES")).apply {
                strength = Collator.PRIMARY
            }
        val customOptions =
            categories
                .filter { TextFold.fold(it.name) !in presetNames }
                .sortedWith { a, b -> collator.compare(a.name, b.name) }
                .map {
                    CategoryOption(
                        name = it.name,
                        icon = it.icon.ifEmpty { CUSTOM_CATEGORY_ICON },
                        tone = it.tone,
                        id = it.id,
                        custom = true,
                    )
                }
        return presetOptions + customOptions
    }

    fun usage(
        store: ExpenseStore,
        categoryId: String,
    ): CategoryUsage = CategoryUsage(
        templates = store.templates.count { it.categoryId == categoryId },
        occurrences = store.overrides.count { it.categoryId == categoryId },
    )

    fun resolveCategoryName(
        label: String,
        existingNames: List<String> = emptyList(),
        aliases: Boolean = true,
    ): String {
        val folded = TextFold.fold(label)
        if (folded.isEmpty()) return "General"
        existingNames.firstOrNull { TextFold.fold(it) == folded }?.let { return it }
        PRESETS
            .firstOrNull { preset ->
                listOf(preset.name, label(preset.name, AppLanguage.ES), label(preset.name, AppLanguage.EN))
                    .any { TextFold.fold(it) == folded }
            }?.let { return it.name }
        if (aliases) {
            dev.jesusmolano.expenselog.core.capture.ExpenseCapture.matchCategoryName(label, emptyList())?.let {
                return it
            }
        }
        return label.trim().take(CATEGORY_NAME_MAX_LENGTH)
    }
}
