package com.vislupus.pocketarcade.games.masyu

import android.graphics.Canvas
import android.graphics.Paint
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Job
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random

/** Pearls: draw one closed loop through every pearl. Drag between cells to draw or erase lines. */
class MasyuScreen : GameScreen(Games.MASYU) {
    private var grid = MasyuGrid(6, 6)
    private var pearls = IntArray(36)
    private var solution = BooleanArray(grid.edgeCount)
    private var lines = BooleanArray(grid.edgeCount)
    private var generating = false
    private var job: Job? = null
    private val rng = Random(System.nanoTime())

    private var cell = 0f
    private var left = 0f
    private var top = 0f

    private var lastCell = -1
    private var drawMode = 0 // 0 = undecided, 1 = draw, 2 = erase
    private var gestureChanged = false
    private var batch = ArrayList<Int>()
    private val undo = ArrayList<IntArray>()
    private var hintEdge = -1
    private var hintUntil = 0L
    private var hintRemoval = false

    // ---- Animation state -----------------------------------------------------------------
    /** Per segment: 1 -> 0 while it is being drawn (it grows out of [growFrom]) or erased. */
    private var grow = FloatArray(0)
    private var fade = FloatArray(0)
    private var growFrom = IntArray(0)

    /** 1 -> 0 while the pearls of a new puzzle drop in one after another. */
    private var intro = 0f

    /** After solving: a light runs once around the loop, cells in walking order. */
    private var loop = IntArray(0)
    private var run = -1f
    private var runMark = 0
    private var busy = false

    private fun resetAnim() {
        if (grow.size != grid.edgeCount) {
            grow = FloatArray(grid.edgeCount)
            fade = FloatArray(grid.edgeCount)
            growFrom = IntArray(grid.edgeCount)
        } else {
            grow.fill(0f)
            fade.fill(0f)
        }
        run = -1f
        busy = false
    }

    override fun animating(): Boolean = busy || intro > 0f || run in 0f..1f

    private val sizeOpt = GameOption("size", R.string.opt_size, intArrayOf(R.string.masyu_size_6, R.string.masyu_size_8, R.string.masyu_size_10), 0)
    override val options = listOf(sizeOpt)
    override val hasHint = true
    override val hasUndo = true
    override val lowerIsBetter = true
    override val mode: String get() = "s" + size()

    private fun size(): Int = AppConfig.Masyu.SIZES[opt(sizeOpt)]

    override fun newGame() {
        job?.cancel()
        val n = size()
        grid = MasyuGrid(n, n)
        pearls = IntArray(n * n)
        solution = BooleanArray(grid.edgeCount)
        lines = BooleanArray(grid.edgeCount)
        undo.clear()
        hintEdge = -1
        run = -1f
        intro = 0f
        generating = true
        clockRunning = false
        layoutPlay()
        refreshStats()
        val seed = rng.nextLong()
        var cancelled = false
        val inner = app.host.runAsync({ MasyuGenerator.generate(n, n, Random(seed)) { cancelled } }) { p ->
            if (!cancelled && p.rows == grid.rows) {
                pearls = p.pearls
                solution = p.solution
                generating = false
                clockRunning = true
                resetAnim()
                intro = if (motion) 1f else 0f
                app.host.invalidate()
            }
        }
        job = object : Job {
            override fun cancel() {
                cancelled = true
                inner.cancel()
            }
        }
    }

    override fun onExit() {
        job?.cancel()
    }

    override fun snapshot(): Kv? {
        if (generating) return null
        return Kv().put("size", grid.rows).put("pearls", pearls)
            .put("solution", IntArray(solution.size) { if (solution[it]) 1 else 0 })
            .put("lines", IntArray(lines.size) { if (lines[it]) 1 else 0 })
    }

    override fun restore(kv: Kv): Boolean {
        val n = kv.int("size")
        if (n != size()) return false
        val g = MasyuGrid(n, n)
        val p = kv.ints("pearls") ?: return false
        val s = kv.ints("solution") ?: return false
        val l = kv.ints("lines") ?: return false
        if (p.size != g.cellCount || s.size != g.edgeCount || l.size != g.edgeCount || p.any { it !in 0..2 }) return false
        val sol = BooleanArray(s.size) { s[it] == 1 }
        if (!g.isSolved(sol, p)) return false
        grid = g
        pearls = p
        solution = sol
        lines = BooleanArray(l.size) { l[it] == 1 }
        generating = false
        clockRunning = true
        undo.clear()
        resetAnim()
        intro = 0f
        refreshStats()
        return true
    }

    private fun solvedCount(): Int = store.getState(info.id, KEY_SOLVED)?.toIntOrNull() ?: 0

    private fun refreshStats() {
        val b = best()
        setStats(
            texts.get(R.string.label_time), formatTime(clockMs),
            texts.get(R.string.label_solved), solvedCount().toString(),
            texts.get(R.string.label_best), if (b == null) "-" else formatTime(b * 1000),
        )
    }

    override fun layoutPlay() {
        cell = floor(minOf(play.width() / grid.cols, play.height() / grid.rows))
        left = play.left + (play.width() - cell * grid.cols) / 2f
        top = play.top + (play.height() - cell * grid.rows) / 2f
    }

    override fun updatePlay(dt: Float) {
        refreshStats()
        if (intro > 0f) intro = (intro - dt * 1.6f).coerceAtLeast(0f)
        if (busy) {
            busy = false
            for (e in grow.indices) {
                if (grow[e] > 0f) {
                    grow[e] = (grow[e] - dt * 9f).coerceAtLeast(0f)
                    busy = true
                }
                if (fade[e] > 0f) {
                    fade[e] = (fade[e] - dt * 6f).coerceAtLeast(0f)
                    busy = true
                }
            }
        }
        if (run in 0f..1f && loop.size > 1) {
            run += dt / AppConfig.Masyu.SOLVED_RUN_SECONDS
            // Every pearl the light passes answers with a ring.
            val head = (run * loop.size).toInt().coerceAtMost(loop.size)
            while (runMark < head) {
                val at = loop[runMark++]
                if (pearls[at] != MasyuGrid.NONE) {
                    fx.ring(cx(at), cy(at), cell * 0.3f, cell * 0.75f, ui.pal.good, cell * 0.09f, 0.45f)
                    ui.haptic(Host.HAPTIC_TICK)
                }
            }
        }
    }

    private fun cellAt(x: Float, y: Float): Int {
        val c = floor((x - left) / cell).toInt()
        val r = floor((y - top) / cell).toInt()
        return if (c in 0 until grid.cols && r in 0 until grid.rows) r * grid.cols + c else -1
    }

    private fun setEdge(e: Int, value: Boolean) {
        if (e < 0 || lines[e] == value) return
        batch.add(e * 2 + (if (lines[e]) 1 else 0))
        lines[e] = value
        if (motion && e < grow.size) {
            if (value) {
                grow[e] = 1f
                fade[e] = 0f
                // The segment grows from the cell the finger came from; a tapped one from both ends.
                growFrom[e] = if (lastCell == grid.edgeA[e] || lastCell == grid.edgeB[e]) lastCell else -1
            } else {
                fade[e] = 1f
                grow[e] = 0f
            }
            busy = true
        }
        gestureChanged = true
        ui.haptic(Host.HAPTIC_TICK)
    }

    override fun playDown(x: Float, y: Float) {
        if (generating) return
        lastCell = cellAt(x, y)
        drawMode = 0
        gestureChanged = false
        batch = ArrayList()
        hintEdge = -1
    }

    override fun playMove(x: Float, y: Float) {
        if (generating || lastCell < 0) return
        val target = cellAt(x, y)
        if (target < 0 || target == lastCell) return
        // Walk cell by cell toward the finger so fast swipes do not skip edges.
        var guard = 0
        while (lastCell != target && guard++ < 24) {
            val lr = lastCell / grid.cols
            val lc = lastCell % grid.cols
            val tr = target / grid.cols
            val tc = target % grid.cols
            val next = if (abs(tc - lc) >= abs(tr - lr)) lastCell + (if (tc > lc) 1 else -1) else lastCell + (if (tr > lr) grid.cols else -grid.cols)
            val e = grid.edgeBetween(lastCell, next)
            if (e < 0) break
            if (drawMode == 0) drawMode = if (lines[e]) 2 else 1
            setEdge(e, drawMode == 1)
            lastCell = next
        }
    }

    override fun playUp(x: Float, y: Float) {
        if (generating) return
        if (!gestureChanged && drawMode == 0) {
            // A tap toggles the nearest edge when the finger is close to its midpoint.
            val fx = (x - left) / cell
            val fy = (y - top) / cell
            var bestE = -1
            var bestD = 0.36f * 0.36f
            for (e in 0 until grid.edgeCount) {
                val a = grid.edgeA[e]
                val b = grid.edgeB[e]
                val mx = (a % grid.cols + b % grid.cols) / 2f + 0.5f
                val my = (a / grid.cols + b / grid.cols) / 2f + 0.5f
                val d = (mx - fx) * (mx - fx) + (my - fy) * (my - fy)
                if (d < bestD) {
                    bestD = d
                    bestE = e
                }
            }
            if (bestE >= 0) setEdge(bestE, !lines[bestE])
        }
        lastCell = -1
        if (batch.isNotEmpty()) {
            undo.add(batch.toIntArray())
            if (undo.size > AppConfig.Masyu.MAX_UNDO) undo.removeAt(0)
            checkSolved()
        }
    }

    override fun canUndo(): Boolean = undo.isNotEmpty() && !generating

    override fun onUndo() {
        if (undo.isEmpty()) return
        val b = undo.removeAt(undo.size - 1)
        for (i in b.indices.reversed()) {
            val e = b[i] / 2
            val value = b[i] % 2 == 1
            if (lines[e] != value && motion && e < grow.size) {
                if (value) grow[e] = 1f else fade[e] = 1f
                growFrom[e] = -1
                busy = true
            }
            lines[e] = value
        }
        hintEdge = -1
    }

    private fun checkSolved() {
        if (!grid.isSolved(lines, pearls)) return
        clockRunning = false
        val count = solvedCount() + 1
        store.putState(info.id, KEY_SOLVED, count.toString())
        headline(count.toLong())
        refreshStats()
        // Walk the finished loop once, so a light can run around it before the result appears.
        val order = ArrayList<Int>()
        var start = -1
        for (e in 0 until grid.edgeCount) if (lines[e]) {
            start = grid.edgeA[e]
            break
        }
        var prev = -1
        var at = start
        var guard = 0
        while (at >= 0 && guard++ <= grid.cellCount) {
            order.add(at)
            var next = -1
            for (d in 0 until 4) {
                val nb = grid.neighbor(at, d)
                if (nb < 0 || nb == prev) continue
                val e = grid.edgeBetween(at, nb)
                if (e >= 0 && lines[e]) {
                    next = nb
                    break
                }
            }
            prev = at
            at = if (next == start) -1 else next
        }
        loop = order.toIntArray()
        runMark = 0
        run = if (motion) 0f else -1f
        finish(
            texts.get(R.string.result_solved), texts.get(R.string.label_time) + ": " + formatTime(clockMs),
            clockMs / 1000, texts.get(R.string.action_next_puzzle),
            delay = AppConfig.Masyu.SOLVED_RUN_SECONDS + 0.35f,
        ) { newGame() }
    }

    override fun onHint() {
        if (generating) return
        var pick = -1
        var removal = false
        for (e in 0 until grid.edgeCount) if (lines[e] && !solution[e]) {
            pick = e
            removal = true
            break
        }
        if (pick < 0) {
            // Prefer a missing edge that touches a pearl or continues an existing line.
            var bestScore = -1
            for (e in 0 until grid.edgeCount) {
                if (!solution[e] || lines[e]) continue
                val a = grid.edgeA[e]
                val b = grid.edgeB[e]
                var score = rng.nextInt(3)
                if (pearls[a] != MasyuGrid.NONE || pearls[b] != MasyuGrid.NONE) score += 6
                if (grid.degree(lines, a) == 1 || grid.degree(lines, b) == 1) score += 4
                if (score > bestScore) {
                    bestScore = score
                    pick = e
                }
            }
        }
        if (pick < 0) {
            toast(texts.get(R.string.hint_none))
            return
        }
        batch = ArrayList()
        gestureChanged = false
        setEdge(pick, !removal)
        undo.add(batch.toIntArray())
        hintEdge = pick
        hintRemoval = removal
        hintUntil = app.host.uptimeMs() + AppConfig.Masyu.HINT_FLASH_MS
        toast(texts.get(if (removal) R.string.masyu_hint_removed else R.string.masyu_hint_added))
        checkSolved()
    }

    private fun cx(cellIndex: Int): Float = left + (cellIndex % grid.cols + 0.5f) * cell
    private fun cy(cellIndex: Int): Float = top + (cellIndex / grid.cols + 0.5f) * cell

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        val w = cell * grid.cols
        val h = cell * grid.rows
        ui.round(c, left - ui.dp(4f), top - ui.dp(4f), left + w + ui.dp(4f), top + h + ui.dp(4f), ui.dp(12f), pal.surface)
        val gridColor = GameColors.withAlpha(pal.outline, 150)
        for (i in 1 until grid.cols) ui.line(c, left + i * cell, top + ui.dp(4f), left + i * cell, top + h - ui.dp(4f), gridColor, ui.dp(1f))
        for (i in 1 until grid.rows) ui.line(c, left + ui.dp(4f), top + i * cell, left + w - ui.dp(4f), top + i * cell, gridColor, ui.dp(1f))
        if (generating) {
            ui.text(c, texts.get(R.string.masyu_generating), left + w / 2f, top + h / 2f, ui.sp(16f), pal.textDim, Paint.Align.CENTER, true, w - ui.dp(24f))
            return
        }
        val show = app.settings.showMistakes
        for (i in 0 until grid.cellCount) {
            val p = pearls[i]
            if (p == MasyuGrid.NONE) {
                if (show && grid.degree(lines, i) > 2) ui.circle(c, cx(i), cy(i), cell * 0.2f, pal.bad)
                continue
            }
            // New puzzle: the pearls drop in along the diagonals, one wave after another.
            var pr = cell * 0.3f
            if (intro > 0f) {
                val wave = (i % grid.cols + i / grid.cols).toFloat() / (grid.cols + grid.rows)
                val t = ((1f - intro) * 1.8f - wave).coerceIn(0f, 0.5f) / 0.5f
                if (t <= 0f) continue
                pr *= Ease.outBack(t)
            }
            val bad = show && grid.pearlViolated(lines, pearls, i)
            if (p == MasyuGrid.WHITE) {
                ui.circle(c, cx(i), cy(i), pr, PEARL_WHITE)
                ui.ring(c, cx(i), cy(i), pr, if (bad) pal.bad else PEARL_RING, cell * 0.07f)
            } else {
                ui.circle(c, cx(i), cy(i), pr, PEARL_BLACK)
                ui.ring(c, cx(i), cy(i), pr, if (bad) pal.bad else PEARL_BLACK_RING, cell * 0.07f)
            }
        }
        val lw = cell * 0.16f
        val now = app.host.uptimeMs()
        val animated = grow.size == grid.edgeCount
        for (e in 0 until grid.edgeCount) {
            val ax = cx(grid.edgeA[e])
            val ay = cy(grid.edgeA[e])
            val bx = cx(grid.edgeB[e])
            val by = cy(grid.edgeB[e])
            if (!lines[e]) {
                // An erased segment thins out and fades.
                if (animated && fade[e] > 0f) ui.line(c, ax, ay, bx, by, GameColors.withAlpha(info.color, (fade[e] * 200).toInt()), lw * fade[e])
                continue
            }
            val g = if (animated) grow[e] else 0f
            if (g <= 0f) {
                ui.line(c, ax, ay, bx, by, info.color, lw)
            } else {
                val t = Ease.outCubic(1f - g)
                when (growFrom[e]) {
                    grid.edgeA[e] -> ui.line(c, ax, ay, ax + (bx - ax) * t, ay + (by - ay) * t, info.color, lw)
                    grid.edgeB[e] -> ui.line(c, bx, by, bx + (ax - bx) * t, by + (ay - by) * t, info.color, lw)
                    else -> {
                        val mx = (ax + bx) / 2f
                        val my = (ay + by) / 2f
                        ui.line(c, mx + (ax - mx) * t, my + (ay - my) * t, mx + (bx - mx) * t, my + (by - my) * t, info.color, lw)
                    }
                }
            }
        }
        // Solved: the loop turns green behind a light that runs once around it.
        if (run >= 0f && loop.size > 1) {
            val n = loop.size
            val head = (run.coerceAtMost(1f) * n)
            val whole = head.toInt().coerceAtMost(n)
            for (k in 0 until whole) ui.line(c, cx(loop[k]), cy(loop[k]), cx(loop[(k + 1) % n]), cy(loop[(k + 1) % n]), pal.good, lw)
            if (whole < n) {
                val f = head - whole
                val a = loop[whole]
                val b = loop[(whole + 1) % n]
                val hx = cx(a) + (cx(b) - cx(a)) * f
                val hy = cy(a) + (cy(b) - cy(a)) * f
                ui.line(c, cx(a), cy(a), hx, hy, pal.good, lw)
                ui.circle(c, hx, hy, lw * 1.6f, GameColors.withAlpha(WHITE, 90))
                ui.circle(c, hx, hy, lw * 0.9f, WHITE)
            }
        }
        if (hintEdge >= 0 && now < hintUntil) {
            val e = hintEdge
            val col = if (hintRemoval) pal.bad else pal.accent
            ui.line(c, cx(grid.edgeA[e]), cy(grid.edgeA[e]), cx(grid.edgeB[e]), cy(grid.edgeB[e]), GameColors.withAlpha(col, if (hintRemoval) 130 else 255), lw * 1.5f)
            app.host.invalidateAfter(hintUntil - now + 16)
        }
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val KEY_SOLVED = "solved"
        const val PEARL_WHITE = 0xFFF7F9FC.toInt()
        const val PEARL_RING = 0xFF5B6B8A.toInt()
        const val PEARL_BLACK = 0xFF0A101C.toInt()
        const val PEARL_BLACK_RING = 0xFFB8C4DA.toInt()
    }
}
