package com.vislupus.pocketarcade.games.blocks

/**
 * Placement advisor: tries every rotation and column for the current piece, looks one piece
 * ahead, and scores the resulting stack by cleared lines, height, holes and bumpiness.
 */
class BlocksAi(private val game: BlocksGame) {
    var bestRot = 0
        private set
    var bestX = 0
        private set
    var bestY = 0
        private set
    var found = false
        private set

    private val cols = game.cols
    private val rows = game.rows
    private val work = IntArray(cols * rows)
    private val work2 = IntArray(cols * rows)
    private val heights = IntArray(cols)

    fun compute() {
        found = false
        var best = Float.NEGATIVE_INFINITY
        val type = game.type
        val next = if (game.queue.isNotEmpty()) game.queue[0] else -1
        val rots = rotations(type)
        for (r in 0 until rots) {
            for (px in -2 until cols) {
                if (game.collides(game.board, type, r, px, 0)) continue
                var py = 0
                while (!game.collides(game.board, type, r, px, py + 1)) py++
                game.board.copyInto(work)
                val cleared = place(work, type, r, px, py)
                var value = evaluate(work, cleared)
                if (next >= 0) value += bestFollowUp(next) * 0.6f
                if (value > best) {
                    best = value
                    bestRot = r
                    bestX = px
                    bestY = py
                    found = true
                }
            }
        }
    }

    private fun bestFollowUp(type: Int): Float {
        var best = -1000f
        val rots = rotations(type)
        for (r in 0 until rots) {
            for (px in -2 until cols) {
                if (game.collides(work, type, r, px, 0)) continue
                var py = 0
                while (!game.collides(work, type, r, px, py + 1)) py++
                work.copyInto(work2)
                val cleared = place(work2, type, r, px, py)
                val v = evaluate(work2, cleared)
                if (v > best) best = v
            }
        }
        return best
    }

    private fun rotations(type: Int): Int = when (type) {
        BlocksGame.O -> 1
        BlocksGame.I, 4, 6 -> 2
        else -> 4
    }

    /** Writes the piece into [b], removes full rows and returns how many were removed. */
    private fun place(b: IntArray, type: Int, r: Int, px: Int, py: Int): Int {
        for (i in 0 until 4) {
            val cx = px + game.cellX(type, r, i)
            val cy = py + game.cellY(type, r, i)
            if (cy >= 0) b[cy * cols + cx] = 1
        }
        var cleared = 0
        var write = rows - 1
        for (row in rows - 1 downTo 0) {
            var full = true
            for (c in 0 until cols) if (b[row * cols + c] == 0) {
                full = false
                break
            }
            if (full) {
                cleared++
                continue
            }
            if (write != row) for (c in 0 until cols) b[write * cols + c] = b[row * cols + c]
            write--
        }
        for (row in write downTo 0) for (c in 0 until cols) b[row * cols + c] = 0
        return cleared
    }

    private fun evaluate(b: IntArray, cleared: Int): Float {
        var aggregate = 0
        var holes = 0
        var maxH = 0
        for (c in 0 until cols) {
            var h = 0
            var seen = false
            for (row in 0 until rows) {
                val filled = b[row * cols + c] != 0
                if (filled && !seen) {
                    seen = true
                    h = rows - row
                } else if (!filled && seen) {
                    holes++
                }
            }
            heights[c] = h
            aggregate += h
            if (h > maxH) maxH = h
        }
        var bumps = 0
        for (c in 0 until cols - 1) bumps += kotlin.math.abs(heights[c] - heights[c + 1])
        val danger = if (maxH > rows - 6) (maxH - (rows - 6)) * 1.5f else 0f
        return -0.51f * aggregate + 0.76f * cleared * cleared - 0.9f * holes - 0.18f * bumps - danger
    }
}
