package com.vislupus.pocketarcade.games.masyu

/**
 * Geometry and rule checking for the pearl loop puzzle.
 *
 * Cells are indexed row * cols + col. Edges join orthogonally adjacent cell centers:
 * horizontal edges first (row * (cols - 1) + col), then vertical ones.
 * Directions: 0 = right, 1 = down, 2 = left, 3 = up.
 */
class MasyuGrid(val rows: Int, val cols: Int) {
    val cellCount = rows * cols
    private val hCount = rows * (cols - 1)
    val edgeCount = hCount + (rows - 1) * cols

    /** cellEdge[cell * 4 + dir] = edge id, or -1 at the border. */
    val cellEdge = IntArray(cellCount * 4)
    val edgeA = IntArray(edgeCount)
    val edgeB = IntArray(edgeCount)
    private val step = intArrayOf(1, cols, -1, -cols)

    init {
        for (r in 0 until rows) for (c in 0 until cols) {
            val cell = r * cols + c
            cellEdge[cell * 4] = if (c < cols - 1) r * (cols - 1) + c else -1
            cellEdge[cell * 4 + 1] = if (r < rows - 1) hCount + r * cols + c else -1
            cellEdge[cell * 4 + 2] = if (c > 0) r * (cols - 1) + c - 1 else -1
            cellEdge[cell * 4 + 3] = if (r > 0) hCount + (r - 1) * cols + c else -1
        }
        for (cell in 0 until cellCount) {
            val right = cellEdge[cell * 4]
            if (right >= 0) {
                edgeA[right] = cell
                edgeB[right] = cell + 1
            }
            val down = cellEdge[cell * 4 + 1]
            if (down >= 0) {
                edgeA[down] = cell
                edgeB[down] = cell + cols
            }
        }
    }

    fun neighbor(cell: Int, dir: Int): Int = if (cellEdge[cell * 4 + dir] < 0) -1 else cell + step[dir]

    /** The edge that continues straight on from [cell] in [dir], one cell further (or -1). */
    fun farEdge(cell: Int, dir: Int): Int {
        val n = neighbor(cell, dir)
        return if (n < 0) -1 else cellEdge[n * 4 + dir]
    }

    fun edgeBetween(a: Int, b: Int): Int {
        for (d in 0 until 4) if (neighbor(a, d) == b) return cellEdge[a * 4 + d]
        return -1
    }

    private fun on(lines: BooleanArray, e: Int): Boolean = e >= 0 && lines[e]

    fun degree(lines: BooleanArray, cell: Int): Int {
        var n = 0
        for (d in 0 until 4) if (on(lines, cellEdge[cell * 4 + d])) n++
        return n
    }

    /** True when the loop passes straight through [cell] (exactly two opposite edges). */
    fun straight(lines: BooleanArray, cell: Int): Boolean {
        if (degree(lines, cell) != 2) return false
        return (on(lines, cellEdge[cell * 4]) && on(lines, cellEdge[cell * 4 + 2])) ||
            (on(lines, cellEdge[cell * 4 + 1]) && on(lines, cellEdge[cell * 4 + 3]))
    }

    /**
     * Rule state of a pearl: 0 = fine so far, 1 = definitely violated.
     * White: pass straight through and turn in at least one of the two neighbouring cells.
     * Black: turn on the pearl and go straight through both neighbouring cells.
     */
    fun pearlViolated(lines: BooleanArray, pearls: IntArray, cell: Int): Boolean {
        val deg = degree(lines, cell)
        if (deg > 2) return true
        if (pearls[cell] == WHITE) {
            if (deg == 2 && !straight(lines, cell)) return true
            if (deg == 2) {
                val d = if (on(lines, cellEdge[cell * 4])) 0 else 1
                if (on(lines, farEdge(cell, d)) && on(lines, farEdge(cell, d + 2))) return true
            }
        } else if (pearls[cell] == BLACK) {
            if (deg == 2 && straight(lines, cell)) return true
            for (d in 0 until 4) {
                if (!on(lines, cellEdge[cell * 4 + d])) continue
                val n = neighbor(cell, d)
                // The arm must continue straight: a finished neighbour that turns is an error.
                if (degree(lines, n) == 2 && !on(lines, cellEdge[n * 4 + d])) return true
                if (cellEdge[n * 4 + d] < 0) return true
            }
        }
        return false
    }

    /** Full validation: one closed loop through every pearl, all pearl rules satisfied. */
    fun isSolved(lines: BooleanArray, pearls: IntArray): Boolean {
        var total = 0
        var start = -1
        for (e in 0 until edgeCount) if (lines[e]) {
            total++
            start = e
        }
        if (total < 4) return false
        for (cell in 0 until cellCount) {
            val deg = degree(lines, cell)
            if (deg != 0 && deg != 2) return false
            if (pearls[cell] != NONE) {
                if (deg != 2) return false
                if (pearls[cell] == WHITE) {
                    if (!straight(lines, cell)) return false
                    val d = if (on(lines, cellEdge[cell * 4])) 0 else 1
                    if (on(lines, farEdge(cell, d)) && on(lines, farEdge(cell, d + 2))) return false
                } else {
                    if (straight(lines, cell)) return false
                    for (d in 0 until 4) {
                        if (on(lines, cellEdge[cell * 4 + d]) && !on(lines, farEdge(cell, d))) return false
                    }
                }
            }
        }
        // Walk the loop from one edge; it must use every drawn edge.
        var prev = edgeA[start]
        var cur = edgeB[start]
        var walked = 1
        val origin = prev
        while (cur != origin) {
            var next = -1
            for (d in 0 until 4) {
                val e = cellEdge[cur * 4 + d]
                if (e >= 0 && lines[e]) {
                    val o = if (edgeA[e] == cur) edgeB[e] else edgeA[e]
                    if (o != prev) next = o
                }
            }
            if (next < 0) return false
            prev = cur
            cur = next
            walked++
            if (walked > total) return false
        }
        return walked == total
    }

    companion object {
        const val NONE = 0
        const val WHITE = 1
        const val BLACK = 2
    }
}
