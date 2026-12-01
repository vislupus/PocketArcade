package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.blocks.BlocksAi
import com.vislupus.pocketarcade.games.blocks.BlocksGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BlocksTest {
    @Test
    fun everyPieceHasFourCellsInEveryRotation() {
        for (t in 0 until 7) for (r in 0 until 4) {
            val cells = HashSet<Int>()
            for (i in 0 until 4) cells.add(BlocksGame.SHAPES[t][r][i * 2] * 10 + BlocksGame.SHAPES[t][r][i * 2 + 1])
            assertEquals("piece $t rotation $r", 4, cells.size)
        }
    }

    @Test
    fun fourRotationsReturnToStart() {
        val g = BlocksGame(Random(1))
        g.start()
        repeat(3) { g.softDrop() }
        val x = g.x
        val y = g.y
        if (g.type != BlocksGame.O) {
            repeat(4) { assertTrue(g.rotate(1)) }
            assertEquals(0, g.rot)
            assertEquals(x, g.x)
            assertEquals(y, g.y)
        }
    }

    @Test
    fun fullRowIsClearedAndScored() {
        for (seed in 0 until 7) {
            val g = BlocksGame(Random(seed))
            g.start()
            // Fill the bottom row except where the falling piece will land, then drop it.
            val landing = g.ghostY()
            val bottom = g.rows - 1
            val gaps = HashSet<Int>()
            for (i in 0 until 4) {
                if (landing + g.cellY(g.type, g.rot, i) == bottom) gaps.add(g.x + g.cellX(g.type, g.rot, i))
            }
            assertTrue(gaps.isNotEmpty())
            for (c in 0 until g.cols) if (c !in gaps) g.board[bottom * g.cols + c] = 1
            g.hardDrop()
            assertEquals("seed $seed", 1, g.lines)
            assertEquals("seed $seed", 100L + 2L * landing, g.score)
            assertEquals(1, g.lastCleared.size)
            // The cleared row is gone: only the part of the piece that was above it remains.
            assertEquals(4 - gaps.size, g.board.count { it != 0 })
        }
    }

    @Test
    fun advisorClearsLines() {
        val g = BlocksGame(Random(5))
        g.start()
        val ai = BlocksAi(g)
        var pieces = 0
        while (g.lines < 4 && !g.over && pieces < 200) {
            ai.compute()
            assertTrue(ai.found)
            var guard = 0
            while (g.rot != ai.bestRot && guard++ < 4) g.rotate(1)
            guard = 0
            while (g.x < ai.bestX && guard++ < 12) g.move(1)
            while (g.x > ai.bestX && guard++ < 24) g.move(-1)
            g.hardDrop()
            pieces++
        }
        assertTrue("advisor should clear lines within 200 pieces", g.lines >= 4)
    }

    @Test
    fun advisorSurvivesLongerThanRandomPlay() {
        fun play(useAi: Boolean, seed: Int): Int {
            val g = BlocksGame(Random(seed))
            g.start()
            val ai = BlocksAi(g)
            val rng = Random(seed + 99)
            var pieces = 0
            while (!g.over && pieces < 400) {
                if (useAi) {
                    ai.compute()
                    var guard = 0
                    while (g.rot != ai.bestRot && guard++ < 4) g.rotate(1)
                    guard = 0
                    while (g.x < ai.bestX && guard++ < 12) g.move(1)
                    while (g.x > ai.bestX && guard++ < 24) g.move(-1)
                } else {
                    repeat(rng.nextInt(4)) { g.rotate(1) }
                    repeat(rng.nextInt(6)) { g.move(if (rng.nextBoolean()) 1 else -1) }
                }
                g.hardDrop()
                pieces++
            }
            return pieces
        }
        assertEquals(400, play(true, 11))
        assertTrue(play(false, 11) < 200)
    }

    @Test
    fun saveAndLoadRestoreTheGame() {
        val g = BlocksGame(Random(8))
        g.start()
        repeat(6) { g.hardDrop() }
        g.holdPiece()
        val kv = Kv()
        g.save(kv)
        val h = BlocksGame(Random(9))
        assertTrue(h.load(Kv.decode(kv.encode())))
        assertEquals(g.score, h.score)
        assertEquals(g.type, h.type)
        assertEquals(g.hold, h.hold)
        assertTrue(g.board.contentEquals(h.board))
        assertFalse(h.load(Kv.decode("board=1,2,3\n")))
    }

    @Test
    fun stackingToTheTopEndsTheGame() {
        val g = BlocksGame(Random(2))
        g.start()
        var n = 0
        while (!g.over && n++ < 100) g.hardDrop()
        assertTrue(g.over)
    }
}
