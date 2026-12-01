package com.vislupus.pocketarcade.games.masyu

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.random.Random

/** A generated puzzle: pearl layout plus its unique solution. */
class MasyuPuzzle(val rows: Int, val cols: Int, val pearls: IntArray, val solution: BooleanArray, val unique: Boolean)

/**
 * Builds puzzles backwards: draw a random winding loop, put every pearl the loop allows,
 * then remove pearls while the solver still proves the solution unique.
 */
object MasyuGenerator {
    fun generate(rows: Int, cols: Int, rng: Random, cancelled: () -> Boolean = { false }): MasyuPuzzle {
        val grid = MasyuGrid(rows, cols)
        var fallback: MasyuPuzzle? = null
        for (attempt in 0 until AppConfig.Masyu.MAX_ATTEMPTS) {
            if (cancelled()) break
            val loop = randomLoop(grid, rng)
            val pearls = allPearls(grid, loop)
            var count = pearls.count { it != MasyuGrid.NONE }
            if (count < 3) continue
            val solver = MasyuSolver(grid, pearls)
            val n = solver.solve(2, AppConfig.Masyu.SOLVER_NODE_BUDGET)
            if (fallback == null) fallback = MasyuPuzzle(rows, cols, pearls.copyOf(), loop, false)
            if (n != 1 || solver.aborted) continue
            // Thin out pearls in random order, keeping uniqueness.
            val target = (rows * cols * AppConfig.Masyu.PEARL_DENSITY).toInt()
            val order = (0 until grid.cellCount).filter { pearls[it] != MasyuGrid.NONE }.shuffled(rng)
            for (cell in order) {
                if (count <= target || cancelled()) break
                val keep = pearls[cell]
                pearls[cell] = MasyuGrid.NONE
                // Keep the puzzle mostly deducible: reject removals that need a deep search to settle.
                val m = solver.solve(2, AppConfig.Masyu.MAX_SEARCH_NODES)
                if (m == 1 && !solver.aborted) count-- else pearls[cell] = keep
            }
            return MasyuPuzzle(rows, cols, pearls, loop, true)
        }
        return fallback ?: MasyuPuzzle(rows, cols, IntArray(rows * cols), BooleanArray(grid.edgeCount), false)
    }

    /**
     * Random simple loop that visits (almost) every cell. A random spanning tree is built on the
     * coarse grid of 2 x 2 cell blocks; the loop is the outline of that tree, drawn on the grid
     * of faces (the squares between four cell centers). A few extra faces are then filled in to
     * cut corners, so that not every puzzle is a full tour of the board.
     */
    private fun randomLoop(g: MasyuGrid, rng: Random): BooleanArray {
        val fr = g.rows - 1
        val fc = g.cols - 1
        val cr = (g.rows + 1) / 2
        val cc = (g.cols + 1) / 2
        val inside = BooleanArray(fr * fc)
        // Growing-tree maze: mixing "newest" and "random" picks blends long corridors with branching.
        val visited = BooleanArray(cr * cc)
        val active = ArrayList<Int>()
        val start = rng.nextInt(cr * cc)
        visited[start] = true
        active.add(start)
        fun mark(r: Int, c: Int) {
            if (r in 0 until fr && c in 0 until fc) inside[r * fc + c] = true
        }
        mark(start / cc * 2, start % cc * 2)
        val dirs = intArrayOf(0, 1, 2, 3)
        while (active.isNotEmpty()) {
            val idx = if (rng.nextFloat() < AppConfig.Masyu.LOOP_BRANCHING) rng.nextInt(active.size) else active.size - 1
            val cur = active[idx]
            val r = cur / cc
            val c = cur % cc
            for (i in 3 downTo 1) {
                val j = rng.nextInt(i + 1)
                val t = dirs[i]
                dirs[i] = dirs[j]
                dirs[j] = t
            }
            var moved = false
            for (d in dirs) {
                val nr = r + (if (d == 1) 1 else if (d == 3) -1 else 0)
                val nc = c + (if (d == 0) 1 else if (d == 2) -1 else 0)
                if (nr !in 0 until cr || nc !in 0 until cc || visited[nr * cc + nc]) continue
                // Odd board sizes have a last coarse row/column without a center face; skip those.
                if (nr * 2 >= fr || nc * 2 >= fc) continue
                visited[nr * cc + nc] = true
                active.add(nr * cc + nc)
                mark(nr * 2, nc * 2)
                mark(r + nr, c + nc)
                moved = true
                break
            }
            if (!moved) active.removeAt(idx)
        }
        // Cut some corners: fill extra faces where that keeps the outline a single simple loop.
        val extra = (fr * fc * AppConfig.Masyu.LOOP_CORNER_CUTS * rng.nextFloat()).toInt()
        var added = 0
        var tries = 0
        while (added < extra && tries++ < extra * 20) {
            val f = rng.nextInt(fr * fc)
            if (inside[f] || faceNeighbors(inside, f, fr, fc) == 0) continue
            inside[f] = true
            if (hasPinch(inside, f, fr, fc) || hasHole(inside, fr, fc)) inside[f] = false else added++
        }
        val lines = BooleanArray(g.edgeCount)
        fun face(r: Int, c: Int): Boolean = r in 0 until fr && c in 0 until fc && inside[r * fc + c]
        for (cell in 0 until g.cellCount) {
            val r = cell / g.cols
            val c = cell % g.cols
            val right = g.cellEdge[cell * 4]
            if (right >= 0) lines[right] = face(r - 1, c) != face(r, c)
            val down = g.cellEdge[cell * 4 + 1]
            if (down >= 0) lines[down] = face(r, c - 1) != face(r, c)
        }
        return lines
    }

    private fun faceNeighbors(inside: BooleanArray, f: Int, fr: Int, fc: Int): Int {
        val r = f / fc
        val c = f % fc
        var n = 0
        if (r > 0 && inside[f - fc]) n++
        if (r < fr - 1 && inside[f + fc]) n++
        if (c > 0 && inside[f - 1]) n++
        if (c < fc - 1 && inside[f + 1]) n++
        return n
    }

    private fun hasPinch(inside: BooleanArray, f: Int, fr: Int, fc: Int): Boolean {
        val r = f / fc
        val c = f % fc
        fun at(rr: Int, cc: Int): Boolean = rr in 0 until fr && cc in 0 until fc && inside[rr * fc + cc]
        for (dr in 0..1) for (dc in 0..1) {
            val a = at(r - 1 + dr, c - 1 + dc)
            val b = at(r - 1 + dr, c + dc)
            val d = at(r + dr, c - 1 + dc)
            val e = at(r + dr, c + dc)
            if (a && e && !b && !d) return true
            if (b && d && !a && !e) return true
        }
        return false
    }

    private fun hasHole(inside: BooleanArray, fr: Int, fc: Int): Boolean {
        // Flood the outside through a one-face margin; any unreached outside face is a hole.
        val w = fc + 2
        val h = fr + 2
        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        stack[sp++] = 0
        seen[0] = true
        fun blocked(i: Int): Boolean {
            val r = i / w - 1
            val c = i % w - 1
            return r in 0 until fr && c in 0 until fc && inside[r * fc + c]
        }
        while (sp > 0) {
            val i = stack[--sp]
            val r = i / w
            val c = i % w
            if (c > 0 && !seen[i - 1] && !blocked(i - 1)) { seen[i - 1] = true; stack[sp++] = i - 1 }
            if (c < w - 1 && !seen[i + 1] && !blocked(i + 1)) { seen[i + 1] = true; stack[sp++] = i + 1 }
            if (r > 0 && !seen[i - w] && !blocked(i - w)) { seen[i - w] = true; stack[sp++] = i - w }
            if (r < h - 1 && !seen[i + w] && !blocked(i + w)) { seen[i + w] = true; stack[sp++] = i + w }
        }
        for (i in seen.indices) if (!seen[i] && !blocked(i)) return true
        return false
    }

    private fun allPearls(g: MasyuGrid, lines: BooleanArray): IntArray {
        val pearls = IntArray(g.cellCount)
        for (cell in 0 until g.cellCount) {
            if (g.degree(lines, cell) != 2) continue
            if (g.straight(lines, cell)) {
                val d = if (lines[g.cellEdge[cell * 4].coerceAtLeast(0)] && g.cellEdge[cell * 4] >= 0) 0 else 1
                val n1 = g.neighbor(cell, d)
                val n2 = g.neighbor(cell, d + 2)
                if (!g.straight(lines, n1) || !g.straight(lines, n2)) pearls[cell] = MasyuGrid.WHITE
            } else {
                var ok = true
                for (d in 0 until 4) {
                    val e = g.cellEdge[cell * 4 + d]
                    if (e >= 0 && lines[e] && !g.straight(lines, g.neighbor(cell, d))) ok = false
                }
                if (ok) pearls[cell] = MasyuGrid.BLACK
            }
        }
        return pearls
    }
}
