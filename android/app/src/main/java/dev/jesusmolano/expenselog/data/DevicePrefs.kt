package dev.jesusmolano.expenselog.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.jesusmolano.expenselog.core.model.AppTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class HapticKind { STEP, DONE, LIMIT, THRESHOLD, HOLD, SELECT, TOGGLE }

enum class HapticLevel(
    val id: String,
    val label: String,
) {
    OFF("off", "No"),
    SOFT("soft", "Suave"),
    NORMAL("normal", "Normal"),
    STRONG("strong", "Firme"),
    ;

    fun allows(kind: HapticKind): Boolean = when (this) {
        OFF -> false
        SOFT -> kind in SOFT_KINDS
        NORMAL, STRONG -> true
    }

    val firmTicks: Boolean get() = this == STRONG
    val lightTicks: Boolean get() = this == SOFT

    companion object {
        fun parse(id: String?): HapticLevel = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

private val SOFT_KINDS = setOf(HapticKind.STEP, HapticKind.DONE, HapticKind.SELECT, HapticKind.TOGGLE)

enum class MotionStyle(
    val id: String,
    val label: String,
) {
    SERENE("serene", "Sereno"),
    EXPRESSIVE("expressive", "Expresivo"),
    ;

    val enterRiseDp: Int get() = if (this == EXPRESSIVE) 20 else 12
    val pressedScale: Float get() = if (this == EXPRESSIVE) 0.90f else 0.96f
    val enterScale: Float get() = if (this == EXPRESSIVE) 0.96f else 1f

    companion object {
        fun parse(id: String?): MotionStyle = entries.firstOrNull { it.id == id } ?: SERENE
    }
}

data class DeviceSettings(
    val theme: AppTheme = AppTheme.FIELD_INSTRUMENT,
    val hapticLevel: HapticLevel = HapticLevel.NORMAL,
    val motionStyle: MotionStyle = MotionStyle.SERENE,
    val dismissedCloseMonth: String? = null,
    val dismissedSalaryPrompt: String? = null,
    val deliveredReminders: Set<String> = emptySet(),
    val scheduledReminderIds: Set<String> = emptySet(),
    val rawCloudBackedUp: Boolean = false,
)

private val Context.devicePrefsDataStore by preferencesDataStore(name = "device_prefs")

/**
 * Preferencias locales del dispositivo. El tema Noctalia vive aquí y nunca se escribe en Supabase
 * para no alterar la selección de la web congelada.
 */
class DevicePrefs(
    private val context: Context,
) {
    private val themeKey = stringPreferencesKey("theme_id")
    private val hapticKey = stringPreferencesKey("haptic_level")
    private val motionKey = stringPreferencesKey("motion_style")
    private val dismissedCloseKey = stringPreferencesKey("dismissed_close_month")
    private val dismissedSalaryKey = stringPreferencesKey("dismissed_salary_prompt")
    private val deliveredRemindersKey = stringSetPreferencesKey("delivered_reminders")
    private val scheduledReminderIdsKey = stringSetPreferencesKey("scheduled_reminder_ids")
    private val rawCloudBackedUpKey = booleanPreferencesKey("raw_cloud_backed_up")

    val settingsFlow: Flow<DeviceSettings> =
        context.devicePrefsDataStore.data.map { prefs ->
            DeviceSettings(
                theme = AppTheme.normalize(prefs[themeKey] ?: AppTheme.DEFAULT.id),
                hapticLevel = HapticLevel.parse(prefs[hapticKey]),
                motionStyle = MotionStyle.parse(prefs[motionKey]),
                dismissedCloseMonth = prefs[dismissedCloseKey],
                dismissedSalaryPrompt = prefs[dismissedSalaryKey],
                deliveredReminders = prefs[deliveredRemindersKey] ?: emptySet(),
                scheduledReminderIds = prefs[scheduledReminderIdsKey] ?: emptySet(),
                rawCloudBackedUp = prefs[rawCloudBackedUpKey] ?: false,
            )
        }

    suspend fun current(): DeviceSettings = settingsFlow.first()

    suspend fun setTheme(theme: AppTheme) {
        context.devicePrefsDataStore.edit { it[themeKey] = theme.id }
    }

    suspend fun setHapticLevel(level: HapticLevel) {
        context.devicePrefsDataStore.edit { it[hapticKey] = level.id }
    }

    suspend fun setMotionStyle(style: MotionStyle) {
        context.devicePrefsDataStore.edit { it[motionKey] = style.id }
    }

    suspend fun dismissCloseMonth(monthId: String) {
        context.devicePrefsDataStore.edit { it[dismissedCloseKey] = monthId }
    }

    suspend fun dismissSalaryPrompt(monthId: String) {
        context.devicePrefsDataStore.edit { it[dismissedSalaryKey] = monthId }
    }

    suspend fun markReminderDelivered(key: String) {
        context.devicePrefsDataStore.edit { prefs ->
            val updated = (prefs[deliveredRemindersKey] ?: emptySet()) + key
            // Limita el tamaño histórico conservando las claves más recientes.
            prefs[deliveredRemindersKey] = updated.toList().takeLast(250).toSet()
        }
    }

    suspend fun setScheduledReminderIds(ids: Set<Int>) {
        context.devicePrefsDataStore.edit { prefs ->
            prefs[scheduledReminderIdsKey] = ids.map { it.toString() }.toSet()
        }
    }

    suspend fun setRawCloudBackedUp(backedUp: Boolean) {
        context.devicePrefsDataStore.edit { it[rawCloudBackedUpKey] = backedUp }
    }
}
