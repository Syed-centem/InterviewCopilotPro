package com.interviewcopilot.core.database.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.interviewcopilot.core.model.AnswerToneMode
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "interview_copilot_prefs"
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val preferences: Flow<UserPreferences> = context.userPrefsDataStore.data.map { prefs ->
        val engineName = prefs[KEY_ENGINE] ?: AudioEngineMode.ON_DEVICE.name
        val engine = runCatching { AudioEngineMode.valueOf(engineName) }
            .getOrDefault(AudioEngineMode.ON_DEVICE)
        val toneName = prefs[KEY_TONE_MODE] ?: AnswerToneMode.BALANCED_60S.name
        val tone = runCatching { AnswerToneMode.valueOf(toneName) }
            .getOrDefault(AnswerToneMode.BALANCED_60S)
        UserPreferences(
            activePersonaId = prefs[KEY_ACTIVE_PERSONA_ID] ?: 1L,
            audioEngineMode = engine,
            captureSystemAudio = prefs[KEY_CAPTURE_SYSTEM_AUDIO] ?: false,
            teleprompterFontSizeSp = prefs[KEY_FONT_SIZE] ?: 20f,
            teleprompterScrollSpeed = prefs[KEY_SCROLL_SPEED] ?: 1.0f,
            overlayOpacity = prefs[KEY_OVERLAY_OPACITY] ?: 0.88f,
            swapSpeakers = prefs[KEY_SWAP_SPEAKERS] ?: false,
            answerToneMode = tone,
            volumeKeyTrigger = prefs[KEY_VOLUME_TRIGGER] ?: false
        )
    }

    suspend fun setActivePersonaId(id: Long) {
        context.userPrefsDataStore.edit { it[KEY_ACTIVE_PERSONA_ID] = id }
    }

    suspend fun setAudioEngineMode(mode: AudioEngineMode) {
        context.userPrefsDataStore.edit { it[KEY_ENGINE] = mode.name }
    }

    suspend fun setCaptureSystemAudio(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_CAPTURE_SYSTEM_AUDIO] = enabled }
    }

    suspend fun setTeleprompterFontSize(sp: Float) {
        context.userPrefsDataStore.edit { it[KEY_FONT_SIZE] = sp.coerceIn(14f, 32f) }
    }

    suspend fun setTeleprompterScrollSpeed(speed: Float) {
        context.userPrefsDataStore.edit { it[KEY_SCROLL_SPEED] = speed.coerceIn(0f, 3f) }
    }

    suspend fun setOverlayOpacity(opacity: Float) {
        context.userPrefsDataStore.edit { it[KEY_OVERLAY_OPACITY] = opacity.coerceIn(0.20f, 1.0f) }
    }

    suspend fun setSwapSpeakers(swapped: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_SWAP_SPEAKERS] = swapped }
    }

    suspend fun setAnswerToneMode(tone: AnswerToneMode) {
        context.userPrefsDataStore.edit { it[KEY_TONE_MODE] = tone.name }
    }

    suspend fun setVolumeKeyTrigger(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_VOLUME_TRIGGER] = enabled }
    }

    private companion object {
        val KEY_ACTIVE_PERSONA_ID = longPreferencesKey("active_persona_id")
        val KEY_ENGINE = stringPreferencesKey("audio_engine_mode")
        val KEY_CAPTURE_SYSTEM_AUDIO = booleanPreferencesKey("capture_system_audio")
        val KEY_FONT_SIZE = floatPreferencesKey("teleprompter_font_size")
        val KEY_SCROLL_SPEED = floatPreferencesKey("teleprompter_scroll_speed")
        val KEY_OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val KEY_SWAP_SPEAKERS = booleanPreferencesKey("swap_speakers")
        val KEY_TONE_MODE = stringPreferencesKey("answer_tone_mode")
        val KEY_VOLUME_TRIGGER = booleanPreferencesKey("volume_key_trigger")
    }
}
