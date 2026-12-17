package com.hindiawaaz.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Bundle
import java.io.File
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** The one screen: the engine download, the copied voice, the script, and Listen / Save / Share. */
class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("hindiawaaz", Context.MODE_PRIVATE) }
    private lateinit var engineCard: LinearLayout
    private lateinit var engineText: TextView
    private lateinit var engineBar: ProgressBar
    private lateinit var engineButton: Button
    private lateinit var voiceGroup: RadioGroup
    private lateinit var voiceEmpty: TextView
    private lateinit var voiceActions: LinearLayout
    private lateinit var script: EditText
    private lateinit var scriptInfo: TextView
    private lateinit var listenButton: Button
    private lateinit var hereButton: Button
    private lateinit var saveButton: Button
    private lateinit var readButton: Button
    private var pendingReading = false
    private lateinit var shareButton: Button
    private lateinit var status: TextView
    private lateinit var hereHint: TextView
    private var startedAt = 0L
    /** True once the first word is heard (the button says "getting ready" until then). */
    private var sounding = false
    private lateinit var speedLabel: TextView
    private lateinit var busyBar: ProgressBar
    private var player: MediaPlayer? = null
    private var pendingRecord = false

    private val accent = Color.parseColor("#D9601A")
    private val ink = Color.parseColor("#2B2118")
    private val muted = Color.parseColor("#7A6A5C")

    /** Speech speed for Listen and Save, 0.7–2× in steps of 0.1. */
    private var speed: Float
        get() = prefs.getFloat("speed", 1f).coerceIn(Stretch.MIN, Stretch.MAX)
        set(v) = prefs.edit().putFloat("speed", v).apply()

    private fun speedText(v: Float) = "रफ़्तार: ${"%.1f".format(v)}×" + if (kotlin.math.abs(v - 1f) < 0.01f) " (सामान्य)" else ""

    private var selectedVoice: String?
        get() = prefs.getString("voice", null)?.takeIf { Voices.get(it) != null } ?: Voices.list().lastOrNull()?.id
        set(v) = prefs.edit().putString("voice", v).apply()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EnginePack.init(this)
        Voices.init(this)
        window.statusBarColor = Color.parseColor("#F7EFE6")
        setContentView(build())
        script.setText(prefs.getString("script", ""))
        // Back where listening last stopped (also after the app was closed): "from here" carries on there.
        Studio.resumeOffset(this).takeIf { it in 1..script.text.length }?.let { script.setSelection(it) }
        EnginePack.listener = { refresh() }
        Studio.listener = { refresh() }
        // The word being read is highlighted strongly, its sentence lightly; the cursor goes to the sentence,
        // so after Stop "from here" carries on from it.
        Studio.onWord = { word, sentence ->
            highlight(word, sentence)
            if (!sounding) { sounding = true; refresh() }
        }
        refreshVoices()
        refresh()
        if (!HindiTts.supported) toast("यह फ़ोन आवाज़ इंजन नहीं चला सकता (64-बिट ARM फ़ोन चाहिए)")
    }

    override fun onDestroy() {
        EnginePack.listener = null
        Studio.listener = null
        Studio.onWord = null
        player?.release()
        super.onDestroy()
    }

    override fun onPause() {
        prefs.edit().putString("script", script.text.toString()).apply()
        super.onPause()
    }

    // ---- Layout ----

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float = 16f, color: Int = ink, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(if (primary) Color.WHITE else accent)
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            if (primary) setColor(accent) else { setColor(Color.WHITE); setStroke(dp(1), accent) }
        }
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for ((i, v) in views.withIndex()) addView(v, LinearLayout.LayoutParams(0, dp(46), 1f).apply { if (i > 0) marginStart = dp(8) })
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(16))
        background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(Color.WHITE) }
    }

    private fun LinearLayout.gap(h: Int) = addView(View(context), LinearLayout.LayoutParams(1, dp(h)))

    private fun build(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        col.addView(text("हिंदी आवाज़", 28f, accent, bold = true))
        col.addView(text("अपनी या किसी की आवाज़ में हिंदी स्क्रिप्ट सुनें, सहेजें और भेजें", 14f, muted))
        col.gap(16)

        engineCard = card()
        engineText = text("", 15f)
        engineBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        engineButton = button("डाउनलोड करें (${EnginePack.SIZE_MB} MB, एक बार)", primary = true) {
            if (EnginePack.installing) EnginePack.cancel() else EnginePack.install()
        }
        engineCard.addView(text("हिंदी आवाज़ इंजन", 17f, bold = true))
        engineCard.addView(engineText)
        engineCard.addView(engineBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)).apply { topMargin = dp(8) })
        engineCard.gap(8)
        engineCard.addView(engineButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
        col.addView(engineCard)
        col.gap(12)

        val voiceCard = card()
        voiceCard.addView(text("1. आवाज़", 17f, bold = true))
        voiceCard.addView(text("10 से 30 सेकंड की साफ़ हिंदी बोली रिकॉर्ड करें या किसी फ़ाइल से लें।", 14f, muted))
        voiceEmpty = text("अभी कोई आवाज़ नहीं है।", 15f, muted)
        voiceCard.addView(voiceEmpty)
        voiceGroup = RadioGroup(this)
        voiceGroup.setOnCheckedChangeListener { g, id -> g.findViewById<View>(id)?.tag?.let { selectedVoice = it as String } }
        voiceCard.addView(voiceGroup)
        voiceCard.gap(8)
        voiceCard.addView(row(button("रिकॉर्ड करें") { record() }, button("फ़ाइल से लें") { importFile() }))
        voiceActions = row(
            button("नमूना सुनें") { playSample() },
            button("नाम बदलें") { renameVoice() },
            button("हटाएँ") { deleteVoice() },
        )
        voiceCard.gap(8)
        voiceCard.addView(voiceActions)
        col.addView(voiceCard)
        col.gap(12)

        val scriptCard = card()
        scriptCard.addView(text("2. स्क्रिप्ट", 17f, bold = true))
        // Tapping in the script picks the sentence "from here" starts at: it is tinted and named on the button.
        script = object : EditText(this) {
            override fun onSelectionChanged(selStart: Int, selEnd: Int) {
                super.onSelectionChanged(selStart, selEnd)
                if (::script.isInitialized) showCursorSentence()
            }
        }.apply {
            hint = "यहाँ हिंदी में लिखें या पेस्ट करें…"
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            textSize = 17f
            setTextColor(ink)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) { refreshInfo(); showCursorSentence() }
            })
        }
        scriptCard.addView(script)
        scriptInfo = text("", 13f, muted)
        scriptCard.addView(scriptInfo)
        scriptCard.gap(8)
        scriptCard.addView(row(button("पेस्ट करें") { paste() }, button("साफ़ करें") { script.setText("") }))
        col.addView(scriptCard)
        col.gap(12)

        val actCard = card()
        actCard.addView(text("3. सुनें और सहेजें", 17f, bold = true))
        speedLabel = text(speedText(speed), 15f)
        actCard.addView(speedLabel)
        val steps = ((Stretch.MAX - Stretch.MIN) * 10).toInt() // 0.7 … 2.0 in 0.1 steps
        actCard.addView(SeekBar(this).apply {
            max = steps
            progress = ((speed - Stretch.MIN) * 10 + 0.5f).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                    val v = Stretch.MIN + p / 10f
                    speedLabel.text = speedText(v)
                    if (fromUser) { speed = v; refreshInfo() }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) {
                    if (Studio.busy && Studio.playing) toast("नई रफ़्तार अगली बार सुनने पर लागू होगी")
                }
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        actCard.addView(LinearLayout(this).apply {
            addView(text("0.7×", 12f, muted), LinearLayout.LayoutParams(0, -2, 1f))
            addView(text("2×", 12f, muted).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        actCard.gap(8)
        listenButton = button("▶ शुरू से सुनें", primary = true) {
            // A second tap in the first moment is a double tap, not "stop".
            if (!Studio.busy) listen(fromCursor = false)
            else if (System.currentTimeMillis() - startedAt > 800) Studio.stop()
        }
        hereButton = button("▶ यहाँ से") { listen(fromCursor = true) }
        actCard.addView(row(listenButton, hereButton).apply {
            (getChildAt(0).layoutParams as LinearLayout.LayoutParams).weight = 1.6f
            for (i in 0 until childCount) getChildAt(i).layoutParams.height = dp(50)
        })
        // Right under the buttons, so it is always in view: what is happening after a tap.
        busyBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true }
        actCard.addView(busyBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply { topMargin = dp(6) })
        status = text("", 15f, Color.parseColor("#B04A10"), bold = true)
        actCard.addView(status)
        hereHint = text("", 12f, muted)
        actCard.addView(hereHint)
        actCard.gap(8)
        actCard.addView(check("स्टूडियो क्वालिटी: तेज़, खनकदार, साफ़ और हर वाक्य में एक-सी आवाज़ (-14 LUFS, 48 kHz)", "master", true))
        actCard.addView(check("WAV भी सहेजें (एडिटिंग के लिए)", "wav", false))
        actCard.gap(8)
        saveButton = button("सहेजें (M4A + कैप्शन .srt)") { save() }
        shareButton = button("भेजें") { Studio.share(this) }
        actCard.addView(row(saveButton, shareButton).apply { (getChildAt(0).layoutParams as LinearLayout.LayoutParams).weight = 1.8f })
        actCard.gap(8)
        readButton = button("🎙 खुद पढ़कर रिकॉर्ड करें (M4A + .srt)") { readAloud() }
        actCard.addView(readButton, LinearLayout.LayoutParams(-1, -2))
        actCard.addView(text("स्क्रिप्ट वाक्य-दर-वाक्य स्क्रीन पर आएगी; आपकी आवाज़ साफ़ और (टिक हो तो) स्टूडियो क्वालिटी में, कैप्शन के साथ सहेजी जाएगी।", 12f, muted))
        col.addView(actCard)
        col.gap(16)

        col.addView(text("हिंदी आवाज़ इंजन: Jugnu Pocket TTS Lite, altslate labs (CC BY 4.0), sherpa-onnx पर। " +
            "किसी और की आवाज़ उनकी अनुमति से ही कॉपी करें।", 12f, muted))

        return ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F7EFE6"))
            isFillViewport = true
            addView(col)
        }
    }

    // ---- State on screen ----

    private fun refresh() {
        val installed = EnginePack.isInstalled()
        engineCard.visibility = if (installed) View.GONE else View.VISIBLE
        engineText.text = EnginePack.message ?: "आवाज़ कॉपी करने वाला इंजन एक बार डाउनलोड करना होगा (लगभग ${EnginePack.SIZE_MB} MB)। Wi-Fi पर बेहतर।"
        engineBar.progress = EnginePack.progress
        engineBar.visibility = if (EnginePack.installing) View.VISIBLE else View.GONE
        engineButton.text = if (EnginePack.installing) "रोकें" else "डाउनलोड करें (${EnginePack.SIZE_MB} MB, एक बार)"

        val ready = installed && selectedVoice != null && HindiTts.supported
        listenButton.text = when {
            !Studio.busy -> "▶ शुरू से सुनें"
            Studio.playing && !sounding -> "■ रोकें (तैयार हो रही है…)"
            else -> "■ रोकें"
        }
        listenButton.isEnabled = Studio.busy || ready
        hereButton.isEnabled = !Studio.busy && ready && HindiText.sentences(script.text.toString()).size > 1
        saveButton.isEnabled = !Studio.busy && ready
        shareButton.isEnabled = !Studio.busy && Studio.lastSaved.isNotEmpty()
        readButton.isEnabled = !Studio.busy
        listOf(listenButton, hereButton, saveButton, shareButton, readButton).forEach { it.alpha = if (it.isEnabled) 1f else 0.4f }
        busyBar.visibility = if (Studio.busy) View.VISIBLE else View.GONE
        if (!Studio.busy && ::script.isInitialized) { clearHighlight(); showCursorSentence() }
        status.text = Studio.status ?: when {
            !installed -> "पहले ऊपर से इंजन डाउनलोड करें।"
            selectedVoice == null -> "पहले एक आवाज़ रिकॉर्ड करें या फ़ाइल से लें।"
            else -> ""
        }
        refreshInfo()
    }

    private val wordSpan = android.text.style.BackgroundColorSpan(Color.parseColor("#FFC98A"))
    private val sentenceSpan = android.text.style.BackgroundColorSpan(Color.parseColor("#FDEBD8"))
    private var lastSentence = -1

    private fun highlight(word: IntRange, sentence: IntRange) {
        val e = script.text
        if (sentence.last >= e.length || word.last >= e.length) return
        e.removeSpan(wordSpan)
        e.removeSpan(sentenceSpan)
        e.setSpan(sentenceSpan, sentence.first, sentence.last + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        e.setSpan(wordSpan, word.first, word.last + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (sentence.first != lastSentence) {
            lastSentence = sentence.first
            script.setSelection(sentence.first)
        }
        script.bringPointIntoView(word.first)
    }

    /** While idle: tints the sentence the cursor is in and names it on the "from here" button. */
    private fun showCursorSentence() {
        if (!::hereButton.isInitialized || Studio.busy) return
        val e = script.text
        val all = HindiText.sentences(e.toString())
        e.removeSpan(sentenceSpan)
        if (all.size < 2) {
            hereButton.text = "▶ यहाँ से"
            hereHint.text = if (all.isEmpty()) "" else "एक से ज़्यादा वाक्य हों, तो किसी वाक्य पर टैप करके वहीं से सुन सकते हैं।"
            hereButton.isEnabled = false; hereButton.alpha = 0.4f
            return
        }
        val i = HindiText.sentenceAt(all, script.selectionStart.coerceAtLeast(0))
        val st = all[i]
        val end = (st.start + st.shown.length).coerceAtMost(e.length)
        if (st.start < end) e.setSpan(sentenceSpan, st.start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        hereButton.text = "▶ वाक्य ${i + 1} से"
        hereHint.text = "रंगीन वाक्य (${i + 1} / ${all.size}) से सुनने के लिए \"वाक्य ${i + 1} से\" दबाएँ। दूसरा वाक्य चुनने के लिए उस पर टैप करें।"
        val ok = selectedVoice != null && EnginePack.isInstalled() && HindiTts.supported
        hereButton.isEnabled = ok; hereButton.alpha = if (ok) 1f else 0.4f
    }

    private fun clearHighlight() {
        script.text.removeSpan(wordSpan)
        script.text.removeSpan(sentenceSpan)
        lastSentence = -1
    }

    private fun check(label: String, key: String, default: Boolean) = android.widget.CheckBox(this).apply {
        text = label
        textSize = 14f
        setTextColor(ink)
        isChecked = prefs.getBoolean(key, default)
        buttonTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#D9601A"))
        setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
    }

    private fun refreshInfo() {
        if (!::scriptInfo.isInitialized) return
        val t = script.text.toString()
        val n = HindiText.sentences(t).size
        val secs = (HindiText.estimateSeconds(t) / speed).toInt()
        scriptInfo.text = if (n == 0) "" else "$n वाक्य · लगभग ${if (secs < 60) "$secs सेकंड" else "${(secs + 30) / 60} मिनट"}"
    }

    private fun refreshVoices() {
        voiceGroup.setOnCheckedChangeListener(null)
        voiceGroup.removeAllViews()
        val voices = Voices.list()
        val sel = selectedVoice
        for (v in voices) {
            voiceGroup.addView(RadioButton(this).apply {
                id = View.generateViewId()
                tag = v.id
                text = "${v.name}  ·  ${"%.0f".format(v.seconds)} सेकंड का नमूना"
                textSize = 16f
                setTextColor(ink)
                isChecked = v.id == sel
            })
        }
        voiceGroup.setOnCheckedChangeListener { g, id ->
            g.findViewById<View>(id)?.tag?.let {
                // Another voice: what is playing stops at once, ready to listen in the new one.
                if (Studio.busy && Studio.playing) Studio.stop()
                selectedVoice = it as String
                refresh()
            }
        }
        voiceEmpty.visibility = if (voices.isEmpty()) View.VISIBLE else View.GONE
        voiceActions.visibility = if (voices.isEmpty()) View.GONE else View.VISIBLE
        refresh()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---- Script ----

    private fun paste() {
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        val t = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (t.isNullOrBlank()) { toast("क्लिपबोर्ड खाली है"); return }
        val e = script.text
        e.replace(script.selectionStart.coerceAtLeast(0), script.selectionEnd.coerceAtLeast(0), t)
    }

    private fun scriptOrWarn(): String? {
        val t = script.text.toString().trim()
        if (t.isEmpty()) { toast("पहले स्क्रिप्ट लिखें या पेस्ट करें"); return null }
        prefs.edit().putString("script", t).apply()
        return t
    }

    /** Reads the script from its start, or from the sentence the cursor is in. */
    private fun listen(fromCursor: Boolean) {
        val v = selectedVoice ?: return
        val raw = script.text.toString()
        if (raw.isBlank()) { toast("पहले स्क्रिप्ट लिखें या पेस्ट करें"); return }
        prefs.edit().putString("script", raw).apply()
        val from = if (fromCursor) HindiText.sentenceAt(HindiText.sentences(raw), script.selectionStart.coerceAtLeast(0)) else 0
        player?.release(); player = null
        // Android 13+: the notification with its Stop button needs permission (asked once; listening works either way).
        if (android.os.Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("askedNotify", false) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("askedNotify", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        }
        // The script as written (not trimmed), so sentence positions match what is on screen.
        Studio.listen(this, v, raw, speed, from, prefs.getBoolean("master", true))
        startedAt = System.currentTimeMillis()
        sounding = false
        refresh()
        // The sentence being made is tinted at once, before its sound is ready.
        HindiText.sentences(raw).getOrNull(from)?.let { st ->
            val end = (st.start + st.shown.length).coerceAtMost(script.text.length)
            script.text.removeSpan(sentenceSpan)
            if (st.start < end) script.text.setSpan(sentenceSpan, st.start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun save() {
        val v = selectedVoice ?: return
        val t = scriptOrWarn() ?: return
        val first = HindiText.sentences(t).firstOrNull()?.shown ?: "Hindi Awaaz"
        val title = first.trimEnd('।', '॥', '.', '?', '!').take(40)
        Studio.save(this, v, t, title, speed, prefs.getBoolean("master", true), prefs.getBoolean("wav", false))
        refresh()
    }

    // ---- Voices ----

    private fun playSample() {
        val v = selectedVoice ?: return
        player?.release()
        player = MediaPlayer().apply {
            setDataSource(Voices.file(v).path)
            setOnCompletionListener { it.release(); if (player === it) player = null }
            prepare()
            start()
        }
    }

    private fun renameVoice() {
        val v = Voices.get(selectedVoice) ?: return
        askName(v.name) { name -> Voices.rename(v.id, name); refreshVoices() }
    }

    private fun deleteVoice() {
        val v = Voices.get(selectedVoice) ?: return
        AlertDialog.Builder(this)
            .setMessage("\"${v.name}\" आवाज़ हटाएँ?")
            .setPositiveButton("हटाएँ") { _, _ -> Voices.delete(v.id); selectedVoice = null; refreshVoices() }
            .setNegativeButton("रहने दें", null)
            .show()
    }

    private fun askName(current: String, onName: (String) -> Unit) {
        val input = EditText(this).apply { setText(current); setSelection(text.length) }
        AlertDialog.Builder(this)
            .setTitle("आवाज़ का नाम")
            .setView(LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton("ठीक है") { _, _ -> onName(input.text.toString()) }
            .setNegativeButton("रद्द करें", null)
            .show()
    }

    /** Cleans and stores a sample (off the main thread), then asks for its name and shows any problems. */
    private fun addVoice(samples: FloatArray, rate: Int) {
        status.text = "नमूना साफ़ किया जा रहा है…"
        Thread {
            val result = runCatching { Voices.add("मेरी आवाज़ ${Voices.list().size + 1}", samples, rate) }
            runOnUiThread {
                result.onSuccess { added ->
                    selectedVoice = added.voice.id
                    refreshVoices()
                    askName(added.voice.name) { name -> Voices.rename(added.voice.id, name); refreshVoices() }
                    if (added.problems.isNotEmpty()) {
                        AlertDialog.Builder(this)
                            .setTitle("आवाज़ सहेजी गई, पर…")
                            .setMessage("बेहतर कॉपी के लिए फिर से रिकॉर्ड करें:\n\n• " + added.problems.joinToString("\n• "))
                            .setPositiveButton("ठीक है", null)
                            .show()
                    }
                }.onFailure { e ->
                    AlertDialog.Builder(this).setMessage(e.message ?: "आवाज़ सहेजी नहीं जा सकी").setPositiveButton("ठीक है", null).show()
                }
                refresh()
            }
        }.start()
    }

    private fun record() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingRecord = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        val timer = text("तैयार हों तो \"शुरू करें\" दबाएँ और नीचे लिखा पढ़ें।", 15f, muted)
        val level = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val passage = text(Voices.SCRIPT, 19f).apply { setLineSpacing(0f, 1.25f) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(text("आराम से, अपनी सामान्य आवाज़ में पढ़ें। शांत कमरा सबसे अच्छा है।", 14f, muted))
            addView(ScrollView(context).apply { addView(passage) }, LinearLayout.LayoutParams(-1, dp(260)).apply { topMargin = dp(8) })
            addView(level, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(10) })
            addView(timer)
        }
        var recorder: VoiceRecorder? = null
        val dialog = AlertDialog.Builder(this)
            .setTitle("आवाज़ रिकॉर्ड करें")
            .setView(body)
            .setPositiveButton("शुरू करें", null)
            .setNegativeButton("रद्द करें") { _, _ -> recorder?.stop() }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            val go = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            go.setOnClickListener {
                val r = recorder
                if (r == null) {
                    val rec = VoiceRecorder { peak, secs ->
                        runOnUiThread {
                            level.progress = (peak * 100).toInt()
                            timer.text = "रिकॉर्डिंग… ${secs.toInt()} सेकंड" + if (secs < 10) " (कम से कम 10)" else ""
                        }
                    }
                    try { rec.start() } catch (e: Exception) { toast(e.message ?: "माइक्रोफ़ोन नहीं चला"); return@setOnClickListener }
                    recorder = rec
                    go.text = "रोकें और सहेजें"
                } else {
                    val samples = r.stop()
                    dialog.dismiss()
                    addVoice(samples, Voices.RATE)
                }
            }
        }
        dialog.show()
    }

    /**
     * Teleprompter: the script one sentence at a time, large. "Next" when moving on (the taps time the captions),
     * "again" to read a sentence once more (the last take is kept). The first second is silence, for the room's noise.
     */
    private fun readAloud() {
        val raw = script.text.toString()
        val sentences = HindiText.sentences(raw)
        if (sentences.isEmpty()) { toast("पहले स्क्रिप्ट लिखें या पेस्ट करें"); return }
        if (Studio.busy) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingReading = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        prefs.edit().putString("script", raw).apply()
        val file = File(cacheDir, "reading.pcm")
        val info = text("माइक के पास, शांत जगह पर, आराम से पढ़ें। \"शुरू करें\" दबाने के बाद 1 सेकंड चुप रहें।", 14f, muted)
        val now = text(sentences[0].shown, 24f, bold = true).apply { setLineSpacing(0f, 1.2f); setPadding(0, dp(12), 0, dp(8)) }
        val next = text(sentences.getOrNull(1)?.shown?.let { "आगे: $it" } ?: "", 16f, muted)
        val level = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val main = button("● शुरू करें", primary = true) {}
        val again = button("↺ यह वाक्य दोबारा") {}.apply { isEnabled = false; alpha = 0.4f }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(info)
            addView(ScrollView(context).apply {
                addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(now); addView(next) })
            }, LinearLayout.LayoutParams(-1, dp(280)))
            addView(level, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(6) })
            addView(main, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(8) })
            addView(again, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        var recorder: Reading.Recorder? = null
        val starts = ArrayList<Pair<Int, Long>>()
        var idx = 0
        val dialog = AlertDialog.Builder(this)
            .setTitle("खुद पढ़कर रिकॉर्ड करें")
            .setView(body)
            .setNeutralButton("यहीं तक सहेजें", null)
            .setNegativeButton("रद्द करें") { _, _ -> recorder?.stop(); file.delete() }
            .setCancelable(false)
            .create()
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fun show() {
            now.text = sentences[idx].shown
            next.text = sentences.getOrNull(idx + 1)?.shown?.let { "आगे: $it" } ?: "(आख़िरी वाक्य)"
            main.text = if (idx == sentences.lastIndex) "✓ पूरा, सहेजें" else "अगला वाक्य ▶"
        }
        fun finish() {
            val r = recorder ?: return
            val total = r.stop()
            dialog.dismiss()
            if (starts.isEmpty()) { file.delete(); return }
            val rec = Reading.Recording(file, r.rate, starts.toList(), total)
            val first = sentences.first().shown.trimEnd('।', '॥', '.', '?', '!').take(34)
            Studio.saveReading(this, rec, sentences, "$first (मेरी आवाज़)", speed, prefs.getBoolean("master", true), prefs.getBoolean("wav", false))
            refresh()
        }
        main.setOnClickListener {
            val r = recorder
            when {
                r == null -> {
                    val rec = Reading.Recorder(file) { peak, secs ->
                        runOnUiThread {
                            level.progress = (peak * 100).toInt()
                            if (starts.isNotEmpty()) info.text = "रिकॉर्डिंग… ${secs.toInt() / 60}:${"%02d".format(secs.toInt() % 60)} · वाक्य ${idx + 1} / ${sentences.size}"
                        }
                    }
                    try { rec.start() } catch (e: Exception) { toast(e.message ?: "माइक्रोफ़ोन नहीं चला"); return@setOnClickListener }
                    recorder = rec
                    main.isEnabled = false
                    info.text = "चुप रहें… (कमरे की आवाज़ सुनी जा रही है)"
                    now.postDelayed({
                        if (!rec.isRunning) return@postDelayed
                        starts += 0 to rec.samples
                        main.isEnabled = true
                        again.isEnabled = true; again.alpha = 1f
                        info.text = "अब पढ़ें"
                        show()
                    }, (Reading.ROOM_SECONDS * 1000).toLong() + 150)
                }
                idx == sentences.lastIndex -> finish()
                else -> { idx++; starts += idx to r.samples; show() }
            }
        }
        again.setOnClickListener { recorder?.let { starts += idx to it.samples; info.text = "वाक्य ${idx + 1} फिर से पढ़ें" } }
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { if (starts.isEmpty()) { recorder?.stop(); file.delete(); dialog.dismiss() } else finish() } }
        dialog.show()
    }

    private fun importFile() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/mp4"))
        }
        startActivityForResult(pick, REQ_IMPORT)
    }

    @Deprecated("Activity result API kept simple: one plain Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || uri == null) return
        status.text = "फ़ाइल पढ़ी जा रही है…"
        Thread {
            val ref = runCatching { Voices.decode(this, uri) }
            runOnUiThread {
                ref.onSuccess { addVoice(it.samples, it.sampleRate) }
                    .onFailure { toast(it.message ?: "यह फ़ाइल पढ़ी नहीं जा सकी") }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && pendingReading) {
            pendingReading = false
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) readAloud()
            else toast("रिकॉर्ड करने के लिए माइक्रोफ़ोन की अनुमति चाहिए")
        }
        if (requestCode == REQ_MIC && pendingRecord) {
            pendingRecord = false
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) record()
            else toast("रिकॉर्ड करने के लिए माइक्रोफ़ोन की अनुमति चाहिए")
        }
    }

    companion object {
        private const val REQ_MIC = 1
        private const val REQ_IMPORT = 2
        private const val REQ_NOTIFY = 3
    }
}
