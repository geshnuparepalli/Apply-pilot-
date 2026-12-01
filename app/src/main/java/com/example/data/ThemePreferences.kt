package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ThemeStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore: DataStore<Preferences> by preferencesDataStore(name = "applypilot_prefs")

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_style")

    val themeStyle: Flow<ThemeStyle> = context.themeDataStore.data.map { prefs ->
        val raw = prefs[themeKey]
        ThemeStyle.entries.firstOrNull { it.name == raw } ?: ThemeStyle.EDITORIAL
    }

    suspend fun setThemeStyle(style: ThemeStyle) {
        context.themeDataStore.edit { prefs ->
            prefs[themeKey] = style.name
        }
    }
}
