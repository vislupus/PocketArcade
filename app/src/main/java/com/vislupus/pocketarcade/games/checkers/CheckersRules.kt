package com.vislupus.pocketarcade.games.checkers

import kotlin.random.Random

/** One complete move: the squares visited (start first) and the squares of captured pieces. */
class CheckersMove(val path: IntArray, val captured: IntArray) {
    val from: Int get() = path[0]
    val to: Int get() = path[path.size - 1]
}

/**
 * English draughts on 8 x 8. Square = row * 8 + col, row 0 at the top; play is on the dark
 * squares. Side 0 starts at the bottom and moves up, side 1 starts at the top.
 * Men move and capture diagonally forward; kings one step in all four diagonals. Captures are
 * compulsory and a multi-jump must be finished; a man that reaches the far row is crowned and
 * its move ends there.
 */
object CheckersRules {
    const val EMPTY = 0
    const val MAN0 = 1
    const val KING0 = 2
    const val MAN1 = 3
    const val KING1 = 4

    fun sideOf(piece: Int): Int = (piece - 1) / 2
    fun isKing(piece: Int): Boolean = piece == KING0 || piece == KING1

    fun start(b: IntArray) {
        b.fill(EMPTY)
        for (sq in 0 until 64) {
            val r = sq / 8
            if ((r + sq % 8) % 2 == 0) continue
            if (r < 3) b[sq] = MAN1 else if (r > 4) b[sq] = MAN0
        }
    }

    private val DR = intArrayOf(-1, -1, 1, 1)
    private val DC = intArrayOf(-1, 1, -1, 1)

    private fun dirAllowed(piece: Int, d: Int): Boolean = when (piece) {
        MAN0 -> d < 2
        MAN1 -> d >= 2
        else -> true
    }

    /** All legal moves for [side]. When any capture exists, only captures are returned. */
    fun moves(b: IntArray, side: Int): ArrayList<CheckersMove> {
        val out = ArrayList<CheckersMove>()
        val path = IntArray(13)
        val taken = IntArray(12)
        for (sq in 0 until 64) {
            val p = b[sq]
            if (p == EMPTY || sideOf(p) != side) continue
            path[0] = sq
            b[sq] = EMPTY
            jumps(b, p, sq, path, 1, taken, 0, out)
            b[sq] = p
        }
        if (out.isNotEmpty()) return out
        for (sq in 0 until 64) {
            val p = b[sq]
            if (p == EMPTY || sideOf(p) != side) continue
            val r = sq / 8
            val c = sq % 8
            for (d in 0 until 4) {
                if (!dirAllowed(p, d)) continue
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr in 0..7 && nc in 0..7 && b[nr * 8 + nc] == EMPTY) out.add(CheckersMove(intArrayOf(sq, nr * 8 + nc), IntArray(0)))
            }
        }
        return out
    }

    private fun jumps(b: IntArray, piece: Int, sq: Int, path: IntArray, len: Int, taken: IntArray, n: Int, out: ArrayList<CheckersMove>) {
        var extended = false
        val r = sq / 8
        val c = sq % 8
        // A man that has just reached the far row stops there.
        val crowned = (piece == MAN0 && r == 0) || (piece == MAN1 && r == 7)
        if (!(crowned && len > 1)) {
            for (d in 0 until 4) {
                if (!dirAllowed(piece, d)) continue
                val mr = r + DR[d]
                val mc = c + DC[d]
                val lr = r + DR[d] * 2
                val lc = c + DC[d] * 2
                if (lr !in 0..7 || lc !in 0..7) continue
                val mid = mr * 8 + mc
                val land = lr * 8 + lc
                val victim = b[mid]
                if (victim == EMPTY || sideOf(victim) == sideOf(piece) || b[land] != EMPTY) continue
                b[mid] = EMPTY
                path[len] = land
                taken[n] = mid
                jumps(b, piece, land, path, len + 1, taken, n + 1, out)
                b[mid] = victim
                extended = true
            }
        }
        if (!extended && len > 1) out.add(CheckersMove(path.copyOf(len), taken.copyOf(n)))
    }

    fun apply(b: IntArray, m: CheckersMove) {
        var p = b[m.from]
        b[m.from] = EMPTY
        for (sq in m.captured) b[sq] = EMPTY
        val r = m.to / 8
        if (p == MAN0 && r == 0) p = KING0
        if (p == MAN1 && r == 7) p = KING1
        b[m.to] = p
    }

    fun count(b: IntArray, side: Int): Int {
        var n = 0
        for (p in b) if (p != EMPTY && sideOf(p) == side) n++
        return n
    }
}

/**
 * Iterative-deepening alpha-beta. Material (kings worth more), advancement of men, keeping the
 * back row and the center are weighed; a position with a pending capture is searched deeper so
 * exchanges are not misjudged. Stops at the level's depth or when its time budget runs out.
 */
class CheckersAi(private val rng: Random) {
    private var deadline = 0L
    private var nodes = 0
    private var aborted = false

    fun best(board: IntArray, side: Int, level: Int): CheckersMove? {
        val b = board.copyOf()
        val list = CheckersRules.moves(b, side)
        if (list.isEmpty()) return null
        if (list.size == 1) return list[0]
        val maxDepth = intArrayOf(2, 5, 10)[level]
        deadline = System.nanoTime() + longArrayOf(150, 500, 1300)[level] * 1_000_000L
        aborted = false
        // Random order first: equally good moves are then chosen with variety.
        for (i in list.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = list[i]
            list[i] = list[j]
            list[j] = t
        }
        var best = list[0]
        var depth = 1
        while (depth <= maxDepth) {
            var alpha = -INF
            var top = -INF
            var pick = best
            for (i in list.indices) {
                val m = list[i]
                val undo = b.copyOf()
                CheckersRules.apply(b, m)
                // Easy searches every move with a full window so that its random error applies to
                // true values. The other levels prune: there a later move only counts when it is
                // strictly better, because an equal value is merely a bound.
                var v = -search(b, 1 - side, depth - 1, -INF, if (level == 0) INF else -alpha, 0)
                undo.copyInto(b)
                if (aborted) break
                if (level == 0) v += rng.nextInt(70)
                if (v > top) {
                    top = v
                    pick = m
                }
                if (v > alpha) alpha = v
            }
            if (aborted) break
            best = pick
            // Search the previous best first on the next, deeper pass.
            val idx = list.indexOf(pick)
            if (idx > 0) {
                list[idx] = list[0]
                list[0] = pick
            }
            depth++
        }
        return best
    }

    private fun search(b: IntArray, side: Int, depth: Int, alphaIn: Int, beta: Int, ext: Int): Int {
        if ((++nodes and 1023) == 0 && System.nanoTime() > deadline) aborted = true
        if (aborted) return 0
        val list = CheckersRules.moves(b, side)
        if (list.isEmpty()) return -INF + 100 - depth
        var d = depth
        if (d <= 0) {
            // Quiescence: never stop in the middle of an exchange.
            if (list[0].captured.isEmpty() || ext >= 6) return evaluate(b, side)
            d = 1
        }
        var alpha = alphaIn
        val undo = b.copyOf()
        for (m in list) {
            CheckersRules.apply(b, m)
            val v = -search(b, 1 - side, d - 1, -beta, -alpha, if (depth <= 0) ext + 1 else ext)
            undo.copyInto(b)
            if (v > alpha) {
                alpha = v
                if (alpha >= beta) break
            }
        }
        return alpha
    }

    private fun evaluate(b: IntArray, side: Int): Int {
        var v = 0
        for (sq in 0 until 64) {
            val p = b[sq]
            if (p == CheckersRules.EMPTY) continue
            val r = sq / 8
            val c = sq % 8
            var w = when (p) {
                CheckersRules.MAN0 -> 100 + (7 - r) * 4 + (if (r == 7) 10 else 0)
                CheckersRules.MAN1 -> 100 + r * 4 + (if (r == 0) 10 else 0)
                else -> 180
            }
            if (c in 2..5 && r in 2..5) w += 4
            if (CheckersRules.sideOf(p) == side) v += w else v -= w
        }
        return v
    }

    private companion object {
        const val INF = 1_000_000
    }
}
