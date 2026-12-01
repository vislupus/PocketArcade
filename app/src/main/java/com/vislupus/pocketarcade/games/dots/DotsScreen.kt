package com.vislupus.pocketarcade.games.dots

import android.graphics.Canvas
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.floor
import kotlin.random.Random

/** Dots, endless: drag across neighbouring dots of one color; close a loop to clear the color. */
class DotsScreen : GameScreen(Games.DOTS) {
    private val board = DotsBoard(Random(System.nanoTime()))
    private var path = IntArray(72)
    private var pathLen = 0
    private var closed = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var dragging = false
    private var hint: IntArray = IntArray(0)

    private var drop = FloatArray(36)
    private var bounce = FloatArray(36)
    private var falling = false

    /** Short wait before the dots above start to fall, so the cleared dots are seen popping first. */
    private var fallDelay = 0f
    private var cell = 0f
    private var left = 0f
    private var top = 0f

    private val colorOpt = GameOption("colors", R.string.opt_colors, intArrayOf(R.string.dots_colors_4, R.string.dots_colors_5, R.string.dots_colors_6), 1)
    private val sizeOpt = GameOption("size", R.string.opt_size, intArrayOf(R.string.dots_size_6x6, R.string.dots_size_6x8, R.string.dots_size_6x10, R.string.dots_size_7x10), 0)
    override val options = listOf(sizeOpt, colorOpt)
    override val hasHint = true
    /** The classic 6 x 6 board keeps the record key of version 1.0.0, so old bests stay visible. */
    override val mode: String get() = "c" + (4 + opt(colorOpt)) + (if (opt(sizeOpt) == 0) "" else "s" + opt(sizeOpt))

    private fun applySize() {
        val s = opt(sizeOpt)
        val c = AppConfig.Dots.COLS[s]
        val r = AppConfig.Dots.ROWS[s]
        if (board.cols != c || board.rows != r || drop.size != c * r) {
            board.resize(c, r)
            drop = FloatArray(c * r)
            bounce = FloatArray(c * r)
            path = IntArray(c * r * 2)
        }
        layoutPlay()
    }

    override fun newGame() {
        record()
        applySize()
        board.colors = 4 + opt(colorOpt)
        board.fill()
        pathLen = 0
        dragging = false
        hint = IntArray(0)
        drop.fill(0f)
        bounce.fill(0f)
        falling = false
        refreshStats()
    }

    /** Endless play has no "game over", so the running score is recorded whenever play stops. */
    private fun record() {
        if (board.score > 0) {
            store.submitScore(info.id, mode, board.score, false)
            headline(board.score)
        }
    }

    override fun onPause() {
        record()
        super.onPause()
    }

    override fun snapshot(): Kv = Kv().put("cells", board.cells).put("score", board.score).put("moves", board.moves)
        .put("colors", board.colors).put("size", opt(sizeOpt))

    override fun restore(kv: Kv): Boolean {
        val c = kv.ints("cells") ?: return false
        val colors = kv.int("colors")
        if (kv.int("size", -1) != opt(sizeOpt)) return false
        applySize()
        if (c.size != board.cells.size || colors != 4 + opt(colorOpt) || c.any { it !in 0 until colors }) return false
        board.colors = colors
        c.copyInto(board.cells)
        board.score = kv.long("score").coerceAtLeast(0)
        board.moves = kv.int("moves").coerceAtLeast(0)
        board.ensureMove()
        refreshStats()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_score), board.score.toString(),
            texts.get(R.string.label_moves), board.moves.toString(),
            texts.get(R.string.label_best), maxOf(best() ?: 0L, board.score).toString(),
        )
    }

    override fun layoutPlay() {
        cell = floor(minOf(play.width() / board.cols, play.height() / board.rows, ui.dp(76f)))
        left = play.left + (play.width() - cell * board.cols) / 2f
        top = play.top + (play.height() - cell * board.rows) / 2f
    }

    override fun animating(): Boolean = falling || squareFlash > 0f

    private var squareFlash = 0f
    private var squareColor = 0

    override fun updatePlay(dt: Float) {
        if (squareFlash > 0f) squareFlash = (squareFlash - dt * 2.4f).coerceAtLeast(0f)
        if (!falling) return
        if (fallDelay > 0f) {
            fallDelay -= dt
            return
        }
        var any = false
        // Gentle acceleration: new dots are easy to follow with the eye. Each dot ends its fall
        // with a small bounce.
        for (i in drop.indices) {
            if (drop[i] > 0f) {
                drop[i] = (drop[i] - dt * (AppConfig.Dots.FALL_BASE_SPEED + drop[i] * AppConfig.Dots.FALL_EXTRA_SPEED)).coerceAtLeast(0f)
                if (drop[i] > 0f) any = true else bounce[i] = 1f
            }
            if (bounce[i] > 0f) {
                bounce[i] = (bounce[i] - dt / AppConfig.Dots.BOUNCE_SECONDS).coerceAtLeast(0f)
                if (bounce[i] > 0f) any = true
            }
        }
        falling = any
    }

    private fun cellAt(x: Float, y: Float, strict: Boolean): Int {
        val c = floor((x - left) / cell).toInt()
        val r = floor((y - top) / cell).toInt()
        if (c !in 0 until board.cols || r !in 0 until board.rows) return -1
        if (strict) {
            // While dragging, only the inner part of a cell counts, so diagonals do not misfire.
            val dx = x - (left + (c + 0.5f) * cell)
            val dy = y - (top + (r + 0.5f) * cell)
            if (dx * dx + dy * dy > cell * cell * 0.16f) return -1
        }
        return r * board.cols + c
    }

    override fun playDown(x: Float, y: Float) {
        hint = IntArray(0)
        val i = cellAt(x, y, false)
        if (i < 0) return
        dragging = true
        closed = false
        pathLen = 1
        path[0] = i
        fingerX = x
        fingerY = y
        ui.haptic(Host.HAPTIC_TICK)
    }

    override fun playMove(x: Float, y: Float) {
        if (!dragging) return
        fingerX = x
        fingerY = y
        val i = cellAt(x, y, true)
        if (i < 0 || pathLen == 0) return
        val last = path[pathLen - 1]
        if (i == last) return
        if (pathLen >= 2 && i == path[pathLen - 2]) {
            pathLen-- // Dragging back over the previous dot undoes the last link.
            recomputeClosed()
            return
        }
        if (board.cells[i] != board.cells[last] || !board.adjacent(i, last)) return
        if (edgeUsed(last, i) || pathLen >= path.size) return
        path[pathLen++] = i
        val wasClosed = closed
        recomputeClosed()
        ui.haptic(if (closed && !wasClosed) Host.HAPTIC_CONFIRM else Host.HAPTIC_TICK)
    }

    private fun edgeUsed(a: Int, b: Int): Boolean {
        for (k in 1 until pathLen) {
            if ((path[k - 1] == a && path[k] == b) || (path[k - 1] == b && path[k] == a)) return true
        }
        return false
    }

    private fun recomputeClosed() {
        closed = false
        for (a in 0 until pathLen) for (b in a + 1 until pathLen) if (path[a] == path[b]) closed = true
    }

    override fun playUp(x: Float, y: Float) {
        if (!dragging) return
        dragging = false
        val wasSquare = closed
        val color = if (pathLen > 0) board.cells[path[0]] else 0
        // Remember where the cleared dots are before the board changes, for their pop effect.
        var gone = 0
        var sumX = 0f
        var sumY = 0f
        if (pathLen >= 2) {
            for (i in board.cells.indices) {
                var hit = wasSquare && board.cells[i] == color
                if (!hit) for (k in 0 until pathLen) if (path[k] == i) hit = true
                if (!hit) continue
                fx.pop(cx(i), cy(i), cell * 0.25f, COLORS[color], seconds = 0.24f, delay = if (wasSquare) 0f else gone * 0.025f)
                fx.burst(cx(i), cy(i), COLORS[color], 4, cell * 2.2f, cell * 0.05f)
                sumX += cx(i)
                sumY += cy(i)
                gone++
            }
        }
        val removed = board.clear(path, pathLen, closed)
        val last = if (pathLen > 0) path[pathLen - 1] else 0
        pathLen = 0
        if (removed > 0) {
            // A square that wipes a whole color gets the strong pulse.
            ui.haptic(if (wasSquare) Host.HAPTIC_STRONG else Host.HAPTIC_CONFIRM)
            if (wasSquare) {
                squareColor = COLORS[color]
                squareFlash = 1f
                pulseStat(0)
                fx.ring(sumX / gone, sumY / gone, cell * 0.4f, cell * maxOf(board.cols, board.rows) * 0.75f, COLORS[color], cell * 0.16f, 0.6f)
                fx.text(left + cell * board.cols / 2f, top + cell * board.rows / 2f, "+$removed", COLORS[color], ui.sp(34f), 1.1f)
            } else {
                fx.text(cx(last), cy(last) - cell * 0.3f, "+$removed", COLORS[color], ui.sp(20f))
            }
            if (motion) {
                for (i in drop.indices) drop[i] = board.fell[i].toFloat()
                bounce.fill(0f)
                falling = true
                fallDelay = AppConfig.Dots.POP_SECONDS
            }
            if (board.ensureMove()) {
                drop.fill(0f)
                bounce.fill(0f)
                toast(texts.get(R.string.dots_shuffled))
            }
            refreshStats()
        }
        closed = false
    }

    override fun onHint() {
        hint = board.bestPath()
        if (hint.isEmpty()) toast(texts.get(R.string.hint_none))
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        val bw = cell * board.cols
        val bh = cell * board.rows
        ui.round(c, left - ui.dp(6f), top - ui.dp(6f), left + bw + ui.dp(6f), top + bh + ui.dp(6f), ui.dp(18f), pal.surface)
        // A cleared square washes the whole board in its color for a moment.
        if (squareFlash > 0f) {
            ui.round(c, left - ui.dp(6f), top - ui.dp(6f), left + bw + ui.dp(6f), top + bh + ui.dp(6f), ui.dp(18f), GameColors.withAlpha(squareColor, (squareFlash * 90).toInt()))
        }
        val r = cell * 0.25f
        val lineW = cell * 0.14f
        if (hint.size >= 2) {
            for (k in 1 until hint.size) {
                ui.line(c, cx(hint[k - 1]), cy(hint[k - 1]), cx(hint[k]), cy(hint[k]), GameColors.withAlpha(pal.text, 150), lineW * 1.6f)
            }
        }
        val pathColor = if (pathLen > 0) COLORS[board.cells[path[0]]] else 0
        if (pathLen > 0) {
            for (k in 1 until pathLen) ui.line(c, cx(path[k - 1]), cy(path[k - 1]), cx(path[k]), cy(path[k]), pathColor, lineW)
            if (dragging) ui.line(c, cx(path[pathLen - 1]), cy(path[pathLen - 1]), fingerX, fingerY, pathColor, lineW)
        }
        c.save()
        c.clipRect(left - ui.dp(6f), top - ui.dp(6f), left + bw + ui.dp(6f), top + bh + ui.dp(6f))
        for (i in board.cells.indices) {
            val color = COLORS[board.cells[i]]
            val x = cx(i)
            // While the cleared dots are still popping, the dots above wait in their old places.
            val b = bounce[i]
            val y = cy(i) - drop[i] * cell - (if (b > 0f) kotlin.math.sin(b * 3.1416f) * cell * 0.09f else 0f)
            if (y < top - cell) continue
            var inPath = false
            for (k in 0 until pathLen) if (path[k] == i) inPath = true
            val glow = inPath || (closed && pathLen > 0 && board.cells[i] == board.cells[path[0]])
            if (glow) ui.circle(c, x, y, r * 1.55f, GameColors.withAlpha(color, 70))
            ui.ball(c, x, y, r, color)
        }
        c.restore()
    }

    private fun cx(i: Int): Float = left + (i % board.cols + 0.5f) * cell
    private fun cy(i: Int): Float = top + (i / board.cols + 0.5f) * cell

    private companion object {
        val COLORS = intArrayOf(GameColors.RED, GameColors.BLUE, GameColors.YELLOW, GameColors.GREEN, GameColors.PURPLE, GameColors.ORANGE)
    }
}
