package com.cinemora.app.core.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** The age rating plate the player shows in the top-left corner as a video starts: a champagne rule, the rating and the board's reasons. */
object AgePlate {
    fun build(context: Context, font: Typeface?): LinearLayout {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(View(context).apply { setBackgroundColor(0xFFE6C27A.toInt()) }, LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT).apply { marginEnd = dp(12) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    setTextColor(Color.WHITE); textSize = 20f
                    typeface = font?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
                    setShadowLayer(dp(6).toFloat(), 0f, 0f, 0x99000000.toInt())
                })
                addView(TextView(context).apply {
                    setTextColor(0xE6F1EEE7.toInt()); textSize = 13f
                    font?.let { typeface = it }
                    maxWidth = dp(320)
                    setShadowLayer(dp(6).toFloat(), 0f, 0f, 0x99000000.toInt())
                })
            })
        }
    }

    fun bind(plate: LinearLayout, r: AgeRating) {
        (plate.getChildAt(1) as LinearLayout).apply {
            (getChildAt(0) as TextView).text = r.code
            (getChildAt(1) as TextView).apply { text = r.reasonLine.orEmpty(); visibility = if (r.reasonLine == null) View.GONE else View.VISIBLE }
        }
        plate.contentDescription = "Rated ${r.code}" + (r.reasonLine?.let { ": $it" } ?: "")
    }
}
