package com.vislupus.pocketarcade.games.cells

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Real-time cell conquest on a road map. Cells produce units; a stream opened along a road sends
 * a steady flow of drops to the neighbouring cell. Drops reinforce friendly cells and wear down
 * others; a cell whose units reach zero changes owner. Owner -1 is neutral, 0 is the player,
 * 1.. are AI opponents. Roads never cross each other, so every stream is easy to follow.
 * World coordinates: x in 0..1, y in 0..[height].
 */
class CellsWorld {
    var n = 0
        private set
    var height = 1.45f
        private set
    val x = FloatArray(MAX_NODES)
    val y = FloatArray(MAX_NODES)
    val size = IntArray(MAX_NODES)
    val owner = IntArray(MAX_NODES)
    val units = FloatArray(MAX_NODES)

    var roadCount = 0
        private set
    val roadA = IntArray(MAX_ROADS)
    val roadB = IntArray(MAX_ROADS)
    private val adjacent = BooleanArray(MAX_NODES * MAX_NODES)
    private val degree = IntArray(MAX_NODES)

    var linkCount = 0
        private set
    val linkFrom = IntArray(MAX_LINKS)
    val linkTo = IntArray(MAX_LINKS)
    private val linkTimer = FloatArray(MAX_LINKS)

    var dropCount = 0
        private set
    val dropFrom = IntArray(MAX_DROPS)
    val dropTo = IntArray(MAX_DROPS)
    val dropOwner = IntArray(MAX_DROPS)
    val dropT = FloatArray(MAX_DROPS)

    var opponents = 1
        private set

    /** Set when ownership changed during the last [step]; the UI uses it for feedback. */
    var captures = 0
        private set

    fun radius(i: Int): Float = RADIUS[size[i]]
    fun cap(i: Int): Float = AppConfig.Cells.CAPACITY[size[i]]
    fun production(i: Int): Float = AppConfig.Cells.PRODUCTION[size[i]]

    /** Streams a cell can feed at once: bigger cells feed more, but never more than their roads. */
    fun maxLinks(i: Int): Int = min(size[i] + 1, degree[i])

    fun dist(a: Int, b: Int): Float {
        val dx = x[a] - x[b]
        val dy = y[a] - y[b]
        return sqrt(dx * dx + dy * dy)
    }

    /** True when a road joins the two cells. */
    fun road(a: Int, b: Int): Boolean = adjacent[a * MAX_NODES + b]

    fun linksFrom(a: Int): Int {
        var c = 0
        for (l in 0 until linkCount) if (linkFrom[l] == a) c++
        return c
    }

    fun findLink(a: Int, b: Int): Int {
        for (l in 0 until linkCount) if (linkFrom[l] == a && linkTo[l] == b) return l
        return -1
    }

    /** Number of streams owned by someone else that currently point at cell [i]. */
    fun attackers(i: Int): Int {
        var c = 0
        for (l in 0 until linkCount) if (linkTo[l] == i && owner[linkFrom[l]] != owner[i]) c++
        return c
    }

    fun canLink(a: Int, b: Int): Boolean =
        a != b && road(a, b) && findLink(a, b) < 0 && linksFrom(a) < maxLinks(a) && linkCount < MAX_LINKS

    fun addLink(a: Int, b: Int): Boolean {
        if (!canLink(a, b)) return false
        linkFrom[linkCount] = a
        linkTo[linkCount] = b
        linkTimer[linkCount] = 0f
        linkCount++
        return true
    }

    fun cutLink(l: Int) {
        if (l < 0 || l >= linkCount) return
        val last = linkCount - 1
        linkFrom[l] = linkFrom[last]
        linkTo[l] = linkTo[last]
        linkTimer[l] = linkTimer[last]
        linkCount = last
    }

    fun count(who: Int): Int {
        var c = 0
        for (i in 0 until n) if (owner[i] == who) c++
        return c
    }

    fun enemyCells(): Int {
        var c = 0
        for (i in 0 until n) if (owner[i] > 0) c++
        return c
    }

    private fun dropsOf(who: Int): Int {
        var c = 0
        for (d in 0 until dropCount) if (dropOwner[d] == who) c++
        return c
    }

    /** The player wins when no opponent has a cell or a drop left. */
    fun playerWon(): Boolean {
        if (enemyCells() > 0) return false
        for (d in 0 until dropCount) if (dropOwner[d] > 0) return false
        return true
    }

    fun playerLost(): Boolean = count(0) == 0 && dropsOf(0) == 0

    fun step(dt: Float) {
        captures = 0
        for (i in 0 until n) {
            if (owner[i] >= 0 && units[i] < cap(i)) units[i] = minOf(cap(i), units[i] + production(i) * dt)
        }
        for (l in 0 until linkCount) {
            linkTimer[l] += dt
            if (linkTimer[l] >= AppConfig.Cells.EMIT_SECONDS) {
                val a = linkFrom[l]
                if (units[a] >= 2f && dropCount < MAX_DROPS) {
                    linkTimer[l] -= AppConfig.Cells.EMIT_SECONDS
                    units[a] -= 1f
                    dropFrom[dropCount] = a
                    dropTo[dropCount] = linkTo[l]
                    dropOwner[dropCount] = owner[a]
                    dropT[dropCount] = 0f
                    dropCount++
                } else {
                    linkTimer[l] = AppConfig.Cells.EMIT_SECONDS
                }
            }
        }
        var d = 0
        while (d < dropCount) {
            val len = dist(dropFrom[d], dropTo[d]).coerceAtLeast(0.01f)
            dropT[d] += AppConfig.Cells.DROP_SPEED * dt / len
            if (dropT[d] >= 1f) {
                arrive(dropTo[d], dropOwner[d])
                val last = dropCount - 1
                dropFrom[d] = dropFrom[last]
                dropTo[d] = dropTo[last]
                dropOwner[d] = dropOwner[last]
                dropT[d] = dropT[last]
                dropCount = last
            } else {
                d++
            }
        }
    }

    private fun arrive(target: Int, who: Int) {
        if (owner[target] == who) {
            units[target] = minOf(cap(target), units[target] + 1f)
            return
        }
        units[target] -= 1f
        if (units[target] <= 0f) {
            owner[target] = who
            units[target] = 1f
            captures++
            var l = 0
            while (l < linkCount) if (linkFrom[l] == target) cutLink(l) else l++
        }
    }

    // ---- Map generation ------------------------------------------------------------------

    /**
     * Builds a fresh random map: scattered cells, a planar road network, the player at the
     * bottom and [forceOpponents] (or a random number that grows with the level) opponents as
     * far apart as possible. [aspect] is the field height for a width of 1.
     */
    fun generate(level: Int, difficulty: Int, rng: Random, aspect: Float = 1.45f, forceOpponents: Int = 0) {
        height = aspect.coerceIn(0.8f, 2.4f)
        opponents = if (forceOpponents > 0) forceOpponents else 1 + rng.nextInt(min(5, 1 + level / 2))
        val want = (AppConfig.Cells.START_NODES + opponents * 2 + min(level, 8) / 2 + rng.nextInt(3)).coerceAtMost(MAX_NODES)
        var attempts = 0
        while (true) {
            placeCells(want, rng)
            buildRoads()
            if (connected() || attempts++ > 200) break
        }
        linkCount = 0
        dropCount = 0
        var p = 0
        for (i in 1 until n) if (y[i] > y[p]) p = i
        claimStart(p, 0, AppConfig.Cells.START_UNITS)
        val bonus = floatArrayOf(-5f, 0f, 6f)[difficulty]
        for (o in 1..opponents) {
            var best = -1
            var bestD = -1f
            for (i in 0 until n) {
                if (owner[i] >= 0) continue
                var near = Float.MAX_VALUE
                for (j in 0 until n) if (owner[j] >= 0) near = minOf(near, dist(i, j))
                if (near > bestD) {
                    bestD = near
                    best = i
                }
            }
            if (best >= 0) claimStart(best, o, AppConfig.Cells.START_UNITS + bonus)
        }
    }

    private fun placeCells(want: Int, rng: Random) {
        n = 0
        var minDist = 0.3f
        var fails = 0
        while (n < want) {
            val cx = 0.11f + rng.nextFloat() * 0.78f
            val cy = 0.1f + rng.nextFloat() * (height - 0.2f)
            var ok = true
            for (i in 0 until n) {
                val dx = x[i] - cx
                val dy = y[i] - cy
                if (dx * dx + dy * dy < minDist * minDist) {
                    ok = false
                    break
                }
            }
            if (ok) {
                x[n] = cx
                y[n] = cy
                size[n] = rng.nextInt(3)
                owner[n] = -1
                units[n] = 4f + size[n] * 6f + rng.nextInt(7)
                n++
            } else if (++fails > 300) {
                fails = 0
                minDist *= 0.93f
            }
        }
    }

    /**
     * Roads: shortest pairs first, as long as the new road crosses no other road, passes no
     * third cell too closely, leaves a clear angle to the roads already at both ends, and
     * neither end has too many roads. The result is a tidy planar network.
     */
    private fun buildRoads() {
        roadCount = 0
        adjacent.fill(false)
        degree.fill(0)
        val pairs = ArrayList<Long>()
        for (i in 0 until n) for (j in i + 1 until n) {
            val d = dist(i, j)
            if (d <= AppConfig.Cells.MAX_ROAD_LENGTH) pairs.add(((d * 100000f).toLong() shl 16) or (i.toLong() shl 8) or j.toLong())
        }
        pairs.sort()
        for (p in pairs) {
            val a = ((p shr 8) and 255).toInt()
            val b = (p and 255).toInt()
            if (degree[a] >= AppConfig.Cells.MAX_ROADS_PER_CELL || degree[b] >= AppConfig.Cells.MAX_ROADS_PER_CELL) continue
            if (roadCount >= MAX_ROADS || !roadFits(a, b)) continue
            roadA[roadCount] = a
            roadB[roadCount] = b
            roadCount++
            adjacent[a * MAX_NODES + b] = true
            adjacent[b * MAX_NODES + a] = true
            degree[a]++
            degree[b]++
        }
    }

    private fun roadFits(a: Int, b: Int): Boolean {
        val dx = x[b] - x[a]
        val dy = y[b] - y[a]
        val len2 = dx * dx + dy * dy
        for (c in 0 until n) {
            if (c == a || c == b) continue
            val t = (((x[c] - x[a]) * dx + (y[c] - y[a]) * dy) / len2).coerceIn(0f, 1f)
            val qx = x[a] + dx * t - x[c]
            val qy = y[a] + dy * t - y[c]
            val r = radius(c) + 0.035f
            if (qx * qx + qy * qy < r * r) return false
        }
        for (k in 0 until roadCount) {
            val c = roadA[k]
            val d = roadB[k]
            val shared = if (c == a || d == a) a else if (c == b || d == b) b else -1
            if (shared >= 0) {
                // Two roads from one cell must leave in clearly different directions.
                val o1 = if (shared == a) b else a
                val o2 = if (c == shared) d else c
                val ux = x[o1] - x[shared]
                val uy = y[o1] - y[shared]
                val vx = x[o2] - x[shared]
                val vy = y[o2] - y[shared]
                val cos = (ux * vx + uy * vy) / (sqrt(ux * ux + uy * uy) * sqrt(vx * vx + vy * vy))
                if (cos > AppConfig.Cells.MIN_ROAD_ANGLE_COS) return false
            } else if (crosses(a, b, c, d)) {
                return false
            }
        }
        return true
    }

    private fun crosses(a: Int, b: Int, c: Int, d: Int): Boolean {
        val d1 = (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a])
        val d2 = (x[b] - x[a]) * (y[d] - y[a]) - (y[b] - y[a]) * (x[d] - x[a])
        val d3 = (x[d] - x[c]) * (y[a] - y[c]) - (y[d] - y[c]) * (x[a] - x[c])
        val d4 = (x[d] - x[c]) * (y[b] - y[c]) - (y[d] - y[c]) * (x[b] - x[c])
        return d1 * d2 < 0f && d3 * d4 < 0f
    }

    private fun claimStart(i: Int, who: Int, start: Float) {
        owner[i] = who
        size[i] = 1
        units[i] = start
    }

    private fun connected(): Boolean {
        if (n == 0) return false
        val seen = BooleanArray(n)
        val stack = IntArray(n)
        var sp = 0
        var reached = 0
        stack[sp++] = 0
        seen[0] = true
        while (sp > 0) {
            val a = stack[--sp]
            reached++
            for (b in 0 until n) {
                if (!seen[b] && road(a, b)) {
                    seen[b] = true
                    stack[sp++] = b
                }
            }
        }
        return reached == n
    }

    /** Test hook: true when no two roads cross (the generator's main promise). */
    fun roadsArePlanar(): Boolean {
        for (i in 0 until roadCount) for (j in i + 1 until roadCount) {
            val a = roadA[i]
            val b = roadB[i]
            val c = roadA[j]
            val d = roadB[j]
            if (a == c || a == d || b == c || b == d) continue
            if (crosses(a, b, c, d)) return false
        }
        return abs(height) > 0f
    }

    companion object {
        const val MAX_NODES = 20
        const val MAX_ROADS = 64
        const val MAX_LINKS = 80
        const val MAX_DROPS = 800
        val RADIUS = floatArrayOf(0.052f, 0.066f, 0.082f)
    }
}
