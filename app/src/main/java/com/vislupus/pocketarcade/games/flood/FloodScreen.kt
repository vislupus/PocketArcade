package com.vislupus.pocketarcade.games.flood

import android.graphics.Canvas
import android.graphics.Paint
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Flood: pick a colour (a button below the board, or any cell of that colour on the board) and
 * the region in the top-left corner takes it, swallowing its neighbours of that colour. Fill the
 * whole board within the move limit. The new colour runs through the region like a wave from the
 * corner, and swallowed cells pop as the wave reaches them.
 */
class FloodScreen : GameScreen(Games.FLOOD) {
    private val board = FloodBoard()
    private val rng = Random(System.nanoTime())
    private var limit = 25
    private var hint = -1

    private var cell = 0f
    private var left = 0f
    private var top = 0f
    private var swatchY = 0f
    private var swatchR = 0f
    private var swatchGap = 0f

    // Wave animation: per cell the time it changes colour, the colour it shows before that, and
    // whether it was just swallowed (those pop). [wave] counts seconds since the move.
    private val waitAt = FloatArray(FloodBoard.MAX_SIZE * FloodBoard.MAX_SIZE)
    private val fromColor = IntArray(FloodBoard.MAX_SIZE * FloodBoard.MAX_SIZE)
    private val swallowed = BooleanArray(FloodBoard.MAX_SIZE * FloodBoard.MAX_SIZE)
    private val dist = IntArray(FloodBoard.MAX_SIZE * FloodBoard.MAX_SIZE)
    private val queue = IntArray(FloodBoard.MAX_SIZE * FloodBoard.MAX_SIZE)
    private var wave = 0f
    private var waveEnd = 0f

    private val sizeOpt = GameOption("size", R.string.opt_size, intArrayOf(R.string.flood_size_10, R.string.flood_size_14, R.string.flood_size_18, R.string.flood_size_22), 1)
    private val colorOpt = GameOption("colors", R.string.opt_colors, intArrayOf(R.string.flood_colors_4, R.string.flood_colors_5, R.string.flood_colors_6, R.string.flood_colors_7, R.string.flood_colors_8), 2)
    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(sizeOpt, colorOpt, diffOpt)
    override val hasHint = true
    override val hasUndo = true
    override val lowerIsBetter = true
    override val mode: String get() = "s" + SIZES[opt(sizeOpt)] + "c" + (4 + opt(colorOpt)) + "d" + opt(diffOpt)

    override fun newGame() {
        board.generate(SIZES[opt(sizeOpt)], 4 + opt(colorOpt), rng)
        setLimit()
        afterReset()
    }

    /** The limit is what the built-in solver needs, plus some room that depends on the difficulty. */
    private fun setLimit() {
        val solverMoves = board.solve().size
        limit = solverMoves + AppConfig.Flood.SPARE_MOVES[opt(diffOpt)]
    }

    private fun afterReset() {
        hint = -1
        wave = 0f
        waveEnd = 0f
        layoutBoard()
        refreshStats()
    }

    override fun snapshot(): Kv? {
        if (board.solved) return null
        return Kv().put("size", board.size).put("colors", board.colors).put("limit", limit)
            .put("start", board.start.copyOf(board.cellCount)).put("moves", board.history.toIntArray())
    }

    override fun restore(kv: Kv): Boolean {
        val size = kv.int("size")
        val colors = kv.int("colors")
        if (size != SIZES[opt(sizeOpt)] || colors != 4 + opt(colorOpt)) return false
        val start = kv.ints("start") ?: return false
        if (start.size != size * size || start.any { it !in 0 until colors }) return false
        board.generate(size, colors, Random(0))
        start.copyInto(board.start)
        board.reset()
        for (c in kv.ints("moves") ?: IntArray(0)) board.play(c)
        limit = kv.int("limit", 25).coerceIn(1, 200)
        afterReset()
        return true
    }

    private fun solvedCount(): Int = store.getState(info.id, KEY_SOLVED)?.toIntOrNull() ?: 0

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_moves), board.moves.toString() + " / " + limit,
            texts.get(R.string.label_solved), solvedCount().toString(),
            texts.get(R.string.label_best), best()?.toString() ?: "-",
        )
    }

    override fun layoutPlay() = layoutBoard()

    private fun layoutBoard() {
        val n = board.size
        swatchR = minOf(play.width() / (board.colors * 2.6f), ui.dp(24f))
        swatchGap = (play.width() - swatchR * 2 * board.colors) / (board.colors + 1)
        val swatchH = swatchR * 2 + ui.dp(28f)
        // Whole-pixel cells, so neighbouring cells of one colour meet without seams.
        cell = floor(minOf(play.width(), play.height() - swatchH) / n)
        left = floor(play.left + (play.width() - cell * n) / 2f)
        top = floor(play.top + (play.height() - swatchH - cell * n) / 2f)
        swatchY = top + cell * n + ui.dp(14f) + swatchR
    }

    private fun swatchX(c: Int): Float = play.left + swatchGap + swatchR + c * (swatchR * 2 + swatchGap)

    override fun animating(): Boolean = wave < waveEnd

    override fun updatePlay(dt: Float) {
        if (wave < waveEnd) wave += dt
    }

    private fun choose(c: Int) {
        if (over || c == board.color || c !in 0 until board.colors) return
        val oldColor = board.color
        val before = board.region.copyOf(board.cellCount)
        val gained = board.play(c)
        if (gained < 0) return
        hint = -1
        startWave(before, oldColor)
        ui.haptic(if (gained >= 8) Host.HAPTIC_CONFIRM else Host.HAPTIC_TICK)
        refreshStats()
        if (board.solved) {
            val count = solvedCount() + 1
            store.putState(info.id, KEY_SOLVED, count.toString())
            headline(count.toLong())
            refreshStats()
            finish(
                texts.get(R.string.result_solved), texts.get(R.string.label_moves) + ": " + board.moves + " / " + limit,
                board.moves.toLong(), texts.get(R.string.action_next_puzzle), delay = waveEnd + 0.3f,
            ) { newGame() }
        } else if (board.moves >= limit) {
            finish(
                texts.get(R.string.flood_out), texts.get(R.string.flood_left) + ": " + (board.cellCount - board.regionSize),
                -1, texts.get(R.string.action_retry), com.vislupus.pocketarcade.engine.Icons.ROTATE_CCW, delay = waveEnd + 0.3f,
            ) {
                // The same board once more.
                board.reset()
                afterReset()
            }
        }
    }

    /** Distances from the corner through the region decide when each cell changes colour. */
    private fun startWave(before: BooleanArray, oldColor: Int) {
        if (!motion) {
            wave = 0f
            waveEnd = 0f
            return
        }
        val n = board.size
        dist.fill(-1, 0, board.cellCount)
        var head = 0
        var tail = 0
        queue[tail++] = 0
        dist[0] = 0
        var far = 0
        while (head < tail) {
            val i = queue[head++]
            val x = i % n
            far = maxOf(far, dist[i])
            for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < n - 1) i + 1 else -1, i - n, i + n)) {
                if (j < 0 || j >= board.cellCount || dist[j] >= 0 || !board.region[j]) continue
                dist[j] = dist[i] + 1
                queue[tail++] = j
            }
        }
        val step = minOf(AppConfig.Flood.WAVE_STEP_SECONDS, AppConfig.Flood.WAVE_MAX_SECONDS / maxOf(1, far))
        for (i in 0 until board.cellCount) {
            if (!board.region[i]) continue
            waitAt[i] = dist[i].coerceAtLeast(0) * step
            swallowed[i] = !before[i]
            fromColor[i] = if (before[i]) oldColor else board.start[i]
        }
        wave = 0f
        waveEnd = far * step + POP_SECONDS
    }

    override fun playUp(x: Float, y: Float) {
        if (over) return
        // Finish a running wave at once so quick players are never held up.
        wave = waveEnd
        if (y > swatchY - swatchR * 1.4f && y < swatchY + swatchR * 1.4f) {
            for (c in 0 until board.colors) {
                if (kotlin.math.abs(x - swatchX(c)) < swatchR + swatchGap / 2f) {
                    choose(c)
                    return
                }
            }
        }
        val q = floor((x - left) / cell).toInt()
        val r = floor((y - top) / cell).toInt()
        if (q in 0 until board.size && r in 0 until board.size) choose(board.colorAt(r * board.size + q))
    }

    override fun onUndo() {
        if (over || !board.undo()) return
        wave = waveEnd
        hint = -1
        refreshStats()
    }

    override fun onHint() {
        if (over) return
        hint = board.bestMove()
    }

    /** Colour shown for cell [i] at the current moment of the wave. */
    private fun shownColor(i: Int): Int {
        if (!board.region[i]) return board.start[i]
        return if (wave < waveEnd && wave < waitAt[i]) fromColor[i] else board.color
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        val n = board.size
        val w = cell * n
        ui.round(c, left - ui.dp(5f), top - ui.dp(5f), left + w + ui.dp(5f), top + w + ui.dp(5f), ui.dp(10f), pal.surface)
        // Rows as runs of one colour: few rectangles and no seams.
        for (r in 0 until n) {
            var q = 0
            val y = top + r * cell
            while (q < n) {
                val col = shownColor(r * n + q)
                var e = q + 1
                while (e < n && shownColor(r * n + e) == col) e++
                ui.rect(c, left + q * cell, y, left + e * cell, y + cell, COLORS[col])
                q = e
            }
        }
        // A soft sheen on every cell keeps the flat board from looking dull.
        val sheen = GameColors.withAlpha(WHITE, 18)
        for (r in 0 until n) ui.rect(c, left, top + r * cell, left + w, top + r * cell + cell * 0.35f, sheen)
        if (wave < waveEnd) {
            // Cells the wave has just reached: a white flash, and swallowed cells pop.
            for (i in 0 until board.cellCount) {
                if (!board.region[i]) continue
                val t = (wave - waitAt[i]) / POP_SECONDS
                if (t < 0f || t > 1f) continue
                val x = left + (i % n) * cell
                val y = top + (i / n) * cell
                if (swallowed[i]) {
                    val k = 1f + 0.35f * sin(t * 3.1416f)
                    val g = cell * (k - 1f) / 2f
                    ui.round(c, x - g, y - g, x + cell + g, y + cell + g, cell * 0.25f, COLORS[board.color])
                }
                ui.rect(c, x, y, x + cell, y + cell, GameColors.withAlpha(WHITE, ((1f - t) * 90).toInt()))
            }
        }
        // The corner the flood grows from.
        ui.circle(c, left + cell / 2f, top + cell / 2f, cell * 0.16f, GameColors.withAlpha(WHITE, 200))
        // Colour buttons.
        for (k in 0 until board.colors) {
            val x = swatchX(k)
            val current = k == board.color
            val r = swatchR * (if (current) 0.72f else 1f)
            ui.ball(c, x, swatchY, r, if (current) GameColors.mix(COLORS[k], pal.surface, 0.55f) else COLORS[k])
            if (k == hint) {
                val p = 1f + 0.08f * sin(app.host.uptimeMs() / 120f)
                ui.ring(c, x, swatchY, swatchR * 1.28f * p, pal.accent, ui.dp(3f))
            }
        }
        if (hint >= 0) app.host.invalidateAfter(60)
        // How many moves are left, under the buttons.
        val left = limit - board.moves
        ui.text(
            c, texts.get(R.string.flood_moves_left) + ": " + left, play.centerX(), swatchY + swatchR + ui.dp(14f), ui.sp(13f),
            if (left <= 2) pal.bad else pal.textDim, Paint.Align.CENTER, true,
        )
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val KEY_SOLVED = "solved"
        const val POP_SECONDS = 0.22f
        val SIZES = intArrayOf(10, 14, 18, 22)
        val COLORS = intArrayOf(
            GameColors.RED, GameColors.YELLOW, GameColors.GREEN, GameColors.BLUE,
            GameColors.PURPLE, GameColors.ORANGE, GameColors.TEAL, GameColors.PINK,
        )
    }
}
