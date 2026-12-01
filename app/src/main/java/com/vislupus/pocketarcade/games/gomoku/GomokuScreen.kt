package com.vislupus.pocketarcade.games.gomoku

import android.graphics.Canvas
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.games.board.BoardScreen
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.floor
import kotlin.random.Random

/** Gomoku: take turns placing stones on the line crossings; five in a row wins. */
class GomokuScreen : BoardScreen(Games.GOMOKU) {
    private val n = AppConfig.Gomoku.SIZE
    private val game = GomokuAi(n, Random(System.nanoTime()))
    private val moves = ArrayList<Int>()
    private var winner = -2
    private val line = IntArray(n)
    private var lineCount = 0
    private var hintCell = -1
    private var cell = 0f

    /** 1 -> 0 while the newest stone drops onto the board. */
    private var drop = 0f

    /** 0 -> 1 after a win: the line is drawn through the five stones. */
    private var winAnim = -1f

    override fun boardAnimating(): Boolean = drop > 0f || winAnim in 0f..1f

    override fun updateBoard(dt: Float) {
        if (drop > 0f) {
            drop = (drop - dt * 6.5f).coerceAtLeast(0f)
            if (drop == 0f && moves.isNotEmpty()) {
                // Landing: a ripple on the board.
                val at = moves[moves.size - 1]
                fx.ring(px(at), py(at), cell * 0.4f, cell * 0.95f, GameColors.withAlpha(if (game.cells[at] == 1) DARK else LIGHT, 170), cell * 0.1f, 0.35f)
            }
        }
        if (winAnim in 0f..1f) winAnim += dt * 1.6f
    }

    override fun turn(): Int = moves.size % 2

    override fun newGame() {
        cancelAi()
        game.cells.fill(0)
        moves.clear()
        winner = -2
        lineCount = 0
        hintCell = -1
        drop = 0f
        winAnim = -1f
        refreshStats()
    }

    override fun snapshot(): Kv = Kv().put("moves", moves.toIntArray()).put("opp", opt(oppOpt))

    override fun restore(kv: Kv): Boolean {
        val m = kv.ints("moves") ?: return false
        if (kv.int("opp", -1) != opt(oppOpt) || m.size >= n * n) return false
        newGame()
        for (cellIndex in m) {
            if (cellIndex !in game.cells.indices || game.cells[cellIndex] != 0) return false
            game.cells[cellIndex] = 1 + moves.size % 2
            moves.add(cellIndex)
            if (game.isWin(cellIndex, game.cells[cellIndex])) return false
        }
        refreshStats()
        if (vsAi && turn() == 1) afterMove()
        return true
    }

    override fun refreshStats() {
        setStats(
            texts.get(R.string.label_moves), moves.size.toString(),
            texts.get(R.string.label_wins), wins().toString(),
        )
    }

    override fun outcome(): Int = winner
    override fun resultDetail(): String = texts.get(R.string.label_moves) + ": " + moves.size

    private fun place(cellIndex: Int): Boolean {
        if (cellIndex !in game.cells.indices || game.cells[cellIndex] != 0 || winner != -2) return false
        val color = 1 + turn()
        game.cells[cellIndex] = color
        moves.add(cellIndex)
        hintCell = -1
        drop = if (motion) 1f else 0f
        if (game.isWin(cellIndex, color)) {
            winner = color - 1
            lineCount = game.winLine(cellIndex, color, line)
            winAnim = if (motion) 0f else 2f
            for (k in 0 until lineCount) fx.burst(px(line[k]), py(line[k]), ui.pal.accent, 6, cell * 4f, cell * 0.08f)
        } else if (moves.size == n * n) {
            winner = -1
        }
        return true
    }

    override fun aiTask(level: Int, side: Int): () -> Any? {
        val copy = GomokuAi(n, Random(System.nanoTime()))
        game.cells.copyInto(copy.cells)
        return { copy.best(side + 1, level) }
    }

    override fun playMove(move: Any?) {
        place(move as? Int ?: -1)
    }

    override fun showHint(move: Any?) {
        hintCell = move as? Int ?: -1
    }

    override fun layoutBoard() {
        cell = board.width() / n
    }

    override fun playUp(x: Float, y: Float) {
        if (!humanTurn()) return
        val c = floor((x - board.left) / cell).toInt()
        val r = floor((y - board.top) / cell).toInt()
        if (c !in 0 until n || r !in 0 until n) return
        if (place(r * n + c)) {
            ui.haptic(Host.HAPTIC_TICK)
            afterMove()
        } else {
            ui.haptic(Host.HAPTIC_REJECT)
        }
    }

    override fun canUndo(): Boolean = moves.isNotEmpty() && !thinking

    override fun onUndo() {
        if (moves.isEmpty() || thinking) return
        cancelAi()
        // Against the AI one undo takes back its reply as well, so it is the player's turn again.
        var back = if (vsAi && moves.size % 2 == 0) 2 else 1
        while (back-- > 0 && moves.isNotEmpty()) {
            val at = moves.removeAt(moves.size - 1)
            fx.pop(px(at), py(at), cell * 0.43f, if (game.cells[at] == 1) DARK else LIGHT)
            game.cells[at] = 0
        }
        winner = -2
        drop = 0f
        winAnim = -1f
        lineCount = 0
        hintCell = -1
        refreshStats()
    }

    private fun px(i: Int): Float = board.left + (i % n + 0.5f) * cell
    private fun py(i: Int): Float = board.top + (i / n + 0.5f) * cell

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        drawStatus(c, DARK, LIGHT)
        ui.round(c, board.left - ui.dp(4f), board.top - ui.dp(4f), board.right + ui.dp(4f), board.bottom + ui.dp(8f), ui.dp(10f), GameColors.shade(WOOD, 0.7f))
        ui.round(c, board.left - ui.dp(4f), board.top - ui.dp(4f), board.right + ui.dp(4f), board.bottom + ui.dp(4f), ui.dp(10f), WOOD)
        val lineColor = GameColors.shade(WOOD, 0.62f)
        val a = board.left + cell / 2f
        val b = board.right - cell / 2f
        for (i in 0 until n) {
            val p = board.top + (i + 0.5f) * cell
            ui.line(c, a, p, b, p, lineColor, ui.dp(1.2f))
            val q = board.left + (i + 0.5f) * cell
            ui.line(c, q, board.top + cell / 2f, q, board.bottom - cell / 2f, lineColor, ui.dp(1.2f))
        }
        // Star points help to judge distances.
        val star = intArrayOf(3, n / 2, n - 4)
        for (r in star) for (q in star) ui.circle(c, board.left + (q + 0.5f) * cell, board.top + (r + 0.5f) * cell, cell * 0.1f, lineColor)
        val rad = cell * 0.43f
        val newest = if (moves.isNotEmpty()) moves[moves.size - 1] else -1
        for (i in game.cells.indices) {
            val v = game.cells[i]
            if (v == 0) continue
            if (i == newest && drop > 0f) {
                // The stone comes down from above the board: larger, with its shadow closing in.
                val t = Ease.inCubic(1f - drop)
                ui.circle(c, px(i), py(i) + rad * 0.14f, rad * (0.6f + 0.4f * t), GameColors.withAlpha(0xFF000000.toInt(), (60 * t).toInt()))
                ui.ball(c, px(i), py(i) - cell * 0.9f * (1f - t), rad * (1.35f - 0.35f * t), if (v == 1) DARK else LIGHT)
            } else {
                ui.ball(c, px(i), py(i), rad, if (v == 1) DARK else LIGHT)
            }
        }
        if (newest >= 0 && drop <= 0f) ui.circle(c, px(newest), py(newest), rad * 0.22f, pal.accent)
        if (lineCount > 0 && winAnim >= 0f) {
            // The winning row: a line sweeps through it and each stone gets its ring in turn.
            val t = Ease.outCubic(winAnim.coerceAtMost(1f))
            val x0 = px(line[0])
            val y0 = py(line[0])
            val x1 = px(line[lineCount - 1])
            val y1 = py(line[lineCount - 1])
            ui.line(c, x0, y0, x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, pal.accent, cell * 0.16f)
            for (k in 0 until lineCount) if (t * lineCount >= k + 0.5f) ui.ring(c, px(line[k]), py(line[k]), rad * 1.05f, pal.accent, ui.dp(2.5f))
        }
        if (hintCell >= 0) ui.ring(c, px(hintCell), py(hintCell), rad, pal.accent, ui.dp(3f))
    }

    private companion object {
        const val WOOD = 0xFFE0B26A.toInt()
        const val DARK = 0xFF1B2230.toInt()
        const val LIGHT = 0xFFF7F8FB.toInt()
    }
}
