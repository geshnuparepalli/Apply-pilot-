package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.TargetCountry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.discoverDataStore: DataStore<Preferences> by preferencesDataStore(name = "applypilot_discover_prefs")

data class DiscoverUserPrefs(
    val selectedCountry: TargetCountry = TargetCountry.WORLDWIDE,
    val includeRemote: Boolean = true,
    val onlyTargetRoles: Boolean = true,
    val enableAtsBoards: Boolean = true,
    val enableLinkedIn: Boolean = true,
    val enableIndeed: Boolean = true,
    val enableNaukri: Boolean = true,
    val enableRemoteBoards: Boolean = true,
    val fallbackTargetRoles: List<String> = emptyList(),
    val resumePageCount: Int = 1,
    val customGeminiApiKey: String = ""
)

class DiscoverPreferences(private val context: Context) {
    private val countryKey = stringPreferencesKey("selected_country")
    private val includeRemoteKey = booleanPreferencesKey("include_remote")
    private val onlyTargetRolesKey = booleanPreferencesKey("only_target_roles")
    private val enableAtsKey = booleanPreferencesKey("enable_ats_boards")
    private val enableLinkedInKey = booleanPreferencesKey("enable_linkedin")
    private val enableIndeedKey = booleanPreferencesKey("enable_indeed")
    private val enableNaukriKey = booleanPreferencesKey("enable_naukri")
    private val enableRemoteBoardsKey = booleanPreferencesKey("enable_remote_boards")
    private val customRolesKey = stringSetPreferencesKey("custom_target_roles")
    private val resumePagesKey = intPreferencesKey("resume_page_count")
    private val customGeminiApiKeyPref = stringPreferencesKey("custom_gemini_api_key")

    val prefsFlow: Flow<DiscoverUserPrefs> = context.discoverDataStore.data.map { prefs ->
        DiscoverUserPrefs(
            selectedCountry = TargetCountry.fromCode(prefs[countryKey]),
            includeRemote = prefs[includeRemoteKey] ?: true,
            onlyTargetRoles = prefs[onlyTargetRolesKey] ?: true,
            enableAtsBoards = prefs[enableAtsKey] ?: true,
            enableLinkedIn = prefs[enableLinkedInKey] ?: true,
            enableIndeed = prefs[enableIndeedKey] ?: true,
            enableNaukri = prefs[enableNaukriKey] ?: true,
            enableRemoteBoards = prefs[enableRemoteBoardsKey] ?: true,
            fallbackTargetRoles = prefs[customRolesKey]?.toList()?.sorted() ?: emptyList(),
            resumePageCount = (prefs[resumePagesKey] ?: 1).coerceIn(1, 2),
            customGeminiApiKey = prefs[customGeminiApiKeyPref].orEmpty().trim()
        )
    }

    suspend fun getCustomGeminiApiKey(): String =
        context.discoverDataStore.data.first()[customGeminiApiKeyPref].orEmpty().trim()

    suspend fun setCustomGeminiApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        context.discoverDataStore.edit {
            if (cleaned.isEmpty()) {
                it.remove(customGeminiApiKeyPref)
            } else {
                it[customGeminiApiKeyPref] = cleaned
            }
        }
    }

    suspend fun setCountry(country: TargetCountry) {
        context.discoverDataStore.edit { it[countryKey] = country.code }
    }

    suspend fun setIncludeRemote(include: Boolean) {
        context.discoverDataStore.edit { it[includeRemoteKey] = include }
    }

    suspend fun setOnlyTargetRoles(only: Boolean) {
        context.discoverDataStore.edit { it[onlyTargetRolesKey] = only }
    }

    suspend fun setSources(
        ats: Boolean,
        linkedIn: Boolean,
        indeed: Boolean,
        naukri: Boolean,
        remoteBoards: Boolean
    ) {
        context.discoverDataStore.edit {
            it[enableAtsKey] = ats
            it[enableLinkedInKey] = linkedIn
            it[enableIndeedKey] = indeed
            it[enableNaukriKey] = naukri
            it[enableRemoteBoardsKey] = remoteBoards
        }
    }

    suspend fun setFallbackTargetRoles(roles: List<String>) {
        context.discoverDataStore.edit {
            it[customRolesKey] = roles.map { r -> r.trim() }.filter { r -> r.isNotEmpty() }.toSet()
        }
    }

    suspend fun setResumePageCount(pages: Int) {
        context.discoverDataStore.edit {
            it[resumePagesKey] = pages.coerceIn(1, 2)
        }
    }
}
