package com.hindiawaaz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProsodyTest {
    @Test fun whichQuestionsRise() {
        assertTrue(Prosody.risesAtEnd("आप चाय लेंगे?"))
        assertTrue(Prosody.risesAtEnd("क्या तुम कल स्कूल जाओगे?"))
        assertTrue(Prosody.risesAtEnd("तुमने खाना खा लिया?"))
        assertFalse(Prosody.risesAtEnd("तुम कब आओगे?"))
        assertFalse(Prosody.risesAtEnd("तुमने क्या खाया?"))
        assertFalse(Prosody.risesAtEnd("कौन है वहाँ?"))
        assertFalse(Prosody.risesAtEnd("यह कैसे हुआ?"))
        assertFalse(Prosody.risesAtEnd("मैं कल स्कूल जाऊँगा।"))
        assertFalse(Prosody.risesAtEnd("वाह!"))
    }

    @Test fun keepsLengthAndRaisesPitch() {
        val rate = 24_000
        val x = FloatArray(rate * 2) { (0.5 * kotlin.math.sin(2 * Math.PI * 150 * it / rate)).toFloat() }
        val y = Prosody.raiseEnd(x, rate)
        assertEquals(x.size, y.size)
        fun zc(a: FloatArray) = (1 until a.size).count { (a[it - 1] < 0) != (a[it] < 0) }
        // The last 50 ms about 4.5 semitones higher (x1.30), the start untouched.
        val endX = x.copyOfRange(x.size - rate / 20, x.size); val endY = y.copyOfRange(y.size - rate / 20, y.size)
        assertEquals(1.30, zc(endY).toDouble() / zc(endX), 0.08)
        assertEquals(zc(x.copyOf(rate)), zc(y.copyOf(rate)))
    }
}
