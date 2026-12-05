package com.cinemora.app.core.player

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.cinemora.app.R
import kotlin.math.roundToInt

/**
 * The player's own menus: a dark glass panel that slides in from the side over the video, which stays visible
 * and keeps playing. Pages stack (Tools → Sound), with a back arrow; tapping outside closes it.
 * Replaces Android's grey dialogs and pop-up menus in the player.
 */
class CinemaPanel(private val context: Context, private val host: FrameLayout) {
    class Page(val title: String, val build: Builder.() -> Unit)

    private val stack = ArrayDeque<Page>()
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density).roundToInt()
    private val font: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.manrope) }.getOrNull()
    private val titleFont: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.dm_serif_display) }.getOrNull()

    /** Called when the panel closes (the player resumes hiding its controls). */
    var onClosed: () -> Unit = {}

    private val scrim = View(context).apply {
        setBackgroundColor(0x40000000)
        visibility = View.GONE
        isClickable = true
        setOnClickListener { close() }
    }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(16)) }
    private val titleView = TextView(context).apply {
        setTextColor(TEXT); textSize = 21f; titleFont?.let { typeface = it }
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
    }
    private val backButton = ImageView(context).apply {
        setImageResource(androidx.media3.ui.R.drawable.exo_ic_chevron_left)
        setColorFilter(TEXT)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = ripple()
        setOnClickListener { back() }
    }
    private val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(content) }
    private val sheet = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true // touches inside never reach the video
        background = GradientDrawable().apply {
            cornerRadius = dp(26).toFloat()
            setColor(0xF2121318.toInt())
            setStroke(dp(1), 0x1FFFFFFF)
        }
        elevation = dp(12).toFloat()
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(12), dp(16), dp(6))
            addView(backButton, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        }
        addView(header)
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        visibility = View.GONE
    }

    init {
        host.addView(scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val w = minOf(dp(400), (context.resources.displayMetrics.widthPixels * 0.92f).roundToInt())
        host.addView(sheet, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END).apply {
            setMargins(dp(12), dp(12), dp(12), dp(12))
        })
    }

    val isOpen get() = sheet.visibility == View.VISIBLE
    /** The page on top, or null when closed. */
    val current: Page? get() = if (isOpen) stack.lastOrNull() else null

    fun open(page: Page) {
        stack.clear()
        stack.addLast(page)
        render()
        if (!isOpen) {
            scrim.visibility = View.VISIBLE
            sheet.visibility = View.VISIBLE
            sheet.translationX = dp(60).toFloat(); sheet.alpha = 0f
            sheet.animate().translationX(0f).alpha(1f).setDuration(180).start()
        }
    }

    fun push(page: Page) { stack.addLast(page); render(); scroll.scrollTo(0, 0) }

    /** Rebuilds the current page, keeping the scroll position (values changed). */
    fun refresh() { if (isOpen) { val y = scroll.scrollY; render(); scroll.post { scroll.scrollTo(0, y) } } }

    fun back() { if (stack.size > 1) { stack.removeLast(); render() } else close() }

    fun close() {
        if (!isOpen) return
        sheet.animate().translationX(dp(60).toFloat()).alpha(0f).setDuration(150).withEndAction {
            sheet.visibility = View.GONE
            scrim.visibility = View.GONE
        }.start()
        stack.clear()
        onClosed()
    }

    private fun render() {
        val page = stack.lastOrNull() ?: return
        titleView.text = page.title
        backButton.setImageResource(if (stack.size > 1) androidx.media3.ui.R.drawable.exo_ic_chevron_left else R.drawable.ic_close)
        backButton.contentDescription = if (stack.size > 1) "Back" else "Close"
        content.removeAllViews()
        Builder().apply(page.build)
    }

    private fun ripple() = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.WHITE) })

    /** Adds rows to the current page. */
    inner class Builder {
        private fun text(s: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
            text = s; textSize = size; setTextColor(color)
            typeface = font?.let { if (bold) Typeface.create(it, Typeface.BOLD) else it } ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        private fun add(v: View, top: Int = 0) = content.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(8), top, dp(8), 0)
        })

        fun section(title: String) = add(text(title.uppercase(), 11.5f, SECONDARY, bold = true).apply {
            letterSpacing = 0.08f; setPadding(dp(14), dp(14), dp(14), dp(6))
        })

        fun note(s: CharSequence) = add(text(s, 12.5f, SECONDARY).apply { setPadding(dp(14), dp(6), dp(14), dp(6)) })

        /** A row that opens something: icon, name, current value in champagne, and a chevron. */
        fun row(title: String, value: String? = null, icon: Int? = null, chevron: Boolean = true, onClick: () -> Unit) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52); setPadding(dp(14), dp(6), dp(10), dp(6))
                background = ripple(); isClickable = true; isFocusable = true
                setOnClickListener { onClick() }
                contentDescription = listOfNotNull(title, value).joinToString(", ")
            }
            if (icon != null) r.addView(ImageView(context).apply { setImageResource(icon); setColorFilter(TEXT); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(14) })
            r.addView(text(title, 15f, TEXT).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (value != null) r.addView(text(value, 14f, ACCENT).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = dp(170) })
            if (chevron) r.addView(ImageView(context).apply {
                setImageResource(androidx.media3.ui.R.drawable.exo_ic_chevron_right); setColorFilter(SECONDARY); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(6) })
            add(r)
        }

        /** A read-only fact: label on the left, value on the right (playback info). */
        fun stat(label: String, value: String) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(34); setPadding(dp(14), dp(3), dp(14), dp(3))
                contentDescription = "$label, $value"
            }
            r.addView(text(label, 13.5f, SECONDARY), LinearLayout.LayoutParams(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(text(value, 13.5f, TEXT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.END },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            add(r)
        }

        /** One of several options; the chosen one shows a champagne check. */
        fun choice(title: String, subtitle: String? = null, selected: Boolean, onClick: () -> Unit) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(50); setPadding(dp(14), dp(6), dp(12), dp(6))
                background = ripple(); isClickable = true
                setOnClickListener { onClick() }
                contentDescription = title + if (selected) ", selected" else ""
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(title, 15f, if (selected) ACCENT else TEXT, bold = selected))
            if (subtitle != null) col.addView(text(subtitle, 12.5f, SECONDARY))
            r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_check); setColorFilter(ACCENT); visibility = if (selected) View.VISIBLE else View.INVISIBLE
            }, LinearLayout.LayoutParams(dp(20), dp(20)))
            add(r)
        }

        fun toggle(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
            val sw = android.widget.Switch(context).apply {
                isChecked = checked
                isClickable = false; isFocusable = false
                thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, 0xFFB8BAC2.toInt()))
                trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x80E6C27A.toInt(), 0x40FFFFFF))
            }
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52); setPadding(dp(14), dp(6), dp(10), dp(6))
                background = ripple(); isClickable = true
                setOnClickListener { sw.isChecked = !sw.isChecked; onChange(sw.isChecked) }
                contentDescription = "$title, ${if (checked) "on" else "off"}"
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(title, 15f, TEXT))
            if (subtitle != null) col.addView(text(subtitle, 12.5f, SECONDARY))
            r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
            r.addView(sw)
            add(r)
        }

        /** A row of pills; the chosen one is champagne. */
        fun chips(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
            val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), dp(4), dp(10), dp(6)) }
            options.forEachIndexed { i, label ->
                val on = i == selected
                r.addView(text(label, 13.5f, if (on) 0xFF16130E.toInt() else TEXT, bold = on).apply {
                    gravity = Gravity.CENTER; maxLines = 1
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(if (on) ACCENT else 0x14FFFFFF) }
                    isClickable = true
                    contentDescription = label + if (on) ", selected" else ""
                    setOnClickListener { onSelect(i) }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
            }
            add(r)
        }

        /** A labelled slider; [onChange] gets the snapped value while dragging. */
        fun slider(title: String, value: Float, min: Float, max: Float, step: Float, format: (Float) -> String, onChange: (Float) -> Unit) {
            val label = text(title, 15f, TEXT)
            val valueText = text(format(value), 14f, ACCENT)
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(10), dp(14), 0)
                addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); addView(valueText)
            }
            val steps = ((max - min) / step).roundToInt()
            val bar = SeekBar(context).apply {
                this.max = steps
                progress = ((value - min) / step).roundToInt().coerceIn(0, steps)
                progressTintList = ColorStateList.valueOf(ACCENT)
                thumbTintList = ColorStateList.valueOf(TEXT)
                progressBackgroundTintList = ColorStateList.valueOf(0x40FFFFFF)
                contentDescription = title
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val v = min + p * step
                        valueText.text = format(v)
                        onChange(v)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(top); addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))) }
            add(col)
        }

        /** A large centred value, e.g. the speed. */
        /** Any view (for example a strip of pictures), laid out full width. */
        fun view(v: View, top: Int = 6) = add(v, dp(top))

        fun big(value: String) = add(text(value, 30f, TEXT, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(4)) })

        fun spinner(message: String) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(14))
                addView(android.widget.ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(ACCENT) }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(14) })
                addView(text(message, 14.5f, SECONDARY))
            }
            add(r)
        }
    }

    companion object {
        const val TEXT = 0xFFF1EEE7.toInt()
        const val SECONDARY = 0xFFA5A7B0.toInt()
        const val ACCENT = 0xFFE6C27A.toInt()

        @Suppress("unused") private fun sp(context: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, context.resources.displayMetrics)
    }
}
