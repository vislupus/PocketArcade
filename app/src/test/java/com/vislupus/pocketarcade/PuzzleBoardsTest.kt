package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.games.dots.DotsBoard
import com.vislupus.pocketarcade.games.hex.HexAi
import com.vislupus.pocketarcade.games.hex.HexBoard
import com.vislupus.pocketarcade.games.hex.HexPiece
import com.vislupus.pocketarcade.games.same.SameAi
import com.vislupus.pocketarcade.games.same.SameBoard
import com.vislupus.pocketarcade.games.untangle.UntangleGraph
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PuzzleBoardsTest {
    // ---- Same ----
    @Test
    fun sameRemovesClusterAppliesGravityAndClosesColumns() {
        val b = SameBoard(3, 3)
        // 1 2 3
        // 1 2 3
        // 2 2 3   -> removing the 2-cluster (4 tiles) drops the 1s and empties nothing yet
        intArrayOf(1, 2, 3, 1, 2, 3, 2, 2, 3).copyInto(b.cells)
        val buf = IntArray(9)
        assertEquals(4, b.group(4, buf))
        b.remove(buf, 4)
        assertEquals(4L, b.score)
        // Column 0 keeps its two 1s at the bottom, column 1 vanished, column 2 moved left into its place.
        assertArrayEquals(intArrayOf(0, 3, 0, 1, 3, 0, 1, 3, 0), b.cells)
        assertEquals(1, b.cells[6])
        assertEquals(1, b.cells[3])
        assertEquals(3, b.cells[7])
        assertEquals(0, b.cells[8])
        assertEquals(3, b.group(7, buf))
        b.remove(buf, 3)
        assertEquals(2, b.group(6, buf))
        b.remove(buf, 2)
        assertTrue(b.isEmpty())
        assertEquals(4L + 1L + 0L + SameBoard.CLEAR_BONUS, b.score)
        assertFalse(b.hasMoves())
    }

    @Test
    fun sameAdvisorReturnsLegalMoveAndBeatsFirstMovePlay() {
        fun play(useAi: Boolean, seed: Int): Long {
            val b = SameBoard(10, 14)
            b.fill(4, Random(seed))
            val ai = SameAi(10, 14)
            val buf = IntArray(140)
            val rng = Random(seed)
            var counter = 0L
            while (b.hasMoves()) {
                var cell = -1
                if (useAi) {
                    // A deterministic fake clock gives the search a fixed amount of work.
                    counter = 0
                    cell = ai.bestMove(b, 5, rng) { counter++ }
                    assertTrue(cell >= 0)
                } else {
                    for (i in b.cells.indices) if (b.cells[i] != 0 && b.group(i, buf) >= 2) {
                        cell = i
                        break
                    }
                }
                val n = b.group(cell, buf)
                assertTrue(n >= 2)
                b.remove(buf, n)
            }
            return b.score
        }
        var ai = 0L
        var naive = 0L
        for (seed in 1..2) {
            ai += play(true, seed)
            naive += play(false, seed)
        }
        assertTrue("advisor $ai should clearly beat naive $naive", ai > naive * 2)
    }

    // ---- Dots ----
    @Test
    fun dotsPathClearsOnlyItsDotsAndSquareClearsTheColor() {
        val b = DotsBoard(Random(4))
        b.resize(3, 3)
        b.colors = 3
        intArrayOf(0, 0, 1, 0, 0, 2, 1, 2, 0).copyInto(b.cells)
        assertTrue(b.adjacent(0, 1))
        assertFalse(b.adjacent(2, 3)) // end of one row and start of the next are not neighbours
        val square = b.bestPath()
        assertEquals("a 2 x 2 block is a closed loop", 5, square.size)
        assertEquals(square[0], square[4])
        val removed = b.clear(square, square.size, closed = true)
        assertEquals(5, removed) // four in the square plus the lone 0 in the corner
        assertEquals(5L, b.score)
        assertEquals(1, b.moves)
        b.ensureMove()
        assertTrue(b.hasMove())
    }

    @Test
    fun dotsShortPathIsRejected() {
        val b = DotsBoard(Random(1))
        b.resize(6, 6)
        b.fill()
        assertEquals(0, b.clear(intArrayOf(0), 1, false))
        assertEquals(0, b.moves)
        assertTrue(b.hasMove())
    }

    @Test
    fun dotsTallBoardsKeepRowsAndColumnsApart() {
        val b = DotsBoard(Random(2))
        b.resize(7, 10)
        b.fill()
        assertEquals(7, b.cols)
        assertEquals(10, b.rows)
        assertEquals(70, b.cells.size)
        assertTrue(b.adjacent(0, 7)) // one row down
        assertTrue(b.adjacent(5, 6))
        assertFalse(b.adjacent(6, 7)) // row end and next row start
        b.ensureMove()
        val path = b.bestPath()
        assertTrue(path.size >= 2)
        val before = b.score
        assertTrue(b.clear(path, path.size, path.size > 3 && path[0] == path[path.size - 1]) >= 2)
        assertTrue(b.score > before)
        assertTrue("the board is refilled", b.cells.all { it >= 0 })
    }

    // ---- Untangle ----
    @Test
    fun crossingDetectionHandlesSharedEndsAndOverlap() {
        val x = floatArrayOf(0f, 1f, 0f, 1f, 0.5f, 2f)
        val y = floatArrayOf(0f, 1f, 1f, 0f, 0.5f, 2f)
        assertTrue(UntangleGraph.segmentsConflict(x, y, 0, 1, 2, 3)) // an X
        assertFalse(UntangleGraph.segmentsConflict(x, y, 0, 2, 1, 3)) // two parallel sides
        assertFalse(UntangleGraph.segmentsConflict(x, y, 0, 1, 1, 3)) // share an end, different directions
        assertTrue(UntangleGraph.segmentsConflict(x, y, 0, 1, 0, 5)) // share an end and lie on top of each other
        assertTrue(UntangleGraph.segmentsConflict(x, y, 0, 1, 4, 3)) // an end resting on the other segment
    }

    @Test
    fun generatedGraphsAreTangledAndTheAdvisorUntanglesThem() {
        for (n in intArrayOf(6, 10, 16)) {
            val g = UntangleGraph()
            val rng = Random(n)
            g.generate(n, 1.9f, rng)
            assertEquals(n, g.n)
            assertTrue(g.crossings > 0)
            for (v in 0 until n) {
                var deg = 0
                for (e in g.ea.indices) if (g.ea[e] == v || g.eb[e] == v) deg++
                assertTrue("every point keeps at least two lines", deg >= 2)
            }
            var hints = 0
            while (g.crossings > 0 && hints < n * 6) {
                val m = g.bestMove(rng)
                assertNotNull("a hint must exist while lines still cross", m)
                g.move(m!![0].toInt(), m[1], m[2], byPlayer = false)
                g.recount()
                hints++
            }
            assertEquals("repeated hints always finish the puzzle", 0, g.crossings)
        }
    }

    // ---- Hex Link ----
    @Test
    fun hexBoardHas37CellsWithSymmetricNeighbours() {
        val b = HexBoard(Random(1))
        assertEquals(37, b.count)
        for (i in 0 until b.count) for (j in b.neighbors[i]) assertTrue(b.neighbors[j].contains(i))
        assertEquals(6, b.neighbors[b.at(0, 0)].size)
        assertEquals(3, b.neighbors[b.at(3, 0)].size)
        assertEquals(-1, b.at(3, 3))
    }

    @Test
    fun hexLinkScoresGroupsAndMultipliesForSeveralColors() {
        val b = HexBoard(Random(2))
        b.start()
        // Two red singles in a row, then a third joins them: group value 3 scores 3.
        b.hand[0] = HexPiece(0, intArrayOf(0))
        assertEquals(0L, b.place(0, 0, 0)!!.points)
        b.hand[0] = HexPiece(0, intArrayOf(0))
        assertEquals(0L, b.place(0, 1, 0)!!.points)
        b.hand[0] = HexPiece(0, intArrayOf(0))
        val r = b.place(0, 2, 0)!!
        assertEquals(3L, r.points)
        assertEquals(1, r.multiplier)
        assertEquals(3, b.gauge[0])
        // A blue pair next to it does not score yet (value 2).
        b.hand[1] = HexPiece(1, intArrayOf(1, 1))
        assertEquals(0L, b.place(1, 0, 1)!!.points)
        // One piece that extends red and blue together: (4 + 3) x 2.
        b.hand[2] = HexPiece(3, intArrayOf(1, 0)) // blue at (2, 1), red at (3, 0)
        val two = b.place(2, 2, 1)!!
        assertEquals(2, two.colorsLinked)
        assertEquals(14L, two.points)
        assertNull(b.place(0, 0, 0)) // occupied
    }

    @Test
    fun hexMergeCollapsesGroupIntoOneNumberedPanel() {
        val b = HexBoard(Random(3))
        b.start()
        for (q in 0..2) {
            b.hand[0] = HexPiece(0, intArrayOf(2))
            b.place(0, q, 0)
        }
        assertEquals(0, b.merge(2, b.at(0, 1))) // no merge panel in stock
        b.merges[2] = 1
        assertEquals(0, b.mergeGain(0, b.at(0, 1))) // wrong color touches nothing
        val before = b.emptyCount()
        assertEquals(4, b.merge(2, b.at(0, 1)))
        assertEquals(before + 2, b.emptyCount())
        assertEquals(4, b.value[b.at(0, 1)])
        assertEquals(0, b.merges[2])
    }

    @Test
    fun hexAdvisorPlaysLegalGamesThatEnd() {
        val b = HexBoard(Random(5))
        b.start()
        val ai = HexAi(b)
        var moves = 0
        while (!b.isOver() && moves < 3000) {
            val m = ai.best()
            assertNotNull(m)
            if (m!!.merge) assertTrue(b.merge(m.slot, m.cell) > 0) else {
                repeat(m.turns) { b.hand[m.slot] = b.hand[m.slot]!!.rotated() }
                assertNotNull(b.place(m.slot, m.q, m.r))
            }
            moves++
        }
        assertTrue(b.isOver())
        assertTrue("advisor should last a long game, lasted $moves", moves > 60)
    }
}
