package com.vislupus.pocketarcade.games.slice

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Arena-slicing rules. The arena is one or more simple polygons with creatures bouncing inside.
 * A cut is a straight blade that crosses the whole arena; every piece left without a creature
 * falls away. Shrink the arena to the goal share of its original area before the cuts run out.
 * The blade takes a moment to swing: a creature touching it on the way costs a life.
 * Polygons are flat arrays [x0, y0, x1, y1, ...] in field units ([width] x [height]).
 */
class SliceWorld(private val rng: Random) {
    var width = 100f
        private set
    var height = 150f
        private set

    val polys = ArrayList<FloatArray>()

    /** Pieces removed by the latest cut; the screen takes them for the falling animation. */
    val fallen = ArrayList<FloatArray>()
    private var startArea = 1f

    var count = 0
        private set
    val mx = FloatArray(MAX_CREATURES)
    val my = FloatArray(MAX_CREATURES)
    private val mvx = FloatArray(MAX_CREATURES)
    private val mvy = FloatArray(MAX_CREATURES)
    val radius: Float get() = AppConfig.Slice.CREATURE_RADIUS
    private var speed = 20f
    private var splitTimer = 0f
    private var splits = false

    var level = 1
        private set
    var lives = 3
        private set
    var cuts = 0
        private set
    var goal = 20
        private set
    var score = 0L
        private set
    var difficulty = 1
    var shapeName = 0
        private set

    var bladeActive = false
        private set
    var bladeT = 0f
        private set
    val blade = FloatArray(4)

    fun setSize(w: Float, h: Float) {
        width = w
        height = h
    }

    fun newGame(diff: Int) {
        difficulty = diff
        lives = AppConfig.Slice.LIVES
        score = 0
        startLevel(1)
    }

    fun resume(diff: Int, lvl: Int, sc: Long, lv: Int) {
        difficulty = diff
        lives = lv.coerceIn(1, 9)
        score = sc
        startLevel(lvl.coerceAtLeast(1))
    }

    fun percent(): Float {
        var a = 0f
        for (p in polys) a += area(p)
        return a / startArea * 100f
    }

    // ---- Level generation ----------------------------------------------------------------

    fun startLevel(lvl: Int) {
        level = lvl
        polys.clear()
        fallen.clear()
        bladeActive = false
        val kinds = min(SHAPES, 2 + lvl)
        shapeName = if (lvl == 1) 0 else rng.nextInt(kinds)
        val poly = makeShape(shapeName)
        polys.add(poly)
        startArea = area(poly)
        goal = (AppConfig.Slice.START_GOAL_PERCENT - lvl).coerceAtLeast(AppConfig.Slice.MIN_GOAL_PERCENT)
        cuts = AppConfig.Slice.START_CUTS + min(lvl, 6) + intArrayOf(2, 0, -1)[difficulty]
        speed = (AppConfig.Slice.CREATURE_SPEED + lvl * AppConfig.Slice.CREATURE_SPEED_PER_LEVEL) * floatArrayOf(0.8f, 1f, 1.2f)[difficulty]
        splits = lvl >= AppConfig.Slice.SPLIT_FROM_LEVEL[difficulty]
        splitTimer = AppConfig.Slice.SPLIT_SECONDS
        count = 0
        val want = min(1 + lvl / 3 + (if (difficulty == 2) 1 else 0), 5)
        var guard = 0
        while (count < want && guard++ < 4000) {
            val x = rng.nextFloat() * width
            val y = rng.nextFloat() * height
            if (!inside(poly, x, y) || edgeDistance(poly, x, y) < radius * 2.2f) continue
            spawn(x, y)
        }
        if (count == 0) spawn(width / 2f, height / 2f)
    }

    private fun spawn(x: Float, y: Float) {
        if (count >= MAX_CREATURES) return
        val a = rng.nextFloat() * 6.2832f
        mx[count] = x
        my[count] = y
        mvx[count] = cos(a) * speed
        mvy[count] = sin(a) * speed
        count++
    }

    private fun makeShape(kind: Int): FloatArray {
        val m = 4f
        val cx = width / 2f
        val cy = height / 2f
        val rx = width / 2f - m
        val ry = height / 2f - m
        fun radial(n: Int, f: (Int) -> Float, phase: Float): FloatArray {
            val p = FloatArray(n * 2)
            for (i in 0 until n) {
                val a = phase + 2f * PI.toFloat() * i / n
                val k = f(i)
                p[i * 2] = cx + cos(a) * rx * k
                p[i * 2 + 1] = cy + sin(a) * ry * k
            }
            return p
        }
        fun box(vararg u: Float): FloatArray {
            // Coordinates given in 0..1 of the usable box.
            val p = FloatArray(u.size)
            for (i in u.indices step 2) {
                p[i] = m + u[i] * (width - 2 * m)
                p[i + 1] = m + u[i + 1] * (height - 2 * m)
            }
            return p
        }
        return when (kind) {
            0 -> box(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
            1 -> radial(6, { 1f }, PI.toFloat() / 6f)
            2 -> radial(10, { if (it % 2 == 0) 1f else 0.5f }, -PI.toFloat() / 2f)
            3 -> box(0f, 0f, 1f, 0f, 1f, 1f, 0.78f, 1f, 0.78f, 0.35f, 0.6f, 0.35f, 0.6f, 1f, 0.4f, 1f, 0.4f, 0.35f, 0.22f, 0.35f, 0.22f, 1f, 0f, 1f)
            4 -> box(0.3f, 0f, 0.7f, 0f, 0.7f, 0.3f, 1f, 0.3f, 1f, 0.7f, 0.7f, 0.7f, 0.7f, 1f, 0.3f, 1f, 0.3f, 0.7f, 0f, 0.7f, 0f, 0.3f, 0.3f, 0.3f)
            5 -> {
                val n = 12
                val k = FloatArray(n) { 0.62f + rng.nextFloat() * 0.38f }
                radial(n, { k[it] }, rng.nextFloat())
            }
            6 -> box(0f, 0f, 1f, 0f, 1f, 0.4f, 0.45f, 0.4f, 0.45f, 1f, 0f, 1f)
            7 -> radial(16, { if (it % 2 == 0) 1f else 0.68f }, 0f)
            8 -> box(0f, 0f, 1f, 0f, 1f, 0.28f, 0.65f, 0.28f, 0.65f, 1f, 0.35f, 1f, 0.35f, 0.28f, 0f, 0.28f)
            else -> radial(3 + rng.nextInt(6), { 1f }, rng.nextFloat() * 6f)
        }
    }

    // ---- Geometry ------------------------------------------------------------------------

    fun area(p: FloatArray): Float {
        var s = 0f
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            s += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1]
        }
        return abs(s) / 2f
    }

    fun inside(p: FloatArray, x: Float, y: Float): Boolean {
        var odd = false
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            val yi = p[i * 2 + 1]
            val yj = p[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (p[j * 2] - p[i * 2]) * (y - yi) / (yj - yi) + p[i * 2]) odd = !odd
        }
        return odd
    }

    private var nearX = 0f
    private var nearY = 0f

    /** Distance from a point to a segment; the closest point is left in [nearX]/[nearY]. */
    private fun segDistance(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0f, 1f)
        nearX = ax + dx * t
        nearY = ay + dy * t
        val ex = x - nearX
        val ey = y - nearY
        return sqrt(ex * ex + ey * ey)
    }

    private fun edgeDistance(p: FloatArray, x: Float, y: Float): Float {
        var best = Float.MAX_VALUE
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            best = min(best, segDistance(x, y, p[i * 2], p[i * 2 + 1], p[j * 2], p[j * 2 + 1]))
        }
        return best
    }

    /**
     * Splits a simple polygon along the line n . p = c (unit normal nx, ny).
     * Crossing points are sorted along the line and paired; walking the outline and jumping
     * across each pair yields the pieces. Works for concave shapes, which can fall into many parts.
     */
    fun split(p: FloatArray, nx: Float, ny: Float, c: Float): List<FloatArray> {
        val n = p.size / 2
        val d = FloatArray(n)
        var pos = 0
        var neg = 0
        for (i in 0 until n) {
            var v = p[i * 2] * nx + p[i * 2 + 1] * ny - c
            if (v == 0f) v = 1e-4f
            d[i] = v
            if (v > 0f) pos++ else neg++
        }
        if (pos == 0 || neg == 0) return listOf(p)
        // Node list: original vertices plus one node per crossing.
        val px = ArrayList<Float>()
        val py = ArrayList<Float>()
        val along = ArrayList<Float>()
        val cross = ArrayList<Boolean>()
        for (i in 0 until n) {
            val j = (i + 1) % n
            px.add(p[i * 2]); py.add(p[i * 2 + 1]); along.add(0f); cross.add(false)
            if (d[i] * d[j] < 0f) {
                val t = d[i] / (d[i] - d[j])
                val x = p[i * 2] + t * (p[j * 2] - p[i * 2])
                val y = p[i * 2 + 1] + t * (p[j * 2 + 1] - p[i * 2 + 1])
                px.add(x); py.add(y); along.add(x * ny - y * nx); cross.add(true)
            }
        }
        val m = px.size
        val crossing = (0 until m).filter { cross[it] }.sortedBy { along[it] }
        val mate = IntArray(m) { -1 }
        var k = 0
        while (k + 1 < crossing.size) {
            mate[crossing[k]] = crossing[k + 1]
            mate[crossing[k + 1]] = crossing[k]
            k += 2
        }
        val visited = BooleanArray(m)
        val out = ArrayList<FloatArray>()
        for (start in 0 until m) {
            if (cross[start] || visited[start]) continue
            val pts = ArrayList<Float>()
            var i = start
            var guard = 0
            do {
                visited[i] = true
                pts.add(px[i]); pts.add(py[i])
                if (cross[i] && mate[i] >= 0) {
                    i = mate[i]
                    pts.add(px[i]); pts.add(py[i])
                }
                i = (i + 1) % m
            } while (i != start && guard++ < m * 4)
            if (pts.size >= 6) out.add(pts.toFloatArray())
        }
        return out
    }

    private fun hasCreature(p: FloatArray): Boolean {
        for (i in 0 until count) if (inside(p, mx[i], my[i])) return true
        return false
    }

    /**
     * Where the infinite line through two points enters and leaves the arena.
     * Fills [out] with x1, y1, x2, y2 and returns false when the line misses the arena.
     */
    fun bladeEnds(x1: Float, y1: Float, x2: Float, y2: Float, out: FloatArray): Boolean {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = sqrt(dx * dx + dy * dy)
        if (len < 0.5f) return false
        val ux = dx / len
        val uy = dy / len
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (p in polys) {
            val n = p.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ex = p[j * 2] - p[i * 2]
                val ey = p[j * 2 + 1] - p[i * 2 + 1]
                val den = ux * ey - uy * ex
                if (abs(den) < 1e-6f) continue
                val t = ((p[i * 2] - x1) * ey - (p[i * 2 + 1] - y1) * ex) / den
                val s = ((p[i * 2] - x1) * uy - (p[i * 2 + 1] - y1) * ux) / den
                if (s in 0f..1f) {
                    lo = min(lo, t)
                    hi = max(hi, t)
                }
            }
        }
        if (lo >= hi) return false
        out[0] = x1 + ux * lo
        out[1] = y1 + uy * lo
        out[2] = x1 + ux * hi
        out[3] = y1 + uy * hi
        return true
    }

    /** Pieces that the given cut would drop, without changing anything (for the aiming preview). */
    fun preview(x1: Float, y1: Float, x2: Float, y2: Float, out: ArrayList<FloatArray>) {
        out.clear()
        val dx = x2 - x1
        val dy = y2 - y1
        val len = sqrt(dx * dx + dy * dy)
        if (len < 0.5f) return
        val nx = -dy / len
        val ny = dx / len
        val c = x1 * nx + y1 * ny
        for (p in polys) for (piece in split(p, nx, ny, c)) if (!hasCreature(piece)) out.add(piece)
    }

    fun startCut(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        if (bladeActive || cuts <= 0 || !bladeEnds(x1, y1, x2, y2, blade)) return false
        bladeActive = true
        bladeT = 0f
        return true
    }

    // ---- Simulation ----------------------------------------------------------------------

    /** Advances time. Returns a bit mask of the EV_ constants. */
    fun step(dt: Float): Int {
        var ev = 0
        moveCreatures(dt)
        if (splits && !bladeActive) {
            splitTimer -= dt
            if (splitTimer <= 0f) {
                splitTimer = AppConfig.Slice.SPLIT_SECONDS
                if (count < 4 + (if (difficulty == 2) 1 else 0) && count > 0) {
                    val i = rng.nextInt(count)
                    spawn(mx[i], my[i])
                    ev = ev or EV_SPLIT
                }
            }
        }
        if (!bladeActive) return ev
        bladeT += dt / AppConfig.Slice.BLADE_SECONDS
        val t = min(1f, bladeT)
        val tx = blade[0] + (blade[2] - blade[0]) * t
        val ty = blade[1] + (blade[3] - blade[1]) * t
        for (i in 0 until count) {
            if (segDistance(mx[i], my[i], blade[0], blade[1], tx, ty) < radius + 0.6f) {
                bladeActive = false
                cuts--
                lives--
                ev = ev or EV_HIT
                return ev or afterCut()
            }
        }
        if (bladeT < 1f) return ev
        bladeActive = false
        cuts--
        val dx = blade[2] - blade[0]
        val dy = blade[3] - blade[1]
        val len = sqrt(dx * dx + dy * dy)
        val nx = -dy / len
        val ny = dx / len
        val c = blade[0] * nx + blade[1] * ny
        val keep = ArrayList<FloatArray>()
        fallen.clear()
        for (p in polys) for (piece in split(p, nx, ny, c)) {
            if (hasCreature(piece)) keep.add(piece) else fallen.add(piece)
        }
        if (keep.isNotEmpty()) {
            polys.clear()
            polys.addAll(keep)
        } else {
            fallen.clear()
        }
        ev = ev or EV_CUT
        return ev or afterCut()
    }

    private fun afterCut(): Int {
        if (lives <= 0) return EV_OVER
        val pct = percent()
        if (pct <= goal) {
            score += ((100f - pct) * 10f).toLong() + cuts * 150L + level * 50L
            return EV_LEVEL
        }
        if (cuts <= 0) {
            lives--
            return if (lives <= 0) EV_OVER else EV_FAIL
        }
        return 0
    }

    private fun moveCreatures(dt: Float) {
        // Creatures keep apart from each other, so they tend to guard different parts of the arena.
        val spread = AppConfig.Slice.SPREAD_FORCE[difficulty]
        for (i in 0 until count) {
            if (spread > 0f) {
                for (j in 0 until count) {
                    if (i == j) continue
                    val dx = mx[i] - mx[j]
                    val dy = my[i] - my[j]
                    val d2 = dx * dx + dy * dy
                    if (d2 > 0.01f && d2 < 900f) {
                        val d = sqrt(d2)
                        mvx[i] += dx / d * spread * dt * (30f - d) / 30f
                        mvy[i] += dy / d * spread * dt * (30f - d) / 30f
                    }
                }
                val v = sqrt(mvx[i] * mvx[i] + mvy[i] * mvy[i])
                if (v > 0.01f) {
                    mvx[i] = mvx[i] / v * speed
                    mvy[i] = mvy[i] / v * speed
                }
            }
            val ox = mx[i]
            val oy = my[i]
            mx[i] += mvx[i] * dt
            my[i] += mvy[i] * dt
            for (p in polys) {
                val n = p.size / 2
                for (a in 0 until n) {
                    val b = (a + 1) % n
                    val d = segDistance(mx[i], my[i], p[a * 2], p[a * 2 + 1], p[b * 2], p[b * 2 + 1])
                    if (d < radius && d > 1e-4f) {
                        val nx = (mx[i] - nearX) / d
                        val ny = (my[i] - nearY) / d
                        val dot = mvx[i] * nx + mvy[i] * ny
                        if (dot < 0f) {
                            mvx[i] -= 2f * dot * nx
                            mvy[i] -= 2f * dot * ny
                        }
                        mx[i] = nearX + nx * radius
                        my[i] = nearY + ny * radius
                    }
                }
            }
            var ok = false
            for (p in polys) if (inside(p, mx[i], my[i])) ok = true
            if (!ok) {
                mx[i] = ox
                my[i] = oy
                mvx[i] = -mvx[i]
                mvy[i] = -mvy[i]
            }
        }
    }

    companion object {
        const val MAX_CREATURES = 8
        const val SHAPES = 10
        const val EV_HIT = 1
        const val EV_CUT = 2
        const val EV_LEVEL = 4
        const val EV_FAIL = 8
        const val EV_OVER = 16
        const val EV_SPLIT = 32
    }
}
