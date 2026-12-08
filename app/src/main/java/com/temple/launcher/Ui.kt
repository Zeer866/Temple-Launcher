package com.temple.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun rounded(ctx: Context, color: Int, radiusDp: Int): GradientDrawable {
    val d = GradientDrawable()
    d.setColor(color)
    d.cornerRadius = ctx.dp(radiusDp).toFloat()
    return d
}

fun focusableBg(ctx: Context, normal: Int, focused: Int, radiusDp: Int): StateListDrawable {
    val accent = Theme.accent(ctx)
    fun shape(fill: Int, stroke: Boolean): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(fill)
        d.cornerRadius = ctx.dp(radiusDp).toFloat()
        if (stroke) d.setStroke(ctx.dp(2), accent)
        return d
    }
    val s = StateListDrawable()
    s.addState(intArrayOf(android.R.attr.state_focused), shape(focused, true))
    s.addState(intArrayOf(android.R.attr.state_pressed), shape(focused, false))
    s.addState(intArrayOf(), shape(normal, false))
    return s
}

fun linear(ctx: Context, vertical: Boolean): LinearLayout {
    val l = LinearLayout(ctx)
    l.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    return l
}

fun tText(
    ctx: Context,
    text: String,
    size: Float = 16f,
    color: Int = Theme.TEXT,
    bold: Boolean = false
): TextView {
    val t = TextView(ctx)
    t.text = text
    t.textSize = size
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
    return t
}

fun tButton(
    ctx: Context,
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit
): TextView {
    val t = TextView(ctx)
    t.text = text
    t.setTextColor(Theme.TEXT)
    t.textSize = 16f
    t.gravity = Gravity.CENTER
    t.setPadding(ctx.dp(20), ctx.dp(12), ctx.dp(20), ctx.dp(12))
    t.isFocusable = true
    t.isClickable = true
    t.background = focusableBg(
        ctx,
        if (selected) Theme.accentDim(ctx) else Theme.CARD,
        Theme.CARD_FOCUS,
        10
    )
    t.setOnClickListener { onClick() }
    return t
}

/** Barra de progreso redondeada. */
class BarView(context: Context) : View(context) {
    var barColor: Int = Theme.accent(context)

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        bg.color = Color.parseColor("#33FFFFFF")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val r = h / 2f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, bg)
        val w = width * progress
        if (w > 0f) {
            fg.color = barColor
            canvas.drawRoundRect(0f, 0f, maxOf(w, h), h, r, r, fg)
        }
    }
}

/** Logo de inicio estilo Windows: cuatro cuadrados. */
class LogoView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        p.color = Theme.accent(context)
        val s = minOf(width, height) * 0.5f
        val g = s * 0.1f
        val sq = (s - g) / 2f
        val x0 = (width - s) / 2f
        val y0 = (height - s) / 2f
        canvas.drawRoundRect(x0, y0, x0 + sq, y0 + sq, 3f, 3f, p)
        canvas.drawRoundRect(x0 + sq + g, y0, x0 + s, y0 + sq, 3f, 3f, p)
        canvas.drawRoundRect(x0, y0 + sq + g, x0 + sq, y0 + s, 3f, 3f, p)
        canvas.drawRoundRect(x0 + sq + g, y0 + sq + g, x0 + s, y0 + s, 3f, 3f, p)
    }
}
