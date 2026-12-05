package com.cinemora.app.core.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cinemora.app.core.design.Accent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

/** Obsidian (dark, default), Midnight (navy), Lumière (warm light), or follow the system (Obsidian/Lumière). */
enum class ThemeMode(val label: String, val line: String) {
    Obsidian("Obsidian", "Charcoal & champagne"),
    Midnight("Midnight", "Navy & steel"),
    Lumiere("Lumière", "Ivory & espresso"),
    System("Auto", "Follows your phone");

    companion object {
        /** Older versions stored Dark/Light. */
        fun parse(name: String?): ThemeMode = when (name) {
            "Light" -> Lumiere
            "Dark", null -> Obsidian
            else -> entries.firstOrNull { it.name == name } ?: Obsidian
        }
    }
}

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
    val themeMode: ThemeMode = ThemeMode.Obsidian,
    val accent: Accent = Accent.Signature,
    val subtitles: SubtitleStyle = SubtitleStyle(),
    /** Which debrid service to use for torrents when more than one is connected ("rd" / "tb"). */
    val preferredDebrid: String? = null,
    /** Country for "where to watch" lists; null means the phone's own country. */
    val watchRegion: String? = null,
    /** Audio languages in order of preference (ISO 639-1): the original, then a dub. */
    val audioLanguages: List<String> = listOf("en", "hi"),
    /** Turn on subtitles in the preferred languages when a video has them. */
    val autoSubtitles: Boolean = false,
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme")
    private val accentKey = stringPreferencesKey("accent")
    private val subSizeKey = stringPreferencesKey("sub_size")
    private val subColorKey = stringPreferencesKey("sub_color")
    private val subEdgeKey = stringPreferencesKey("sub_edge")
    private val debridKey = stringPreferencesKey("debrid_pref")
    private val regionKey = stringPreferencesKey("watch_region")
    private val langKey = stringPreferencesKey("audio_languages")
    private val autoSubKey = androidx.datastore.preferences.core.booleanPreferencesKey("auto_subtitles")
    private fun delayKey(show: String) = androidx.datastore.preferences.core.longPreferencesKey("sub_delay_" + show.trim().lowercase().hashCode())

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = ThemeMode.parse(p[themeKey]),
            accent = Accent.parse(p[accentKey]),
            subtitles = SubtitleStyle(
                size = SubtitleSize.entries.firstOrNull { it.name == p[subSizeKey] } ?: SubtitleSize.Medium,
                color = SubtitleColor.entries.firstOrNull { it.name == p[subColorKey] } ?: SubtitleColor.White,
                edge = SubtitleEdge.entries.firstOrNull { it.name == p[subEdgeKey] } ?: SubtitleEdge.Shadow,
            ),
            preferredDebrid = p[debridKey],
            watchRegion = p[regionKey],
            audioLanguages = p[langKey]?.split(',')?.filter { it.isNotBlank() }?.ifEmpty { null } ?: listOf("en", "hi"),
            autoSubtitles = p[autoSubKey] ?: false,
        )
    }

    suspend fun setAutoSubtitles(on: Boolean) { context.dataStore.edit { it[autoSubKey] = on } }

    /** Subtitle delay remembered per show (or film), in milliseconds. */
    suspend fun subtitleDelay(show: String): Long = context.dataStore.data.first()[delayKey(show)] ?: 0L
    suspend fun setSubtitleDelay(show: String, ms: Long) {
        context.dataStore.edit { if (ms == 0L) it.remove(delayKey(show)) else it[delayKey(show)] = ms }
    }

    suspend fun setThemeMode(mode: ThemeMode) { context.dataStore.edit { it[themeKey] = mode.name } }
    suspend fun setAudioLanguages(codes: List<String>) { context.dataStore.edit { it[langKey] = codes.distinct().joinToString(",") } }
    suspend fun setWatchRegion(code: String) { context.dataStore.edit { it[regionKey] = code } }
    suspend fun setAccent(accent: Accent) { context.dataStore.edit { it[accentKey] = accent.name } }
    suspend fun setPreferredDebrid(id: String) { context.dataStore.edit { it[debridKey] = id } }
    suspend fun setSubtitleStyle(s: SubtitleStyle) {
        context.dataStore.edit { it[subSizeKey] = s.size.name; it[subColorKey] = s.color.name; it[subEdgeKey] = s.edge.name }
    }
}
