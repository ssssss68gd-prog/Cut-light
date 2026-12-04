package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AiProvider
import com.example.data.model.AiSettings
import com.example.data.model.ExportAspectRatio
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cutlite_settings"
)

class AiSettingsDataStore(private val context: Context) {

    private object Keys {
        val PROVIDER = stringPreferencesKey("ai_provider")
        val API_KEY = stringPreferencesKey("ai_api_key")
        val MODEL_OVERRIDE = stringPreferencesKey("ai_model_override")
        val EXPORT_RESOLUTION = stringPreferencesKey("export_resolution")
        val EXPORT_ASPECT_RATIO = stringPreferencesKey("export_aspect_ratio")
        val EXPORT_FPS = stringPreferencesKey("export_fps")
    }

    val aiSettings: Flow<AiSettings> = context.studioPrefsDataStore.data.map { prefs ->
        val provider = prefs[Keys.PROVIDER]?.let {
            runCatching { AiProvider.valueOf(it) }.getOrNull()
        } ?: AiProvider.GEMINI
        AiSettings(
            provider = provider,
            apiKey = prefs[Keys.API_KEY] ?: "",
            modelOverride = prefs[Keys.MODEL_OVERRIDE] ?: ""
        )
    }

    val defaultExportResolution: Flow<ExportResolution> = context.studioPrefsDataStore.data.map { prefs ->
        prefs[Keys.EXPORT_RESOLUTION]?.let {
            runCatching { ExportResolution.valueOf(it) }.getOrNull()
        } ?: ExportResolution.P720
    }

    val defaultExportAspectRatio: Flow<ExportAspectRatio> = context.studioPrefsDataStore.data.map { prefs ->
        prefs[Keys.EXPORT_ASPECT_RATIO]?.let {
            runCatching { ExportAspectRatio.valueOf(it) }.getOrNull()
        } ?: ExportAspectRatio.ORIGINAL
    }

    val defaultExportFps: Flow<ExportFps> = context.studioPrefsDataStore.data.map { prefs ->
        prefs[Keys.EXPORT_FPS]?.let {
            runCatching { ExportFps.valueOf(it) }.getOrNull()
        } ?: ExportFps.FPS_30
    }

    suspend fun saveAiSettings(settings: AiSettings) {
        context.studioPrefsDataStore.edit { prefs ->
            prefs[Keys.PROVIDER] = settings.provider.name
            prefs[Keys.API_KEY] = settings.apiKey.trim()
            prefs[Keys.MODEL_OVERRIDE] = settings.modelOverride.trim()
        }
    }

    suspend fun clearApiKey() {
        context.studioPrefsDataStore.edit { prefs ->
            prefs.remove(Keys.API_KEY)
        }
    }

    suspend fun saveDefaultExportResolution(resolution: ExportResolution) {
        context.studioPrefsDataStore.edit { prefs ->
            prefs[Keys.EXPORT_RESOLUTION] = resolution.name
        }
    }

    suspend fun saveDefaultExportAspectRatio(aspectRatio: ExportAspectRatio) {
        context.studioPrefsDataStore.edit { prefs ->
            prefs[Keys.EXPORT_ASPECT_RATIO] = aspectRatio.name
        }
    }

    suspend fun saveDefaultExportFps(fps: ExportFps) {
        context.studioPrefsDataStore.edit { prefs ->
            prefs[Keys.EXPORT_FPS] = fps.name
        }
    }
}
