package com.cinemora.app.core.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cinemora.app.core.design.Accent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { System("System"), Dark("Dark"), Light("Light") }

enum class SubtitleSize(val label: String, val longLabel: String, val scale: Float) {
    Small("S", "Small", 0.8f), Medium("M", "Medium", 1f), Large("L", "Large", 1.3f), Huge("XL", "Extra large", 1.6f)
}
enum class SubtitleColor(val label: String, val argb: Int) { White("White", 0xFFFFFFFF.toInt()), Yellow("Yellow", 0xFFFFE14D.toInt()) }
enum class SubtitleEdge(val label: String) { Shadow("Shadow"), Outline("Outline"), Box("Box") }

data class SubtitleStyle(
    val size: SubtitleSize = SubtitleSize.Medium,
    val color: SubtitleColor = SubtitleColor.White,
    val edge: SubtitleEdge = SubtitleEdge.Shadow,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.Dark,
    val accent: Accent = Accent.Gold,
    val subtitles: SubtitleStyle = SubtitleStyle(),
    /** Which debrid service to use for torrents when more than one is connected ("rd" / "tb"). */
    val preferredDebrid: String? = null,
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme")
    private val accentKey = stringPreferencesKey("accent")
    private val subSizeKey = stringPreferencesKey("sub_size")
    private val subColorKey = stringPreferencesKey("sub_color")
    private val subEdgeKey = stringPreferencesKey("sub_edge")
    private val debridKey = stringPreferencesKey("debrid_pref")

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == p[themeKey] } ?: ThemeMode.Dark,
            accent = Accent.entries.firstOrNull { it.name == p[accentKey] } ?: Accent.Gold,
            subtitles = SubtitleStyle(
                size = SubtitleSize.entries.firstOrNull { it.name == p[subSizeKey] } ?: SubtitleSize.Medium,
                color = SubtitleColor.entries.firstOrNull { it.name == p[subColorKey] } ?: SubtitleColor.White,
                edge = SubtitleEdge.entries.firstOrNull { it.name == p[subEdgeKey] } ?: SubtitleEdge.Shadow,
            ),
            preferredDebrid = p[debridKey],
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) { context.dataStore.edit { it[themeKey] = mode.name } }
    suspend fun setAccent(accent: Accent) { context.dataStore.edit { it[accentKey] = accent.name } }
    suspend fun setPreferredDebrid(id: String) { context.dataStore.edit { it[debridKey] = id } }
    suspend fun setSubtitleStyle(s: SubtitleStyle) {
        context.dataStore.edit { it[subSizeKey] = s.size.name; it[subColorKey] = s.color.name; it[subEdgeKey] = s.edge.name }
    }
}
