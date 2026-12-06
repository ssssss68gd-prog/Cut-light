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
import com.example.data.model.GoogleAccountProfile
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
        val GOOGLE_EMAIL = stringPreferencesKey("google_account_email")
        val GOOGLE_DISPLAY_NAME = stringPreferencesKey("google_account_name")
        val EXPORT_RESOLUTION = stringPreferencesKey("export_resolution")
        val EXPORT_ASPECT_RATIO = stringPreferencesKey("export_aspect_ratio")
        val EXPORT_FPS = stringPreferencesKey("export_fps")
    }

    val aiSettings: Flow<AiSettings> = context.studioPrefsDataStore.data.map { prefs ->
        val provider = prefs[Keys.PROVIDER]?.let {
            runCatching { AiProvider.valueOf(it) }.getOrNull()
        } ?: AiProvider.GEMINI
        val decryptedKey = prefs[Keys.API_KEY]?.let { ApiKeyCrypto.decrypt(it) } ?: ""
        AiSettings(
            provider = provider,
            apiKey = decryptedKey,
            modelOverride = prefs[Keys.MODEL_OVERRIDE] ?: ""
        )
    }

    val googleAccount: Flow<GoogleAccountProfile?> = context.studioPrefsDataStore.data.map { prefs ->
        val email = prefs[Keys.GOOGLE_EMAIL]?.let { ApiKeyCrypto.decrypt(it) }.orEmpty()
        if (email.isBlank()) {
            null
        } else {
            val name = prefs[Keys.GOOGLE_DISPLAY_NAME]?.let { ApiKeyCrypto.decrypt(it) }.orEmpty()
            GoogleAccountProfile(email = email, displayName = name)
        }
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
        val trimmedKey = settings.apiKey.trim()
        val encrypted = if (trimmedKey.isEmpty()) "" else ApiKeyCrypto.encrypt(trimmedKey)
        context.studioPrefsDataStore.edit { prefs ->
            prefs[Keys.PROVIDER] = settings.provider.name
            if (encrypted.isEmpty()) {
                prefs.remove(Keys.API_KEY)
            } else {
                prefs[Keys.API_KEY] = encrypted
            }
            prefs[Keys.MODEL_OVERRIDE] = settings.modelOverride.trim()
        }
    }

    suspend fun saveGoogleAccount(profile: GoogleAccountProfile) {
        val email = profile.email.trim()
        if (email.isEmpty()) return
        val name = profile.displayName.trim()
        context.studioPrefsDataStore.edit { prefs ->
            prefs[Keys.GOOGLE_EMAIL] = ApiKeyCrypto.encrypt(email)
            if (name.isEmpty()) {
                prefs.remove(Keys.GOOGLE_DISPLAY_NAME)
            } else {
                prefs[Keys.GOOGLE_DISPLAY_NAME] = ApiKeyCrypto.encrypt(name)
            }
        }
    }

    suspend fun clearGoogleAccount() {
        context.studioPrefsDataStore.edit { prefs ->
            prefs.remove(Keys.GOOGLE_EMAIL)
            prefs.remove(Keys.GOOGLE_DISPLAY_NAME)
        }
    }

    suspend fun migrateLegacyPlaintextKeyIfNeeded() {
        context.studioPrefsDataStore.edit { prefs ->
            val stored = prefs[Keys.API_KEY] ?: return@edit
            if (stored.isNotBlank() && !ApiKeyCrypto.isEncryptedEnvelope(stored)) {
                prefs[Keys.API_KEY] = ApiKeyCrypto.encrypt(stored)
            }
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
