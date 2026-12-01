package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.arena.ArenaClasses
import com.vislupus.pocketarcade.games.arena.ArenaWorld
import com.vislupus.pocketarcade.games.atoms.AtomsGame
import com.vislupus.pocketarcade.games.chomp.ChompWorld
import com.vislupus.pocketarcade.games.flood.FloodBoard
import com.vislupus.pocketarcade.games.tanks.TankWorld
import com.vislupus.pocketarcade.games.xonix.XonixField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** Rules added or changed in 1.3.0: Atoms, Xonix, Flood, Chomper, Tank Battle and Tank Arena. */
class Games13Test {
    // ---- Atoms ----
    private fun atoms(ring: IntArray, center: Int, score: Long = 0): AtomsGame {
        val g = AtomsGame(Random(1))
        g.start()
        val kv = Kv().put("ring", ring).put("center", center).put("moves", 1).put("score", score)
        kv.put("darkSeen", false).put("neutrinoSeen", false)
        assertTrue(g.load(kv))
        return g
    }

    @Test
    fun atomsAtomPickedUpWithAMinusCanBeSacrificedForAPlus() {
        val g = atoms(intArrayOf(1, 2, 3, 4, 5, 6), AtomsGame.MINUS)
        assertTrue(g.take(2))
        assertEquals(3, g.center)
        assertTrue(g.canMakePlus)
        assertTrue(g.convertMinus())
        assertEquals(AtomsGame.PLUS, g.center)
        assertEquals("the sacrificed atom stays off the ring", 5, g.count)
        assertFalse(g.canMakePlus)
        // A copy made with a neutrino is not a sacrifice and cannot become a plus.
        val n = atoms(intArrayOf(1, 2, 3), AtomsGame.NEUTRINO)
        assertTrue(n.take(0))
        assertFalse(n.canMakePlus)
        assertFalse(n.convertMinus())
        // A plain atom in the middle cannot either.
        assertFalse(atoms(intArrayOf(1, 2, 3), 4).convertMinus())
    }

    @Test
    fun atomsDarkPlusAndNeutrinoArriveAsSoonAsTheyAreUnlocked() {
        val g = atoms(intArrayOf(1, 2, 3, 4), 7, score = 600)
        assertTrue(g.insert(0))
        assertEquals(AtomsGame.DARK, g.center)
        val before = g.count
        assertTrue(g.insert(2)) // a dark plus fuses any two neighbours
        assertTrue(g.count < before + 1)
        assertEquals(AtomsGame.NEUTRINO, g.center)
        // Below the thresholds neither comes.
        val low = atoms(intArrayOf(1, 2, 3, 4), 7, score = 0)
        for (k in 0 until 30) {
            if (low.over) break
            if (low.center == AtomsGame.MINUS) low.convertMinus()
            assertTrue(low.center != AtomsGame.DARK && low.center != AtomsGame.NEUTRINO || low.score >= 250)
            low.insert(0)
        }
    }

    // ---- Xonix ----
    private fun run(f: XonixField, seconds: Float, stopOn: Int = 0): Int {
        var all = 0
        var t = 0f
        while (t < seconds) {
            val ev = f.step(1f / 120f)
            all = all or ev
            if (stopOn != 0 && ev and stopOn != 0) break
            t += 1f / 120f
        }
        return all
    }

    @Test
    fun xonixCuttingAStripClaimsLandAndKeepsBallsAtSea() {
        var claimedOnce = false
        for (seed in 0 until 8) {
            val f = XonixField(Random(seed))
            f.setRows(48)
            f.newGame(0)
            assertEquals(0, f.percent)
            f.steer(-1, 0)
            run(f, 0.8f)
            f.steer(0, 1)
            val ev = run(f, 6f, XonixField.EV_CLAIMED or XonixField.EV_DIED)
            for (b in 0 until f.ballCount) {
                assertTrue(f.cells[f.by[b].toInt() * f.cols + f.bx[b].toInt()] != XonixField.LAND)
            }
            for (cell in f.cells) assertTrue("no trail may remain after a claim or a death", ev == 0 || cell != XonixField.TRAIL)
            if (ev and XonixField.EV_CLAIMED != 0) {
                assertTrue(f.percent > 0)
                assertTrue(f.score > 0)
                assertFalse(f.inSea)
                claimedOnce = true
            }
        }
        assertTrue("at least one of the attempts must complete a cut", claimedOnce)
    }

    @Test
    fun xonixHuntersStayOnLandAndCloseInOnThePlayer() {
        val f = XonixField(Random(3))
        f.newGame(2)
        assertEquals(1, f.hunterCount)
        val startDist = abs(f.hx[0] - f.px) + abs(f.hy[0] - f.py)
        run(f, 1.4f)
        val dist = abs(f.hx[0] - f.px) + abs(f.hy[0] - f.py)
        assertTrue("hunter should approach ($startDist -> $dist)", dist < startDist)
        assertEquals(XonixField.LAND, f.cells[f.hy[0] * f.cols + f.hx[0]])
        val ev = run(f, 30f, XonixField.EV_DIED)
        assertTrue("a player who never moves is caught", ev and XonixField.EV_DIED != 0)
    }

    // ---- Flood ----
    @Test
    fun floodSolverFloodsTheWholeBoardWithinTheGreedyCount() {
        for (seed in 0 until 12) {
            val b = FloodBoard()
            b.generate(14, 6, Random(seed))
            val plan = b.solve()
            for (c in plan) assertTrue(b.play(c) >= 0)
            assertTrue("the plan must flood the board", b.solved)
            // Greedy (most cells each move) as a yardstick.
            val g = FloodBoard()
            g.generate(14, 6, Random(seed))
            var greedy = 0
            while (!g.solved) {
                var best = -1
                var bestGain = -1
                for (c in 0 until g.colors) {
                    if (c == g.color) continue
                    val t = FloodBoard()
                    t.generate(14, 6, Random(seed))
                    for (h in g.history) t.play(h)
                    val gain = t.play(c)
                    if (gain > bestGain) {
                        bestGain = gain
                        best = c
                    }
                }
                g.play(best)
                greedy++
            }
            assertTrue("solver ${plan.size} vs greedy $greedy", plan.size <= greedy)
        }
    }

    @Test
    fun floodUndoRestoresTheRegionAndTheCurrentColourIsRefused() {
        val b = FloodBoard()
        b.generate(10, 5, Random(4))
        val size0 = b.regionSize
        assertEquals(-1, b.play(b.color))
        val c = (b.color + 1) % b.colors
        b.play(c)
        assertEquals(1, b.moves)
        assertTrue(b.undo())
        assertEquals(0, b.moves)
        assertEquals(size0, b.regionSize)
        assertFalse(b.undo())
        assertTrue(b.bestMove() != b.color)
    }

    // ---- Chomper ----
    @Test
    fun chompMazesAreSymmetricClosedConnectedAndWithoutDeadEnds() {
        for (seed in 0 until 20) for (rows in intArrayOf(27, 33, 38)) {
            val w = ChompWorld(Random(seed))
            w.setRows(rows)
            w.newGame(1)
            var open = 0
            var first = -1
            for (y in 0 until w.rows) for (x in 0 until w.cols) {
                val i = y * w.cols + x
                assertEquals("symmetric", w.wall[i], w.wall[y * w.cols + w.cols - 1 - x])
                if (w.wall[i]) continue
                open++
                if (first < 0) first = i
                var d = 0
                for (k in 1..4) if (w.isOpen(x + ChompWorld.DX[k], y + ChompWorld.DY[k])) d++
                assertTrue("dead end at $x,$y", d >= 2)
                assertTrue("open border at $x,$y", (x in 1 until w.cols - 1 || y == w.tunnelRow) && y in 1 until w.rows - 1)
            }
            val seen = BooleanArray(w.cols * w.rows)
            val q = IntArray(w.cols * w.rows)
            var h = 0
            var t = 0
            q[t++] = first
            seen[first] = true
            while (h < t) {
                val i = q[h++]
                for (k in 1..4) {
                    var nx = i % w.cols + ChompWorld.DX[k]
                    val ny = i / w.cols + ChompWorld.DY[k]
                    if (!w.isOpen(nx, ny)) continue
                    nx = Math.floorMod(nx, w.cols)
                    val j = ny * w.cols + nx
                    if (!seen[j]) {
                        seen[j] = true
                        q[t++] = j
                    }
                }
            }
            assertEquals("connected", open, t)
        }
    }

    @Test
    fun chompAStillPlayerIsCaughtAndLosesALife() {
        val w = ChompWorld(Random(2))
        w.newGame(2)
        val lives = w.lives
        var ev = 0
        var t = 0f
        while (t < 60f && ev and ChompWorld.EV_CAUGHT == 0) {
            ev = ev or w.step(1f / 60f)
            t += 1f / 60f
        }
        assertTrue(ev and ChompWorld.EV_CAUGHT != 0)
        var more = 0f
        while (more < 5f) {
            w.step(1f / 60f)
            more += 1f / 60f
        }
        assertEquals(lives - 1, w.lives)
    }

    // ---- Tank Battle ----
    @Test
    fun tankMapsAreSymmetricWithFreeSpawnsAndAWalledBase() {
        val w = TankWorld(Random(5))
        for (rows in intArrayOf(22, 26, 30, 38)) for (stage in 1..8) {
            w.setRows(rows)
            w.newGame(1)
            w.startStage(stage)
            for (y in 0 until w.rows) for (x in 0 until w.cols) assertEquals(w.cell(x, y), w.cell(w.cols - 1 - x, y))
            for (x in intArrayOf(0, 12, 24)) for (dy in 0..1) for (dx in 0..1) assertEquals(TankWorld.EMPTY, w.cell(x + dx, dy))
            assertEquals(TankWorld.BRICK, w.cell(w.baseX, w.baseY - 1))
            assertEquals(TankWorld.BRICK, w.cell(w.baseX - 1, w.baseY))
            assertEquals(TankWorld.BRICK, w.cell(w.baseX + 2, w.baseY))
            assertTrue(w.baseAlive)
            assertEquals(20, w.enemiesLeft)
        }
    }

    @Test
    fun tankShellsBreakBricksAndAShotBaseEndsTheGame() {
        val w = TankWorld(Random(1))
        w.setRows(26)
        w.newGame(0)
        // An empty field with one brick block straight above the player.
        for (y in 0 until w.rows) for (x in 0 until w.cols) {
            val inWall = (y == w.baseY - 1 && x in w.baseX - 1..w.baseX + 2) || (y >= w.baseY && (x == w.baseX - 1 || x == w.baseX + 2))
            w.cells[y * w.cols + x] = (if (inWall) TankWorld.BRICK else TankWorld.EMPTY).toByte()
        }
        val bx = w.tx[0]
        val by = w.ty[0] - 6
        w.cells[by * w.cols + bx] = TankWorld.BRICK.toByte()
        w.cells[by * w.cols + bx + 1] = TankWorld.BRICK.toByte()
        w.drive(TankWorld.UP)
        w.drive(0)
        w.firing = true
        var t = 0f
        while (t < 1.5f && w.cell(bx, by) == TankWorld.BRICK) {
            w.step(1f / 60f)
            t += 1f / 60f
        }
        w.firing = false
        assertEquals(TankWorld.EMPTY, w.cell(bx, by))
        assertEquals(TankWorld.EMPTY, w.cell(bx + 1, by))
        // Now drive next to the base and fire into it from the side: two shots and it is gone.
        for (k in 0 until 3) {
            w.step(1f / 60f)
        }
        w.drive(TankWorld.RIGHT)
        w.drive(0)
        w.firing = true
        var ev = 0
        t = 0f
        while (t < 4f && !w.over) {
            ev = ev or w.step(1f / 60f)
            t += 1f / 60f
        }
        assertTrue(w.over)
        assertFalse(w.baseAlive)
        assertTrue(ev and TankWorld.EV_BASE_LOST != 0)
    }

    @Test
    fun tankEnemiesComeDownAndAnIdlePlayerLosesInTheEnd() {
        for (seed in 0 until 4) {
            val w = TankWorld(Random(seed))
            w.setRows(28)
            w.newGame(1)
            var t = 0f
            var seenEnemy = false
            while (!w.over && t < 600f) {
                w.step(1f / 30f)
                for (i in 1 until TankWorld.MAX_TANKS) if (w.tAlive[i] && w.tSpawn[i] <= 0f) seenEnemy = true
                t += 1f / 30f
            }
            assertTrue(seenEnemy)
            assertTrue("an idle player should not hold out for ten minutes", w.over)
        }
    }

    // ---- Tank Arena ----
    @Test
    fun arenaLevelsPointsAndStatsFollowTheTables() {
        val w = ArenaWorld(Random(1))
        for (l in 1..ArenaWorld.MAX_LEVEL) assertEquals(l, w.levelFor(w.xpFor(l)))
        assertTrue(w.xpFor(45) in 20_000..26_000)
        assertEquals(33, w.pointsFor(45))
        assertEquals(27, w.pointsFor(28))
        w.newGame(1)
        assertEquals(0, w.tPoints[0])
        w.resume(1, w.xpFor(10), ArenaClasses.TANK, null)
        assertEquals(10, w.tLevel[0])
        assertEquals(9, w.tPoints[0])
        val hp = w.maxHp(0)
        for (k in 0 until 7) assertTrue(w.upgradeStat(0, ArenaWorld.STAT_MAX_HP))
        assertFalse("a stat stops at 7", w.upgradeStat(0, ArenaWorld.STAT_MAX_HP))
        assertEquals(hp + 140f, w.maxHp(0), 0.01f)
        assertEquals(2, w.tPoints[0])
    }

    @Test
    fun arenaClassTreeOpensAtLevels15And30And45() {
        for (c in ArenaClasses.ALL.indices) {
            val kind = ArenaClasses.ALL[c]
            for (p in kind.parents) assertEquals(kind.tier - 1, ArenaClasses.ALL[p].tier)
            assertTrue(kind.barrelCount in 1..ArenaClasses.MAX_BARRELS)
        }
        val w = ArenaWorld(Random(2))
        w.resume(1, w.xpFor(14), ArenaClasses.TANK, null)
        assertEquals(0, w.upgrades(0).size)
        w.resume(1, w.xpFor(15), ArenaClasses.TANK, null)
        assertEquals(4, w.upgrades(0).size)
        assertTrue(w.chooseClass(0, ArenaClasses.TWIN))
        assertEquals(0, w.upgrades(0).size)
        w.resume(1, w.xpFor(45), ArenaClasses.QUAD, null)
        assertTrue(w.chooseClass(0, ArenaClasses.OCTO))
        assertFalse(w.chooseClass(0, ArenaClasses.PENTA))
    }

    @Test
    fun arenaBulletsBreakAShapeAndGiveItsExperience() {
        val w = ArenaWorld(Random(3))
        w.newGame(0)
        for (s in 0 until ArenaWorld.MAX_SHAPES) w.shAlive[s] = false
        w.shKind[0] = ArenaWorld.SQUARE
        w.shX[0] = w.tx[0] + 160f
        w.shY[0] = w.ty[0]
        w.shHp[0] = ArenaWorld.SHAPE_HP[ArenaWorld.SQUARE]
        w.shAlive[0] = true
        w.aim(0f)
        w.fire(true)
        var t = 0f
        while (t < 3f && w.shAlive[0]) {
            w.step(1f / 60f)
            t += 1f / 60f
        }
        assertFalse(w.shAlive[0])
        assertTrue(w.tScore[0] >= 10)
    }

    @Test
    fun arenaBotsPlayOnTheirOwnAndNothingGoesOffTheMap() {
        val w = ArenaWorld(Random(4))
        w.newGame(1)
        val start = IntArray(ArenaWorld.MAX_TANKS) { w.tScore[it] }
        var t = 0f
        while (t < 90f && !w.over) {
            w.step(1f / 30f)
            t += 1f / 30f
            for (i in 0 until ArenaWorld.MAX_TANKS) {
                if (!w.tAlive[i]) continue
                assertFalse(w.tx[i].isNaN() || w.ty[i].isNaN())
                assertTrue(w.tx[i] in -50f..w.size + 50f && w.ty[i] in -50f..w.size + 50f)
            }
        }
        var grew = 0
        for (i in 1..w.botCount) if (w.tScore[i] > start[i]) grew++
        assertTrue("bots should farm experience ($grew grew)", grew >= w.botCount / 2)
    }
}
