package com.vislupus.pocketarcade.games.reversi

import android.graphics.Canvas
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.games.board.BoardScreen
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.floor
import kotlin.random.Random

/** Reversi: tap a marked square to place a disc and turn over the enemy discs it traps. */
class ReversiScreen : BoardScreen(Games.REVERSI) {
    /** discs[0] = first player (dark, the human against the AI), discs[1] = second player. */
    private val discs = LongArray(2)
    private var side = 0
    private var last = -1
    private var hintSq = -1
    private var ended = false
    private val undoStack = ArrayList<LongArray>()
    private val rng = Random(System.nanoTime())
    private var cell = 0f

    // Flip animation: the squares that just changed turn over one after another, starting next
    // to the new disc. [flipClock] counts seconds since the move, [flipEnd] is when all are done.
    private var flipped = 0L
    private var flipClock = 0f
    private var flipEnd = 0f

    override fun turn(): Int = side

    override fun newGame() {
        cancelAi()
        discs[0] = ReversiRules.START_FIRST
        discs[1] = ReversiRules.START_SECOND
        side = 0
        last = -1
        hintSq = -1
        ended = false
        flipped = 0L
        undoStack.clear()
        refreshStats()
    }

    override fun snapshot(): Kv = Kv().put("a", discs[0]).put("b", discs[1]).put("side", side).put("opp", opt(oppOpt))

    override fun restore(kv: Kv): Boolean {
        val a = kv.long("a")
        val b = kv.long("b")
        if (a and b != 0L || a == 0L || b == 0L || kv.int("opp", -1) != opt(oppOpt)) return false
        discs[0] = a
        discs[1] = b
        side = kv.int("side").coerceIn(0, 1)
        ended = false
        settleTurn()
        if (ended) return false
        refreshStats()
        if (vsAi && side == 1) afterMove()
        return true
    }

    override fun refreshStats() {
        setStats(
            texts.get(if (vsAi) R.string.label_you else R.string.status_p1), java.lang.Long.bitCount(discs[0]).toString(),
            texts.get(if (vsAi) R.string.label_ai else R.string.status_p2), java.lang.Long.bitCount(discs[1]).toString(),
            texts.get(R.string.label_wins), wins().toString(),
        )
    }

    override fun outcome(): Int {
        if (!ended) return -2
        val a = java.lang.Long.bitCount(discs[0])
        val b = java.lang.Long.bitCount(discs[1])
        return if (a > b) 0 else if (b > a) 1 else -1
    }

    override fun resultDetail(): String =
        java.lang.Long.bitCount(discs[0]).toString() + " : " + java.lang.Long.bitCount(discs[1])

    /** After a move: pass automatically when the side to move has nothing, end when nobody has. */
    private fun settleTurn() {
        if (ReversiRules.moves(discs[side], discs[1 - side]) != 0L) return
        if (ReversiRules.moves(discs[1 - side], discs[side]) != 0L) {
            side = 1 - side
            toast(texts.get(R.string.reversi_pass))
        } else {
            ended = true
        }
    }

    private fun place(sq: Int): Boolean {
        val f = ReversiRules.flips(discs[side], discs[1 - side], sq)
        if (f == 0L || (discs[0] or discs[1]) and (1L shl sq) != 0L) return false
        discs[side] = discs[side] or f or (1L shl sq)
        discs[1 - side] = discs[1 - side] and f.inv()
        flipped = f
        flipClock = 0f
        flipEnd = 0f
        if (motion) {
            var far = 0
            for (k in 0 until 64) if (f and (1L shl k) != 0L) far = maxOf(far, dist(k, sq))
            flipEnd = far * FLIP_STEP + FLIP_SECONDS
        }
        last = sq
        hintSq = -1
        side = 1 - side
        settleTurn()
        return true
    }

    override fun aiTask(level: Int, side: Int): () -> Any? {
        val me = discs[side]
        val opp = discs[1 - side]
        val ai = ReversiAi(Random(rng.nextLong()))
        return { ai.best(me, opp, level) }
    }

    override fun playMove(move: Any?) {
        val sq = move as? Int ?: -1
        if (sq >= 0) place(sq)
    }

    override fun showHint(move: Any?) {
        hintSq = move as? Int ?: -1
    }

    override fun layoutBoard() {
        cell = board.width() / 8f
    }

    private fun dist(a: Int, b: Int): Int = maxOf(kotlin.math.abs(a % 8 - b % 8), kotlin.math.abs(a / 8 - b / 8))

    override fun boardAnimating(): Boolean = flipClock < flipEnd

    override fun updateBoard(dt: Float) {
        if (flipClock < flipEnd) flipClock += dt
    }

    override fun playUp(x: Float, y: Float) {
        if (!humanTurn()) return
        val c = floor((x - board.left) / cell).toInt()
        val r = floor((y - board.top) / cell).toInt()
        if (c !in 0..7 || r !in 0..7) return
        val before = longArrayOf(discs[0], discs[1], side.toLong())
        if (place(r * 8 + c)) {
            undoStack.add(before)
            ui.haptic(Host.HAPTIC_TICK)
            afterMove()
        } else {
            ui.haptic(Host.HAPTIC_REJECT)
        }
    }

    override fun canUndo(): Boolean = undoStack.isNotEmpty() && !thinking

    override fun onUndo() {
        if (undoStack.isEmpty() || thinking) return
        cancelAi()
        val s = undoStack.removeAt(undoStack.size - 1)
        discs[0] = s[0]
        discs[1] = s[1]
        side = s[2].toInt()
        last = -1
        hintSq = -1
        ended = false
        flipped = 0L
        flipEnd = 0f
        refreshStats()
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        drawStatus(c, DARK, LIGHT)
        ui.round(c, board.left - ui.dp(5f), board.top - ui.dp(5f), board.right + ui.dp(5f), board.bottom + ui.dp(9f), ui.dp(12f), GameColors.shade(FELT, 0.62f))
        ui.round(c, board.left - ui.dp(5f), board.top - ui.dp(5f), board.right + ui.dp(5f), board.bottom + ui.dp(5f), ui.dp(12f), FELT)
        val line = GameColors.shade(FELT, 0.78f)
        for (i in 1 until 8) {
            ui.line(c, board.left + i * cell, board.top, board.left + i * cell, board.bottom, line, ui.dp(1.5f))
            ui.line(c, board.left, board.top + i * cell, board.right, board.top + i * cell, line, ui.dp(1.5f))
        }
        val legal = if (humanTurn()) ReversiRules.moves(discs[side], discs[1 - side]) else 0L
        val r = cell * 0.4f
        for (sq in 0 until 64) {
            val x = board.left + (sq % 8 + 0.5f) * cell
            val y = board.top + (sq / 8 + 0.5f) * cell
            val bit = 1L shl sq
            val owner = if (discs[0] and bit != 0L) 0 else if (discs[1] and bit != 0L) 1 else -1
            if (owner >= 0) {
                var rx = 1f
                var k = 1f
                var color = if (owner == 0) DARK else LIGHT
                if (flipClock < flipEnd) {
                    if (flipped and bit != 0L) {
                        // Squash horizontally and swap color halfway: a disc turning over. It lifts
                        // a little while it turns.
                        val t = ((flipClock - (dist(sq, last) - 1) * FLIP_STEP - 0.1f) / FLIP_SECONDS).coerceIn(0f, 1f)
                        rx = kotlin.math.abs(1f - 2f * t).coerceAtLeast(0.08f)
                        k = 1f + 0.14f * kotlin.math.sin(t * 3.1416f)
                        if (t < 0.5f) color = if (owner == 0) LIGHT else DARK
                    } else if (sq == last) {
                        // The new disc is pressed onto the board.
                        k = 1.35f - 0.35f * Ease.outCubic((flipClock / 0.16f).coerceAtMost(1f))
                    }
                }
                c.save()
                c.scale(rx, 1f, x, y)
                ui.ball(c, x, y, r * k, color)
                c.restore()
                if (sq == last) ui.circle(c, x, y, r * 0.16f, pal.accent)
            } else if (legal and bit != 0L) {
                ui.circle(c, x, y, r * 0.24f, GameColors.withAlpha(if (side == 0) DARK else LIGHT, 110))
            }
            if (sq == hintSq) ui.ring(c, x, y, r * 1.02f, pal.accent, ui.dp(3f))
        }
    }

    private companion object {
        const val FLIP_SECONDS = 0.3f

        /** Delay between two neighbouring discs of a row turning over. */
        const val FLIP_STEP = 0.07f
        const val FELT = 0xFF2E9E6B.toInt()
        const val DARK = 0xFF1B2230.toInt()
        const val LIGHT = 0xFFF4F6FA.toInt()
    }
}
