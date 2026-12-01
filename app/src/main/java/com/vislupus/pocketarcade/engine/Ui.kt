package com.vislupus.pocketarcade.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.config.Settings
import com.vislupus.pocketarcade.ui.theme.GameColors
import com.vislupus.pocketarcade.ui.theme.Palette

/**
 * Shared drawing toolkit: logical units, theme and allocation-free primitives.
 * All sizes passed to draw calls are pixels; convert with [dp] / [sp] during layout.
 */
class Ui(private val host: Host, private val settings: Settings) {
    var density = 1f
        private set
    var textScale = 1f
        private set
    var pal: Palette = Palette.DARK
        private set

    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = RectF()
    private val WHITE = 0xFFFFFFFF.toInt()
    private val regular: Typeface = Typeface.DEFAULT
    private val bold: Typeface = Typeface.DEFAULT_BOLD

    init {
        fill.style = Paint.Style.FILL
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeJoin = Paint.Join.ROUND
        refresh()
    }

    /** Re-reads density, font scale and theme. Call after settings or configuration changes. */
    fun refresh() {
        density = host.density
        val scale = host.fontScale * AppConfig.TEXT_SCALES[settings.textSize]
        textScale = scale.coerceIn(AppConfig.MIN_TEXT_SCALE, AppConfig.MAX_TEXT_SCALE)
        val dark = when (settings.themeMode) {
            1 -> false
            2 -> true
            else -> host.systemDark
        }
        pal = if (dark) Palette.DARK else Palette.LIGHT
    }

    fun dp(v: Float): Float = v * density
    fun sp(v: Float): Float = v * density * textScale

    fun rect(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int) {
        fill.color = color
        c.drawRect(l, t, r, b, fill)
    }

    fun round(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int) {
        fill.color = color
        tmp.set(l, t, r, b)
        c.drawRoundRect(tmp, radius, radius, fill)
    }

    fun roundStroke(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        tmp.set(l, t, r, b)
        c.drawRoundRect(tmp, radius, radius, stroke)
    }

    fun circle(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        c.drawCircle(x, y, r, fill)
    }

    fun ring(c: Canvas, x: Float, y: Float, r: Float, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawCircle(x, y, r, stroke)
    }

    fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawLine(x1, y1, x2, y2, stroke)
    }

    /**
     * Flat tile with a darker lower edge and a soft sheen on its upper half: the app's
     * "chunky vector" look. [depth] is the edge thickness; a pressed tile sinks into its edge.
     */
    fun chunky(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int, depth: Float, pressed: Boolean = false) {
        round(c, l, t + depth, r, b, radius, GameColors.shade(color, 0.72f))
        val off = if (pressed) depth * 0.6f else 0f
        val top = t + off
        val bottom = b - depth + off
        round(c, l, top, r, bottom, radius, color)
        val hh = bottom - top
        val alpha = (color ushr 24) * AppConfig.SHEEN_ALPHA / 255
        if (hh > density * 9f && alpha > 0) {
            val inset = minOf(density * 2.5f, hh * 0.09f)
            round(c, l + inset, top + inset, r - inset, top + hh * 0.5f, (radius - inset).coerceAtLeast(0f), GameColors.withAlpha(WHITE, alpha))
        }
    }

    /**
     * A bead: shaded base, body with a lighter upper rim and a small light spot, so round pieces
     * read as slightly raised. Pieces that carry text pass [spot] = false to keep it readable.
     */
    fun ball(c: Canvas, x: Float, y: Float, r: Float, color: Int, spot: Boolean = true) {
        fill.color = GameColors.shade(color, 0.68f)
        c.drawCircle(x, y + r * 0.14f, r, fill)
        fill.color = color
        c.drawCircle(x, y, r, fill)
        val a = color ushr 24
        fill.color = GameColors.withAlpha(WHITE, a * (if (spot) 34 else 46) / 255)
        c.drawCircle(x, y - r * 0.12f, r * 0.8f, fill)
        fill.color = color
        c.drawCircle(x, y + r * 0.1f, r * 0.84f, fill)
        if (spot) {
            fill.color = GameColors.withAlpha(WHITE, a * 120 / 255)
            c.drawCircle(x - r * 0.34f, y - r * 0.38f, r * 0.17f, fill)
        }
    }

    fun measure(s: String, size: Float, isBold: Boolean = false): Float {
        textPaint.typeface = if (isBold) bold else regular
        textPaint.textSize = size
        return textPaint.measureText(s)
    }

    /**
     * Draws one line of text vertically centered on [cy]. When [maxWidth] > 0 the font shrinks
     * (down to 55 %) so long translations and large accessibility text stay inside their box.
     */
    fun text(
        c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int,
        align: Paint.Align = Paint.Align.LEFT, isBold: Boolean = false, maxWidth: Float = 0f,
    ) {
        textPaint.typeface = if (isBold) bold else regular
        var sz = size
        textPaint.textSize = sz
        if (maxWidth > 0f) {
            val wd = textPaint.measureText(s)
            if (wd > maxWidth) {
                sz = (size * maxWidth / wd).coerceAtLeast(size * 0.55f)
                textPaint.textSize = sz
            }
        }
        textPaint.color = color
        textPaint.textAlign = align
        val baseline = cy - (textPaint.ascent() + textPaint.descent()) / 2f
        c.drawText(s, x, baseline, textPaint)
    }

    /** Greedy word wrap; explicit '\n' starts a new paragraph. */
    fun wrap(s: String, size: Float, maxWidth: Float, isBold: Boolean = false): List<String> {
        textPaint.typeface = if (isBold) bold else regular
        textPaint.textSize = size
        val out = ArrayList<String>()
        for (para in s.split('\n')) {
            if (para.isEmpty()) {
                out.add("")
                continue
            }
            var line = StringBuilder()
            for (word in para.split(' ')) {
                if (line.isEmpty()) {
                    line.append(word)
                } else if (textPaint.measureText("$line $word") <= maxWidth) {
                    line.append(' ').append(word)
                } else {
                    out.add(line.toString())
                    line = StringBuilder(word)
                }
            }
            out.add(line.toString())
        }
        return out
    }

    /** Draws a Lucide stroke icon centered on (cx, cy) with the given box size. */
    fun icon(c: Canvas, data: String, cx: Float, cy: Float, size: Float, color: Int, weight: Float = 2f) {
        val k = size / 24f
        c.save()
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(k, k)
        stroke.color = color
        stroke.strokeWidth = weight
        c.drawPath(Icons.path(data), stroke)
        c.restore()
    }

    fun haptic(kind: Int) {
        if (settings.haptics) host.haptic(kind)
    }
}
