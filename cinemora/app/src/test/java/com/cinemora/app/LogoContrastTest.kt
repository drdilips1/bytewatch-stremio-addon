package com.cinemora.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.feature.home.LogoContrast
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LogoContrastTest {
    private fun logo(argb: Int) = Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888).apply {
        eraseColor(0) // transparent
        for (x in 20 until 180) for (y in 15 until 45) setPixel(x, y, argb)
    }

    @Test fun creamLogoOnLightPageGetsTinted() {
        val l = LogoContrast.luminance(logo(0xFFF3EBD8.toInt()))!!
        assertTrue(LogoContrast.needsTint(l, 0.92f)) // light theme page
        assertFalse(LogoContrast.needsTint(l, 0.01f)) // dark theme page keeps the original colours
    }

    @Test fun darkLogoOnDarkPageGetsTinted() {
        val l = LogoContrast.luminance(logo(0xFF151515.toInt()))!!
        assertTrue(LogoContrast.needsTint(l, 0.01f))
        assertFalse(LogoContrast.needsTint(l, 0.92f))
    }
}
