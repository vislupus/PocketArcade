package com.vislupus.pocketarcade.games.untangle

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Planar graph puzzle model. Vertices live in the unit square; the goal is a layout in which
 * no two edges cross. Graphs are built planar on purpose, so every puzzle is solvable.
 */
class UntangleGraph {
    var n = 0
        private set
    var x = FloatArray(0)
        private set
    var y = FloatArray(0)
        private set
    var ea = IntArray(0)
        private set
    var eb = IntArray(0)
        private set

    /** A known crossing-free layout (the one the graph was built in); empty when unknown. */
    var solX = FloatArray(0)
        private set
    var solY = FloatArray(0)
        private set

    /** Points the advisor has already put in their final place; it will not move them again. */
    private var pinned = BooleanArray(0)

    /** crossed[e] is true when edge e currently intersects another edge. */
    var crossed = BooleanArray(0)
        private set
    var crossings = 0
        private set

    fun generate(count: Int, edgesPerVertex: Float, rng: Random) {
        n = count
        // 1) Random planar layout: jittered points, far enough apart.
        val px = FloatArray(n)
        val py = FloatArray(n)
        var placed = 0
        var minDist = 0.9f / kotlin.math.sqrt(n.toFloat())
        var tries = 0
        while (placed < n) {
            val cx = rng.nextFloat()
            val cy = rng.nextFloat()
            var ok = true
            for (i in 0 until placed) {
                val dx = px[i] - cx
                val dy = py[i] - cy
                if (dx * dx + dy * dy < minDist * minDist) {
                    ok = false
                    break
                }
            }
            if (ok) {
                px[placed] = cx
                py[placed] = cy
                placed++
            } else if (++tries > 400) {
                tries = 0
                minDist *= 0.9f
            }
        }
        // 2) Greedy planar edges, shortest first, never crossing or passing through a vertex.
        val pairs = ArrayList<Long>()
        for (i in 0 until n) for (j in i + 1 until n) {
            val dx = px[i] - px[j]
            val dy = py[i] - py[j]
            val d = ((dx * dx + dy * dy) * 1_000_000f).toLong()
            pairs.add((d shl 20) or (i.toLong() shl 10) or j.toLong())
        }
        pairs.sort()
        val la = ArrayList<Int>()
        val lb = ArrayList<Int>()
        for (p in pairs) {
            val i = ((p shr 10) and 1023).toInt()
            val j = (p and 1023).toInt()
            var ok = true
            for (k in la.indices) {
                if (segmentsConflict(px, py, i, j, la[k], lb[k])) {
                    ok = false
                    break
                }
            }
            if (ok) for (v in 0 until n) {
                if (v != i && v != j && pointNearSegment(px[v], py[v], px[i], py[i], px[j], py[j], 0.02f)) {
                    ok = false
                    break
                }
            }
            if (ok) {
                la.add(i)
                lb.add(j)
            }
        }
        // 3) Thin the triangulation to the requested density, keeping every degree >= 2.
        val target = max(n, (n * edgesPerVertex).toInt())
        val deg = IntArray(n)
        for (k in la.indices) {
            deg[la[k]]++
            deg[lb[k]]++
        }
        var guard = 0
        while (la.size > target && guard++ < 4000) {
            val k = rng.nextInt(la.size)
            if (deg[la[k]] > 2 && deg[lb[k]] > 2) {
                deg[la[k]]--
                deg[lb[k]]--
                la.removeAt(k)
                lb.removeAt(k)
            }
        }
        ea = la.toIntArray()
        eb = lb.toIntArray()
        crossed = BooleanArray(ea.size)
        solX = FloatArray(n) { 0.06f + 0.88f * px[it] }
        solY = FloatArray(n) { 0.06f + 0.88f * py[it] }
        pinned = BooleanArray(n)
        // 4) Scramble onto a circle in random order until the picture is properly tangled.
        x = FloatArray(n)
        y = FloatArray(n)
        val order = IntArray(n) { it }
        var attempts = 0
        do {
            for (i in n - 1 downTo 1) {
                val j = rng.nextInt(i + 1)
                val t = order[i]
                order[i] = order[j]
                order[j] = t
            }
            for (i in 0 until n) {
                val ang = (2.0 * PI * order[i] / n).toFloat()
                x[i] = 0.5f + 0.44f * cos(ang)
                y[i] = 0.5f + 0.44f * sin(ang)
            }
            recount()
        } while (crossings < min(3, ea.size / 3) && attempts++ < 30)
    }

    fun set(nx: FloatArray, ny: FloatArray, a: IntArray, b: IntArray, sx: FloatArray?, sy: FloatArray?): Boolean {
        if (nx.size != ny.size || a.size != b.size || nx.size < 3) return false
        if (a.any { it !in nx.indices } || b.any { it !in nx.indices }) return false
        n = nx.size
        val hasSolution = sx != null && sy != null && sx.size == n && sy.size == n
        solX = if (hasSolution) sx!! else FloatArray(0)
        solY = if (hasSolution) sy!! else FloatArray(0)
        pinned = BooleanArray(n)
        x = nx
        y = ny
        ea = a
        eb = b
        crossed = BooleanArray(a.size)
        recount()
        return true
    }

    /** Moves a point. A move made by the player ([byPlayer]) releases the advisor's pin on it. */
    fun move(v: Int, nx: Float, ny: Float, byPlayer: Boolean = true) {
        x[v] = nx.coerceIn(0.02f, 0.98f)
        y[v] = ny.coerceIn(0.02f, 0.98f)
        if (byPlayer) pinned[v] = false
    }

    fun recount() {
        crossed.fill(false)
        var c = 0
        for (i in ea.indices) for (j in i + 1 until ea.size) {
            if (segmentsConflict(x, y, ea[i], eb[i], ea[j], eb[j])) {
                crossed[i] = true
                crossed[j] = true
                c++
            }
        }
        crossings = c
    }

    /** Number of crossings that involve an edge incident to [v] in the current layout. */
    fun crossingsAt(v: Int): Int {
        var c = 0
        for (i in ea.indices) {
            if (ea[i] != v && eb[i] != v) continue
            for (j in ea.indices) {
                if (j == i) continue
                if ((ea[j] == v || eb[j] == v) && j < i) continue // count pairs of own edges once
                if (segmentsConflict(x, y, ea[i], eb[i], ea[j], eb[j])) c++
            }
        }
        return c
    }

    /**
     * Advisor. First choice: the single relocation that removes the most crossings right now.
     * When no single move helps (a local dead end), it falls back to the known crossing-free
     * layout and sends the most entangled unplaced point to its final position, then leaves that
     * point alone. Repeated hints therefore always finish the puzzle.
     * Returns floatArrayOf(vertex, x, y) or null when nothing can be suggested.
     */
    fun bestMove(rng: Random): FloatArray? {
        val local = bestLocalMove(rng)
        if (local != null) return local
        if (solX.size != n) return null
        var pick = -1
        var worst = -1
        for (v in 0 until n) {
            if (pinned[v]) continue
            val dx = x[v] - solX[v]
            val dy = y[v] - solY[v]
            if (dx * dx + dy * dy < 0.0001f) continue
            val c = crossingsAt(v)
            if (c > worst) {
                worst = c
                pick = v
            }
        }
        if (pick < 0) return null
        pinned[pick] = true
        return floatArrayOf(pick.toFloat(), solX[pick], solY[pick])
    }

    private fun bestLocalMove(rng: Random): FloatArray? {
        var bestGain = 0
        var bestV = -1
        var bx = 0f
        var by = 0f
        val grid = 14
        for (v in 0 until n) {
            if (pinned[v]) continue
            val before = crossingsAt(v)
            if (before == 0) continue
            val ox = x[v]
            val oy = y[v]
            // Candidates: a coarse grid plus the centroid of the neighbours.
            var sx = 0f
            var sy = 0f
            var cnt = 0
            for (i in ea.indices) {
                val o = if (ea[i] == v) eb[i] else if (eb[i] == v) ea[i] else -1
                if (o >= 0) {
                    sx += x[o]
                    sy += y[o]
                    cnt++
                }
            }
            for (k in 0..grid * grid) {
                val cx: Float
                val cy: Float
                if (k == grid * grid) {
                    if (cnt == 0) continue
                    cx = sx / cnt
                    cy = sy / cnt
                } else {
                    cx = 0.06f + 0.88f * ((k % grid) + rng.nextFloat() * 0.6f + 0.2f) / grid
                    cy = 0.06f + 0.88f * ((k / grid) + rng.nextFloat() * 0.6f + 0.2f) / grid
                }
                if (tooClose(v, cx, cy)) continue
                x[v] = cx
                y[v] = cy
                val gain = before - crossingsAt(v)
                if (gain > bestGain) {
                    bestGain = gain
                    bestV = v
                    bx = cx
                    by = cy
                }
            }
            x[v] = ox
            y[v] = oy
        }
        return if (bestV < 0) null else floatArrayOf(bestV.toFloat(), bx, by)
    }

    private fun tooClose(v: Int, cx: Float, cy: Float): Boolean {
        for (i in 0 until n) {
            if (i == v) continue
            val dx = x[i] - cx
            val dy = y[i] - cy
            if (dx * dx + dy * dy < 0.05f * 0.05f) return true
        }
        return false
    }

    companion object {
        private fun orient(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float): Int {
            val v = (bx - ax).toDouble() * (cy - ay) - (by - ay).toDouble() * (cx - ax)
            return if (v > 1e-9) 1 else if (v < -1e-9) -1 else 0
        }

        private fun onSegment(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Boolean =
            px >= min(ax, bx) - 1e-6f && px <= max(ax, bx) + 1e-6f && py >= min(ay, by) - 1e-6f && py <= max(ay, by) + 1e-6f

        /** True when edges (a,b) and (c,d) cross, or overlap along a line. Shared endpoints alone are fine. */
        fun segmentsConflict(x: FloatArray, y: FloatArray, a: Int, b: Int, c: Int, d: Int): Boolean {
            val shareA = a == c || a == d
            val shareB = b == c || b == d
            if (shareA && shareB) return false
            if (shareA || shareB) {
                // Two edges from one vertex conflict only when one lies on top of the other.
                val s = if (shareA) a else b
                val p = if (shareA) b else a
                val q = if (c == s) d else c
                if (orient(x[s], y[s], x[p], y[p], x[q], y[q]) != 0) return false
                val dot = (x[p] - x[s]) * (x[q] - x[s]) + (y[p] - y[s]) * (y[q] - y[s])
                return dot > 0f
            }
            val o1 = orient(x[a], y[a], x[b], y[b], x[c], y[c])
            val o2 = orient(x[a], y[a], x[b], y[b], x[d], y[d])
            val o3 = orient(x[c], y[c], x[d], y[d], x[a], y[a])
            val o4 = orient(x[c], y[c], x[d], y[d], x[b], y[b])
            if (o1 != o2 && o3 != o4) return true
            if (o1 == 0 && onSegment(x[a], y[a], x[b], y[b], x[c], y[c])) return true
            if (o2 == 0 && onSegment(x[a], y[a], x[b], y[b], x[d], y[d])) return true
            if (o3 == 0 && onSegment(x[c], y[c], x[d], y[d], x[a], y[a])) return true
            if (o4 == 0 && onSegment(x[c], y[c], x[d], y[d], x[b], y[b])) return true
            return false
        }

        fun pointNearSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float, tol: Float): Boolean {
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            if (len2 == 0f) return false
            val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
            val qx = ax + dx * t - px
            val qy = ay + dy * t - py
            return qx * qx + qy * qy < tol * tol
        }
    }
}
