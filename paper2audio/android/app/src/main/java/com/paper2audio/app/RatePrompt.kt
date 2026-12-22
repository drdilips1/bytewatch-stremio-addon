package com.paper2audio.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri

/**
 * Narrato: asks once for a Play Store review, only from someone who has been using the app
 * (installed 3+ days, opened 5+ times, has a book). Shown at most once, never during playback
 * decisions, and nothing is sent anywhere: "Rate" just opens Narrato's Play Store page.
 */
object RatePrompt {
    private const val DAY = 86_400_000L

    fun maybeAsk(a: Activity) {
        if (!BuildConfig.LITE) return
        val prefs = a.getSharedPreferences("p2a", Activity.MODE_PRIVATE)
        if (prefs.getBoolean("rateAsked", false)) return
        val opens = prefs.getInt("appOpens", 0) + 1
        prefs.edit().putInt("appOpens", opens).apply()
        val installed = runCatching { a.packageManager.getPackageInfo(a.packageName, 0).firstInstallTime }.getOrDefault(System.currentTimeMillis())
        if (opens < 5 || System.currentTimeMillis() - installed < 3 * DAY) return
        if (Library.items(a).isEmpty()) return
        prefs.edit().putBoolean("rateAsked", true).apply()
        LiteSheet(a, "Enjoying Narrato?", "A short review helps other readers find it")
            .row(R.drawable.ic_info, "Rate Narrato on Google Play", "Takes a few seconds") { open(a) }
            .row(R.drawable.ic_timer, "Not now", "We won't ask again") {}
            .show()
    }

    private fun open(a: Activity) {
        val id = a.packageName
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).setPackage("com.android.vending"))
        } catch (_: ActivityNotFoundException) {
            runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))) }
        }
    }
}
