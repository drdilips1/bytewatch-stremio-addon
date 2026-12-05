package com.cinemora.app.core.connect

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.Build
import android.provider.Settings
import android.view.Display
import java.util.UUID

/** Phone, tablet or TV, from Android's UI mode and the screen's smallest width. */
enum class DeviceKind(val label: String) {
    Phone("Phone"), Tablet("Tablet"), Television("TV");

    companion object {
        fun of(uiModeType: Int, smallestWidthDp: Int): DeviceKind = when {
            uiModeType == Configuration.UI_MODE_TYPE_TELEVISION -> Television
            smallestWidthDp >= 600 -> Tablet
            else -> Phone
        }
    }
}

/**
 * This device as Cinemora Connect will describe it to other devices: a stable random id, a name, its kind and what
 * it can play. The id is a random UUID made on first use; it is not tied to the hardware or the user.
 */
data class DeviceProfile(
    val id: String,
    val name: String,
    val kind: DeviceKind,
    /** "HDR10", "HLG", "Dolby Vision", "HDR10+" as the screen reports them. */
    val hdr: List<String>,
    /** Video formats with a hardware decoder: "HEVC", "AV1", "VP9", "Dolby Vision". */
    val hardwareVideo: List<String>,
    val pictureInPicture: Boolean,
    /** Name of a USB-C / HDMI screen connected right now, if any. */
    val externalScreen: String?,
) {
    val pictureLine get() = if (hdr.isEmpty()) "SDR screen" else hdr.joinToString(" · ")
    val decoderLine get() = if (hardwareVideo.isEmpty()) "H.264 only" else (listOf("H.264") + hardwareVideo).joinToString(" · ")
    val screensLine get() = listOfNotNull(
        if (pictureInPicture) "Picture-in-picture" else null,
        externalScreen?.let { "Connected screen: $it" },
    ).joinToString(" · ").ifEmpty { "This screen only" }

    companion object {
        private const val PREFS = "cinemora_device"
        private const val K_ID = "id"

        /** Just the id and name, cheaply (no decoder list), for Cinemora Connect. */
        fun identity(context: Context): ConnectIdentity {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val id = prefs.getString(K_ID, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(K_ID, it).apply() }
            val name = runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" ")
            return ConnectIdentity(id, name.take(60))
        }

        /** Reads the profile; this lists the decoders, so call it off the main thread. */
        fun read(context: Context): DeviceProfile {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val id = prefs.getString(K_ID, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(K_ID, it).apply() }
            val cfg = context.resources.configuration
            val name = runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" ")
            val dm = context.getSystemService(DisplayManager::class.java)
            val main = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            @Suppress("DEPRECATION")
            val hdr = main?.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty().let(::hdrNames)
            val external = dm?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)?.firstOrNull()?.name
            return DeviceProfile(
                id = id,
                name = name,
                kind = DeviceKind.of(cfg.uiMode and Configuration.UI_MODE_TYPE_MASK, cfg.smallestScreenWidthDp),
                hdr = hdr,
                hardwareVideo = hardwareVideo(),
                pictureInPicture = context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE),
                externalScreen = external,
            )
        }

        fun hdrNames(types: List<Int>): List<String> = types.distinct().sorted().mapNotNull {
            when (it) {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                4 /* HDR10+ (API 29) */ -> "HDR10+"
                else -> null
            }
        }

        private val VIDEO = listOf("video/hevc" to "HEVC", "video/av01" to "AV1", "video/x-vnd.on2.vp9" to "VP9", "video/dolby-vision" to "Dolby Vision")

        /** Formats with a hardware decoder. Software decoders (Google's own, "c2.android") don't count. */
        private fun hardwareVideo(): List<String> {
            val codecs = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.toList() }.getOrDefault(emptyList())
                .filter { !it.isEncoder && isHardware(it.name, if (Build.VERSION.SDK_INT >= 29) it.isHardwareAccelerated else null) }
            return VIDEO.filter { (mime, _) -> codecs.any { c -> c.supportedTypes.any { it.equals(mime, true) } } }.map { it.second }
        }

        fun isHardware(name: String, reported: Boolean?): Boolean {
            if (reported != null) return reported
            val n = name.lowercase()
            return !(n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.") || n.startsWith("c2.google."))
        }
    }
}
