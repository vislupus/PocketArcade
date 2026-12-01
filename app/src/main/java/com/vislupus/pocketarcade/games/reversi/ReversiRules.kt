package com.vislupus.pocketarcade.games.reversi

import kotlin.random.Random

/**
 * Reversi on bitboards: bit (row * 8 + col) of a Long is one square. "me" is always the side
 * to move. A move must flip at least one enemy disc; a side without a move passes; the game
 * ends when neither side can move.
 */
object ReversiRules {
    private const val NOT_A = -0x101010101010102L // every square except column 0
    private const val NOT_H = 0x7F7F7F7F7F7F7F7FL // every square except column 7

    private fun shift(b: Long, dir: Int): Long = when (dir) {
        0 -> b shl 8
        1 -> b ushr 8
        2 -> (b shl 1) and NOT_A
        3 -> (b ushr 1) and NOT_H
        4 -> (b shl 9) and NOT_A
        5 -> (b shl 7) and NOT_H
        6 -> (b ushr 7) and NOT_A
        else -> (b ushr 9) and NOT_H
    }

    /** All squares where the side to move may play. */
    fun moves(me: Long, opp: Long): Long {
        val empty = (me or opp).inv()
        var result = 0L
        for (d in 0 until 8) {
            var t = shift(me, d) and opp
            for (i in 0 until 5) t = t or (shift(t, d) and opp)
            result = result or (shift(t, d) and empty)
        }
        return result
    }

    /** Enemy discs that a move on [sq] turns over (0 = illegal move). */
    fun flips(me: Long, opp: Long, sq: Int): Long {
        val bit = 1L shl sq
        var result = 0L
        for (d in 0 until 8) {
            var x = shift(bit, d)
            var line = 0L
            while (x and opp != 0L) {
                line = line or x
                x = shift(x, d)
            }
            if (x and me != 0L) result = result or line
        }
        return result
    }

    const val START_FIRST = (1L shl 28) or (1L shl 35)
    const val START_SECOND = (1L shl 27) or (1L shl 36)
}

/**
 * Alpha-beta search. Evaluation: square weights (corners good, squares next to corners bad),
 * mobility and, near the end, the disc difference. Hard solves the last moves exactly.
 */
class ReversiAi(private val rng: Random) {
    private var nodes = 0

    /** Best square for the side to move, or -1 when it has to pass. */
    fun best(me: Long, opp: Long, level: Int): Int {
        val legal = ReversiRules.moves(me, opp)
        if (legal == 0L) return -1
        val empties = java.lang.Long.bitCount((me or opp).inv())
        val depth = when (level) {
            0 -> 1
            1 -> 3
            else -> if (empties <= 11) empties else 6
        }
        var bestSq = -1
        var bestV = Int.MIN_VALUE
        var m = legal
        while (m != 0L) {
            val sq = java.lang.Long.numberOfTrailingZeros(m)
            m = m and (m - 1)
            val f = ReversiRules.flips(me, opp, sq)
            var v = -search(opp and f.inv(), me or f or (1L shl sq), depth - 1, -1_000_000, 1_000_000, false)
            // Easy plays loosely: a big random term hides most of its judgement.
            if (level == 0) v += rng.nextInt(60) else v = v * 4 + rng.nextInt(4)
            if (v > bestV) {
                bestV = v
                bestSq = sq
            }
        }
        return bestSq
    }

    private fun search(me: Long, opp: Long, depth: Int, alphaIn: Int, beta: Int, passed: Boolean): Int {
        nodes++
        val legal = ReversiRules.moves(me, opp)
        if (legal == 0L) {
            if (passed) {
                // Game over: exact result, scaled above any heuristic value.
                return (java.lang.Long.bitCount(me) - java.lang.Long.bitCount(opp)) * 1000
            }
            return -search(opp, me, depth, -beta, -alphaIn, true)
        }
        if (depth <= 0) return evaluate(me, opp, legal)
        var alpha = alphaIn
        // Corners first: good ordering makes the pruning effective.
        var m = legal and CORNERS
        var rest = legal and CORNERS.inv()
        for (pass in 0 until 2) {
            while (m != 0L) {
                val sq = java.lang.Long.numberOfTrailingZeros(m)
                m = m and (m - 1)
                val f = ReversiRules.flips(me, opp, sq)
                val v = -search(opp and f.inv(), me or f or (1L shl sq), depth - 1, -beta, -alpha, false)
                if (v > alpha) {
                    alpha = v
                    if (alpha >= beta) return alpha
                }
            }
            m = rest
            rest = 0L
        }
        return alpha
    }

    private fun evaluate(me: Long, opp: Long, myMoves: Long): Int {
        var v = 0
        var b = me
        while (b != 0L) {
            v += WEIGHTS[java.lang.Long.numberOfTrailingZeros(b)]
            b = b and (b - 1)
        }
        b = opp
        while (b != 0L) {
            v -= WEIGHTS[java.lang.Long.numberOfTrailingZeros(b)]
            b = b and (b - 1)
        }
        val mobility = java.lang.Long.bitCount(myMoves) - java.lang.Long.bitCount(ReversiRules.moves(opp, me))
        return v + mobility * 6
    }

    private companion object {
        const val CORNERS = (1L) or (1L shl 7) or (1L shl 56) or (1L shl 63)
        val WEIGHTS = intArrayOf(
            100, -22, 10, 5, 5, 10, -22, 100,
            -22, -40, -3, -3, -3, -3, -40, -22,
            10, -3, 4, 2, 2, 4, -3, 10,
            5, -3, 2, 1, 1, 2, -3, 5,
            5, -3, 2, 1, 1, 2, -3, 5,
            10, -3, 4, 2, 2, 4, -3, 10,
            -22, -40, -3, -3, -3, -3, -40, -22,
            100, -22, 10, 5, 5, 10, -22, 100,
        )
    }
}
