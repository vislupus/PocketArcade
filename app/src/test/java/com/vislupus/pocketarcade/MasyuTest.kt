package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.games.masyu.MasyuGenerator
import com.vislupus.pocketarcade.games.masyu.MasyuGrid
import com.vislupus.pocketarcade.games.masyu.MasyuSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MasyuTest {
    private fun ring(g: MasyuGrid): BooleanArray {
        // The outer rectangle of the board.
        val lines = BooleanArray(g.edgeCount)
        for (cell in 0 until g.cellCount) {
            val r = cell / g.cols
            val c = cell % g.cols
            if ((r == 0 || r == g.rows - 1) && c < g.cols - 1) lines[g.cellEdge[cell * 4]] = true
            if ((c == 0 || c == g.cols - 1) && r < g.rows - 1) lines[g.cellEdge[cell * 4 + 1]] = true
        }
        return lines
    }

    @Test
    fun pearlRulesAreChecked() {
        val g = MasyuGrid(4, 4)
        val lines = ring(g)
        val pearls = IntArray(16)
        assertTrue(g.isSolved(lines, pearls))
        pearls[1] = MasyuGrid.WHITE // straight, next to the corner turn: fine
        assertTrue(g.isSolved(lines, pearls))
        pearls[0] = MasyuGrid.BLACK // corner, but the neighbours 1 and 4 run straight: fine
        assertTrue(g.isSolved(lines, pearls))
        pearls[0] = MasyuGrid.WHITE // a white pearl may not sit on a turn
        assertFalse(g.isSolved(lines, pearls))
        assertTrue(g.pearlViolated(lines, pearls, 0))
        pearls[0] = MasyuGrid.NONE
        pearls[5] = MasyuGrid.WHITE // not on the loop at all
        assertFalse(g.isSolved(lines, pearls))
        pearls[5] = MasyuGrid.NONE
        lines[g.cellEdge[0]] = false // open the loop
        assertFalse(g.isSolved(lines, pearls))
    }

    @Test
    fun blackPearlNeedsStraightLegs() {
        val g = MasyuGrid(3, 3)
        val lines = ring(g)
        val pearls = IntArray(9)
        pearls[0] = MasyuGrid.BLACK
        // On a 3 x 3 ring each side is only two edges long: the leg ends in the next corner's turn... but
        // the rule only asks the *next cell* to go straight, and cells 1 and 3 do.
        assertTrue(g.isSolved(lines, pearls))
        val small = MasyuGrid(2, 2)
        val sq = ring(small)
        val p2 = IntArray(4)
        p2[0] = MasyuGrid.BLACK // every cell of a 2 x 2 ring turns, so no leg is straight
        assertFalse(small.isSolved(sq, p2))
    }

    @Test
    fun solverAgreesWithBruteForceOnSmallBoards() {
        val g = MasyuGrid(4, 3) // 17 edges: every one of the 131072 line sets can be checked
        val rng = Random(21)
        var solvable = 0
        repeat(120) {
            val pearls = IntArray(12)
            repeat(1 + rng.nextInt(4)) { pearls[rng.nextInt(12)] = 1 + rng.nextInt(2) }
            var brute = 0
            val lines = BooleanArray(g.edgeCount)
            for (mask in 0 until (1 shl g.edgeCount)) {
                for (e in 0 until g.edgeCount) lines[e] = (mask shr e) and 1 == 1
                if (g.isSolved(lines, pearls)) brute++
            }
            val solver = MasyuSolver(g, pearls)
            assertEquals("pearls ${pearls.toList()}", brute, solver.solve(1000, 1_000_000))
            if (brute > 0) solvable++
        }
        assertTrue(solvable > 3)
    }

    @Test
    fun generatedPuzzlesHaveExactlyOneSolution() {
        for (size in intArrayOf(6, 8, 10)) {
            for (seed in 0 until 5) {
                val p = MasyuGenerator.generate(size, size, Random(seed * 17L + size))
                val g = MasyuGrid(size, size)
                assertTrue("size $size seed $seed should be proven unique", p.unique)
                assertTrue(g.isSolved(p.solution, p.pearls))
                val solver = MasyuSolver(g, p.pearls)
                assertEquals(1, solver.solve(2, 500_000))
                assertFalse(solver.aborted)
                assertTrue(solver.firstSolution.contentEquals(p.solution))
                assertTrue(p.pearls.count { it != 0 } >= 3)
            }
        }
    }
}
