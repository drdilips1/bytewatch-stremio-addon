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
    val player: PlayerPrefs = PlayerPrefs(),
)

/** Player behaviour the user can change (Settings → Player). */
data class PlayerPrefs(
    /** Double-tap and button seek, in seconds: 5, 10, 15 or 30. */
    val seekStepSec: Int = 10,
    val swipeSeek: Boolean = true,
    val holdBoost: Boolean = true,
    val pinchZoom: Boolean = true,
    val twoFingerPause: Boolean = true,
    val threeFingerSubtitles: Boolean = true,
    val brightnessVolume: Boolean = true,
    /** Keep each show's (or film's) speed; off means every video starts at 1×. */
    val rememberSpeed: Boolean = true,
    /** Prefer software decoders (slower, but plays some files hardware decoders reject). */
    val softwareDecoder: Boolean = false,
    /** Fit, Fill, Zoom, Stretch, 16:9, 4:3, Original size or Custom. */
    val pictureMode: String = "Fit",
) {
    companion object { val SEEK_STEPS = listOf(5, 10, 15, 30) }
}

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
    private fun bool(name: String) = androidx.datastore.preferences.core.booleanPreferencesKey(name)
    private val seekStepKey = androidx.datastore.preferences.core.intPreferencesKey("player_seek_step")
    private val swipeSeekKey = bool("player_swipe_seek")
    private val holdBoostKey = bool("player_hold_boost")
    private val pinchKey = bool("player_pinch")
    private val twoFingerKey = bool("player_two_finger")
    private val threeFingerKey = bool("player_three_finger")
    private val brightVolKey = bool("player_bright_vol")
    private val rememberSpeedKey = bool("player_remember_speed")
    private val softwareKey = bool("player_software")
    private val pictureKey = stringPreferencesKey("player_picture")
    private fun speedKey(show: String) = androidx.datastore.preferences.core.floatPreferencesKey("speed_" + show.trim().lowercase().hashCode())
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
            player = PlayerPrefs(
                seekStepSec = p[seekStepKey]?.takeIf { it in PlayerPrefs.SEEK_STEPS } ?: 10,
                swipeSeek = p[swipeSeekKey] ?: true,
                holdBoost = p[holdBoostKey] ?: true,
                pinchZoom = p[pinchKey] ?: true,
                twoFingerPause = p[twoFingerKey] ?: true,
                threeFingerSubtitles = p[threeFingerKey] ?: true,
                brightnessVolume = p[brightVolKey] ?: true,
                rememberSpeed = p[rememberSpeedKey] ?: true,
                softwareDecoder = p[softwareKey] ?: false,
                pictureMode = p[pictureKey] ?: "Fit",
            ),
        )
    }

    suspend fun setPlayer(pp: PlayerPrefs) {
        context.dataStore.edit {
            it[seekStepKey] = pp.seekStepSec; it[swipeSeekKey] = pp.swipeSeek; it[holdBoostKey] = pp.holdBoost; it[pinchKey] = pp.pinchZoom
            it[twoFingerKey] = pp.twoFingerPause; it[threeFingerKey] = pp.threeFingerSubtitles; it[brightVolKey] = pp.brightnessVolume
            it[rememberSpeedKey] = pp.rememberSpeed; it[softwareKey] = pp.softwareDecoder; it[pictureKey] = pp.pictureMode
        }
    }
    suspend fun setPictureMode(mode: String) { context.dataStore.edit { it[pictureKey] = mode } }
    suspend fun setSoftwareDecoder(on: Boolean) { context.dataStore.edit { it[softwareKey] = on } }

    /** Playback speed remembered per show (or film); 1× when none. */
    suspend fun speed(show: String): Float = context.dataStore.data.first()[speedKey(show)] ?: 1f
    suspend fun setSpeed(show: String, speed: Float) {
        context.dataStore.edit { if (speed == 1f) it.remove(speedKey(show)) else it[speedKey(show)] = speed }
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
