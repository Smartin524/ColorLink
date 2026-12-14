package com.colorlink

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** 原生设置行。保留标题、说明的引用，刷新状态时不依赖子视图顺序。 */
class SettingsRow(
    context: Context,
    title: String,
    trailing: View? = null,
    action: (() -> Unit)? = null,
) : LinearLayout(context) {
    constructor(context: Context) : this(context, "")

    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val heading = TextView(context).apply {
        text = title
        textSize = 16f
        setTextColor(if (dark) Color.WHITE else 0xFF161619.toInt())
    }
    private val detail = TextView(context).apply {
        textSize = 13f
        setTextColor(if (dark) 0xFFB3BBCA.toInt() else 0xFF626267.toInt())
        visibility = GONE
        setPadding(0, dp(3), 0, 0)
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(58)
        setPadding(dp(18), dp(12), dp(16), dp(12))
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(heading)
            addView(detail)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        trailing?.let { addView(it) }
        if (action != null) {
            val attrs = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = attrs.getDrawable(0)
            attrs.recycle()
            isFocusable = true
            setOnClickListener { action() }
        }
    }

    fun describe(value: String) {
        if (detail.text != value) detail.text = value
        detail.visibility = if (value.isEmpty()) GONE else VISIBLE
    }
}
