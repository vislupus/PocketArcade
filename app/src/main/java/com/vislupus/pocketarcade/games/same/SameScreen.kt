package com.vislupus.pocketarcade.games.same

import android.graphics.Canvas
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Button
import com.vislupus.pocketarcade.engine.Fx
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Job
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random

/** Same: tap a cluster to select it, tap again to remove it. Bigger clusters score far more. */
class SameScreen : GameScreen(Games.SAME) {
    private val cols = AppConfig.Same.COLS
    private val rows = AppConfig.Same.ROWS
    private val board = SameBoard(cols, rows)
    private val ai = SameAi(cols, rows)
    private val rng = Random(System.nanoTime())

    private val sel = IntArray(cols * rows)
    private var selCount = 0
    private val selected = BooleanArray(cols * rows)
    private val hinted = BooleanArray(cols * rows)
    private var hintJob: Job? = null

    private val offX = FloatArray(cols * rows)
    private val offY = FloatArray(cols * rows)
    private var moving = false
    private val undo = ArrayList<IntArray>()
    private val undoScore = ArrayList<Long>()

    private var cell = 0f
    private var left = 0f
    private var top = 0f

    private val colorOpt = GameOption("colors", R.string.opt_colors, intArrayOf(R.string.same_colors_3, R.string.same_colors_4, R.string.same_colors_5), 1)
    override val options = listOf(colorOpt)
    override val hasHint = true
    override val hasUndo = true
    override val mode: String get() = "c" + (3 + opt(colorOpt))

    override fun newGame() {
        hintJob?.cancel()
        board.fill(3 + opt(colorOpt), rng)
        undo.clear()
        undoScore.clear()
        clearMarks()
        offX.fill(0f)
        offY.fill(0f)
        refreshStats()
    }

    private fun clearMarks() {
        selCount = 0
        selected.fill(false)
        hinted.fill(false)
    }

    override fun snapshot(): Kv = Kv().put("cells", board.cells).put("score", board.score).put("colors", opt(colorOpt))

    override fun restore(kv: Kv): Boolean {
        val c = kv.ints("cells") ?: return false
        if (c.size != board.cells.size || c.any { it !in 0..5 } || kv.int("colors", -1) != opt(colorOpt)) return false
        c.copyInto(board.cells)
        board.score = kv.long("score").coerceAtLeast(0)
        if (!board.hasMoves()) return false
        clearMarks()
        refreshStats()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_score), board.score.toString(),
            texts.get(R.string.label_left), board.remaining().toString(),
            texts.get(R.string.label_best), (best() ?: 0L).toString(),
        )
    }

    override fun layoutPlay() {
        cell = floor(minOf(play.width() / cols, play.height() / rows))
        left = play.left + (play.width() - cell * cols) / 2f
        top = play.top + (play.height() - cell * rows) / 2f
    }

    override fun animating(): Boolean = moving

    private var popDelay = 0f

    override fun updatePlay(dt: Float) {
        if (!moving) return
        // Three beats: the cluster pops, the tiles above fall, then the columns close the gap.
        if (popDelay > 0f) {
            popDelay -= dt
            return
        }
        var falling = false
        for (i in offY.indices) {
            if (offY[i] != 0f) {
                // offY is negative (the tile came from above); it accelerates toward zero.
                offY[i] = (offY[i] + dt * (AppConfig.Same.FALL_BASE_SPEED - offY[i] * AppConfig.Same.FALL_EXTRA_SPEED)).coerceAtMost(0f)
                if (offY[i] != 0f) falling = true
            }
        }
        if (falling) return
        var sliding = false
        for (i in offX.indices) {
            if (offX[i] != 0f) {
                offX[i] = (offX[i] - dt * (AppConfig.Same.FALL_BASE_SPEED + offX[i] * AppConfig.Same.FALL_EXTRA_SPEED)).coerceAtLeast(0f)
                if (offX[i] != 0f) sliding = true
            }
        }
        moving = sliding
    }

    override fun playDown(x: Float, y: Float) {
        val c = floor((x - left) / cell).toInt()
        val r = floor((y - top) / cell).toInt()
        if (c !in 0 until cols || r !in 0 until rows) {
            clearMarks()
            return
        }
        val i = r * cols + c
        hinted.fill(false)
        if (selected[i]) {
            removeSelection()
            return
        }
        selected.fill(false)
        selCount = board.group(i, sel)
        if (selCount < 2) {
            selCount = 0
            if (board.cells[i] != 0) ui.haptic(Host.HAPTIC_REJECT)
            return
        }
        if (!preview()) {
            // Preview off (default): one tap removes the cluster straight away.
            removeSelection()
            return
        }
        for (k in 0 until selCount) selected[sel[k]] = true
        toast("+" + SameBoard.points(selCount))
    }

    /** Optional two-step mode: the first tap shows what would go and its value, the second removes it. */
    private fun preview(): Boolean = app.settings.option(info.id, "preview", 0, 2) == 1

    private val previewBtn = Button(icon = Icons.EYE) {
        val on = !preview()
        app.settings.setOption(info.id, "preview", if (on) 1 else 0)
        clearMarks()
        toast(texts.get(if (on) R.string.same_preview_on else R.string.same_preview_off))
    }
    override val extraButton: Button get() = previewBtn

    private fun removeSelection() {
        hintJob?.cancel()
        undo.add(board.cells.copyOf())
        undoScore.add(board.score)
        if (undo.size > AppConfig.Same.MAX_UNDO) {
            undo.removeAt(0)
            undoScore.removeAt(0)
        }
        // The removed tiles pop in a ripple that starts at the first tile of the cluster.
        val color = COLORS[board.cells[sel[0]] - 1]
        var sumX = 0f
        var sumY = 0f
        for (k in 0 until selCount) {
            val i = sel[k]
            val x = left + (i % cols + 0.5f) * cell
            val y = top + (i / cols + 0.5f) * cell
            val d = abs(i % cols - sel[0] % cols) + abs(i / cols - sel[0] / cols)
            fx.pop(x, y, cell * 0.44f, color, Fx.TILE, 0.22f, d * 0.018f)
            if (k % 2 == 0) fx.burst(x, y, color, 3, cell * 3f, cell * 0.07f, cell * 9f)
            sumX += x
            sumY += y
        }
        val gain = SameBoard.points(selCount)
        if (gain > 0) fx.text(sumX / selCount, sumY / selCount, "+$gain", ui.pal.text, ui.sp(if (gain >= 49) 30f else 22f))
        if (gain >= 49) pulseStat(0)
        board.remove(sel, selCount, track = true)
        if (motion) {
            popDelay = AppConfig.Same.POP_SECONDS
            for (i in board.cameFrom.indices) {
                val from = board.cameFrom[i]
                if (from >= 0 && from != i) {
                    offX[i] = (from % cols - i % cols).toFloat()
                    offY[i] = (from / cols - i / cols).toFloat()
                    moving = true
                } else {
                    offX[i] = 0f
                    offY[i] = 0f
                }
            }
        }
        clearMarks()
        ui.haptic(if (selCount >= 8) Host.HAPTIC_CONFIRM else Host.HAPTIC_TICK)
        refreshStats()
        if (!board.hasMoves()) {
            val cleared = board.isEmpty()
            if (cleared) {
                // An empty board ends with fireworks over the whole field.
                for (k in 0 until 6) {
                    fx.burst(left + cell * cols * (0.15f + 0.14f * k), top + cell * rows * (0.3f + 0.1f * (k % 3)), COLORS[k % COLORS.size], 14, cell * 6f, cell * 0.09f, cell * 6f, 0.9f)
                }
                fx.text(left + cell * cols / 2f, top + cell * rows / 2f, "+" + SameBoard.CLEAR_BONUS, ui.pal.accent, ui.sp(34f), 1.2f)
            }
            val detail = texts.get(R.string.label_score) + ": " + board.score +
                (if (cleared) "\n" + texts.get(R.string.same_cleared_bonus) else "\n" + texts.get(R.string.label_left) + ": " + board.remaining())
            finish(texts.get(if (cleared) R.string.result_solved else R.string.result_game_over), detail, board.score)
        }
    }

    override fun canUndo(): Boolean = undo.isNotEmpty()

    override fun onUndo() {
        if (undo.isEmpty()) return
        hintJob?.cancel()
        undo.removeAt(undo.size - 1).copyInto(board.cells)
        board.score = undoScore.removeAt(undoScore.size - 1)
        clearMarks()
        offX.fill(0f)
        offY.fill(0f)
        refreshStats()
    }

    override fun onHint() {
        hintJob?.cancel()
        val snapshot = SameBoard(cols, rows)
        snapshot.copyFrom(board)
        val seed = rng.nextLong()
        hintJob = app.host.runAsync({
            ai.bestMove(snapshot, AppConfig.HINT_BUDGET_MS, Random(seed)) { System.nanoTime() / 1_000_000L }
        }) { cellIndex ->
            hinted.fill(false)
            if (cellIndex >= 0 && board.cells.contentEquals(snapshot.cells)) {
                val n = board.group(cellIndex, sel)
                for (k in 0 until n) hinted[sel[k]] = true
                selected.fill(false)
                selCount = 0
            } else if (cellIndex < 0) {
                toast(texts.get(R.string.hint_none))
            }
            app.host.invalidate()
        }
    }

    override fun onExit() {
        hintJob?.cancel()
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        previewBtn.color = if (preview()) pal.accent else 0
        ui.round(c, left - ui.dp(4f), top - ui.dp(4f), left + cell * cols + ui.dp(4f), top + cell * rows + ui.dp(4f), ui.dp(12f), pal.surface)
        val g = cell * 0.06f
        val depth = cell * 0.12f
        for (i in board.cells.indices) {
            val v = board.cells[i]
            if (v == 0) continue
            val x = left + (i % cols + offX[i]) * cell
            val y = top + (i / cols + offY[i]) * cell
            val color = COLORS[v - 1]
            if (selected[i]) {
                ui.round(c, x + g, y + g, x + cell - g, y + cell - g, cell * 0.26f, GameColors.shade(color, 1.45f))
            } else {
                ui.chunky(c, x + g, y + g, x + cell - g, y + cell - g, cell * 0.26f, color, depth)
            }
            if (hinted[i]) ui.roundStroke(c, x + g, y + g, x + cell - g, y + cell - g, cell * 0.26f, pal.text, ui.dp(2.5f))
        }
    }

    private companion object {
        val COLORS = intArrayOf(GameColors.RED, GameColors.BLUE, GameColors.YELLOW, GameColors.GREEN, GameColors.PURPLE)
    }
}
