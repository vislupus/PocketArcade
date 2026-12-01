package com.vislupus.pocketarcade.games.dots

import kotlin.random.Random

/**
 * Dot-connecting rules: link orthogonally adjacent dots of one color; a closed loop
 * ("square") removes every dot of that color. Cleared dots are replaced from above, forever.
 * The board is [cols] x [rows]; cell index = row * cols + col, row 0 at the top.
 */
class DotsBoard(private val rng: Random) {
    var cols = 6
        private set
    var rows = 6
        private set
    var cells = IntArray(36)
        private set
    var colors = 5
    var score = 0L
    var moves = 0

    /** For animation: how many rows each cell's dot fell during the last [clear]. */
    var fell = IntArray(36)
        private set

    fun resize(c: Int, r: Int) {
        cols = c
        rows = r
        cells = IntArray(c * r)
        fell = IntArray(c * r)
    }

    fun fill() {
        for (i in cells.indices) cells[i] = rng.nextInt(colors)
        score = 0
        moves = 0
        ensureMove()
    }

    fun adjacent(a: Int, b: Int): Boolean {
        val d = a - b
        return (d == 1 && a % cols != 0) || (d == -1 && b % cols != 0) || d == cols || d == -cols
    }

    /**
     * Applies a finished path. [closed] means the path revisited one of its dots.
     * Returns the number of removed dots (0 when the path is too short).
     */
    fun clear(path: IntArray, n: Int, closed: Boolean): Int {
        if (n < 2) return 0
        val color = cells[path[0]]
        val gone = BooleanArray(cells.size)
        var removed = 0
        if (closed) {
            for (i in cells.indices) if (cells[i] == color) {
                gone[i] = true
                removed++
            }
        } else {
            for (k in 0 until n) if (!gone[path[k]]) {
                gone[path[k]] = true
                removed++
            }
        }
        fell.fill(0)
        for (c in 0 until cols) {
            var write = rows - 1
            for (r in rows - 1 downTo 0) {
                val i = r * cols + c
                if (gone[i]) continue
                val dst = write * cols + c
                cells[dst] = cells[i]
                fell[dst] = write - r
                write--
            }
            val missing = write + 1
            for (r in write downTo 0) {
                // After a square, the refill avoids that color so the board really changes.
                var v = rng.nextInt(colors)
                if (closed && colors > 1) while (v == color) v = rng.nextInt(colors)
                cells[r * cols + c] = v
                fell[r * cols + c] = missing
            }
        }
        score += removed
        moves++
        return removed
    }

    fun hasMove(): Boolean {
        for (i in cells.indices) {
            if (i % cols < cols - 1 && cells[i] == cells[i + 1]) return true
            if (i < cells.size - cols && cells[i] == cells[i + cols]) return true
        }
        return false
    }

    /** Reshuffles until at least one pair exists. Returns true when a shuffle was needed. */
    fun ensureMove(): Boolean {
        var shuffled = false
        var guard = 0
        while (!hasMove() && guard++ < 200) {
            shuffled = true
            for (i in cells.size - 1 downTo 1) {
                val j = rng.nextInt(i + 1)
                val t = cells[i]
                cells[i] = cells[j]
                cells[j] = t
            }
            if (guard > 50) cells[1] = cells[0]
        }
        return shuffled
    }

    /**
     * Advisor: returns the dots of a closed loop when one exists (always the strongest move),
     * otherwise the longest chain found. The result is ordered so it can be traced by a finger.
     */
    fun bestPath(): IntArray {
        val n = cells.size
        val parent = IntArray(n) { -2 }
        for (start in 0 until n) {
            if (parent[start] != -2) continue
            val cyc = findCycle(start, parent)
            if (cyc != null) return cyc
        }
        var best = IntArray(0)
        val used = BooleanArray(n)
        val cur = IntArray(n)
        var budget = 40_000
        fun dfs(i: Int, len: Int) {
            cur[len - 1] = i
            if (len > best.size) best = cur.copyOf(len)
            if (budget-- <= 0) return
            used[i] = true
            for (d in 0 until 4) {
                val j = neighbor(i, d)
                if (j >= 0 && !used[j] && cells[j] == cells[i]) dfs(j, len + 1)
            }
            used[i] = false
        }
        for (start in 0 until n) dfs(start, 1)
        return if (best.size >= 2) best else IntArray(0)
    }

    private fun neighbor(i: Int, d: Int): Int = when (d) {
        0 -> if (i % cols < cols - 1) i + 1 else -1
        1 -> if (i < cells.size - cols) i + cols else -1
        2 -> if (i % cols > 0) i - 1 else -1
        else -> if (i >= cols) i - cols else -1
    }

    private fun findCycle(root: Int, parent: IntArray): IntArray? {
        // Spanning tree by graph search; a visited neighbour that is not the parent closes a loop.
        val stack = ArrayList<Int>()
        parent[root] = -1
        stack.add(root)
        val depth = HashMap<Int, Int>()
        depth[root] = 0
        while (stack.isNotEmpty()) {
            val i = stack.removeAt(stack.size - 1)
            for (d in 0 until 4) {
                val j = neighbor(i, d)
                if (j < 0 || cells[j] != cells[i] || j == parent[i]) continue
                if (parent[j] == -2) {
                    parent[j] = i
                    depth[j] = (depth[i] ?: 0) + 1
                    stack.add(j)
                } else {
                    // Walk both ends up to their common ancestor and join the two halves.
                    val a = ArrayList<Int>()
                    val b = ArrayList<Int>()
                    var x = i
                    var y = j
                    while ((depth[x] ?: 0) > (depth[y] ?: 0)) {
                        a.add(x)
                        x = parent[x]
                    }
                    while ((depth[y] ?: 0) > (depth[x] ?: 0)) {
                        b.add(y)
                        y = parent[y]
                    }
                    while (x != y) {
                        a.add(x)
                        b.add(y)
                        x = parent[x]
                        y = parent[y]
                    }
                    a.add(x)
                    val out = IntArray(a.size + b.size + 1)
                    var k = 0
                    for (v in a) out[k++] = v
                    for (t in b.indices.reversed()) out[k++] = b[t]
                    out[k] = a[0]
                    return out
                }
            }
        }
        return null
    }
}
