package com.cinemora.app.core.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cinemora.app.core.design.Accent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { System("System"), Dark("Dark"), Light("Light") }

data class AppSettings(val themeMode: ThemeMode = ThemeMode.Dark, val accent: Accent = Accent.Gold)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme")
    private val accentKey = stringPreferencesKey("accent")

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == p[themeKey] } ?: ThemeMode.Dark,
            accent = Accent.entries.firstOrNull { it.name == p[accentKey] } ?: Accent.Gold,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) { context.dataStore.edit { it[themeKey] = mode.name } }
    suspend fun setAccent(accent: Accent) { context.dataStore.edit { it[accentKey] = accent.name } }
}
