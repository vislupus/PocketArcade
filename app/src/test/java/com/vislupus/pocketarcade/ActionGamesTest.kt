package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.games.cells.CellsAi
import com.vislupus.pocketarcade.games.cells.CellsWorld
import com.vislupus.pocketarcade.games.pirates.PiratesWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ActionGamesTest {
    // ---- Cell Wars ----
    @Test
    fun cellsStreamCapturesNeutralCellAndRespectsLinkRules() {
        val w = CellsWorld()
        w.generate(1, 1, Random(11), 1.45f, 1)
        val mine = (0 until w.n).first { w.owner[it] == 0 }
        val target = (0 until w.n).filter { w.owner[it] < 0 && w.canLink(mine, it) }.minByOrNull { w.units[it] }!!
        assertTrue(w.addLink(mine, target))
        assertFalse("the same stream cannot be opened twice", w.addLink(mine, target))
        assertFalse(w.canLink(mine, mine))
        var t = 0f
        while (w.owner[target] != 0 && t < 120f) {
            w.step(1f / 30f)
            t += 1f / 30f
        }
        assertEquals("neutral cell should fall to a steady stream", 0, w.owner[target])
        assertTrue(w.units[target] >= 1f)
        w.cutLink(w.findLink(mine, target))
        assertEquals(-1, w.findLink(mine, target))
    }

    @Test
    fun cellsMapsHaveRoadsThatNeverCrossAndVaryFromGameToGame() {
        val opponents = HashSet<Int>()
        val sizes = HashSet<Int>()
        for (seed in 0 until 40) {
            val w = CellsWorld()
            val level = 1 + seed % 12
            w.generate(level, 1, Random(seed), 1.3f + (seed % 4) * 0.15f)
            assertTrue("roads must not cross (seed $seed)", w.roadsArePlanar())
            assertTrue(w.count(0) >= 1)
            assertTrue(w.opponents in 1..5)
            for (o in 1..w.opponents) assertTrue("opponent $o needs a cell", w.count(o) >= 1)
            // Every cell can be reached over roads from the player's start.
            val seen = BooleanArray(w.n)
            val queue = ArrayDeque<Int>()
            val first = (0 until w.n).first { w.owner[it] == 0 }
            seen[first] = true
            queue.add(first)
            while (queue.isNotEmpty()) {
                val a = queue.removeFirst()
                for (b in 0 until w.n) if (!seen[b] && w.road(a, b)) {
                    seen[b] = true
                    queue.add(b)
                }
            }
            assertTrue("map must be connected (seed $seed)", seen.all { it })
            opponents.add(w.opponents)
            sizes.add(w.n)
        }
        assertTrue("the number of opponents must vary: $opponents", opponents.size >= 3)
        assertTrue("map sizes must vary: $sizes", sizes.size >= 3)
    }

    @Test
    fun cellsHardAiBeatsEasyAiOverBothSeats() {
        var hard = 0
        var easy = 0
        val think = floatArrayOf(3.2f, 1.7f, 0.9f)
        for (level in 1..20) for (swap in 0..1) {
            val w = CellsWorld()
            w.generate(level, 1, Random(level * 31L), 1.6f, 1)
            if (swap == 1) for (i in 0 until w.n) w.owner[i] = when (w.owner[i]) { 0 -> 1; 1 -> 0; else -> -1 }
            val rng = Random(level * 10 + swap)
            val ai = CellsAi(w, rng)
            val timers = floatArrayOf(0.5f, 0.8f)
            var t = 0f
            while (t < 900f && !w.playerWon() && !w.playerLost()) {
                w.step(1f / 30f)
                t += 1f / 30f
                for (o in 0..1) {
                    timers[o] -= 1f / 30f
                    if (timers[o] <= 0f) {
                        val d = if (o == 0) 2 else 0
                        timers[o] = think[d] * (0.85f + rng.nextFloat() * 0.3f) // same jitter as the game
                        if (w.count(o) > 0) ai.think(o, d)
                    }
                }
            }
            if (w.playerWon()) hard++ else if (w.playerLost()) easy++
        }
        assertTrue("hard won $hard, easy won $easy", hard >= easy * 2)
    }

    // ---- Island Fleet ----
    @Test
    fun piratesWavesEndAndPayGold() {
        val w = PiratesWorld(Random(4))
        w.reset(1)
        assertFalse(w.fighting)
        w.startWave()
        assertTrue(w.fighting)
        assertTrue(w.enemiesLeft() > 0)
        var ev = 0
        var t = 0f
        while (ev == 0 && t < 300f) {
            ev = w.step(1f / 30f)
            t += 1f / 30f
        }
        assertEquals("the first wave is won by the auto-defending fleet", PiratesWorld.EV_WAVE_CLEARED, ev)
        assertEquals(2, w.wave)
        assertTrue(w.gold > 0)
        assertTrue(w.kills > 0)
        assertEquals(0, w.enemiesLeft())
    }

    @Test
    fun piratesUpgradesCostGoldAndUndefendedFortFalls() {
        val w = PiratesWorld(Random(6))
        w.reset(2)
        assertFalse(w.buy(PiratesWorld.UP_HULL))
        w.gold = 1000
        val cost = w.upgradeCost(PiratesWorld.UP_WALLS)
        val maxBefore = w.fortMaxHp
        assertTrue(w.buy(PiratesWorld.UP_WALLS))
        assertEquals(1000 - cost, w.gold)
        assertTrue(w.fortMaxHp > maxBefore)
        assertTrue(w.upgradeCost(PiratesWorld.UP_WALLS) > cost)
        // A late wave against an un-upgraded fleet must eventually break the fort.
        w.wave = 14
        w.startWave()
        var ev = 0
        var t = 0f
        while (ev == 0 && t < 900f) {
            ev = w.step(1f / 30f)
            t += 1f / 30f
        }
        assertEquals(PiratesWorld.EV_FORT_LOST, ev)
    }

    @Test
    fun piratesOrdersMoveShipsAndKeepThemOffTheIsland() {
        val w = PiratesWorld(Random(9))
        w.reset(0)
        w.startWave()
        w.orderMove(0, w.islandX, w.islandY) // straight at the island
        val s = w.ships[0]
        repeat(300) { w.step(1f / 30f) }
        val dx = s.x - w.islandX
        val dy = s.y - w.islandY
        assertTrue("ship must stay in the water", kotlin.math.sqrt(dx * dx + dy * dy) >= PiratesWorld.ISLAND_R)
        w.orderMove(0, 5f, 5f)
        repeat(900) { w.step(1f / 30f) }
        if (s.alive) assertTrue(s.x < 30f && s.y < 40f)
    }
}
