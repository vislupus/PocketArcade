package com.vislupus.pocketarcade.games.untangle

import android.graphics.Canvas
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.random.Random

/** Untangle: drag the points until no two lines cross. Each level adds a point. */
class UntangleScreen : GameScreen(Games.UNTANGLE) {
    private val graph = UntangleGraph()
    private val rng = Random(System.nanoTime())
    private var level = 1
    private var moves = 0
    private var drag = -1
    private var grabDx = 0f
    private var grabDy = 0f

    // Hint animation: vertex gliding to the suggested spot.
    private var hintV = -1
    private var hintT = 0f
    private var hintFromX = 0f
    private var hintFromY = 0f
    private var hintToX = 0f
    private var hintToY = 0f

    private var side = 0f
    private var left = 0f
    private var top = 0f

    override val hasHint = true
    override val lowerIsBetter = true
    override val mode: String get() = "level$level"

    override fun onEnter() {
        level = (store.getState(info.id, KEY_LEVEL)?.toIntOrNull() ?: 1).coerceIn(1, AppConfig.Untangle.MAX_LEVEL)
        super.onEnter()
    }

    override fun newGame() {
        val count = (AppConfig.Untangle.START_POINTS + level - 1).coerceAtMost(AppConfig.Untangle.MAX_POINTS)
        graph.generate(count, AppConfig.Untangle.EDGES_PER_POINT, rng)
        moves = 0
        drag = -1
        hintV = -1
        clockRunning = true
        // The knot unfolds from the middle of the board.
        intro = if (motion) 1f else 0f
        solved = false
        syncGlow(false)
        refreshStats()
    }

    /** 1 -> 0 while the points of a new level spread out from the center. */
    private var intro = 0f
    private var solved = false

    /** Per line: 1 -> 0 after the line was freed from its last crossing. */
    private var glow = FloatArray(0)
    private var wasCrossed = BooleanArray(0)
    private var glowing = false

    /** Compares the crossings with the last look and lights up every line that just came free. */
    private fun syncGlow(light: Boolean) {
        val n = graph.ea.size
        if (glow.size != n) {
            glow = FloatArray(n)
            wasCrossed = BooleanArray(n)
        }
        for (i in 0 until n) {
            val now = graph.crossed[i]
            if (light && wasCrossed[i] && !now && motion) {
                glow[i] = 1f
                glowing = true
            }
            if (!light) glow[i] = 0f
            wasCrossed[i] = now
        }
    }

    override fun snapshot(): Kv = Kv().put("x", graph.x).put("y", graph.y).put("a", graph.ea).put("b", graph.eb)
        .put("sx", graph.solX).put("sy", graph.solY).put("moves", moves).put("level", level)

    override fun restore(kv: Kv): Boolean {
        val x = kv.floats("x") ?: return false
        val y = kv.floats("y") ?: return false
        val a = kv.ints("a") ?: return false
        val b = kv.ints("b") ?: return false
        if (kv.int("level") != level || !graph.set(x, y, a, b, kv.floats("sx"), kv.floats("sy")) || graph.crossings == 0) return false
        moves = kv.int("moves").coerceAtLeast(0)
        clockRunning = true
        intro = 0f
        solved = false
        syncGlow(false)
        refreshStats()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_level), level.toString(),
            texts.get(R.string.label_crossings), graph.crossings.toString(),
            texts.get(R.string.label_time), formatTime(clockMs),
        )
    }

    override fun layoutPlay() {
        side = minOf(play.width(), play.height())
        left = play.left + (play.width() - side) / 2f
        top = play.top + (play.height() - side) / 2f
    }

    private fun sx(v: Int): Float = left + (0.5f + (graph.x[v] - 0.5f) * spread) * side
    private fun sy(v: Int): Float = top + (0.5f + (graph.y[v] - 0.5f) * spread) * side
    private val spread: Float get() = if (intro > 0f) Ease.outBack(1f - intro) else 1f

    override fun animating(): Boolean = hintV >= 0 || intro > 0f || glowing

    override fun updatePlay(dt: Float) {
        if (intro > 0f) intro = (intro - dt * 2.2f).coerceAtLeast(0f)
        if (glowing) {
            glowing = false
            for (i in glow.indices) if (glow[i] > 0f) {
                glow[i] = (glow[i] - dt * 2.2f).coerceAtLeast(0f)
                if (glow[i] > 0f) glowing = true
            }
        }
        if (hintV >= 0) {
            hintT += dt / AppConfig.Untangle.HINT_MOVE_SECONDS
            val t = hintT.coerceAtMost(1f)
            val e = 1f - (1f - t) * (1f - t)
            graph.move(hintV, hintFromX + (hintToX - hintFromX) * e, hintFromY + (hintToY - hintFromY) * e, byPlayer = false)
            graph.recount()
            syncGlow(true)
            if (hintT >= 1f) {
                hintV = -1
                moves++
                checkSolved()
            }
        }
        refreshStats()
    }

    override fun playDown(x: Float, y: Float) {
        if (hintV >= 0 || intro > 0f) return
        var best = -1
        var bestD = ui.dp(34f) * ui.dp(34f)
        for (v in 0 until graph.n) {
            val dx = sx(v) - x
            val dy = sy(v) - y
            val d = dx * dx + dy * dy
            if (d < bestD) {
                bestD = d
                best = v
            }
        }
        drag = best
        if (best >= 0) {
            grabDx = sx(best) - x
            grabDy = sy(best) - y
            ui.haptic(Host.HAPTIC_TICK)
        }
    }

    override fun playMove(x: Float, y: Float) {
        if (drag < 0) return
        graph.move(drag, (x + grabDx - left) / side, (y + grabDy - top) / side)
        graph.recount()
        syncGlow(true)
        refreshStats()
    }

    override fun playUp(x: Float, y: Float) {
        if (drag < 0) return
        drag = -1
        moves++
        checkSolved()
    }

    private fun checkSolved() {
        graph.recount()
        refreshStats()
        if (graph.crossings > 0) return
        clockRunning = false
        // Solved: every line turns green and the points ripple.
        solved = true
        for (v in 0 until graph.n) {
            fx.ring(sx(v), sy(v), ui.dp(8f), ui.dp(30f), ui.pal.good, ui.dp(3f), 0.5f + 0.02f * v)
            fx.burst(sx(v), sy(v), ui.pal.good, 3, ui.dp(90f), ui.dp(2.5f))
        }
        val seconds = clockMs / 1000
        headline(level.toLong())
        val solvedLevel = level
        val detail = texts.get(R.string.label_time) + ": " + formatTime(clockMs) + "\n" + texts.get(R.string.label_moves) + ": " + moves
        finish(texts.get(R.string.result_solved), detail, seconds, texts.get(R.string.action_next_level)) {
            solved = false
            level = (solvedLevel + 1).coerceAtMost(AppConfig.Untangle.MAX_LEVEL)
            store.putState(info.id, KEY_LEVEL, level.toString())
            newGame()
        }
        // Progress is kept even when the player leaves from the result card.
        store.putState(info.id, KEY_LEVEL, (solvedLevel + 1).coerceAtMost(AppConfig.Untangle.MAX_LEVEL).toString())
    }

    override fun onHint() {
        if (hintV >= 0 || drag >= 0 || intro > 0f) return
        val m = graph.bestMove(rng)
        if (m == null) {
            toast(texts.get(R.string.hint_none))
            return
        }
        hintV = m[0].toInt()
        hintFromX = graph.x[hintV]
        hintFromY = graph.y[hintV]
        hintToX = m[1]
        hintToY = m[2]
        hintT = if (app.host.animationsEnabled) 0f else 1f
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        ui.round(c, left, top, left + side, top + side, ui.dp(18f), pal.surface)
        val lw = ui.dp(2.5f)
        val show = app.settings.showMistakes
        for (i in graph.ea.indices) {
            val bad = graph.crossed[i]
            val g = if (i < glow.size) glow[i] else 0f
            var color = if (bad && show) GameColors.withAlpha(pal.bad, 230) else GameColors.withAlpha(pal.textDim, 200)
            if (solved) color = pal.good else if (g > 0f) color = GameColors.mix(color, pal.good, g)
            ui.line(c, sx(graph.ea[i]), sy(graph.ea[i]), sx(graph.eb[i]), sy(graph.eb[i]), color, lw * (1f + g * 0.9f))
        }
        val r = ui.dp(11f)
        for (v in 0 until graph.n) {
            val active = v == drag || v == hintV
            val color = if (active) pal.accent else info.color
            if (active) ui.circle(c, sx(v), sy(v), r * 1.9f, GameColors.withAlpha(pal.accent, 60))
            ui.circle(c, sx(v), sy(v) + r * 0.16f, r, GameColors.shade(color, 0.7f))
            ui.circle(c, sx(v), sy(v), r, color)
        }
    }

    private companion object {
        const val KEY_LEVEL = "level"
    }
}
