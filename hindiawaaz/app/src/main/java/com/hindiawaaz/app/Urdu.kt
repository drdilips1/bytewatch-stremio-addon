package com.hindiawaaz.app

/**
 * Urdu (and English) loanwords as the voice engine says them best. Tested on the engine with Urdu-mode Whisper
 * (Urdu script writes z/j, sh/s, f/ph, q/k, kh, gh apart): words with their nukta come out right (ज़रूरी, फ़ैसला,
 * क़ानून, ख़बर, ग़लत, लेज़र), but scripts often leave the nukta out, and then the engine says j, ph, k, kh, g.
 * Common words are given their nukta back. Words whose meaning changes with the nukta are left as written:
 * राज (rule) / राज़ (secret), सजा (decorated) / सज़ा (punishment), खाना (food) / ख़ाना (compartment), लेजर (ledger) / लेज़र (laser).
 */
object Urdu {
    private val WORDS = """
        ज़रूर ज़रूरी ज़रूरत ज़रा ज़्यादा ज़िंदगी ज़िन्दगी ज़मीन ज़माना ज़माने ज़बान ज़ुबान ज़हर ज़िम्मेदार ज़िम्मेदारी ज़िक्र ज़ोर ज़ोरदार ज़ख़्म
        ज़बरदस्त ज़िद ज़िले ज़िला ज़रिए ज़रिये ज़ीरो ज़ोन ज़ूम ज़ायका ज़ालिम ज़ुल्म ज़ाहिर ज़हन ज़मानत ज़्यादातर ज़बरदस्ती ज़मींदार
        बाज़ार बाज़ारों आज़ाद आज़ादी अंदाज़ अंदाज़ा आवाज़ आवाज़ें नज़र नज़रिया नज़दीक नज़ारा मज़ा मज़े मज़ाक़ मज़बूत मज़दूर मज़दूरी
        इज़्ज़त कमज़ोर कमज़ोरी ख़ुदग़र्ज़ तेज़ तेज़ी चीज़ चीज़ें दरवाज़ा दरवाज़े दर्ज़ा दर्ज़ी नमाज़ परहेज़ पसंदीदा फ़र्ज़ मर्ज़ी रोज़
        रोज़ाना रोज़गार लज़ीज़ सब्ज़ी सब्ज़ियाँ हज़ार हज़ारों हफ़्ता हफ़्ते क़रीब क़रीबन ग़ुस्सा इंतज़ार इंतज़ाम ख़ज़ाना कारोबार
        अख़बार ख़बर ख़बरें ख़ास ख़ासकर ख़त्म ख़र्च ख़र्चा ख़तरा ख़तरनाक ख़ुश ख़ुशी ख़ुद ख़ुदा ख़याल ख़्याल ख़ून ख़ूब ख़ूबसूरत ख़ूबी
        ख़िलाफ़ ख़रीद ख़रीदना ख़रीदा ख़रीदार ख़ाली ख़ामोश ख़ामोशी ख़्वाब ख़ैर ख़राब ख़ाक ख़ानदान ख़ुराक तख़्त सख़्त दख़ल
        ग़लत ग़लती ग़रीब ग़रीबी ग़ायब ग़म ग़ुलाम ग़ज़ल ग़ौर ग़ुस्से बाग़ दाग़ दिमाग़ चिराग़ तेग़ मुर्ग़ा मुर्ग़ी
        क़ानून क़ानूनी क़ीमत क़ीमती क़िस्मत क़िस्सा क़र्ज़ क़दम क़ब्ज़ा क़ाबू क़ाबिल क़ैद क़ैदी क़लम क़ुरान क़ुर्बानी क़ौम क़बूल
        क़िला क़रार क़त्ल क़स्बा क़ायदा हक़ हक़ीक़त हक़ीक़तन वक़्त मौक़ा मौक़े तरक़्क़ी इलाक़ा इलाक़े अक़्ल शौक़ सबक़ मुक़ाबला
        तक़रीबन ताक़त ताक़तवर तरीक़ा तरीक़े फ़र्क़ रिश्ता मुलाक़ात इत्तफ़ाक़ नक़ली नक़्शा फ़क़ीर
        फ़ैसला फ़ैसले फ़ायदा फ़ायदे फ़िक्र फ़िलहाल फ़ौरन फ़ौज फ़ौजी फ़र्क़ फ़िल्म फ़िल्में फ़ोन फ़ोटो फ़ाइल फ़ाइनल फ़ाइनेंस
        फ़ाइनेंशियल फ़ीस फ़ीसदी फ़ंड फ़ैक्ट्री फ़ैमिली फ़्री फ़्रेंड फ़ॉलो फ़ॉर्म फ़ॉर्मूला फ़ेसबुक फ़ुटबॉल फ़र्म फ़ीचर फ़ैशन
        फ़रवरी फ़्लाइट फ़्यूचर फ़ासला फ़ुर्सत फ़र्श फ़रिश्ता फ़साद फ़ितरत फ़ख़्र फ़िज़ूल फ़सल फ़रार सफ़र सफ़ाई साफ़
        माफ़ माफ़ी तरफ़ तारीफ़ शरीफ़ लतीफ़ा हिफ़ाज़त इंसाफ़ ग़िलाफ़ लिफ़ाफ़ा दफ़्तर दफ़ा काफ़ी गुफ़्तगू तकलीफ़ कॉफ़ी
        ऑफ़िस ऑफ़र प्रोफ़ेसर प्रोफ़ाइल प्रॉफ़िट ट्रैफ़िक स्टाफ़ इंटरफ़ेस सर्टिफ़िकेट
        ज़ीरो रेज़र बिज़नेस पिज़्ज़ा ज़ेब्रा अमेज़न डिज़ाइन डिज़िटल डिज़ीज़ मैगज़ीन म्यूज़िक रिज़ल्ट प्रेज़िडेंट वीज़ा सीज़न
    """.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }

    /** The same word written without its nukta → with it (both decomposed, as the engine reads them). */
    private val FIX: Map<String, String> = WORDS.associate { w ->
        val nfd = java.text.Normalizer.normalize(w, java.text.Normalizer.Form.NFD)
        nfd.replace("\u093C", "") to nfd
    }.filter { (plain, with) -> plain != with }

    private val WORD = Regex("""[\u0900-\u097F]+""")

    /** [text] (nukta letters already split, see HindiText.normalize) with common loanwords given their nukta. */
    fun addNukta(text: String): String = WORD.replace(text) { m -> FIX[m.value] ?: m.value }

    private val VOWEL = mapOf(
        '\u093E' to "आ", '\u093F' to "इ", '\u0940' to "ई", '\u0941' to "उ", '\u0942' to "ऊ",
        '\u0943' to "ऋ", '\u0947' to "ए", '\u0948' to "ऐ", '\u094B' to "ओ", '\u094C' to "औ",
    )

    /**
     * श at the start of a word as "sh" + its vowel (शाम → shआम). The engine says a word-initial श as स in about
     * half the takes (शामिल → "सामिल", शुरू → "सुरू"); written this way it said "sh" 29 times to 17 in 36 test takes
     * of six sentences. Inside a word it says श well (देश, ख़ुशी), and conjuncts (श्री, श्रम) are left as written.
     */
    fun initialSh(text: String): String {
        val out = StringBuilder(text.length + 8)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val atStart = i == 0 || text[i - 1] !in '\u0900'..'\u097F'
            if (c == '\u0936' && atStart) {
                val next = text.getOrNull(i + 1)
                when {
                    next != null && next in VOWEL -> { out.append("sh").append(VOWEL[next]); i += 2; continue }
                    next == null || next !in '\u0900'..'\u097F' || next in '\u0915'..'\u0939' -> {
                        out.append("shअ"); i += 1; continue
                    }
                    // A halant (श्री), anusvara or other mark after श: as written.
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }
}
