package com.vislupus.pocketarcade.games.gomoku

import kotlin.random.Random

/**
 * Five-in-a-row rules and AI on an N x N board. Cells: 0 empty, 1 first player, 2 second.
 *
 * The AI first takes an immediate win or blocks one. Otherwise it ranks the empty cells near
 * existing stones by what they build and what they deny (runs of stones with their open ends),
 * and searches the best candidates a few moves deep with alpha-beta. The leaf evaluation counts
 * every window of five cells that only one side still owns.
 */
class GomokuAi(val n: Int, private val rng: Random) {
    val cells = IntArray(n * n)
    private val cand = IntArray(n * n)
    private val candScore = IntArray(n * n)
    private var nodes = 0

    fun isWin(cell: Int, color: Int): Boolean {
        val r = cell / n
        val c = cell % n
        for (d in 0 until 4) {
            var count = 1
            for (s in -1..1 step 2) {
                var rr = r + DR[d] * s
                var cc = c + DC[d] * s
                while (rr in 0 until n && cc in 0 until n && cells[rr * n + cc] == color) {
                    count++
                    rr += DR[d] * s
                    cc += DC[d] * s
                }
            }
            if (count >= 5) return true
        }
        return false
    }

    /** Writes the five (or more) winning cells through [cell] into [out]; returns how many. */
    fun winLine(cell: Int, color: Int, out: IntArray): Int {
        val r = cell / n
        val c = cell % n
        for (d in 0 until 4) {
            var k = 0
            var rr = r
            var cc = c
            while (rr - DR[d] in 0 until n && cc - DC[d] in 0 until n && cells[(rr - DR[d]) * n + cc - DC[d]] == color) {
                rr -= DR[d]
                cc -= DC[d]
            }
            while (rr in 0 until n && cc in 0 until n && cells[rr * n + cc] == color && k < out.size) {
                out[k++] = rr * n + cc
                rr += DR[d]
                cc += DC[d]
            }
            if (k >= 5) return k
        }
        return 0
    }

    /** What a stone of [color] on the empty [cell] would build, by run length and open ends. */
    private fun shape(cell: Int, color: Int): Int {
        val r = cell / n
        val c = cell % n
        var total = 0
        for (d in 0 until 4) {
            var count = 1
            var open = 0
            for (s in -1..1 step 2) {
                var rr = r + DR[d] * s
                var cc = c + DC[d] * s
                while (rr in 0 until n && cc in 0 until n && cells[rr * n + cc] == color) {
                    count++
                    rr += DR[d] * s
                    cc += DC[d] * s
                }
                if (rr in 0 until n && cc in 0 until n && cells[rr * n + cc] == 0) open++
            }
            total += when {
                count >= 5 -> 200_000
                count == 4 -> if (open == 2) 20_000 else if (open == 1) 2_200 else 0
                count == 3 -> if (open == 2) 2_000 else if (open == 1) 220 else 0
                count == 2 -> if (open == 2) 200 else if (open == 1) 20 else 0
                else -> if (open == 2) 12 else open * 2
            }
        }
        return total
    }

    private fun moveScore(cell: Int, color: Int): Int = shape(cell, color) + shape(cell, 3 - color) * 9 / 10

    /** Fills [cand] with the best empty cells near stones, best first; returns how many (at most [limit]). */
    private fun candidates(color: Int, limit: Int, into: IntArray): Int {
        var k = 0
        for (cell in cells.indices) {
            if (cells[cell] != 0 || !nearStone(cell)) continue
            cand[k] = cell
            candScore[k] = moveScore(cell, color)
            k++
        }
        // Partial selection sort: only the first [limit] need to be in order.
        val take = minOf(limit, k)
        for (i in 0 until take) {
            var best = i
            for (j in i + 1 until k) if (candScore[j] > candScore[best]) best = j
            val tc = cand[i]; cand[i] = cand[best]; cand[best] = tc
            val ts = candScore[i]; candScore[i] = candScore[best]; candScore[best] = ts
            into[i] = cand[i]
        }
        return take
    }

    private fun nearStone(cell: Int): Boolean {
        val r = cell / n
        val c = cell % n
        for (dr in -2..2) for (dc in -2..2) {
            val rr = r + dr
            val cc = c + dc
            if (rr in 0 until n && cc in 0 until n && cells[rr * n + cc] != 0) return true
        }
        return false
    }

    /** Best move for [color] at [level] 0..2, or -1 when the board is full. */
    fun best(color: Int, level: Int): Int {
        var stones = 0
        for (v in cells) if (v != 0) stones++
        if (stones == 0) return (n / 2) * n + n / 2
        if (stones == n * n) return -1
        val list = IntArray(12)
        val count = candidates(color, if (level == 2) 10 else 8, list)
        if (count == 0) return -1
        // Tactics that never need a search: win now, or stop the opponent winning now.
        for (i in 0 until count) if (shape(list[i], color) >= 200_000) return list[i]
        var block = -1
        for (cell in cells.indices) {
            if (cells[cell] == 0 && nearStone(cell) && shape(cell, 3 - color) >= 200_000) block = cell
        }
        if (block >= 0 && (level > 0 || rng.nextInt(100) < 85)) return block
        if (level == 0) {
            // Easy: judges by shape only, and often settles for the second or third idea.
            return list[minOf(count - 1, if (rng.nextInt(100) < 55) 0 else 1 + rng.nextInt(2))]
        }
        val depth = if (level == 1) 2 else 4
        var bestCell = list[0]
        var bestV = Int.MIN_VALUE
        var alpha = -INF
        for (i in 0 until count) {
            val cell = list[i]
            cells[cell] = color
            val v = if (isWin(cell, color)) INF - 1 else -search(3 - color, depth - 1, -INF, -alpha, if (level == 2) 8 else 7)
            cells[cell] = 0
            // Strictly better only: with alpha-beta, an equal value for a later move is just a bound.
            if (v > bestV) {
                bestV = v
                bestCell = cell
            }
            if (v > alpha) alpha = v
        }
        return bestCell
    }

    private fun search(color: Int, depth: Int, alphaIn: Int, beta: Int, width: Int): Int {
        nodes++
        if (depth <= 0) return evaluate(color)
        val list = IntArray(width)
        val count = candidates(color, width, list)
        if (count == 0) return 0
        var alpha = alphaIn
        for (i in 0 until count) {
            val cell = list[i]
            cells[cell] = color
            val v = if (isWin(cell, color)) INF - 10 + depth else -search(3 - color, depth - 1, -beta, -alpha, width)
            cells[cell] = 0
            if (v > alpha) {
                alpha = v
                if (alpha >= beta) break
            }
        }
        return alpha
    }

    /** Every window of five that holds stones of one color only is worth more the fuller it is. */
    private fun evaluate(color: Int): Int {
        var v = 0
        for (r in 0 until n) for (c in 0 until n) for (d in 0 until 4) {
            val er = r + DR[d] * 4
            val ec = c + DC[d] * 4
            if (er !in 0 until n || ec !in 0 until n) continue
            var mine = 0
            var theirs = 0
            for (k in 0 until 5) {
                val x = cells[(r + DR[d] * k) * n + c + DC[d] * k]
                if (x == color) mine++ else if (x != 0) theirs++
            }
            if (theirs == 0) v += WINDOW[mine] else if (mine == 0) v -= WINDOW[theirs] * 11 / 10
        }
        return v
    }

    private companion object {
        const val INF = 10_000_000
        val DR = intArrayOf(0, 1, 1, 1)
        val DC = intArrayOf(1, 0, 1, -1)
        val WINDOW = intArrayOf(0, 1, 12, 130, 1500, 100_000)
    }
}
