package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.atoms.AtomsGame
import com.vislupus.pocketarcade.games.checkers.CheckersAi
import com.vislupus.pocketarcade.games.checkers.CheckersRules
import com.vislupus.pocketarcade.games.gomoku.GomokuAi
import com.vislupus.pocketarcade.games.invaders.InvadersWorld
import com.vislupus.pocketarcade.games.reversi.ReversiAi
import com.vislupus.pocketarcade.games.reversi.ReversiRules
import com.vislupus.pocketarcade.games.slice.SliceWorld
import com.vislupus.pocketarcade.games.towers.TowersWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Rules of the games added in 1.1.0: Slice, Gomoku, Reversi, Checkers, Atoms, Towers, Star Guard. */
class NewGamesTest {
    // ---- Slice ----
    @Test
    fun sliceSplittingAShapeKeepsItsArea() {
        val rng = Random(5)
        for (level in 1..30) {
            val w = SliceWorld(Random(level))
            w.setSize(100f, 150f)
            w.newGame(1)
            w.startLevel(level)
            val p = w.polys[0]
            val whole = w.area(p)
            assertTrue(whole > 1000f)
            repeat(12) {
                val a = rng.nextFloat() * 6.2832f
                val nx = cos(a)
                val ny = sin(a)
                val c = (20f + rng.nextFloat() * 60f) * nx + (30f + rng.nextFloat() * 90f) * ny
                val parts = w.split(p, nx, ny, c)
                var sum = 0f
                for (part in parts) {
                    assertTrue("a piece needs at least three corners", part.size >= 6)
                    sum += w.area(part)
                }
                assertEquals("level $level: pieces must add up to the whole", whole, sum, whole * 0.002f)
            }
        }
    }

    @Test
    fun sliceCutsShrinkTheArenaAndKeepEveryCreatureInside() {
        var shrunk = 0
        for (seed in 0 until 12) {
            val w = SliceWorld(Random(seed))
            w.setSize(100f, 150f)
            w.newGame(0)
            val rng = Random(seed + 100)
            var attempts = 0
            while (attempts++ < 40 && w.lives > 0) {
                val before = w.percent()
                val y = 10f + rng.nextFloat() * 130f
                if (!w.startCut(2f, y, 98f, y + rng.nextFloat() * 10f - 5f)) continue
                var ev = 0
                var guard = 0
                while (w.bladeActive && guard++ < 600) ev = ev or w.step(1f / 120f)
                assertFalse("the blade must finish", w.bladeActive)
                if (ev and SliceWorld.EV_LEVEL != 0 || ev and SliceWorld.EV_FAIL != 0 || ev and SliceWorld.EV_OVER != 0) break
                if (ev and SliceWorld.EV_CUT != 0) {
                    assertTrue(w.percent() <= before + 0.01f)
                    if (w.percent() < before - 0.5f) shrunk++
                    for (i in 0 until w.count) {
                        assertTrue("creature $i must stay inside the arena", w.polys.any { w.inside(it, w.mx[i], w.my[i]) })
                    }
                }
            }
        }
        assertTrue("cuts must remove empty pieces ($shrunk)", shrunk >= 12)
    }

    // ---- Reversi ----
    @Test
    fun reversiOpeningHasFourMovesAndFlipsOneDisc() {
        val me = ReversiRules.START_FIRST
        val opp = ReversiRules.START_SECOND
        val legal = ReversiRules.moves(me, opp)
        assertEquals(4, java.lang.Long.bitCount(legal))
        for (sq in 0 until 64) {
            val flips = ReversiRules.flips(me, opp, sq)
            if (legal and (1L shl sq) != 0L) {
                assertEquals(1, java.lang.Long.bitCount(flips))
                assertEquals("only enemy discs are flipped", flips, flips and opp)
            } else if ((me or opp) and (1L shl sq) == 0L) {
                assertEquals("square $sq is not a legal move", 0L, flips)
            }
        }
    }

    private fun reversiGame(first: Int, second: Int, seed: Int): Int {
        val d = longArrayOf(ReversiRules.START_FIRST, ReversiRules.START_SECOND)
        val ai = arrayOf(ReversiAi(Random(seed)), ReversiAi(Random(seed + 1)))
        var side = 0
        var passes = 0
        while (passes < 2) {
            val sq = ai[side].best(d[side], d[1 - side], if (side == 0) first else second)
            if (sq < 0) {
                assertEquals("a pass is only allowed without legal moves", 0L, ReversiRules.moves(d[side], d[1 - side]))
                passes++
                side = 1 - side
                continue
            }
            passes = 0
            val f = ReversiRules.flips(d[side], d[1 - side], sq)
            assertTrue(f != 0L && (d[0] or d[1]) and (1L shl sq) == 0L)
            d[side] = d[side] or f or (1L shl sq)
            d[1 - side] = d[1 - side] and f.inv()
            side = 1 - side
        }
        assertEquals(0L, d[0] and d[1])
        return java.lang.Long.bitCount(d[0]) - java.lang.Long.bitCount(d[1])
    }

    @Test
    fun reversiHardAiBeatsEasyAiFromBothSeats() {
        var hard = 0
        var easy = 0
        for (seed in 0 until 4) {
            val a = reversiGame(2, 0, seed)
            val b = -reversiGame(0, 2, seed)
            for (diff in intArrayOf(a, b)) if (diff > 0) hard++ else if (diff < 0) easy++
        }
        assertTrue("hard won $hard, easy won $easy", hard >= 6)
    }

    // ---- Gomoku ----
    @Test
    fun gomokuFiveInARowWinsInEveryDirectionAndFourDoesNot() {
        val dr = intArrayOf(0, 1, 1, 1)
        val dc = intArrayOf(1, 0, 1, -1)
        for (d in 0 until 4) {
            val g = GomokuAi(15, Random(1))
            for (k in 0 until 4) g.cells[(5 + dr[d] * k) * 15 + 7 + dc[d] * k] = 1
            assertFalse(g.isWin(5 * 15 + 7, 1))
            val last = (5 + dr[d] * 4) * 15 + 7 + dc[d] * 4
            g.cells[last] = 1
            assertTrue("direction $d", g.isWin(last, 1))
            assertTrue("any stone of the row reports the win", g.isWin((5 + dr[d] * 2) * 15 + 7 + dc[d] * 2, 1))
            assertFalse(g.isWin(last, 2))
            val line = IntArray(16)
            assertTrue(g.winLine(last, 1, line) >= 5)
        }
    }

    @Test
    fun gomokuAiTakesAWinAndBlocksAFour() {
        for (level in 0..2) {
            // Four of its own with one end open: it must finish the row.
            val g = GomokuAi(15, Random(level))
            for (k in 0 until 4) g.cells[7 * 15 + 4 + k] = 2
            g.cells[7 * 15 + 3] = 1
            for (k in 0 until 3) g.cells[9 * 15 + 4 + k] = 1
            assertEquals("level $level must win at once", 7 * 15 + 8, g.best(2, level))
            // The opponent's four with one end open: it must block there.
            val h = GomokuAi(15, Random(level))
            for (k in 0 until 4) h.cells[(3 + k) * 15 + 6] = 1
            h.cells[2 * 15 + 6] = 2
            h.cells[10 * 15 + 10] = 2
            assertEquals("level $level must block", 7 * 15 + 6, h.best(2, level))
        }
    }

    // ---- Checkers ----
    @Test
    fun checkersStartPositionAndCompulsoryMultiJump() {
        val b = IntArray(64)
        CheckersRules.start(b)
        assertEquals(12, CheckersRules.count(b, 0))
        assertEquals(12, CheckersRules.count(b, 1))
        assertEquals(7, CheckersRules.moves(b, 0).size)
        assertEquals(7, CheckersRules.moves(b, 1).size)

        b.fill(CheckersRules.EMPTY)
        b[5 * 8 + 2] = CheckersRules.MAN0
        b[4 * 8 + 3] = CheckersRules.MAN1
        b[2 * 8 + 5] = CheckersRules.MAN1
        b[7 * 8 + 6] = CheckersRules.MAN0 // has quiet moves, which the capture rule must hide
        val moves = CheckersRules.moves(b, 0)
        assertEquals("only the capture is legal", 1, moves.size)
        val m = moves[0]
        assertEquals(listOf(5 * 8 + 2, 3 * 8 + 4, 1 * 8 + 6), m.path.toList())
        assertEquals(setOf(4 * 8 + 3, 2 * 8 + 5), m.captured.toSet())
        CheckersRules.apply(b, m)
        assertEquals(0, CheckersRules.count(b, 1))
        assertEquals(CheckersRules.MAN0, b[1 * 8 + 6])
        assertTrue("a side without pieces has no moves", CheckersRules.moves(b, 1).isEmpty())
    }

    @Test
    fun checkersManIsCrownedAndKingMovesBackwards() {
        val b = IntArray(64)
        b[1 * 8 + 2] = CheckersRules.MAN0
        b[6 * 8 + 1] = CheckersRules.MAN1
        val m = CheckersRules.moves(b, 0).first { it.to == 0 * 8 + 1 }
        CheckersRules.apply(b, m)
        assertEquals(CheckersRules.KING0, b[0 * 8 + 1])
        assertTrue(CheckersRules.isKing(b[1]))
        val back = CheckersRules.moves(b, 0)
        assertTrue("a king can step back down the board", back.any { it.to == 1 * 8 + 0 || it.to == 1 * 8 + 2 })
        // The AI always answers with a legal move.
        val ai = CheckersAi(Random(3))
        val reply = ai.best(b, 1, 0)
        assertNotNull(reply)
        assertTrue(CheckersRules.moves(b, 1).any { it.path.contentEquals(reply!!.path) })
    }

    // ---- Atoms ----
    private fun atoms(ring: IntArray, center: Int): AtomsGame {
        val g = AtomsGame(Random(1))
        g.start()
        assertTrue(g.load(Kv().put("ring", ring).put("center", center).put("moves", 1)))
        return g
    }

    @Test
    fun atomsPlusFusesEqualNeighboursAndChainsOutward() {
        val g = atoms(intArrayOf(1, 2, 2, 1, 3, 5), AtomsGame.PLUS)
        assertTrue(g.insert(2)) // between the two 2s; the 1s around them continue the chain
        assertEquals(3, g.count)
        assertEquals(2, g.lastChain)
        assertTrue(g.lastGain > 0)
        assertEquals(4, g.highest)
        assertEquals(listOf(3, 4, 5), g.ring.copyOf(g.count).sorted())
        assertFalse(g.over)
        // The log tells the screen what fused, in order, so it can replay the reaction.
        assertEquals(2, g.logCount)
        val f = AtomsGame.LOG_FIELDS
        assertEquals("the same atom grows through the whole chain", g.log[0], g.log[f])
        assertEquals(3, g.log[3])
        assertEquals(4, g.log[f + 3])
        assertEquals(0, g.log[5])
        assertEquals(1, g.log[f + 5])
        assertEquals("the logged points add up to the gain", g.lastGain, (g.log[4] + g.log[f + 4]).toLong())
        val used = setOf(g.log[1], g.log[2], g.log[f + 1], g.log[f + 2])
        assertEquals("four different atoms were consumed", 4, used.size)
        assertFalse(g.log[0] in used)
    }

    @Test
    fun atomsPlusWaitsUntilItsNeighboursMatch() {
        val g = atoms(intArrayOf(1, 2, 3, 4, 5, 6), AtomsGame.PLUS)
        assertTrue(g.insert(1)) // between 1 and 2: nothing to fuse
        assertEquals(7, g.count)
        assertEquals(AtomsGame.PLUS, g.ring[1])
        assertEquals(0L, g.lastGain)
        assertEquals(0, g.logCount)
    }

    @Test
    fun atomsMinusLiftsAnAtomOrBecomesAPlusAndAFullRingEndsTheGame() {
        val g = atoms(intArrayOf(1, 2, 3, 4, 5, 6), AtomsGame.MINUS)
        assertFalse("a minus cannot be placed on the ring", g.insert(0))
        assertTrue(g.take(2))
        assertEquals(5, g.count)
        assertEquals(3, g.center)
        assertTrue(g.lifted)
        val h = atoms(intArrayOf(1, 2, 3, 4, 5, 6), AtomsGame.MINUS)
        assertTrue(h.convertMinus())
        assertEquals(AtomsGame.PLUS, h.center)

        val full = atoms(IntArray(AppConfig.Atoms.RING_LIMIT) { 1 + it % 9 }, 40)
        assertTrue(full.insert(0))
        assertTrue("more atoms than the limit ends the game", full.over)
        assertFalse(full.insert(0))
    }

    @Test
    fun atomsAdvisorOutlastsRandomPlay() {
        fun play(smart: Boolean, seed: Int): Int {
            val g = AtomsGame(Random(seed))
            g.start()
            val rng = Random(seed + 50)
            var guard = 0
            while (!g.over && guard++ < 400) {
                val a = if (smart) g.advise() else rng.nextInt(g.count + 1) + 1
                val ok = when {
                    a > 0 -> g.insert(a - 1) || g.take(rng.nextInt(g.count))
                    a < 0 -> g.take(-a - 1)
                    else -> g.convertMinus()
                }
                if (!ok && g.center == AtomsGame.MINUS) g.convertMinus()
            }
            return g.moves
        }
        var smart = 0
        var random = 0
        for (seed in 0 until 6) {
            smart += play(true, seed)
            random += play(false, seed)
        }
        assertTrue("advisor lasted $smart moves, random $random", smart > random * 2)
    }

    // ---- Towers ----
    @Test
    fun towersRoadsRunFromTopToBottomWithoutTouchingThemselvesAndDiffer() {
        val seen = HashSet<String>()
        for (seed in 0 until 40) {
            val w = TowersWorld(Random(seed))
            val rows = 10 + seed % 8
            w.setSize(AppConfig.Towers.COLS, rows)
            w.startMission(1 + seed % 9, seed % 3)
            val road = w.road
            assertEquals("the road enters in the first row", 0, road[0] / w.cols)
            assertEquals("the road leaves in the last row", rows - 1, road[road.size - 1] / w.cols)
            assertEquals("no cell is used twice", road.size, road.toSet().size)
            for (k in 1 until road.size) {
                val dc = abs(road[k] % w.cols - road[k - 1] % w.cols)
                val dr = abs(road[k] / w.cols - road[k - 1] / w.cols)
                assertEquals("road steps go to a neighbouring cell", 1, dc + dr)
            }
            for (k in road.indices) {
                // Besides the cells before and after it, no other road cell may touch this one.
                var touching = 0
                for (j in road.indices) {
                    val dc = abs(road[k] % w.cols - road[j] % w.cols)
                    val dr = abs(road[k] / w.cols - road[j] / w.cols)
                    if (dc + dr == 1) touching++
                }
                assertTrue("seed $seed: the road touches itself", touching <= 2)
                assertTrue(w.onRoad[road[k]])
                assertFalse(w.canBuild(road[k]))
            }
            assertTrue("there must be room to build", (0 until w.cols * rows).count { w.canBuild(it) } > rows * 2)
            seen.add(road.joinToString(","))
        }
        assertTrue("every mission has its own road (${seen.size} of 40 differ)", seen.size >= 38)
    }

    @Test
    fun towersBuildUpgradeAndSellMoveTheRightAmountOfGold() {
        val w = TowersWorld(Random(2))
        w.setSize(8, 13)
        w.startMission(1, 1)
        val cell = (0 until 8 * 13).first { w.canBuild(it) }
        val start = w.gold
        assertTrue(w.build(cell, 0))
        assertEquals(start - AppConfig.Towers.COST[0], w.gold)
        assertFalse("a cell holds one tower", w.build(cell, 1))
        val up = w.upgradeCost(cell)
        assertTrue(w.upgrade(cell))
        assertEquals(2, w.towerLevel[cell])
        assertEquals(start - AppConfig.Towers.COST[0] - up, w.gold)
        assertTrue(w.damage(0, 2) > w.damage(0, 1))
        assertTrue(w.range(0, 2) > w.range(0, 1))
        // Moving keeps type, level and money spent, frees the old cell and costs nothing.
        val gold = w.gold
        val other = (0 until 8 * 13).first { w.canBuild(it) }
        assertFalse("a tower cannot move onto the road", w.move(cell, w.road[3]))
        assertTrue(w.move(cell, other))
        assertEquals(gold, w.gold)
        assertEquals(-1, w.towerType[cell])
        assertTrue(w.canBuild(cell))
        assertEquals(0, w.towerType[other])
        assertEquals(2, w.towerLevel[other])
        assertTrue("a moved tower needs time to set up", w.towerBusy[other] > 1f)
        assertFalse(w.move(cell, other))
        assertTrue(w.move(other, cell))
        val refund = w.sellValue(cell)
        assertEquals((AppConfig.Towers.COST[0] + up) * 6 / 10, refund)
        assertTrue(w.sell(cell))
        assertEquals(-1, w.towerType[cell])
        assertTrue(w.canBuild(cell))
        // Without enough gold nothing is built.
        while (w.gold >= AppConfig.Towers.COST[2]) {
            val free = (0 until 8 * 13).first { w.canBuild(it) }
            assertTrue(w.build(free, 2))
        }
        val free = (0 until 8 * 13).first { w.canBuild(it) }
        val left = w.gold
        assertFalse(w.build(free, 2))
        assertEquals(left, w.gold)
    }

    private fun towersMission(seed: Int, build: Boolean): Boolean {
        val w = TowersWorld(Random(seed))
        w.setSize(8, 13)
        w.startMission(1, 1)
        var built = 0
        fun coverage(cell: Int, type: Int): Int {
            val r = w.range(type, 1)
            var n = 0
            for (c in w.road) {
                val dx = c % w.cols - cell % w.cols
                val dy = c / w.cols - cell / w.cols
                if (dx * dx + dy * dy <= r * r) n++
            }
            return n
        }
        fun spend() {
            if (!build) return
            var again = true
            while (again) {
                again = false
                val type = intArrayOf(0, 4, 0, 3, 2, 1, 0, 4)[built % 8]
                if (built >= 4 && built % 2 == 0) {
                    val up = w.towerType.indices.filter { w.towerType[it] >= 0 && w.towerLevel[it] < AppConfig.Towers.MAX_LEVEL }.minByOrNull { w.upgradeCost(it) }
                    if (up != null && w.upgrade(up)) {
                        built++
                        again = true
                        continue
                    }
                }
                val best = (0 until w.cols * w.rows).filter { w.canBuild(it) }.maxByOrNull { coverage(it, type) }
                if (best != null && w.build(best, type)) {
                    built++
                    again = true
                }
            }
        }
        spend()
        assertTrue(w.sendWave())
        var t = 0f
        while (t < 3000f) {
            val ev = w.step(1f / 30f)
            t += 1f / 30f
            assertTrue(w.enemyCount <= TowersWorld.MAX_ENEMIES && w.shotCount <= TowersWorld.MAX_SHOTS)
            if (ev and TowersWorld.EV_LOST != 0) return false
            if (ev and TowersWorld.EV_MISSION_DONE != 0) return true
            if (ev and TowersWorld.EV_WAVE_DONE != 0) {
                spend()
                w.sendWave()
            }
        }
        throw AssertionError("the mission never ended")
    }

    @Test
    fun towersMissionIsLostWithoutTowersAndWinnableWithThem() {
        var won = 0
        for (seed in 0 until 5) {
            assertFalse("an undefended road must be overrun (seed $seed)", towersMission(seed, false))
            if (towersMission(seed, true)) won++
        }
        assertTrue("a sensible builder should win mission 1 most of the time ($won of 5)", won >= 4)
    }

    @Test
    fun towersEachTypeAttacksInItsOwnWay() {
        assertEquals(5, TowersWorld.TYPES)
        assertEquals(TowersWorld.TYPES, AppConfig.Towers.COST.size)
        val seenFx = HashSet<Int>()
        var slowed = false
        var rocketFlew = false
        var smokeBehindRocket = false
        for (type in 0 until TowersWorld.TYPES) {
            val w = TowersWorld(Random(4))
            w.setSize(8, 13)
            w.startMission(1, 1)
            // Three towers of this type next to the first part of the road.
            var built = 0
            for (k in 2 until w.road.size) {
                val at = w.road[k]
                for (d in intArrayOf(-1, 1, -w.cols, w.cols)) {
                    val cell = at + d
                    if (built < 3 && cell in 0 until 8 * 13 && kotlin.math.abs(cell % 8 - at % 8) <= 1 && w.canBuild(cell) && (w.gold >= w.cost(type))) {
                        assertTrue(w.build(cell, type))
                        built++
                    }
                }
            }
            assertTrue(built >= 1)
            assertTrue(w.sendWave())
            var t = 0f
            var hurt = false
            while (t < 25f) {
                w.step(1f / 30f)
                t += 1f / 30f
                for (f in 0 until w.fxCount) seenFx.add(w.fxKind[f])
                for (e in 0 until w.enemyCount) {
                    if (w.eHp[e] < w.eMaxHp[e]) hurt = true
                    if (w.eSlow[e] > 0f) {
                        assertEquals("only frost slows", TowersWorld.FROST, type)
                        slowed = true
                    }
                }
                for (s in 0 until w.shotCount) {
                    assertTrue("sniper and pulse hit without a projectile", w.sKind[s] != TowersWorld.SNIPER && w.sKind[s] != TowersWorld.PULSE)
                    if (w.sKind[s] == TowersWorld.ROCKET) rocketFlew = true
                }
                if (rocketFlew) for (f in 0 until w.fxCount) if (w.fxKind[f] == TowersWorld.FX_SMOKE) smokeBehindRocket = true
                assertTrue(w.fxCount <= TowersWorld.MAX_FX && w.shotCount <= TowersWorld.MAX_SHOTS)
            }
            assertTrue("tower type $type never hurt anything", hurt || w.kills > 0)
        }
        assertTrue(slowed)
        assertTrue(rocketFlew)
        assertTrue("a rocket leaves a smoke trail", smokeBehindRocket)
        for (kind in intArrayOf(TowersWorld.FX_BEAM, TowersWorld.FX_PULSE, TowersWorld.FX_FROST, TowersWorld.FX_BLAST, TowersWorld.FX_SCORCH, TowersWorld.FX_POP)) {
            assertTrue("effect $kind was never produced", kind in seenFx)
        }
    }

    // ---- Star Guard ----
    private fun invaders(seed: Int, weapon: Int, hull: Float, wave: Int = 1): InvadersWorld {
        val w = InvadersWorld(Random(seed))
        w.setSize(100f, 180f)
        w.resume(1, wave, 0, 3, hull, weapon, 0)
        return w
    }

    @Test
    fun invadersHitLowersHullAndWeaponAndAnEmptyHullCostsALife() {
        var checkedHit = false
        var checkedLife = false
        for (seed in 0 until 8) {
            for (hull in floatArrayOf(100f, 10f)) {
                val w = invaders(seed, 6, hull)
                var t = 0f
                while (t < 240f && !w.over) {
                    val weapon = w.weapon
                    val lives = w.lives
                    val before = w.hull
                    val ev = w.step(1f / 60f)
                    t += 1f / 60f
                    if (ev and InvadersWorld.EV_HIT != 0 && ev and InvadersWorld.EV_GIFT == 0) {
                        assertEquals("a hit costs one weapon level", maxOf(1, weapon - 1), w.weapon)
                        if (ev and InvadersWorld.EV_LIFE != 0) {
                            assertEquals(lives - 1, w.lives)
                            assertEquals("a new life starts with a whole hull", 100f, w.hull, 0.01f)
                            checkedLife = true
                        } else if (ev and InvadersWorld.EV_OVER == 0) {
                            assertEquals(lives, w.lives)
                            assertTrue(w.hull < before && w.hull > 0f)
                            checkedHit = true
                        }
                        break
                    }
                }
            }
        }
        assertTrue("a hit on a strong hull was never seen", checkedHit)
        assertTrue("a hit on a weak hull was never seen", checkedLife)
    }

    @Test
    fun invadersWeaponStaysWithinTwelveShotsAndAnIdlePilotLoses() {
        for (seed in 0 until 4) {
            val w = invaders(seed, AppConfig.Invaders.MAX_WEAPON, 100f)
            assertEquals(12, w.weapon)
            var t = 0f
            var mostShots = 0
            while (t < 900f && !w.over) {
                w.step(1f / 60f)
                t += 1f / 60f
                assertTrue(w.weapon in 1..AppConfig.Invaders.MAX_WEAPON)
                assertTrue(w.lives in 0..AppConfig.Invaders.MAX_LIVES)
                assertTrue(w.hull <= 100f)
                assertTrue(w.shotCount <= InvadersWorld.MAX_SHOTS && w.bulletCount <= InvadersWorld.MAX_BULLETS)
                assertTrue(w.enemyCount <= InvadersWorld.MAX_ENEMIES && w.sparkCount <= InvadersWorld.MAX_SPARKS)
                if (w.shotCount > mostShots) mostShots = w.shotCount
            }
            assertTrue("a pilot who never moves must lose (seed $seed)", w.over)
            assertEquals(0, w.lives)
            assertTrue("twelve shots per volley must be in the air ($mostShots)", mostShots >= 12)
        }
    }

    @Test
    fun invadersEveryFifthWaveBringsABossAndAllFourKindsTakeTurns() {
        val seen = HashSet<Int>()
        for (seed in 0 until 3) {
            val w = InvadersWorld(Random(seed))
            w.setSize(100f, 180f)
            val inRun = HashSet<Int>()
            for (round in 1..4) {
                // The order is fixed when a run starts, so one world is asked for its four rounds.
                val wave = round * AppConfig.Invaders.BOSS_EVERY
                val order = InvadersWorld(Random(seed))
                order.setSize(100f, 180f)
                order.resume(1, wave, 0, 3, 100f, 4, 0)
                var announced = false
                var t = 0f
                while (t < 6f && !announced) {
                    if (order.step(1f / 60f) and InvadersWorld.EV_BOSS != 0) announced = true
                    t += 1f / 60f
                }
                assertTrue("wave $wave must announce a boss", announced)
                assertEquals(wave, order.wave)
                assertTrue(InvadersWorld.isBoss(order.bossKind))
                var bosses = 0
                for (e in 0 until order.enemyCount) if (InvadersWorld.isBoss(order.eKind[e])) {
                    assertEquals(order.bossKind, order.eKind[e])
                    bosses++
                }
                assertEquals(if (order.bossKind == InvadersWorld.K_BOSS_TWIN) 2 else 1, bosses)
                inRun.add(order.bossKind)
            }
            assertEquals("four rounds bring four different bosses (seed $seed)", 4, inRun.size)
            seen.addAll(inRun)
            // An ordinary wave has no boss.
            w.resume(1, 2, 0, 3, 100f, 4, 0)
            repeat(240) { w.step(1f / 60f) }
            assertTrue(w.enemyCount > 0)
            assertEquals(-1, w.bossKind)
            for (e in 0 until w.enemyCount) assertFalse(InvadersWorld.isBoss(w.eKind[e]))
        }
        assertEquals(4, seen.size)
    }

    @Test
    fun invadersLaterWavesMixTheNewEnemyKinds() {
        val kinds = HashSet<Int>()
        for (seed in 0 until 30) {
            val w = invaders(seed, 6, 100f, 9 + seed % 3 * 2)
            repeat(200) { w.step(1f / 60f) }
            for (e in 0 until w.enemyCount) kinds.add(w.eKind[e])
        }
        for (k in intArrayOf(InvadersWorld.K_GRUNT, InvadersWorld.K_DIVER, InvadersWorld.K_GUNNER, InvadersWorld.K_BRUTE,
            InvadersWorld.K_SPINNER, InvadersWorld.K_BOMBER, InvadersWorld.K_LASER, InvadersWorld.K_SPLITTER)) {
            assertTrue("enemy kind $k never appeared in waves 9-13", k in kinds)
        }
    }

    @Test
    fun invadersShipReachesEveryCornerAndStopsExactlyOnItsTarget() {
        val w = invaders(1, 3, 100f)
        // No drift: after flying around, the ship sits exactly where it was told to go.
        val targets = floatArrayOf(5f, 7f, 95f, 7f, 95f, 172f, 5f, 172f, 50f, 90f, 5f, 7f, 62f, 31f)
        var k = 0
        while (k < targets.size) {
            w.steer(targets[k], targets[k + 1])
            repeat(90) { w.step(1f / 60f) }
            if (!w.over) {
                assertEquals(targets[k], w.px, 0.001f)
                assertEquals(targets[k + 1], w.py, 0.001f)
            }
            k += 2
        }
        w.steer(-50f, -50f)
        assertEquals(5f, w.targetX, 0.001f)
        assertEquals(7f, w.targetY, 0.001f)
    }

    @Test
    fun invadersBeamIsAnnouncedBeforeItBurnsAndThenHurtsTheShip() {
        var burned = false
        for (seed in 0 until 40) {
            val w = invaders(seed, 1, 100f, 9)
            var t = 0f
            var warned = false
            while (t < 60f && !w.over && !burned) {
                // Fly into every marked column and wait there.
                if (w.laserCount > 0) w.steer(w.lX[0], w.height - 20f)
                val hull = w.hull
                val lives = w.lives
                var firing = false
                for (l in 0 until w.laserCount) {
                    if (w.lWarn[l] > 0f) warned = true else if (kotlin.math.abs(w.lX[l] - w.px) < 2f) firing = true
                }
                val ev = w.step(1f / 60f)
                t += 1f / 60f
                if (firing && ev and InvadersWorld.EV_HIT != 0 && w.bulletCount == 0 && (w.hull < hull || w.lives < lives)) {
                    assertTrue("a beam must be marked before it fires", warned)
                    burned = true
                }
                assertTrue(w.laserCount <= InvadersWorld.MAX_LASERS)
            }
            if (burned) break
        }
        assertTrue("no beam ever hit a ship that stood in its column", burned)
    }
}
