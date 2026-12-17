package com.hindiawaaz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HindiTextTest {
    @Test fun numbers() {
        assertEquals("पाँच", HindiText.words(5))
        assertEquals("निन्यानबे", HindiText.words(99))
        assertEquals("एक सौ एक", HindiText.words(101))
        assertEquals("उन्नीस सौ पचासी", HindiText.words(1985))
        assertEquals("दो हज़ार पच्चीस", HindiText.words(2025))
        assertEquals("एक लाख", HindiText.words(100_000))
        assertEquals("बारह लाख चौंतीस हज़ार पाँच सौ छप्पन", HindiText.words(1_234_556))
        assertEquals("तीन करोड़", HindiText.words(30_000_000))
    }

    @Test fun numbersInText() {
        assertEquals("मेरा जन्म उन्नीस सौ पचासी में हुआ था।", HindiText.numbersToWords("मेरा जन्म 1985 में हुआ था।"))
        assertEquals("दाम पाँच सौ रुपये है", HindiText.numbersToWords("दाम ₹500 है"))
        assertEquals("एक लाख रुपये", HindiText.numbersToWords("₹1,00,000"))
        assertEquals("साढ़े नहीं, तीन दशमलव पाँच प्रतिशत", HindiText.numbersToWords("साढ़े नहीं, 3.5%"))
        assertEquals("दस बजकर तीस मिनट पर", HindiText.numbersToWords("10:30 पर"))
        assertEquals("दस से बारह लोग", HindiText.numbersToWords("10-12 लोग"))
        assertEquals("पच्चीस", HindiText.numbersToWords("२५"))
        assertEquals("नौ आठ सात छह पाँच चार तीन दो एक शून्य", HindiText.numbersToWords("9876543210"))
        assertEquals("पाँच, छह और सात", HindiText.numbersToWords("5, 6 और 7"))
    }

    @Test fun engineText() {
        val e = HindiText.forEngine("उसने ज़मीन पर पड़ी किताब उठाई और फ़ौरन पढ़ने लगा।")
        assertFalse(e.any { it in '\u0958'..'\u095F' })
        assertFalse(e.contains('।'))
        assertTrue(e.endsWith("."))
        assertFalse(HindiText.forEngine("मेरा जन्म 1985 में हुआ था।").any { it.isDigit() })
        // Short lines are padded at the front.
        assertTrue(HindiText.forEngine("नमस्ते!").startsWith("        "))
        assertEquals("ठीक है?", HindiText.forEngine("ठीक है?").trim())
    }

    @Test fun sentences() {
        val s = HindiText.sentences("नमस्ते! आज हम एक नई कहानी पढ़ेंगे। क्या आप तैयार हैं?\n\nचलिए शुरू करते हैं॥")
        assertEquals(listOf("नमस्ते!", "आज हम एक नई कहानी पढ़ेंगे।", "क्या आप तैयार हैं?", "चलिए शुरू करते हैं॥"), s.map { it.shown })
        assertEquals(listOf(false, false, true, true), s.map { it.paragraphEnd })
        val long = (1..30).joinToString(", ") { "यह वाक्य का हिस्सा है" } + "।"
        assertTrue(HindiText.sentences(long).size > 1)
        assertTrue(HindiText.sentences(long).all { it.shown.length <= 220 })
    }

    @Test fun positions() {
        val script = "पहला वाक्य है। दूसरा वाक्य है।\n\nतीसरा वाक्य है?"
        val s = HindiText.sentences(script)
        for (x in s) assertEquals(x.shown, script.substring(x.start, x.start + x.shown.length))
        assertEquals(0, HindiText.sentenceAt(s, 0))
        assertEquals(1, HindiText.sentenceAt(s, script.indexOf("दूसरा") + 3))
        assertEquals(2, HindiText.sentenceAt(s, script.indexOf("\n") + 1))
        assertEquals(2, HindiText.sentenceAt(s, script.length))
    }

    private fun nfd(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)

    @Test fun urdu() {
        // Nukta given back to common loanwords; ambiguous words left alone.
        assertEquals(nfd("यह ज़रूरी फ़ैसला है"), Urdu.addNukta("यह जरूरी फैसला है"))
        assertEquals("राज और सजा", Urdu.addNukta("राज और सजा"))
        assertEquals(nfd("बाज़ार"), Urdu.addNukta(nfd("बाज़ार")))
        // Word-initial श as "sh" + vowel; inside words and conjuncts as written.
        assertEquals("shआमिल", Urdu.initialSh("शामिल"))
        assertEquals("shअहर", Urdu.initialSh("शहर"))
        assertEquals("देश में shउरू", Urdu.initialSh("देश में शुरू"))
        assertEquals("श्री", Urdu.initialSh("श्री"))
        assertEquals("shआंत", Urdu.initialSh("शांत"))
        assertTrue(HindiText.forEngine("इसमें शामिल होना जरूरी है।").contains("shआमिल"))
    }

    @Test fun wordTimes() {
        val script = "पहले कुछ। मेरा जन्म 1985 में हुआ, सच में।"
        val s = HindiText.sentences(script)[1]
        val rate = 24_000
        // 0.3 s silence, 3 s of "speech", 0.2 s silence.
        val speech = FloatArray((rate * 3.5).toInt()) { i -> if (i in rate * 3 / 10 until rate * 33 / 10) 0.5f * kotlin.math.sin(i * 0.05f) else 0f }
        val w = HindiText.wordTimes(s, speech, rate)
        assertEquals(listOf("मेरा", "जन्म", "1985", "में", "हुआ,", "सच", "में।"), w.map { script.substring(it.start, it.end) })
        assertEquals(rate * 0.3, w.first().at.toDouble(), rate / 50.0)
        assertTrue(w.zipWithNext().all { (a, b) -> b.at > a.at })
        // The number (said as three words) gets more time than "में".
        assertTrue(w[3].at - w[2].at > w[4].at - w[3].at)
    }
}
