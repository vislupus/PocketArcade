package com.vislupus.pocketarcade.games.same

import kotlin.random.Random

/**
 * Same-color cluster removal on a grid with gravity and column collapse.
 * Cells hold 0 (empty) or a color 1..n. Row 0 is the top.
 */
class SameBoard(val cols: Int, val rows: Int) {
    val cells = IntArray(cols * rows)
    var score = 0L

    /** After [remove]: for every cell index, the index its tile came from (or -1). For animation. */
    val cameFrom = IntArray(cols * rows) { -1 }

    private val stack = IntArray(cols * rows)
    private val mark = IntArray(cols * rows)
    private var stamp = 0

    fun fill(colors: Int, rng: Random) {
        for (i in cells.indices) cells[i] = 1 + rng.nextInt(colors)
        score = 0
    }

    fun copyFrom(o: SameBoard) {
        o.cells.copyInto(cells)
        score = o.score
    }

    /** Collects the cluster containing [start] into [out]; returns its size (0 for an empty cell). */
    fun group(start: Int, out: IntArray): Int {
        val color = cells[start]
        if (color == 0) return 0
        stamp++
        var sp = 0
        var n = 0
        stack[sp++] = start
        mark[start] = stamp
        while (sp > 0) {
            val i = stack[--sp]
            out[n++] = i
            val c = i % cols
            if (c > 0 && mark[i - 1] != stamp && cells[i - 1] == color) {
                mark[i - 1] = stamp
                stack[sp++] = i - 1
            }
            if (c < cols - 1 && mark[i + 1] != stamp && cells[i + 1] == color) {
                mark[i + 1] = stamp
                stack[sp++] = i + 1
            }
            if (i >= cols && mark[i - cols] != stamp && cells[i - cols] == color) {
                mark[i - cols] = stamp
                stack[sp++] = i - cols
            }
            if (i < cells.size - cols && mark[i + cols] != stamp && cells[i + cols] == color) {
                mark[i + cols] = stamp
                stack[sp++] = i + cols
            }
        }
        return n
    }

    /** Removes [n] cells listed in [group], applies gravity and closes empty columns. */
    fun remove(group: IntArray, n: Int, track: Boolean = false) {
        for (k in 0 until n) cells[group[k]] = 0
        score += points(n)
        if (track) for (i in cameFrom.indices) cameFrom[i] = if (cells[i] != 0) i else -1
        var writeCol = 0
        for (c in 0 until cols) {
            var write = rows - 1
            for (r in rows - 1 downTo 0) {
                val v = cells[r * cols + c]
                if (v == 0) continue
                val src = r * cols + c
                val dst = write * cols + writeCol
                if (dst != src) {
                    cells[dst] = v
                    cells[src] = 0
                    if (track) {
                        cameFrom[dst] = cameFrom[src]
                        cameFrom[src] = -1
                    }
                }
                write--
            }
            if (write < rows - 1) writeCol++
        }
        if (isEmpty()) score += CLEAR_BONUS
    }

    fun isEmpty(): Boolean = cells[(rows - 1) * cols] == 0

    fun remaining(): Int {
        var n = 0
        for (v in cells) if (v != 0) n++
        return n
    }

    fun hasMoves(): Boolean {
        for (i in cells.indices) {
            val v = cells[i]
            if (v == 0) continue
            if (i % cols < cols - 1 && cells[i + 1] == v) return true
            if (i < cells.size - cols && cells[i + cols] == v) return true
        }
        return false
    }

    companion object {
        const val CLEAR_BONUS = 1000L
        fun points(n: Int): Long = if (n < 2) 0 else (n - 2).toLong() * (n - 2)
    }
}
