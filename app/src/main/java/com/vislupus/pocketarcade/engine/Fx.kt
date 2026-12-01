package com.vislupus.pocketarcade.engine

import android.graphics.Canvas
import android.graphics.Paint
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.cos
import kotlin.math.sin

/** Easing curves for tweens; all take and return 0..1 (outBack overshoots slightly above 1). */
object Ease {
    fun outCubic(t: Float): Float {
        val u = 1f - t.coerceIn(0f, 1f)
        return 1f - u * u * u
    }

    fun inCubic(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return u * u * u
    }

    fun inOut(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    /** Lands with a small overshoot: good for things that pop into place. */
    fun outBack(t: Float): Float {
        val u = t.coerceIn(0f, 1f) - 1f
        return 1f + u * u * (2.70158f * u + 1.70158f)
    }

    /** Ends with one soft bounce: good for things that fall into place. */
    fun outBounce(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return if (u < 0.72f) (u / 0.72f) * (u / 0.72f) else 1f - 0.1f * sin((u - 0.72f) / 0.28f * 3.1416f)
    }
}

/**
 * Short-lived visual effects shared by every game: sparks, expanding rings, shrinking "pops"
 * of removed pieces, floating texts and flashes. Everything lives in fixed pools, so adding an
 * effect never allocates. Coordinates and sizes are screen pixels.
 */
class Fx {
    /** False when the system asks for reduced motion: effects are then silently dropped. */
    var enabled = true

    private val sx = FloatArray(SPARKS)
    private val sy = FloatArray(SPARKS)
    private val svx = FloatArray(SPARKS)
    private val svy = FloatArray(SPARKS)
    private val sLife = FloatArray(SPARKS)
    private val sDur = FloatArray(SPARKS)
    private val sSize = FloatArray(SPARKS)
    private val sGrav = FloatArray(SPARKS)
    private val sColor = IntArray(SPARKS)
    private var sparks = 0

    private val rx = FloatArray(RINGS)
    private val ry = FloatArray(RINGS)
    private val rFrom = FloatArray(RINGS)
    private val rTo = FloatArray(RINGS)
    private val rLife = FloatArray(RINGS)
    private val rDur = FloatArray(RINGS)
    private val rWidth = FloatArray(RINGS)
    private val rColor = IntArray(RINGS)
    private var rings = 0

    private val px = FloatArray(POPS)
    private val py = FloatArray(POPS)
    private val pSize = FloatArray(POPS)
    private val pLife = FloatArray(POPS)
    private val pDur = FloatArray(POPS)
    private val pDelay = FloatArray(POPS)
    private val pColor = IntArray(POPS)
    private val pShape = IntArray(POPS)
    private var pops = 0

    private val tx = FloatArray(TEXTS)
    private val ty = FloatArray(TEXTS)
    private val tLife = FloatArray(TEXTS)
    private val tDur = FloatArray(TEXTS)
    private val tSize = FloatArray(TEXTS)
    private val tColor = IntArray(TEXTS)
    private val tText = arrayOfNulls<String>(TEXTS)
    private var texts = 0

    private var seed = 0x2545F491

    val active: Boolean get() = sparks > 0 || rings > 0 || pops > 0 || texts > 0

    fun clear() {
        sparks = 0
        rings = 0
        pops = 0
        texts = 0
    }

    private fun rnd(): Float {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return (seed and 0xFFFF) / 65536f
    }

    /** [count] sparks flying out of a point. [gravity] pulls them down (pixels per second squared). */
    fun burst(x: Float, y: Float, color: Int, count: Int, speed: Float, size: Float, gravity: Float = 0f, seconds: Float = 0.55f) {
        if (!enabled) return
        for (i in 0 until count) {
            if (sparks >= SPARKS) return
            val a = rnd() * 6.2832f
            val v = speed * (0.35f + rnd() * 0.65f)
            val k = sparks++
            sx[k] = x
            sy[k] = y
            svx[k] = cos(a) * v
            svy[k] = sin(a) * v
            sDur[k] = seconds * (0.6f + rnd() * 0.4f)
            sLife[k] = sDur[k]
            sSize[k] = size * (0.6f + rnd() * 0.6f)
            sGrav[k] = gravity
            sColor[k] = color
        }
    }

    /** A ring that grows from radius [from] to [to] while it fades. */
    fun ring(x: Float, y: Float, from: Float, to: Float, color: Int, width: Float, seconds: Float = 0.4f) {
        if (!enabled || rings >= RINGS) return
        val k = rings++
        rx[k] = x
        ry[k] = y
        rFrom[k] = from
        rTo[k] = to
        rDur[k] = seconds
        rLife[k] = seconds
        rWidth[k] = width
        rColor[k] = color
    }

    /** The ghost of a removed piece: it swells a little, then shrinks away. [size] is the radius. */
    fun pop(x: Float, y: Float, size: Float, color: Int, shape: Int = CIRCLE, seconds: Float = 0.26f, delay: Float = 0f) {
        if (!enabled || pops >= POPS) return
        val k = pops++
        px[k] = x
        py[k] = y
        pSize[k] = size
        pDur[k] = seconds
        pLife[k] = seconds
        pDelay[k] = delay
        pColor[k] = color
        pShape[k] = shape
    }

    /** A short text (for example "+120") that rises and fades. */
    fun text(x: Float, y: Float, s: String, color: Int, size: Float, seconds: Float = 0.9f) {
        if (!enabled) return
        // The oldest text makes room when the pool is full.
        if (texts >= TEXTS) removeText(0)
        val k = texts++
        tx[k] = x
        ty[k] = y
        tDur[k] = seconds
        tLife[k] = seconds
        tSize[k] = size
        tColor[k] = color
        tText[k] = s
    }

    private fun removeText(k: Int) {
        val last = --texts
        for (i in k until last) {
            tx[i] = tx[i + 1]; ty[i] = ty[i + 1]; tLife[i] = tLife[i + 1]; tDur[i] = tDur[i + 1]
            tSize[i] = tSize[i + 1]; tColor[i] = tColor[i + 1]; tText[i] = tText[i + 1]
        }
        tText[last] = null
    }

    fun update(dt: Float) {
        var k = 0
        while (k < sparks) {
            sLife[k] -= dt
            if (sLife[k] <= 0f) {
                val last = --sparks
                sx[k] = sx[last]; sy[k] = sy[last]; svx[k] = svx[last]; svy[k] = svy[last]; sLife[k] = sLife[last]
                sDur[k] = sDur[last]; sSize[k] = sSize[last]; sGrav[k] = sGrav[last]; sColor[k] = sColor[last]
            } else {
                svy[k] += sGrav[k] * dt
                // Air drag keeps bursts compact.
                val drag = 1f - 2.2f * dt
                svx[k] *= drag
                svy[k] *= drag
                sx[k] += svx[k] * dt
                sy[k] += svy[k] * dt
                k++
            }
        }
        k = 0
        while (k < rings) {
            rLife[k] -= dt
            if (rLife[k] <= 0f) {
                val last = --rings
                rx[k] = rx[last]; ry[k] = ry[last]; rFrom[k] = rFrom[last]; rTo[k] = rTo[last]
                rLife[k] = rLife[last]; rDur[k] = rDur[last]; rWidth[k] = rWidth[last]; rColor[k] = rColor[last]
            } else {
                k++
            }
        }
        k = 0
        while (k < pops) {
            if (pDelay[k] > 0f) pDelay[k] -= dt else pLife[k] -= dt
            if (pLife[k] <= 0f) {
                val last = --pops
                px[k] = px[last]; py[k] = py[last]; pSize[k] = pSize[last]; pLife[k] = pLife[last]
                pDur[k] = pDur[last]; pDelay[k] = pDelay[last]; pColor[k] = pColor[last]; pShape[k] = pShape[last]
            } else {
                k++
            }
        }
        k = 0
        while (k < texts) {
            tLife[k] -= dt
            if (tLife[k] <= 0f) removeText(k) else k++
        }
    }

    fun draw(ui: Ui, c: Canvas) {
        for (k in 0 until pops) {
            val t = 1f - pLife[k] / pDur[k]
            // Swell to 115 % in the first fifth, then shrink to nothing.
            val s = if (t < 0.2f) 1f + 0.15f * (t / 0.2f) else 1.15f * (1f - Ease.inCubic((t - 0.2f) / 0.8f))
            val r = pSize[k] * s
            val color = GameColors.withAlpha(pColor[k], ((pColor[k] ushr 24) * (1f - t * 0.5f)).toInt())
            if (pShape[k] == CIRCLE) ui.circle(c, px[k], py[k], r, color) else ui.round(c, px[k] - r, py[k] - r, px[k] + r, py[k] + r, r * 0.3f, color)
        }
        for (k in 0 until rings) {
            val t = 1f - rLife[k] / rDur[k]
            val e = Ease.outCubic(t)
            ui.ring(c, rx[k], ry[k], rFrom[k] + (rTo[k] - rFrom[k]) * e, GameColors.withAlpha(rColor[k], ((rColor[k] ushr 24) * (1f - t)).toInt()), rWidth[k] * (1f - t * 0.6f))
        }
        for (k in 0 until sparks) {
            val f = sLife[k] / sDur[k]
            ui.circle(c, sx[k], sy[k], sSize[k] * (0.4f + 0.6f * f), GameColors.withAlpha(sColor[k], ((sColor[k] ushr 24) * minOf(1f, f * 1.6f)).toInt()))
        }
        for (k in 0 until texts) {
            val t = 1f - tLife[k] / tDur[k]
            val s = tText[k] ?: continue
            val scale = if (t < 0.15f) 0.6f + 0.4f * Ease.outBack(t / 0.15f) else 1f
            val alpha = if (t > 0.6f) ((1f - t) / 0.4f * 255).toInt() else 255
            val y = ty[k] - tSize[k] * 1.6f * Ease.outCubic(t)
            // A dark copy underneath keeps the text readable on any background.
            ui.text(c, s, tx[k], y + tSize[k] * 0.07f, tSize[k] * scale, GameColors.withAlpha(SHADOW, alpha * 150 / 255), Paint.Align.CENTER, true)
            ui.text(c, s, tx[k], y, tSize[k] * scale, GameColors.withAlpha(tColor[k], alpha), Paint.Align.CENTER, true)
        }
    }

    companion object {
        const val CIRCLE = 0
        const val TILE = 1
        private const val SPARKS = 220
        private const val RINGS = 24
        private const val POPS = 160
        private const val TEXTS = 10
        private const val SHADOW = 0xFF000000.toInt()
    }
}
