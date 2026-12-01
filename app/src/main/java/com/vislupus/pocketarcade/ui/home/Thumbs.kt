package com.vislupus.pocketarcade.ui.home

import android.graphics.Canvas
import android.graphics.Path
import com.vislupus.pocketarcade.engine.Ui
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.cos
import kotlin.math.sin

/** Small original vector illustrations for the home cards, drawn in white tints on the card color. */
object Thumbs {
    private const val W = 0xFFFFFFFF.toInt()
    private val path = Path()

    private fun a(alpha: Int): Int = GameColors.withAlpha(W, alpha)

    fun draw(ui: Ui, c: Canvas, id: String, cx: Float, cy: Float, s: Float, cardColor: Int) {
        val dark = GameColors.shade(cardColor, 0.6f)
        when (id) {
            "blocks" -> {
                val u = s / 4.4f
                val g = u * 0.1f
                val cells = intArrayOf(0, 1, 1, 1, 2, 1, 1, 0, 3, 2, 3, 3, 2, 3, 0, 3)
                for (i in cells.indices step 2) {
                    val x = cx - 2f * u + cells[i] * u
                    val y = cy - 2f * u + cells[i + 1] * u
                    ui.round(c, x + g, y + g, x + u - g, y + u - g, u * 0.22f, if (i < 8) W else a(150))
                }
            }
            "pirates" -> {
                ui.circle(c, cx, cy, s * 0.2f, a(120))
                ui.circle(c, cx, cy, s * 0.12f, W)
                for (k in 0 until 3) {
                    val ang = -2.5f + k * 2.1f
                    ship(c, ui, cx + cos(ang) * s * 0.4f, cy + sin(ang) * s * 0.3f, s * 0.11f, ang + 1.9f, if (k == 1) dark else W)
                }
            }
            "masyu" -> {
                val u = s / 3.2f
                ui.stroke.color = a(230)
                ui.stroke.strokeWidth = u * 0.16f
                path.reset()
                path.moveTo(cx - u, cy - u)
                path.lineTo(cx + u, cy - u)
                path.lineTo(cx + u, cy)
                path.lineTo(cx, cy)
                path.lineTo(cx, cy + u)
                path.lineTo(cx - u, cy + u)
                path.close()
                c.drawPath(path, ui.stroke)
                ui.circle(c, cx - u, cy - u, u * 0.3f, dark)
                ui.circle(c, cx + u, cy - u * 0.5f + u * 0.5f, u * 0.3f, cardColor)
                ui.ring(c, cx + u, cy, u * 0.3f, W, u * 0.12f)
                ui.circle(c, cx - u, cy + u, u * 0.3f, W)
            }
            "dots" -> {
                val u = s / 3.4f
                ui.line(c, cx - u, cy - u, cx, cy - u, W, u * 0.2f)
                ui.line(c, cx, cy - u, cx, cy, W, u * 0.2f)
                for (r in -1..1) for (q in -1..1) {
                    val on = (r == -1 && q <= 0) || (r == 0 && q == 0)
                    ui.circle(c, cx + q * u, cy + r * u, u * 0.3f, if (on) W else a(if ((r + q) % 2 == 0) 110 else 160))
                }
            }
            "slice" -> {
                // A polygon with one corner cut off and falling away.
                poly(c, ui, a(235), cx - s * 0.42f, cy - s * 0.2f, cx - s * 0.05f, cy - s * 0.4f, cx + s * 0.16f, cy - s * 0.12f, cx - s * 0.1f, cy + s * 0.38f, cx - s * 0.4f, cy + s * 0.3f)
                poly(c, ui, a(120), cx + s * 0.06f, cy - s * 0.38f, cx + s * 0.44f, cy - s * 0.2f, cx + s * 0.4f, cy + s * 0.24f, cx + s * 0.02f, cy + s * 0.4f, cx + s * 0.27f, cy - s * 0.1f)
                ui.line(c, cx + s * 0.02f, cy - s * 0.46f, cx - s * 0.02f, cy + s * 0.46f, dark, s * 0.035f)
                ui.circle(c, cx - s * 0.18f, cy - s * 0.02f, s * 0.065f, cardColor)
            }
            "gomoku" -> {
                val u = s / 5.6f
                for (k in -2..2) {
                    ui.line(c, cx - 2f * u, cy + k * u, cx + 2f * u, cy + k * u, a(110), u * 0.07f)
                    ui.line(c, cx + k * u, cy - 2f * u, cx + k * u, cy + 2f * u, a(110), u * 0.07f)
                }
                for (k in -2..2) ui.circle(c, cx + k * u, cy - k * u, u * 0.4f, W)
                ui.circle(c, cx - u, cy - u, u * 0.4f, dark)
                ui.circle(c, cx + u, cy + u, u * 0.4f, dark)
                ui.circle(c, cx, cy - u, u * 0.4f, dark)
            }
            "reversi" -> {
                val u = s / 2.3f
                ui.round(c, cx - u, cy - u, cx + u, cy + u, u * 0.16f, a(70))
                ui.line(c, cx, cy - u, cx, cy + u, a(120), u * 0.04f)
                ui.line(c, cx - u, cy, cx + u, cy, a(120), u * 0.04f)
                ui.circle(c, cx - u / 2f, cy - u / 2f, u * 0.36f, W)
                ui.circle(c, cx + u / 2f, cy + u / 2f, u * 0.36f, W)
                ui.circle(c, cx + u / 2f, cy - u / 2f, u * 0.36f, dark)
                ui.circle(c, cx - u / 2f, cy + u / 2f, u * 0.36f, dark)
            }
            "checkers" -> {
                val u = s / 4.2f
                for (r in 0 until 4) for (q in 0 until 4) {
                    val x = cx - 2f * u + q * u
                    val y = cy - 2f * u + r * u
                    ui.rect(c, x, y, x + u, y + u, if ((r + q) % 2 == 1) a(70) else a(175))
                }
                ui.circle(c, cx - 1.5f * u, cy - 0.5f * u, u * 0.38f, dark)
                ui.circle(c, cx + 0.5f * u, cy - 1.5f * u, u * 0.38f, dark)
                ui.circle(c, cx - 0.5f * u, cy + 1.5f * u, u * 0.38f, W)
                ui.circle(c, cx + 1.5f * u, cy + 0.5f * u, u * 0.38f, W)
                ui.ring(c, cx + 1.5f * u, cy + 0.5f * u, u * 0.2f, cardColor, u * 0.08f)
            }
            "atoms" -> {
                ui.ring(c, cx, cy, s * 0.36f, a(110), s * 0.03f)
                for (k in 0 until 6) {
                    val ang = 1.0472f * k - 0.5f
                    ui.circle(c, cx + cos(ang) * s * 0.36f, cy + sin(ang) * s * 0.36f, s * 0.085f, if (k % 3 == 0) dark else if (k % 3 == 1) W else a(170))
                }
                ui.circle(c, cx, cy, s * 0.12f, W)
                ui.line(c, cx - s * 0.06f, cy, cx + s * 0.06f, cy, cardColor, s * 0.035f)
                ui.line(c, cx, cy - s * 0.06f, cx, cy + s * 0.06f, cardColor, s * 0.035f)
            }
            "towers" -> {
                // A winding road with three towers beside it.
                ui.stroke.color = a(120)
                ui.stroke.strokeWidth = s * 0.13f
                path.reset()
                path.moveTo(cx - s * 0.46f, cy - s * 0.26f)
                path.lineTo(cx + s * 0.18f, cy - s * 0.26f)
                path.lineTo(cx + s * 0.18f, cy + s * 0.08f)
                path.lineTo(cx - s * 0.2f, cy + s * 0.08f)
                path.lineTo(cx - s * 0.2f, cy + s * 0.36f)
                path.lineTo(cx + s * 0.46f, cy + s * 0.36f)
                c.drawPath(path, ui.stroke)
                ui.round(c, cx - s * 0.1f, cy - s * 0.17f, cx + s * 0.06f, cy - s * 0.01f, s * 0.03f, W)
                poly(c, ui, W, cx + s * 0.38f, cy - s * 0.2f, cx + s * 0.48f, cy - s * 0.02f, cx + s * 0.28f, cy - s * 0.02f)
                ui.circle(c, cx + s * 0.02f, cy + s * 0.22f, s * 0.08f, W)
                ui.circle(c, cx - s * 0.3f, cy - s * 0.26f, s * 0.055f, dark)
                ui.circle(c, cx - s * 0.12f, cy - s * 0.26f, s * 0.055f, dark)
            }
            "invaders" -> {
                // The ship at the bottom, a volley and a row of invaders.
                poly(c, ui, W, cx, cy + s * 0.1f, cx + s * 0.16f, cy + s * 0.4f, cx, cy + s * 0.32f, cx - s * 0.16f, cy + s * 0.4f)
                for (k in -1..1) ui.line(c, cx + k * s * 0.09f, cy - s * 0.02f - (1 - k * k) * s * 0.06f, cx + k * s * 0.09f, cy - s * 0.12f - (1 - k * k) * s * 0.06f, a(220), s * 0.03f)
                for (k in -1..1) {
                    val x = cx + k * s * 0.3f
                    ui.circle(c, x, cy - s * 0.3f, s * 0.1f, if (k == 0) dark else a(200))
                    ui.circle(c, x - s * 0.035f, cy - s * 0.29f, s * 0.022f, cardColor)
                    ui.circle(c, x + s * 0.035f, cy - s * 0.29f, s * 0.022f, cardColor)
                }
                ui.circle(c, cx - s * 0.4f, cy + s * 0.05f, s * 0.018f, a(200))
                ui.circle(c, cx + s * 0.36f, cy + s * 0.16f, s * 0.018f, a(200))
                ui.circle(c, cx + s * 0.22f, cy - s * 0.06f, s * 0.014f, a(160))
            }
            "same" -> {
                val u = s / 4.2f
                val g = u * 0.09f
                val on = intArrayOf(0, 1, 1, 0, 0, 1, 1, 1, 0, 0, 1, 0, 1, 1, 0, 0)
                for (r in 0 until 4) for (q in 0 until 4) {
                    val x = cx - 2f * u + q * u
                    val y = cy - 2f * u + r * u
                    ui.round(c, x + g, y + g, x + u - g, y + u - g, u * 0.28f, if (on[r * 4 + q] == 1) W else a(105))
                }
            }
            "untangle" -> {
                val px = floatArrayOf(-0.36f, 0.38f, 0.04f, -0.18f, 0.36f)
                val py = floatArrayOf(-0.3f, -0.34f, -0.02f, 0.3f, 0.24f)
                val e = intArrayOf(0, 1, 0, 2, 1, 2, 2, 3, 2, 4, 3, 4, 0, 3, 1, 4)
                for (i in e.indices step 2) {
                    ui.line(c, cx + px[e[i]] * s, cy + py[e[i]] * s, cx + px[e[i + 1]] * s, cy + py[e[i + 1]] * s, a(170), s * 0.03f)
                }
                for (i in px.indices) ui.circle(c, cx + px[i] * s, cy + py[i] * s, s * 0.075f, W)
            }
            "cells" -> {
                ui.line(c, cx - s * 0.28f, cy + s * 0.12f, cx + s * 0.26f, cy - s * 0.2f, a(140), s * 0.03f)
                for (k in 1..3) {
                    val t = k / 4f
                    ui.circle(c, cx - s * 0.28f + s * 0.54f * t, cy + s * 0.12f - s * 0.32f * t, s * 0.035f, W)
                }
                ui.circle(c, cx - s * 0.28f, cy + s * 0.12f, s * 0.2f, W)
                ui.circle(c, cx + s * 0.26f, cy - s * 0.2f, s * 0.14f, dark)
                ui.circle(c, cx + s * 0.22f, cy + s * 0.3f, s * 0.1f, a(130))
            }
            "xonix" -> {
                // Land around the edge, a claimed corner, the trail into the sea and a ball.
                val hw = s * 0.46f
                val hh = s * 0.4f
                ui.round(c, cx - hw, cy - hh, cx + hw, cy + hh, s * 0.06f, a(235))
                ui.rect(c, cx - hw * 0.78f, cy - hh * 0.72f, cx + hw * 0.78f, cy + hh * 0.72f, cardColor)
                ui.rect(c, cx - hw * 0.78f, cy - hh * 0.72f, cx - hw * 0.1f, cy + hh * 0.05f, a(235))
                ui.line(c, cx + hw * 0.3f, cy + hh * 0.72f, cx + hw * 0.3f, cy + hh * 0.1f, a(170), s * 0.035f)
                ui.circle(c, cx + hw * 0.3f, cy + hh * 0.1f, s * 0.05f, W)
                ui.circle(c, cx + hw * 0.5f, cy - hh * 0.3f, s * 0.06f, dark)
            }
            "flood" -> {
                // A grid whose top-left part has already been flooded white.
                val u = s / 4.3f
                val g = u * 0.06f
                val tint = intArrayOf(110, 170, 70, 200, 140)
                for (r in 0 until 4) for (q in 0 until 4) {
                    val x = cx - 2f * u + q * u
                    val y = cy - 2f * u + r * u
                    val flooded = r + q <= 2 && !(r == 2 && q == 0)
                    val color = when {
                        flooded -> W
                        (r * 3 + q) % 4 == 0 -> dark
                        else -> a(tint[(r * 7 + q * 3) % tint.size])
                    }
                    ui.round(c, x + g, y + g, x + u - g, y + u - g, u * 0.16f, color)
                }
            }
            "chomp" -> {
                // The round eater with an open mouth, pellets ahead and a chaser behind.
                for (k in 0 until 3) ui.circle(c, cx + s * (0.06f + k * 0.13f), cy + s * 0.12f, s * 0.03f, a(200))
                ui.circle(c, cx - s * 0.17f, cy + s * 0.12f, s * 0.2f, W)
                ui.circle(c, cx - s * 0.05f, cy + s * 0.15f, s * 0.07f, cardColor)
                ui.circle(c, cx - s * 0.22f, cy + s * 0.04f, s * 0.035f, dark)
                poly(c, ui, dark, cx + s * 0.28f, cy - s * 0.42f, cx + s * 0.44f, cy - s * 0.26f, cx + s * 0.28f, cy - s * 0.1f, cx + s * 0.12f, cy - s * 0.26f)
                ui.circle(c, cx + s * 0.24f, cy - s * 0.28f, s * 0.035f, W)
                ui.circle(c, cx + s * 0.32f, cy - s * 0.28f, s * 0.035f, W)
            }
            "tanks" -> {
                // A brick wall, a tank below it and its shell on the way.
                val bw = s * 0.15f
                for (k in -2..2) {
                    val x = cx + k * bw
                    ui.rect(c, x - bw / 2f + s * 0.01f, cy - s * 0.4f, x + bw / 2f - s * 0.01f, cy - s * 0.31f, if (k == 0) a(90) else a(220))
                    ui.rect(c, x - s * 0.01f, cy - s * 0.3f, x + bw - s * 0.03f, cy - s * 0.21f, if (k == 0 || k == -1) a(90) else a(170))
                }
                ui.round(c, cx - s * 0.2f, cy + s * 0.06f, cx - s * 0.13f, cy + s * 0.42f, s * 0.025f, dark)
                ui.round(c, cx + s * 0.13f, cy + s * 0.06f, cx + s * 0.2f, cy + s * 0.42f, s * 0.025f, dark)
                ui.round(c, cx - s * 0.13f, cy + s * 0.09f, cx + s * 0.13f, cy + s * 0.39f, s * 0.04f, W)
                ui.rect(c, cx - s * 0.025f, cy - s * 0.06f, cx + s * 0.025f, cy + s * 0.2f, dark)
                ui.circle(c, cx, cy + s * 0.24f, s * 0.08f, dark)
                ui.round(c, cx - s * 0.025f, cy - s * 0.2f, cx + s * 0.025f, cy - s * 0.12f, s * 0.02f, W)
            }
            "arena" -> {
                // A round tank aiming at a square, with a triangle and a pentagon nearby.
                c.save()
                c.rotate(-35f, cx - s * 0.1f, cy + s * 0.12f)
                ui.round(c, cx - s * 0.1f, cy + s * 0.07f, cx + s * 0.22f, cy + s * 0.17f, s * 0.02f, a(170))
                c.restore()
                ui.circle(c, cx - s * 0.1f, cy + s * 0.12f, s * 0.17f, W)
                c.save()
                c.rotate(20f, cx + s * 0.28f, cy - s * 0.26f)
                ui.round(c, cx + s * 0.2f, cy - s * 0.34f, cx + s * 0.36f, cy - s * 0.18f, s * 0.02f, dark)
                c.restore()
                poly(c, ui, a(190), cx - s * 0.36f, cy - s * 0.42f, cx - s * 0.24f, cy - s * 0.2f, cx - s * 0.48f, cy - s * 0.2f)
                val pr = s * 0.1f
                path.reset()
                for (k in 0 until 5) {
                    val ang = -1.5708f + k * 1.2566f
                    val x = cx + s * 0.32f + cos(ang) * pr
                    val y = cy + s * 0.3f + sin(ang) * pr
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                ui.fill.color = a(140)
                c.drawPath(path, ui.fill)
                ui.circle(c, cx + s * 0.1f, cy - s * 0.1f, s * 0.035f, W)
            }
            else -> {
                val r = s * 0.17f
                val dx = r * 1.78f
                val dy = r * 1.54f
                hex(c, ui, cx, cy, r, W)
                hex(c, ui, cx - dx, cy, r, a(120))
                hex(c, ui, cx + dx, cy, r, a(170))
                hex(c, ui, cx - dx / 2f, cy - dy, r, a(170))
                hex(c, ui, cx + dx / 2f, cy - dy, r, dark)
                hex(c, ui, cx - dx / 2f, cy + dy, r, dark)
                hex(c, ui, cx + dx / 2f, cy + dy, r, a(120))
            }
        }
    }

    private fun poly(c: Canvas, ui: Ui, color: Int, vararg pts: Float) {
        path.reset()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            path.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    private fun hex(c: Canvas, ui: Ui, cx: Float, cy: Float, r: Float, color: Int) {
        path.reset()
        for (i in 0 until 6) {
            val ang = (Math.PI / 3.0 * i + Math.PI / 6.0).toFloat()
            val x = cx + cos(ang) * r
            val y = cy + sin(ang) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    private fun ship(c: Canvas, ui: Ui, x: Float, y: Float, r: Float, angle: Float, color: Int) {
        c.save()
        c.translate(x, y)
        c.rotate(Math.toDegrees(angle.toDouble()).toFloat())
        path.reset()
        path.moveTo(r * 1.3f, 0f)
        path.quadTo(r * 0.3f, r * 0.75f, -r, r * 0.55f)
        path.lineTo(-r, -r * 0.55f)
        path.quadTo(r * 0.3f, -r * 0.75f, r * 1.3f, 0f)
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
        c.restore()
    }
}
