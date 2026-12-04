package com.cinemora.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cinemora.app.core.data.settings.AppSettings
import com.cinemora.app.core.data.settings.ThemeMode
import com.cinemora.app.core.design.CinemoraTheme
import com.cinemora.app.navigation.CinemoraNav
import com.cinemora.app.navigation.isArtworkScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
            val systemDark = isSystemInDarkTheme()
            val dark = when (settings.themeMode) { ThemeMode.System -> systemDark; ThemeMode.Dark -> true; ThemeMode.Light -> false }
            var route by remember { mutableStateOf<String?>(null) }
            // Light status-bar icons over artwork and in dark mode; dark icons on light pages.
            val lightIcons = dark || isArtworkScreen(route)
            LaunchedEffect(lightIcons, dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (lightIcons) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
            }
            CinemoraTheme(settings.themeMode, settings.accent, wide = LocalConfiguration.current.screenWidthDp >= 600) {
                CinemoraNav(version) { route = it }
            }
        }
    }
}
