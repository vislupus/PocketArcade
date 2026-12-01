package com.vislupus.pocketarcade.games.hex

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.random.Random

/** A panel piece: 1-3 hex cells (axial offsets) each carrying one of three element colors. */
class HexPiece(val shape: Int, val colors: IntArray) {
    val size: Int get() = colors.size
    fun dq(i: Int): Int = SHAPES[shape][i * 2]
    fun dr(i: Int): Int = SHAPES[shape][i * 2 + 1]

    /** Cycles the element order (what a tap on the piece does). */
    fun rotated(): HexPiece {
        val c = IntArray(colors.size)
        for (i in colors.indices) c[i] = colors[(i + colors.size - 1) % colors.size]
        return HexPiece(shape, c)
    }

    companion object {
        /** Axial (q, r) offsets: single, three pairs, three lines, two triangles. */
        val SHAPES = arrayOf(
            intArrayOf(0, 0),
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 0, 0, 1),
            intArrayOf(0, 0, 1, -1),
            intArrayOf(-1, 0, 0, 0, 1, 0),
            intArrayOf(0, -1, 0, 0, 0, 1),
            intArrayOf(-1, 1, 0, 0, 1, -1),
            intArrayOf(0, 0, 1, 0, 0, 1),
            intArrayOf(0, 0, 1, 0, 1, -1),
        )
        private val WEIGHTS = intArrayOf(3, 2, 2, 2, 1, 1, 1, 2, 2)

        fun random(rng: Random): HexPiece {
            var total = 0
            for (w in WEIGHTS) total += w
            var pick = rng.nextInt(total)
            var shape = 0
            while (pick >= WEIGHTS[shape]) {
                pick -= WEIGHTS[shape]
                shape++
            }
            val n = SHAPES[shape].size / 2
            return HexPiece(shape, IntArray(n) { rng.nextInt(3) })
        }
    }
}

/** Result of one placement, for scoring feedback. */
class HexResult(val points: Long, val colorsLinked: Int, val multiplier: Int, val leveled: Int)

/**
 * Hexagonal link-and-merge puzzle on a 37-cell board (radius 3).
 * Panels stay on the board; every placement scores the value of each same-color group it joins.
 * Filling an element gauge awards a merge panel, which collapses all touching groups of its
 * color into a single numbered panel and frees the other cells. The game ends when nothing fits.
 */
class HexBoard(private val rng: Random) {
    val radius = AppConfig.Hex.RADIUS
    val count: Int
    val cellQ: IntArray
    val cellR: IntArray
    private val indexOf: IntArray
    private val span = radius * 2 + 1

    /** -1 = empty, otherwise element 0..2. */
    val color: IntArray
    val value: IntArray
    val neighbors: Array<IntArray>

    val hand = arrayOfNulls<HexPiece>(3)
    val gauge = IntArray(3)
    val level = IntArray(3)
    val merges = IntArray(3)
    var score = 0L

    private val seen: IntArray
    private var stamp = 0
    private val queue: IntArray

    init {
        val qs = ArrayList<Int>()
        val rs = ArrayList<Int>()
        indexOf = IntArray(span * span) { -1 }
        for (r in -radius..radius) for (q in -radius..radius) {
            if (kotlin.math.abs(q + r) > radius) continue
            indexOf[(r + radius) * span + q + radius] = qs.size
            qs.add(q)
            rs.add(r)
        }
        count = qs.size
        cellQ = qs.toIntArray()
        cellR = rs.toIntArray()
        color = IntArray(count) { -1 }
        value = IntArray(count)
        seen = IntArray(count)
        queue = IntArray(count)
        neighbors = Array(count) { i ->
            val list = ArrayList<Int>(6)
            for (d in 0 until 6) {
                val j = at(cellQ[i] + DQ[d], cellR[i] + DR[d])
                if (j >= 0) list.add(j)
            }
            list.toIntArray()
        }
    }

    fun at(q: Int, r: Int): Int {
        if (q < -radius || q > radius || r < -radius || r > radius) return -1
        return indexOf[(r + radius) * span + q + radius]
    }

    /** True when cell [k] was marked by the latest [mergeGain] call (the cells it would absorb). */
    fun marked(k: Int): Boolean = seen[k] == stamp

    fun save(kv: com.vislupus.pocketarcade.engine.Kv) {
        kv.put("color", color).put("value", value).put("gauge", gauge).put("level", level).put("merges", merges).put("score", score)
        for (i in hand.indices) {
            val p = hand[i] ?: continue
            kv.put("hand$i", intArrayOf(p.shape) + p.colors)
        }
    }

    fun load(kv: com.vislupus.pocketarcade.engine.Kv): Boolean {
        val c = kv.ints("color") ?: return false
        val v = kv.ints("value") ?: return false
        val g = kv.ints("gauge") ?: return false
        val l = kv.ints("level") ?: return false
        val m = kv.ints("merges") ?: return false
        if (c.size != count || v.size != count || g.size != 3 || l.size != 3 || m.size != 3) return false
        if (c.any { it !in -1..2 } || v.any { it < 0 } || l.any { it < 0 } || m.any { it !in 0..AppConfig.Hex.MAX_MERGE_PANELS }) return false
        for (i in hand.indices) {
            val h = kv.ints("hand$i") ?: return false
            if (h.isEmpty() || h[0] !in HexPiece.SHAPES.indices || h.size - 1 != HexPiece.SHAPES[h[0]].size / 2) return false
            if (h.drop(1).any { it !in 0..2 }) return false
            hand[i] = HexPiece(h[0], h.copyOfRange(1, h.size))
        }
        c.copyInto(color)
        v.copyInto(value)
        g.copyInto(gauge)
        l.copyInto(level)
        m.copyInto(merges)
        score = kv.long("score").coerceAtLeast(0)
        return !isOver()
    }

    fun start() {
        color.fill(-1)
        value.fill(0)
        gauge.fill(0)
        level.fill(0)
        merges.fill(0)
        score = 0
        for (i in hand.indices) hand[i] = HexPiece.random(rng)
    }

    /** Points needed to fill the gauge of element [c] at its current level (grows geometrically). */
    fun gaugeNeed(c: Int): Int {
        var need = AppConfig.Hex.GAUGE_BASE.toFloat()
        for (i in 0 until level[c].coerceAtMost(40)) need *= AppConfig.Hex.GAUGE_GROWTH
        return need.toInt()
    }

    fun emptyCount(): Int {
        var n = 0
        for (c in color) if (c < 0) n++
        return n
    }

    fun fits(p: HexPiece, q: Int, r: Int): Boolean {
        for (i in 0 until p.size) {
            val j = at(q + p.dq(i), r + p.dr(i))
            if (j < 0 || color[j] >= 0) return false
        }
        return true
    }

    fun fitsAnywhere(p: HexPiece): Boolean {
        for (i in 0 until count) if (fits(p, cellQ[i], cellR[i])) return true
        return false
    }

    /** Sum of values of the same-color group containing [start]; marks it with the current stamp. */
    private fun groupValue(start: Int): Int {
        val c = color[start]
        var head = 0
        var tail = 0
        var sum = 0
        queue[tail++] = start
        seen[start] = stamp
        while (head < tail) {
            val i = queue[head++]
            sum += value[i]
            for (j in neighbors[i]) {
                if (seen[j] != stamp && color[j] == c) {
                    seen[j] = stamp
                    queue[tail++] = j
                }
            }
        }
        return sum
    }

    /** Points a placement would earn, without changing the board. Used by scoring and the advisor. */
    fun evaluatePlacement(p: HexPiece, q: Int, r: Int, perColor: IntArray? = null): Long {
        val placed = IntArray(p.size)
        for (i in 0 until p.size) {
            val j = at(q + p.dq(i), r + p.dr(i))
            placed[i] = j
            color[j] = p.colors[i]
            value[j] = 1
        }
        stamp++
        var points = 0L
        var mask = 0
        perColor?.fill(0)
        for (j in placed) {
            if (seen[j] == stamp) continue
            val sum = groupValue(j)
            if (sum >= AppConfig.Hex.LINK_MIN_VALUE) {
                points += sum
                mask = mask or (1 shl color[j])
                if (perColor != null) perColor[color[j]] += sum
            }
        }
        for (j in placed) {
            color[j] = -1
            value[j] = 0
        }
        val linked = Integer.bitCount(mask)
        return points * multiplier(linked) + (linked.toLong() shl 40)
    }

    private fun multiplier(colorsLinked: Int): Int = when (colorsLinked) {
        2 -> 2
        3 -> 4
        else -> 1
    }

    /** Places hand piece [slot] with its origin on (q, r). Returns null when it does not fit. */
    fun place(slot: Int, q: Int, r: Int): HexResult? {
        val p = hand[slot] ?: return null
        if (!fits(p, q, r)) return null
        val per = IntArray(3)
        val packed = evaluatePlacement(p, q, r, per)
        val linked = (packed shr 40).toInt()
        val points = packed and 0xFFFFFFFFFFL
        for (i in 0 until p.size) {
            val j = at(q + p.dq(i), r + p.dr(i))
            color[j] = p.colors[i]
            value[j] = 1
        }
        score += points
        var leveled = 0
        for (c in 0 until 3) {
            gauge[c] += per[c]
            while (gauge[c] >= gaugeNeed(c)) {
                gauge[c] -= gaugeNeed(c)
                level[c]++
                if (merges[c] < AppConfig.Hex.MAX_MERGE_PANELS) merges[c]++
                leveled++
            }
        }
        hand[slot] = HexPiece.random(rng)
        return HexResult(points, linked, multiplier(linked), leveled)
    }

    /** Cells that a merge panel of color [c] on empty cell [cell] would absorb (0 = not allowed). */
    fun mergeGain(c: Int, cell: Int): Int {
        if (color[cell] >= 0) return 0
        stamp++
        for (j in neighbors[cell]) if (color[j] == c && seen[j] != stamp) groupValue(j)
        var n = 0
        for (k in 0 until count) if (seen[k] == stamp) n++
        return n
    }

    /** Uses a merge panel. Returns the value of the new numbered panel, or 0 when not allowed. */
    fun merge(c: Int, cell: Int): Int {
        if (merges[c] <= 0 || mergeGain(c, cell) == 0) return 0
        // mergeGain left the absorbed cells marked with the current stamp.
        var sum = 1
        for (k in 0 until count) {
            if (seen[k] == stamp) {
                sum += value[k]
                color[k] = -1
                value[k] = 0
            }
        }
        color[cell] = c
        value[cell] = sum
        merges[c]--
        score += sum
        return sum
    }

    fun canMergeAnywhere(): Boolean {
        for (c in 0 until 3) {
            if (merges[c] <= 0) continue
            for (i in 0 until count) if (mergeGain(c, i) > 0) return true
        }
        return false
    }

    fun isOver(): Boolean {
        for (p in hand) if (p != null && fitsAnywhere(p)) return false
        return !canMergeAnywhere()
    }

    companion object {
        val DQ = intArrayOf(1, 0, -1, -1, 0, 1)
        val DR = intArrayOf(0, 1, 1, 0, -1, -1)
    }
}
