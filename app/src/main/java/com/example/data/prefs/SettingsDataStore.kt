package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.goftarkhaniDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "goftarkhani_settings"
)

enum class AppThemeMode(val key: String, val labelFa: String) {
    SYSTEM("SYSTEM", "پیروی از سیستم"),
    LIGHT("LIGHT", "روز"),
    DARK("DARK", "شب"),
    PAPER("PAPER", "کاغذی");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: LIGHT
    }
}

data class ReaderSettings(
    val hasEnteredApp: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val fontSizeSp: Float = 17f,
    val uiFontScale: Float = 1.0f,
    val lineHeightMultiplier: Float = 1.75f,
    val horizontalMarginDp: Int = 20,
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
    val autoCloudBackupEnabled: Boolean = true,
    val aiModelId: String = "gemini-3.5-flash-lite",
    val aiThinkingLevel: String = "MINIMAL",
    val aiAdvancedUnlocked: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val ttsSpeedRate: Float = 1.0f,
    val ttsTonePreset: String = "MALE_DEEP",
    val settingsUpdatedAtMs: Long = 0L
)

class SettingsDataStore(context: Context) {
    private val dataStore = context.goftarkhaniDataStore

    private object Keys {
        val HAS_ENTERED = booleanPreferencesKey("has_entered_app")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val UI_FONT_SCALE = floatPreferencesKey("ui_font_scale")
        val LINE_HEIGHT_MULT = floatPreferencesKey("line_height_multiplier")
        val HORIZONTAL_MARGIN_DP = intPreferencesKey("horizontal_margin_dp")
        val REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val AUTO_CLOUD_BACKUP = booleanPreferencesKey("auto_cloud_backup_enabled")
        val AI_MODEL_ID = stringPreferencesKey("ai_model_id")
        val AI_THINKING_LEVEL = stringPreferencesKey("ai_thinking_level")
        val AI_ADVANCED_UNLOCKED = booleanPreferencesKey("ai_advanced_unlocked")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val TTS_SPEED_RATE = floatPreferencesKey("tts_speed_rate")
        val TTS_TONE_PRESET = stringPreferencesKey("tts_tone_preset")
        val SETTINGS_UPDATED_AT = longPreferencesKey("settings_updated_at_ms")
        val DELETED_AI_ARCHIVE_IDS = stringSetPreferencesKey("deleted_ai_archive_ids")
        val SYNCED_MESSAGE_SOURCE_KEYS = stringSetPreferencesKey("synced_message_source_keys")
        val PENDING_CLOUD_BACKUP = booleanPreferencesKey("pending_cloud_backup")
    }

    val settings: Flow<ReaderSettings> = dataStore.data.map { prefs ->
        ReaderSettings(
            hasEnteredApp = prefs[Keys.HAS_ENTERED] ?: false,
            themeMode = AppThemeMode.fromKey(prefs[Keys.THEME_MODE] ?: AppThemeMode.LIGHT.key),
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 17f).coerceIn(13f, 28f),
            uiFontScale = (prefs[Keys.UI_FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.35f),
            lineHeightMultiplier = (prefs[Keys.LINE_HEIGHT_MULT] ?: 1.75f).coerceIn(1.35f, 2.3f),
            horizontalMarginDp = (prefs[Keys.HORIZONTAL_MARGIN_DP] ?: 20).coerceIn(12, 40),
            reduceTransparency = prefs[Keys.REDUCE_TRANSPARENCY] ?: false,
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
            autoCloudBackupEnabled = prefs[Keys.AUTO_CLOUD_BACKUP] ?: true,
            aiModelId = prefs[Keys.AI_MODEL_ID] ?: "gemini-3.5-flash-lite",
            aiThinkingLevel = prefs[Keys.AI_THINKING_LEVEL] ?: "MINIMAL",
            aiAdvancedUnlocked = prefs[Keys.AI_ADVANCED_UNLOCKED] ?: false,
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            ttsSpeedRate = (prefs[Keys.TTS_SPEED_RATE] ?: 1.0f).coerceIn(0.75f, 2.0f),
            ttsTonePreset = prefs[Keys.TTS_TONE_PRESET] ?: "MALE_DEEP",
            settingsUpdatedAtMs = prefs[Keys.SETTINGS_UPDATED_AT] ?: 0L
        )
    }

    suspend fun getDeletedAiArchiveIds(): Set<String> =
        dataStore.data.first()[Keys.DELETED_AI_ARCHIVE_IDS] ?: emptySet()

    suspend fun addDeletedAiArchiveId(qaId: String) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.DELETED_AI_ARCHIVE_IDS] ?: emptySet()
            prefs[Keys.DELETED_AI_ARCHIVE_IDS] = current + qaId
        }
    }

    suspend fun getSyncedMessageSourceKeys(): Set<String> =
        dataStore.data.first()[Keys.SYNCED_MESSAGE_SOURCE_KEYS] ?: emptySet()

    suspend fun hasPendingCloudBackup(): Boolean =
        dataStore.data.first()[Keys.PENDING_CLOUD_BACKUP] ?: false

    suspend fun setPendingCloudBackup(pending: Boolean) {
        dataStore.edit { it[Keys.PENDING_CLOUD_BACKUP] = pending }
    }

    suspend fun addSyncedMessageSourceKeys(keys: Collection<String>) {
        if (keys.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.SYNCED_MESSAGE_SOURCE_KEYS] ?: emptySet()
            prefs[Keys.SYNCED_MESSAGE_SOURCE_KEYS] = current + keys
        }
    }

    suspend fun setHasEnteredApp(entered: Boolean) {
        dataStore.edit { it[Keys.HAS_ENTERED] = entered }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit {
            it[Keys.THEME_MODE] = mode.key
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setFontSizeSp(sizeSp: Float) {
        dataStore.edit {
            it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(13f, 28f)
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setUiFontScale(scale: Float) {
        dataStore.edit {
            it[Keys.UI_FONT_SCALE] = scale.coerceIn(0.85f, 1.35f)
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setLineHeightMultiplier(mult: Float) {
        dataStore.edit {
            it[Keys.LINE_HEIGHT_MULT] = mult.coerceIn(1.35f, 2.3f)
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setHorizontalMarginDp(marginDp: Int) {
        dataStore.edit {
            it[Keys.HORIZONTAL_MARGIN_DP] = marginDp.coerceIn(12, 40)
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setReduceTransparency(enabled: Boolean) {
        dataStore.edit {
            it[Keys.REDUCE_TRANSPARENCY] = enabled
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setReduceMotion(enabled: Boolean) {
        dataStore.edit {
            it[Keys.REDUCE_MOTION] = enabled
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setAutoCloudBackupEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_CLOUD_BACKUP] = enabled }
    }

    suspend fun setAiModel(modelId: String, thinkingLevel: String) {
        dataStore.edit {
            it[Keys.AI_MODEL_ID] = modelId
            it[Keys.AI_THINKING_LEVEL] = thinkingLevel
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setAiAdvancedUnlocked(unlocked: Boolean) {
        dataStore.edit {
            it[Keys.AI_ADVANCED_UNLOCKED] = unlocked
            if (!unlocked) {
                it[Keys.AI_MODEL_ID] = "gemini-3.5-flash-lite"
                it[Keys.AI_THINKING_LEVEL] = "MINIMAL"
            }
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setTtsSpeedRate(rate: Float) {
        dataStore.edit {
            it[Keys.TTS_SPEED_RATE] = rate.coerceIn(0.75f, 2.0f)
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setTtsTonePreset(presetKey: String) {
        dataStore.edit {
            it[Keys.TTS_TONE_PRESET] = presetKey
            it[Keys.SETTINGS_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun applyCloudSettings(
        themeMode: AppThemeMode,
        fontSizeSp: Float,
        uiFontScale: Float,
        lineHeightMultiplier: Float,
        horizontalMarginDp: Int,
        reduceTransparency: Boolean,
        reduceMotion: Boolean,
        ttsSpeedRate: Float,
        ttsTonePreset: String,
        aiModelId: String?,
        aiThinkingLevel: String?,
        clientUpdatedAtMs: Long
    ) {
        dataStore.edit {
            it[Keys.THEME_MODE] = themeMode.key
            it[Keys.FONT_SIZE_SP] = fontSizeSp.coerceIn(13f, 28f)
            it[Keys.UI_FONT_SCALE] = uiFontScale.coerceIn(0.85f, 1.35f)
            it[Keys.LINE_HEIGHT_MULT] = lineHeightMultiplier.coerceIn(1.35f, 2.3f)
            it[Keys.HORIZONTAL_MARGIN_DP] = horizontalMarginDp.coerceIn(12, 40)
            it[Keys.REDUCE_TRANSPARENCY] = reduceTransparency
            it[Keys.REDUCE_MOTION] = reduceMotion
            it[Keys.TTS_SPEED_RATE] = ttsSpeedRate.coerceIn(0.75f, 2.0f)
            it[Keys.TTS_TONE_PRESET] = ttsTonePreset
            if (!aiModelId.isNullOrBlank()) it[Keys.AI_MODEL_ID] = aiModelId
            if (!aiThinkingLevel.isNullOrBlank()) it[Keys.AI_THINKING_LEVEL] = aiThinkingLevel
            it[Keys.SETTINGS_UPDATED_AT] = clientUpdatedAtMs
        }
    }
}
