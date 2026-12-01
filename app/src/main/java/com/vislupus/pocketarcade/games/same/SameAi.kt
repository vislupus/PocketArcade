package com.vislupus.pocketarcade.games.same

import kotlin.random.Random

/**
 * Move advisor based on Monte-Carlo playouts with a "save the dominant color" policy:
 * every legal first move is tried, the rest of the game is simulated many times, and the move
 * whose best simulation ends with the highest score wins. Runs until the time budget is spent.
 */
class SameAi(private val cols: Int, private val rows: Int) {
    private val sim = SameBoard(cols, rows)
    private val base = SameBoard(cols, rows)
    private val buf = IntArray(cols * rows)
    private val seen = IntArray(cols * rows)
    private val starts = IntArray(cols * rows)
    private val sizes = IntArray(cols * rows)
    private val counts = IntArray(16)
    private var stamp = 0

    /** Returns a cell of the recommended cluster, or -1 when no move exists. */
    fun bestMove(board: SameBoard, budgetMs: Long, rng: Random, clock: () -> Long): Int {
        base.copyFrom(board)
        val moves = listMoves(base)
        if (moves == 0) return -1
        val first = IntArray(moves) { starts[it] }
        val bestScore = LongArray(moves) { Long.MIN_VALUE }
        val deadline = clock() + budgetMs
        var round = 0
        while (true) {
            for (m in 0 until moves) {
                sim.copyFrom(base)
                val n = sim.group(first[m], buf)
                sim.remove(buf, n)
                playout(sim, rng, round == 0)
                if (sim.score > bestScore[m]) bestScore[m] = sim.score
            }
            round++
            if (clock() >= deadline || round >= 400) break
        }
        var best = 0
        for (m in 1 until moves) if (bestScore[m] > bestScore[best]) best = m
        return first[best]
    }

    private fun listMoves(b: SameBoard): Int {
        stamp++
        var m = 0
        for (i in b.cells.indices) {
            if (b.cells[i] == 0 || seen[i] == stamp) continue
            val n = b.group(i, buf)
            for (k in 0 until n) seen[buf[k]] = stamp
            if (n >= 2) {
                starts[m] = i
                sizes[m] = n
                m++
            }
        }
        return m
    }

    private fun playout(b: SameBoard, rng: Random, greedy: Boolean) {
        while (true) {
            val moves = listMoves(b)
            if (moves == 0) return
            counts.fill(0)
            for (v in b.cells) if (v != 0) counts[v]++
            var tabu = 1
            for (c in 2 until counts.size) if (counts[c] > counts[tabu]) tabu = c
            // Prefer clusters of any color except the dominant one, so it can grow huge.
            var pick = -1
            var seenOther = 0
            for (m in 0 until moves) {
                if (b.cells[starts[m]] == tabu) continue
                seenOther++
                if (greedy) {
                    if (pick < 0 || sizes[m] < sizes[pick]) pick = m
                } else if (rng.nextInt(seenOther) == 0) {
                    pick = m
                }
            }
            if (pick < 0) {
                pick = 0
                for (m in 1 until moves) if (sizes[m] > sizes[pick]) pick = m
            }
            val n = b.group(starts[pick], buf)
            b.remove(buf, n)
        }
    }
}
