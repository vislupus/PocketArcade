package com.vislupus.pocketarcade.games.checkers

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

/** Checkers: tap one of your pieces, then the square it should move or jump to. */
class CheckersScreen : BoardScreen(Games.CHECKERS) {
    private val cells = IntArray(64)
    private var side = 0
    private var legal = ArrayList<CheckersMove>()
    private var selected = -1
    private var lastMove: CheckersMove? = null
    private var hint: CheckersMove? = null
    private var quiet = 0
    private var result = -2
    private val undoStack = ArrayList<IntArray>()
    private val rng = Random(System.nanoTime())
    private var cell = 0f

    // Move animation: the piece travels square by square along the path of [anim]; [animT] counts
    // finished hops (2.4 = in the third hop). Captured pieces stay as ghosts until jumped.
    private var anim: CheckersMove? = null
    private var animT = 0f
    private var animPiece = 0
    private val ghost = IntArray(64)
    private var hops = 0

    override fun boardAnimating(): Boolean = anim != null

    override fun updateBoard(dt: Float) {
        val m = anim ?: return
        val before = animT.toInt()
        animT += dt / (if (m.captured.isNotEmpty()) JUMP_SECONDS else STEP_SECONDS)
        // Each finished hop removes the piece that was jumped over.
        while (hops < minOf(animT.toInt(), m.path.size - 1)) {
            val mid = (m.path[hops] + m.path[hops + 1]) / 2
            if (m.captured.isNotEmpty() && ghost[mid] != CheckersRules.EMPTY) {
                val color = if (CheckersRules.sideOf(ghost[mid]) == 0) RED else DARK
                fx.pop(cx(mid), cy(mid), cell * 0.39f, color, seconds = 0.3f)
                fx.burst(cx(mid), cy(mid), color, 8, cell * 3.5f, cell * 0.07f)
                ghost[mid] = CheckersRules.EMPTY
                ui.haptic(Host.HAPTIC_CONFIRM)
            }
            hops++
        }
        if (before != animT.toInt() && animT < m.path.size - 1) ui.haptic(Host.HAPTIC_TICK)
        if (animT >= m.path.size - 1) {
            anim = null
            // A man that reached the far row is crowned on arrival.
            if (!CheckersRules.isKing(animPiece) && CheckersRules.isKing(cells[m.to])) {
                fx.ring(cx(m.to), cy(m.to), cell * 0.2f, cell * 0.9f, GameColors.YELLOW, cell * 0.12f, 0.6f)
                fx.burst(cx(m.to), cy(m.to), GameColors.YELLOW, 14, cell * 4f, cell * 0.07f)
                ui.haptic(Host.HAPTIC_STRONG)
            }
        }
    }

    override fun turn(): Int = side

    override fun newGame() {
        cancelAi()
        CheckersRules.start(cells)
        side = 0
        selected = -1
        lastMove = null
        hint = null
        quiet = 0
        result = -2
        undoStack.clear()
        anim = null
        legal = CheckersRules.moves(cells, side)
        refreshStats()
    }

    override fun snapshot(): Kv = Kv().put("cells", cells).put("side", side).put("quiet", quiet).put("opp", opt(oppOpt))

    override fun restore(kv: Kv): Boolean {
        val c = kv.ints("cells") ?: return false
        if (c.size != 64 || c.any { it !in 0..4 } || kv.int("opp", -1) != opt(oppOpt)) return false
        c.copyInto(cells)
        side = kv.int("side").coerceIn(0, 1)
        quiet = kv.int("quiet").coerceAtLeast(0)
        result = -2
        selected = -1
        legal = CheckersRules.moves(cells, side)
        if (legal.isEmpty()) return false
        refreshStats()
        if (vsAi && side == 1) afterMove()
        return true
    }

    override fun refreshStats() {
        setStats(
            texts.get(if (vsAi) R.string.label_you else R.string.status_p1), CheckersRules.count(cells, 0).toString(),
            texts.get(if (vsAi) R.string.label_ai else R.string.status_p2), CheckersRules.count(cells, 1).toString(),
            texts.get(R.string.label_wins), wins().toString(),
        )
    }

    override fun outcome(): Int = result
    override fun resultDetail(): String = CheckersRules.count(cells, 0).toString() + " : " + CheckersRules.count(cells, 1)

    private fun play(m: CheckersMove) {
        val wasMan = !CheckersRules.isKing(cells[m.from])
        if (motion) {
            animPiece = cells[m.from]
            ghost.fill(CheckersRules.EMPTY)
            for (sq in m.captured) ghost[sq] = cells[sq]
            anim = m
            animT = 0f
            hops = 0
        }
        CheckersRules.apply(cells, m)
        quiet = if (m.captured.isNotEmpty() || wasMan) 0 else quiet + 1
        lastMove = m
        hint = null
        selected = -1
        side = 1 - side
        legal = CheckersRules.moves(cells, side)
        // No move left loses; a long run of king moves without a capture is a draw.
        result = if (legal.isEmpty()) 1 - side else if (quiet >= DRAW_QUIET_MOVES) -1 else -2
    }

    override fun aiTask(level: Int, side: Int): () -> Any? {
        val copy = cells.copyOf()
        val ai = CheckersAi(Random(rng.nextLong()))
        return { ai.best(copy, side, level) }
    }

    override fun playMove(move: Any?) {
        val m = move as? CheckersMove ?: return
        // The task worked on a copy; find the same move in the current legal list.
        val real = legal.firstOrNull { it.path.contentEquals(m.path) } ?: return
        play(real)
    }

    override fun showHint(move: Any?) {
        hint = move as? CheckersMove
        selected = hint?.from ?: -1
    }

    override fun layoutBoard() {
        cell = board.width() / 8f
    }

    override fun playUp(x: Float, y: Float) {
        if (!humanTurn()) return
        val c = floor((x - board.left) / cell).toInt()
        val r = floor((y - board.top) / cell).toInt()
        if (c !in 0..7 || r !in 0..7) return
        val sq = r * 8 + c
        if (selected >= 0) {
            var pick: CheckersMove? = null
            for (m in legal) if (m.from == selected && m.to == sq && (pick == null || m.captured.size > pick.captured.size)) pick = m
            if (pick != null) {
                undoStack.add(cells.copyOf() + intArrayOf(side, quiet))
                play(pick)
                ui.haptic(if (pick.captured.isNotEmpty()) Host.HAPTIC_CONFIRM else Host.HAPTIC_TICK)
                afterMove()
                return
            }
        }
        if (legal.any { it.from == sq }) {
            selected = sq
            hint = null
            ui.haptic(Host.HAPTIC_TICK)
        } else if (cells[sq] != CheckersRules.EMPTY && CheckersRules.sideOf(cells[sq]) == side) {
            // An own piece that may not move: usually because another piece must capture.
            if (legal.isNotEmpty() && legal[0].captured.isNotEmpty()) toast(texts.get(R.string.checkers_must_capture))
            ui.haptic(Host.HAPTIC_REJECT)
        } else {
            selected = -1
        }
    }

    override fun canUndo(): Boolean = undoStack.isNotEmpty() && !thinking

    override fun onUndo() {
        if (undoStack.isEmpty() || thinking) return
        cancelAi()
        val s = undoStack.removeAt(undoStack.size - 1)
        s.copyInto(cells, 0, 0, 64)
        side = s[64]
        quiet = s[65]
        result = -2
        selected = -1
        lastMove = null
        hint = null
        anim = null
        legal = CheckersRules.moves(cells, side)
        refreshStats()
    }

    private fun piece(c: Canvas, x: Float, y: Float, r: Float, p: Int, crown: Boolean) {
        ui.ball(c, x, y, r, if (CheckersRules.sideOf(p) == 0) RED else DARK)
        ui.ring(c, x, y, r * 0.68f, GameColors.withAlpha(WHITE, 60), r * 0.08f)
        if (crown) {
            ui.ring(c, x, y, r * 0.5f, GameColors.YELLOW, r * 0.16f)
            ui.circle(c, x, y, r * 0.16f, GameColors.YELLOW)
        }
    }

    private fun cx(sq: Int): Float = board.left + (sq % 8 + 0.5f) * cell
    private fun cy(sq: Int): Float = board.top + (sq / 8 + 0.5f) * cell

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        drawStatus(c, RED, DARK)
        ui.round(c, board.left - ui.dp(5f), board.top - ui.dp(5f), board.right + ui.dp(5f), board.bottom + ui.dp(9f), ui.dp(10f), GameColors.shade(FRAME, 0.7f))
        ui.round(c, board.left - ui.dp(5f), board.top - ui.dp(5f), board.right + ui.dp(5f), board.bottom + ui.dp(5f), ui.dp(10f), FRAME)
        for (sq in 0 until 64) {
            val x = board.left + (sq % 8) * cell
            val y = board.top + (sq / 8) * cell
            ui.rect(c, x, y, x + cell, y + cell, if ((sq / 8 + sq % 8) % 2 == 1) SQUARE_DARK else SQUARE_LIGHT)
        }
        val lm = lastMove
        if (lm != null) for (sq in lm.path) ui.rect(c, cx(sq) - cell / 2f, cy(sq) - cell / 2f, cx(sq) + cell / 2f, cy(sq) + cell / 2f, GameColors.withAlpha(pal.accent, 60))
        val mustCapture = humanTurn() && legal.isNotEmpty() && legal[0].captured.isNotEmpty()
        val r = cell * 0.39f
        val moving = anim
        for (sq in 0 until 64) {
            val p = if (moving != null && ghost[sq] != CheckersRules.EMPTY) ghost[sq] else cells[sq]
            if (p == CheckersRules.EMPTY || (moving != null && sq == moving.to)) continue
            if (sq == selected) ui.circle(c, cx(sq), cy(sq), r * 1.2f, GameColors.withAlpha(pal.accent, 150))
            piece(c, cx(sq), cy(sq), r, p, CheckersRules.isKing(p))
            if (moving == null && mustCapture && legal.any { it.from == sq }) ui.ring(c, cx(sq), cy(sq), r * 1.08f, pal.accent, ui.dp(2f))
        }
        if (moving != null) {
            // The travelling piece: it slides for a plain step and leaps (grows, with a shadow
            // below) for a jump.
            val seg = animT.toInt().coerceAtMost(moving.path.size - 2)
            val f = Ease.inOut((animT - seg).coerceIn(0f, 1f))
            val a = moving.path[seg]
            val b = moving.path[seg + 1]
            val x = cx(a) + (cx(b) - cx(a)) * f
            val y = cy(a) + (cy(b) - cy(a)) * f
            val leap = if (moving.captured.isNotEmpty()) kotlin.math.sin(f * 3.1416f) else 0f
            if (leap > 0f) ui.circle(c, x, y + r * 0.2f, r * (1f - 0.2f * leap), GameColors.withAlpha(0xFF000000.toInt(), 70))
            piece(c, x, y - cell * 0.28f * leap, r * (1f + 0.16f * leap), animPiece, CheckersRules.isKing(animPiece))
        }
        if (selected >= 0) {
            for (m in legal) if (m.from == selected) ui.circle(c, cx(m.to), cy(m.to), r * 0.3f, GameColors.withAlpha(pal.accent, 230))
        }
        val h = hint
        if (h != null) {
            for (i in 1 until h.path.size) ui.line(c, cx(h.path[i - 1]), cy(h.path[i - 1]), cx(h.path[i]), cy(h.path[i]), pal.accent, ui.dp(4f))
            ui.ring(c, cx(h.to), cy(h.to), r, pal.accent, ui.dp(3f))
        }
    }

    private companion object {
        const val DRAW_QUIET_MOVES = 80
        const val STEP_SECONDS = 0.2f
        const val JUMP_SECONDS = 0.3f
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFE5484D.toInt()
        const val DARK = 0xFF2A3142.toInt()
        const val FRAME = 0xFF6B4A32.toInt()
        const val SQUARE_DARK = 0xFF9C6B45.toInt()
        const val SQUARE_LIGHT = 0xFFEBD3A8.toInt()
    }
}
