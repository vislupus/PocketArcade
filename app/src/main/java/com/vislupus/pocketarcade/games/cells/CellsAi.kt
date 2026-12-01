package com.vislupus.pocketarcade.games.cells

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.random.Random

/**
 * Opponent brain, also used (at full strength, without noise) for the player's hint.
 *
 * Easy plays greedily: it opens whichever single stream looks best, judges noisily and thinks
 * slowly. Normal and Hard plan: for every possible target they work out which of their cells
 * can reach it, how long the fight would last against the defenders' growth and reinforcements,
 * and whether their stock is enough to win it. Only winnable attacks are launched, the best
 * value per second first. Hard may combine up to three cells in one coordinated strike,
 * snipes freshly captured cells, and thinks twice as often. Both reinforce friends under
 * attack and cut streams that are wasted or draining a cell that is itself in danger.
 */
class CellsAi(private val w: CellsWorld, private val rng: Random) {
    var bestFrom = -1
        private set
    var bestTo = -1
        private set

    private val src = IntArray(CellsWorld.MAX_NODES)
    private val plan = IntArray(3)
    private var planSize = 0
    private var planTarget = -1

    fun think(who: Int, difficulty: Int) {
        cutBadLinks(who, difficulty)
        if (difficulty == 0) {
            if (findGreedy(who, 14f, 3f)) w.addLink(bestFrom, bestTo)
            return
        }
        val strikes = if (difficulty >= 2) 2 else 1
        var struck = false
        for (k in 0 until strikes) {
            if (!planAttack(who, if (difficulty >= 2) 3 else 2, if (difficulty >= 2) 0f else 0.25f)) break
            for (i in 0 until planSize) w.addLink(plan[i], planTarget)
            struck = true
        }
        if (findSupport(who)) w.addLink(bestFrom, bestTo)
        // With no winnable plan, well-stocked cells still press the most promising target.
        if (!struck && findGreedy(who, if (difficulty >= 2) 16f else 12f, if (difficulty >= 2) 0f else 1f)) w.addLink(bestFrom, bestTo)
    }

    /** Best move for the hint: the first stream of the strongest plan, else a support move. */
    fun findBest(who: Int): Boolean {
        if (planAttack(who, 3, 0f)) {
            bestFrom = plan[0]
            bestTo = planTarget
            return true
        }
        if (findSupport(who)) return true
        return findGreedy(who, 4f, 0f)
    }

    private fun streamRate(): Float = 1f / AppConfig.Cells.EMIT_SECONDS

    /**
     * Searches all targets for the most valuable attack that the available cells can actually win.
     * Fills [plan]/[planSize]/[planTarget]. [sloppiness] adds relative noise to the valuation.
     */
    private fun planAttack(who: Int, maxSources: Int, sloppiness: Float): Boolean {
        var bestValue = 0f
        planSize = 0
        planTarget = -1
        val rate = streamRate()
        for (b in 0 until w.n) {
            if (w.owner[b] == who) continue
            // Own cells that could open a stream to b, nearest first.
            var count = 0
            for (a in 0 until w.n) {
                if (w.owner[a] == who && w.canLink(a, b)) src[count++] = a
            }
            if (count == 0) continue
            for (i in 1 until count) {
                val v = src[i]
                var j = i - 1
                while (j >= 0 && w.dist(src[j], b) > w.dist(v, b)) {
                    src[j + 1] = src[j]
                    j--
                }
                src[j + 1] = v
            }
            // What the defenders add per second: growth plus friendly streams into b.
            var defense = if (w.owner[b] >= 0) w.production(b) else 0f
            var already = 0f
            for (l in 0 until w.linkCount) {
                if (w.linkTo[l] != b) continue
                val o = w.owner[w.linkFrom[l]]
                if (o == w.owner[b]) defense += rate * 0.7f else if (o == who) already += rate
            }
            val need = w.units[b] + 2f
            var flow = already
            var stock = 0f
            var income = 0f
            var k = 0
            var farthest = 0f
            while (k < count && k < maxSources) {
                val a = src[k]
                val reserve = if (w.attackers(a) > 0) w.cap(a) * 0.35f else 3f
                val spare = w.units[a] - reserve
                if (spare < 4f) {
                    k++
                    continue
                }
                flow += rate
                stock += spare
                income += w.production(a) / (w.linksFrom(a) + 1)
                farthest = maxOf(farthest, w.dist(a, b))
                plan[planSizeTmp++] = a
                val net = flow - defense
                if (net > 0.15f) {
                    val time = need / net
                    val spend = (flow - already) * time
                    if (stock + income * time >= spend * 0.9f) {
                        var worth = 10f + w.production(b) * 22f
                        if (w.owner[b] >= 0) worth += 14f
                        if (w.owner[b] >= 0 && w.linksFrom(b) > 0) worth += 6f
                        val total = time + farthest / AppConfig.Cells.DROP_SPEED + 1.5f
                        var value = worth / total / planSizeTmp.toFloat().coerceAtLeast(1f).let { 0.6f + 0.4f * it }
                        if (sloppiness > 0f) value *= 1f + (rng.nextFloat() - 0.5f) * 2f * sloppiness
                        if (value > bestValue) {
                            bestValue = value
                            planTarget = b
                            planSize = planSizeTmp
                            for (i in 0 until planSizeTmp) best3[i] = plan[i]
                        }
                        break
                    }
                }
                k++
            }
            planSizeTmp = 0
        }
        for (i in 0 until planSize) plan[i] = best3[i]
        return planTarget >= 0 && planSize > 0
    }

    private var planSizeTmp = 0
    private val best3 = IntArray(3)

    /** Reinforce a friend that is losing a fight, or move idle units from the rear to the front. */
    private fun findSupport(who: Int): Boolean {
        var best = 0.5f
        bestFrom = -1
        bestTo = -1
        for (b in 0 until w.n) {
            if (w.owner[b] != who) continue
            val attackers = w.attackers(b)
            val front = nearFront(who, b)
            for (a in 0 until w.n) {
                if (w.owner[a] != who || !w.canLink(a, b)) continue
                var s = 0f
                if (attackers > 0 && w.units[b] < w.cap(b) * 0.5f && w.units[a] > 8f && w.attackers(a) == 0) {
                    s = 2.5f + attackers * 1.5f - w.dist(a, b) * 2f
                } else if (front && !nearFront(who, a) && w.units[a] > w.cap(a) * 0.6f && w.units[b] < w.cap(b) * 0.8f) {
                    s = 1.6f - w.dist(a, b)
                }
                if (s > best) {
                    best = s
                    bestFrom = a
                    bestTo = b
                }
            }
        }
        return bestFrom >= 0
    }

    /** Simple one-stream valuation: target worth against its defenders and the distance. */
    private fun findGreedy(who: Int, minUnits: Float, noise: Float): Boolean {
        var best = 0.8f
        bestFrom = -1
        bestTo = -1
        for (a in 0 until w.n) {
            if (w.owner[a] != who || w.units[a] < minUnits || w.linksFrom(a) >= w.maxLinks(a)) continue
            for (b in 0 until w.n) {
                if (w.owner[b] == who || !w.canLink(a, b)) continue
                val d = w.dist(a, b)
                var need = w.units[b]
                if (w.owner[b] >= 0) need += w.production(b) * d / AppConfig.Cells.DROP_SPEED
                var value = 8f + 6f * w.size[b]
                if (w.owner[b] >= 0) value += 6f
                var s = value * 4f / (need + 5f) - d * 2.2f
                if (w.units[a] > need * 1.3f) s += 1.5f
                if (need > w.units[a] * 3f + 12f) s -= 3f
                if (noise > 0f) s += (rng.nextFloat() - 0.5f) * noise
                if (s > best) {
                    best = s
                    bestFrom = a
                    bestTo = b
                }
            }
        }
        return bestFrom >= 0
    }

    private fun nearFront(who: Int, i: Int): Boolean {
        for (j in 0 until w.n) if (w.owner[j] != who && w.road(i, j)) return true
        return false
    }

    private fun cutBadLinks(who: Int, difficulty: Int) {
        val rate = streamRate()
        var l = 0
        while (l < w.linkCount) {
            val a = w.linkFrom[l]
            val b = w.linkTo[l]
            var cut = false
            if (w.owner[a] == who) {
                if (w.owner[b] == who) {
                    // Friend is full again, or is safe and away from the front.
                    if (w.units[b] >= w.cap(b) * 0.95f || (w.attackers(b) == 0 && !nearFront(who, b))) cut = true
                    if (difficulty >= 1 && w.attackers(b) == 0 && w.units[b] > w.cap(b) * 0.6f) cut = true
                } else if (difficulty >= 1) {
                    // Stop feeding a fight that cannot be won, or one that bleeds a threatened cell dry.
                    var flow = 0f
                    var defense = if (w.owner[b] >= 0) w.production(b) else 0f
                    for (k in 0 until w.linkCount) {
                        if (w.linkTo[k] != b) continue
                        val o = w.owner[w.linkFrom[k]]
                        if (o == who) flow += rate else if (o == w.owner[b]) defense += rate * 0.7f
                    }
                    val drained = w.units[a] < 4f && w.attackers(a) > 0
                    val losing = flow <= defense && w.units[b] > 6f
                    if (drained || losing) cut = true
                }
            }
            if (cut) w.cutLink(l) else l++
        }
    }
}
