package app.crisis.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "crisis_settings")

class Settings(private val context: Context) {

    private val store get() = context.dataStore

    val powerSaver: Flow<Boolean> = store.data.map { it[KEY_POWER_SAVE] ?: true }
    val temperature: Flow<Float> = store.data.map { it[KEY_TEMP] ?: 0.6f }
    val topK: Flow<Int> = store.data.map { it[KEY_TOPK] ?: 40 }
    val topP: Flow<Float> = store.data.map { it[KEY_TOPP] ?: 0.95f }
    val onboardingDone: Flow<Boolean> = store.data.map { it[KEY_ONB_DONE] ?: false }

    suspend fun setPowerSaver(value: Boolean) = store.edit { it[KEY_POWER_SAVE] = value }
    suspend fun setTemperature(value: Float) = store.edit { it[KEY_TEMP] = value }
    suspend fun setTopK(value: Int) = store.edit { it[KEY_TOPK] = value }
    suspend fun setTopP(value: Float) = store.edit { it[KEY_TOPP] = value }
    suspend fun setOnboardingDone(value: Boolean) = store.edit { it[KEY_ONB_DONE] = value }

    companion object {
        private val KEY_POWER_SAVE = booleanPreferencesKey("power_saver")
        private val KEY_TEMP = floatPreferencesKey("temperature")
        private val KEY_TOPK = intPreferencesKey("top_k")
        private val KEY_TOPP = floatPreferencesKey("top_p")
        private val KEY_ONB_DONE = booleanPreferencesKey("onboarding_done")
    }
}
