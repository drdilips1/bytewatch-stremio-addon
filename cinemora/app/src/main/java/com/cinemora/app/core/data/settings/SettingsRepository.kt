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
enum class SubtitleColor(val label: String, val argb: Int) {
    White("White", 0xFFFFFFFF.toInt()), Yellow("Yellow", 0xFFFFE14D.toInt()), Cream("Cream", 0xFFF3E6C8.toInt()), Cyan("Cyan", 0xFF8FE3F0.toInt()),
}
enum class SubtitleEdge(val label: String) { Shadow("Shadow"), Outline("Outline"), Box("Box"), Raised("Raised"), None("None") }
enum class SubtitleFont(val label: String) { Sans("Sans"), Rounded("Rounded"), Serif("Serif"), Condensed("Narrow") }
/** Colour of the box behind the text (Box edge); its darkness is [SubtitleStyle.boxOpacity]. */
enum class SubtitleBox(val label: String, val rgb: Int) {
    Black("Black", 0x000000), Charcoal("Charcoal", 0x2A2C33), Navy("Navy", 0x0E1A33), Plum("Plum", 0x2E1630),
}
/** Space between the lines of one subtitle. */
enum class SubtitleSpacing(val label: String, val extra: Float) { Normal("Normal", 0f), Relaxed("Relaxed", 0.18f), Wide("Wide", 0.36f) }

data class SubtitleStyle(
    val size: SubtitleSize = SubtitleSize.Medium,
    val color: SubtitleColor = SubtitleColor.White,
    val edge: SubtitleEdge = SubtitleEdge.Shadow,
    val font: SubtitleFont = SubtitleFont.Sans,
    /** Darkness of the box behind the text, 0–100 %, when the edge is Box. */
    val boxOpacity: Int = 60,
    /** Height above the bottom edge, 0–30 % of the picture. */
    val position: Int = 8,
    /** Bold text (the default) or regular weight. */
    val bold: Boolean = true,
    val box: SubtitleBox = SubtitleBox.Black,
    val spacing: SubtitleSpacing = SubtitleSpacing.Normal,
) {
    companion object { const val MAX_POSITION = 30 }
}

/** Sound settings (Settings → Sound, and Sound in the player's Cinema Tools). */
enum class EqPreset(val label: String, val line: String) {
    Flat("Flat", "As mixed"), Movie("Movie", "Fuller sound, clearer voices"), Music("Music", "Warm lows, bright highs"), Voice("Voice", "Speech forward"),
}

data class AudioPrefs(
    val eq: EqPreset = EqPreset.Flat,
    /** Extra bass, 0–100. */
    val bass: Int = 0,
    /** Loudness boost, 0–100 (up to +10 dB), limited so it doesn't distort. */
    val boost: Int = 0,
    /** Evens out loud and quiet parts. */
    val night: Boolean = false,
    /** Lifts voices over music and effects. */
    val dialogue: Boolean = false,
    /** Mixes 5.1 and 7.1 down to stereo with the dialogue channel kept clear. */
    val downmix: Boolean = true,
    val skipSilence: Boolean = false,
    /** Keep each series' audio and subtitle choice. */
    val rememberTracks: Boolean = true,
)

/** The audio language and subtitle choice kept for one series or film. [text] is a language, or null for off. */
data class TrackChoice(val audio: String?, val text: String?, val textOn: Boolean) {
    fun encode() = "${audio.orEmpty()}|${if (textOn) text ?: "*" else "-"}"
    companion object {
        fun decode(s: String?): TrackChoice? {
            val parts = s?.split('|')?.takeIf { it.size == 2 } ?: return null
            return TrackChoice(parts[0].ifEmpty { null }, parts[1].takeIf { it != "-" && it != "*" }, parts[1] != "-")
        }
    }
}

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
    val audio: AudioPrefs = AudioPrefs(),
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
    /** Simple, Cinema or Power: how many buttons the player shows. */
    val controls: String = "Cinema",
    /** Count down and open the next episode at the end of one. Off unless the user turns it on. */
    val autoNext: Boolean = false,
    /** Immersive Cinema Mode: no title bar, quicker-hiding controls, no info notes. */
    val immersive: Boolean = false,
    /** Go to picture-in-picture when leaving the player while a video plays. */
    val pipOnLeave: Boolean = true,
    /** The small live stats box in the corner (Expert). */
    val statsOverlay: Boolean = false,
    /** Picture colour, see ColorAdjust; off by default. */
    val color: String = "",
    /** Carry on playing when headphones that paused the video reconnect (within 10 minutes, player still open). */
    val resumeOnHeadphones: Boolean = true,
    /** Offer to play on a USB-C / HDMI screen when one is connected. */
    val secondScreen: Boolean = true,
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
    private val subFontKey = stringPreferencesKey("sub_font")
    private val subBoxKey = androidx.datastore.preferences.core.intPreferencesKey("sub_box_opacity")
    private val subPosKey = androidx.datastore.preferences.core.intPreferencesKey("sub_position")
    private val subBoldKey = androidx.datastore.preferences.core.booleanPreferencesKey("sub_bold")
    private val subBoxColorKey = stringPreferencesKey("sub_box_color")
    private val subSpacingKey = stringPreferencesKey("sub_spacing")
    private val eqKey = stringPreferencesKey("audio_eq")
    private val bassKey = androidx.datastore.preferences.core.intPreferencesKey("audio_bass")
    private val boostKey = androidx.datastore.preferences.core.intPreferencesKey("audio_boost")
    private val nightKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_night")
    private val dialogueKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_dialogue")
    private val downmixKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_downmix")
    private val skipSilenceKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_skip_silence")
    private val rememberTracksKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_remember_tracks")
    private fun tracksKey(show: String) = stringPreferencesKey("tracks_" + show.trim().lowercase().hashCode())
    private fun fileDelayKey(file: String) = androidx.datastore.preferences.core.longPreferencesKey("sub_delay_file_" + file.hashCode())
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
    private val controlsKey = stringPreferencesKey("player_controls")
    private val autoNextKey = bool("player_auto_next")
    private val immersiveKey = bool("player_immersive")
    private val pipLeaveKey = bool("player_pip_leave")
    private val headphoneKey = bool("player_headphone_resume")
    private val secondScreenKey = bool("player_second_screen")
    private val statsKey = bool("player_stats")
    private val colorKey = stringPreferencesKey("player_color")
    private fun bookmarksKey(file: String) = stringPreferencesKey("bookmarks_" + file.hashCode())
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
                font = SubtitleFont.entries.firstOrNull { it.name == p[subFontKey] } ?: SubtitleFont.Sans,
                boxOpacity = (p[subBoxKey] ?: 60).coerceIn(0, 100),
                position = (p[subPosKey] ?: 8).coerceIn(0, SubtitleStyle.MAX_POSITION),
                bold = p[subBoldKey] ?: true,
                box = SubtitleBox.entries.firstOrNull { it.name == p[subBoxColorKey] } ?: SubtitleBox.Black,
                spacing = SubtitleSpacing.entries.firstOrNull { it.name == p[subSpacingKey] } ?: SubtitleSpacing.Normal,
            ),
            audio = AudioPrefs(
                eq = EqPreset.entries.firstOrNull { it.name == p[eqKey] } ?: EqPreset.Flat,
                bass = (p[bassKey] ?: 0).coerceIn(0, 100),
                boost = (p[boostKey] ?: 0).coerceIn(0, 100),
                night = p[nightKey] ?: false,
                dialogue = p[dialogueKey] ?: false,
                downmix = p[downmixKey] ?: true,
                skipSilence = p[skipSilenceKey] ?: false,
                rememberTracks = p[rememberTracksKey] ?: true,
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
                controls = p[controlsKey] ?: "Cinema",
                autoNext = p[autoNextKey] ?: false,
                immersive = p[immersiveKey] ?: false,
                pipOnLeave = p[pipLeaveKey] ?: true,
                resumeOnHeadphones = p[headphoneKey] ?: true,
                secondScreen = p[secondScreenKey] ?: true,
                statsOverlay = p[statsKey] ?: false,
                color = p[colorKey] ?: "",
            ),
        )
    }

    suspend fun setPlayer(pp: PlayerPrefs) {
        context.dataStore.edit {
            it[seekStepKey] = pp.seekStepSec; it[swipeSeekKey] = pp.swipeSeek; it[holdBoostKey] = pp.holdBoost; it[pinchKey] = pp.pinchZoom
            it[twoFingerKey] = pp.twoFingerPause; it[threeFingerKey] = pp.threeFingerSubtitles; it[brightVolKey] = pp.brightnessVolume
            it[rememberSpeedKey] = pp.rememberSpeed; it[softwareKey] = pp.softwareDecoder; it[pictureKey] = pp.pictureMode
            it[controlsKey] = pp.controls; it[autoNextKey] = pp.autoNext
            it[immersiveKey] = pp.immersive; it[pipLeaveKey] = pp.pipOnLeave; it[headphoneKey] = pp.resumeOnHeadphones; it[secondScreenKey] = pp.secondScreen; it[statsKey] = pp.statsOverlay; it[colorKey] = pp.color
        }
    }

    /** Bookmarks the user set in one video (Time Machine), as positions in ms. */
    suspend fun bookmarks(file: String): List<Long> =
        com.cinemora.app.core.player.Bookmarks.decode(context.dataStore.data.first()[bookmarksKey(file)])

    suspend fun setBookmarks(file: String, list: List<Long>) {
        context.dataStore.edit {
            if (list.isEmpty()) it.remove(bookmarksKey(file)) else it[bookmarksKey(file)] = com.cinemora.app.core.player.Bookmarks.encode(list)
        }
    }
    /** The age rating last seen for a title (by IMDb id), so resuming from Watch can show it too. "UA 16+|Violence|Language". */
    suspend fun ageRating(imdbId: String): String? = context.dataStore.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("age_$imdbId")]
    suspend fun setAgeRating(imdbId: String, encoded: String) {
        context.dataStore.edit { it[androidx.datastore.preferences.core.stringPreferencesKey("age_$imdbId")] = encoded }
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
        context.dataStore.edit {
            it[subSizeKey] = s.size.name; it[subColorKey] = s.color.name; it[subEdgeKey] = s.edge.name
            it[subFontKey] = s.font.name; it[subBoxKey] = s.boxOpacity; it[subPosKey] = s.position
            it[subBoldKey] = s.bold; it[subBoxColorKey] = s.box.name; it[subSpacingKey] = s.spacing.name
        }
    }

    suspend fun setAudio(a: AudioPrefs) {
        context.dataStore.edit {
            it[eqKey] = a.eq.name; it[bassKey] = a.bass; it[boostKey] = a.boost; it[nightKey] = a.night; it[dialogueKey] = a.dialogue
            it[downmixKey] = a.downmix; it[skipSilenceKey] = a.skipSilence; it[rememberTracksKey] = a.rememberTracks
        }
    }

    /** Audio and subtitle choice kept for a series or film. */
    suspend fun tracks(show: String): TrackChoice? = TrackChoice.decode(context.dataStore.data.first()[tracksKey(show)])
    suspend fun setTracks(show: String, choice: TrackChoice) { context.dataStore.edit { it[tracksKey(show)] = choice.encode() } }

    /** A subtitle delay set for one file only; null when none (then the series' delay applies). */
    suspend fun fileSubtitleDelay(file: String): Long? = context.dataStore.data.first()[fileDelayKey(file)]
    suspend fun setFileSubtitleDelay(file: String, ms: Long?) {
        context.dataStore.edit { if (ms == null) it.remove(fileDelayKey(file)) else it[fileDelayKey(file)] = ms }
    }
}
