package com.suci.vocab.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "suci_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色纸感"),
    DARK("深色护眼");

    companion object {
        fun fromCode(code: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: SYSTEM
    }
}

enum class TtsAccent(val label: String) {
    US("美式 US"),
    UK("英式 UK");

    companion object {
        fun fromCode(code: String?): TtsAccent =
            entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: US
    }
}

data class UserSettings(
    val activeProfileId: Long = 1L,
    val activeWordbookId: Long = -1L,
    val dailyNewTarget: Int = 20,
    val dailyReviewLimit: Int = 60,
    val mistakeGraduationStreak: Int = 3,
    val defaultStudyMode: String = "MIXED",
    val autoPronounce: Boolean = true,
    val preferOnlineAudio: Boolean = true,
    val ttsAccent: TtsAccent = TtsAccent.US,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showPhoneticOnFront: Boolean = true,
    val aiProviderPreset: String = "ZHIPU",
    val aiBaseUrl: String = "https://open.bigmodel.cn/api/paas/v4",
    val aiModel: String = "glm-4v-flash",
    val aiApiKey: String = ""
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
        val ACTIVE_WORDBOOK_ID = longPreferencesKey("active_wordbook_id")
        val DAILY_NEW_TARGET = intPreferencesKey("daily_new_target")
        val DAILY_REVIEW_LIMIT = intPreferencesKey("daily_review_limit")
        val MISTAKE_GRADUATION_STREAK = intPreferencesKey("mistake_graduation_streak")
        val DEFAULT_STUDY_MODE = stringPreferencesKey("default_study_mode")
        val AUTO_PRONOUNCE = booleanPreferencesKey("auto_pronounce")
        val PREFER_ONLINE_AUDIO = booleanPreferencesKey("prefer_online_audio")
        val TTS_ACCENT = stringPreferencesKey("tts_accent")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_PHONETIC_ON_FRONT = booleanPreferencesKey("show_phonetic_on_front")
        val AI_PROVIDER_PRESET = stringPreferencesKey("ai_provider_preset")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: 1L,
            activeWordbookId = prefs[Keys.ACTIVE_WORDBOOK_ID] ?: -1L,
            dailyNewTarget = prefs[Keys.DAILY_NEW_TARGET] ?: 20,
            dailyReviewLimit = prefs[Keys.DAILY_REVIEW_LIMIT] ?: 60,
            mistakeGraduationStreak = prefs[Keys.MISTAKE_GRADUATION_STREAK] ?: 3,
            defaultStudyMode = prefs[Keys.DEFAULT_STUDY_MODE] ?: "MIXED",
            autoPronounce = prefs[Keys.AUTO_PRONOUNCE] ?: true,
            preferOnlineAudio = prefs[Keys.PREFER_ONLINE_AUDIO] ?: true,
            ttsAccent = TtsAccent.fromCode(prefs[Keys.TTS_ACCENT]),
            themeMode = ThemeMode.fromCode(prefs[Keys.THEME_MODE]),
            showPhoneticOnFront = prefs[Keys.SHOW_PHONETIC_ON_FRONT] ?: true,
            aiProviderPreset = prefs[Keys.AI_PROVIDER_PRESET] ?: "ZHIPU",
            aiBaseUrl = prefs[Keys.AI_BASE_URL] ?: "https://open.bigmodel.cn/api/paas/v4",
            aiModel = prefs[Keys.AI_MODEL] ?: "glm-4v-flash",
            aiApiKey = prefs[Keys.AI_API_KEY] ?: ""
        )
    }

    suspend fun setActiveProfileId(id: Long) {
        context.dataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = id }
    }

    suspend fun setActiveWordbookId(id: Long) {
        context.dataStore.edit { it[Keys.ACTIVE_WORDBOOK_ID] = id }
    }

    suspend fun setDailyNewTarget(target: Int) {
        context.dataStore.edit { it[Keys.DAILY_NEW_TARGET] = target }
    }

    suspend fun setMistakeGraduationStreak(streak: Int) {
        context.dataStore.edit { it[Keys.MISTAKE_GRADUATION_STREAK] = streak }
    }

    suspend fun setDefaultStudyMode(mode: String) {
        context.dataStore.edit { it[Keys.DEFAULT_STUDY_MODE] = mode }
    }

    suspend fun setAutoPronounce(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PRONOUNCE] = enabled }
    }

    suspend fun setPreferOnlineAudio(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PREFER_ONLINE_AUDIO] = enabled }
    }

    suspend fun setTtsAccent(accent: TtsAccent) {
        context.dataStore.edit { it[Keys.TTS_ACCENT] = accent.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setShowPhoneticOnFront(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_PHONETIC_ON_FRONT] = show }
    }

    suspend fun saveAiVisionConfig(
        preset: String,
        baseUrl: String,
        model: String,
        apiKey: String
    ) {
        context.dataStore.edit {
            it[Keys.AI_PROVIDER_PRESET] = preset
            it[Keys.AI_BASE_URL] = baseUrl.trim()
            it[Keys.AI_MODEL] = model.trim()
            it[Keys.AI_API_KEY] = apiKey.trim()
        }
    }
}
