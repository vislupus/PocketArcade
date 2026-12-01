package com.vislupus.pocketarcade.games.xonix

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.floor
import kotlin.random.Random

/**
 * Territory-claiming arcade rules. The player walks on land, cuts through the sea leaving a
 * trail, and every sea area without a ball becomes land when the trail reaches land again.
 * Sea balls bounce diagonally; land hunters chase the player along the shortest land route.
 */
class XonixField(private val rng: Random) {
    val cols = AppConfig.Xonix.COLS

    /** Rows follow the shape of the screen; set with [setRows] before a level starts. */
    var rows = AppConfig.Xonix.ROWS
        private set
    val cells = ByteArray(cols * AppConfig.Xonix.MAX_ROWS)

    var px = 0
        private set
    var py = 0
        private set
    var dx = 0
        private set
    var dy = 0
        private set
    var moveT = 0f
        private set
    var inSea = false
        private set
    private var wantDx = 0
    private var wantDy = 0
    private var hasWant = false
    private var trailStart = 0

    var ballCount = 0
        private set
    val bx = FloatArray(MAX_BALLS)
    val by = FloatArray(MAX_BALLS)
    private val bvx = FloatArray(MAX_BALLS)
    private val bvy = FloatArray(MAX_BALLS)

    var hunterCount = 0
        private set
    val hx = IntArray(MAX_HUNTERS)
    val hy = IntArray(MAX_HUNTERS)
    val hnx = IntArray(MAX_HUNTERS)
    val hny = IntArray(MAX_HUNTERS)
    val ht = FloatArray(MAX_HUNTERS)
    private var hunterSpeed = 0f
    private val dist = IntArray(cols * AppConfig.Xonix.MAX_ROWS)
    private val queue = IntArray(cols * AppConfig.Xonix.MAX_ROWS)
    private var pathTimer = 0f

    var level = 1
        private set
    var lives = 0
        private set
    var score = 0L
        private set
    var difficulty = 1
    var safeTime = 0f
        private set
    private var interior = 1
    private var claimed = 0

    val percent: Int get() = claimed * 100 / interior

    /** Takes effect at the next [startLevel]. */
    fun setRows(r: Int) {
        rows = r.coerceIn(AppConfig.Xonix.MIN_ROWS, AppConfig.Xonix.MAX_ROWS)
    }

    fun newGame(diff: Int) {
        difficulty = diff
        score = 0
        lives = AppConfig.Xonix.LIVES
        startLevel(1)
    }

    fun resume(diff: Int, lvl: Int, sc: Long, lv: Int) {
        difficulty = diff
        score = sc
        lives = lv.coerceIn(1, 9)
        startLevel(lvl.coerceAtLeast(1))
    }

    fun startLevel(lvl: Int) {
        level = lvl
        val border = AppConfig.Xonix.BORDER
        for (r in 0 until rows) for (c in 0 until cols) {
            cells[r * cols + c] = if (r < border || r >= rows - border || c < border || c >= cols - border) LAND else SEA
        }
        interior = (cols - border * 2) * (rows - border * 2)
        claimed = 0
        val speedMul = floatArrayOf(0.85f, 1f, 1.15f)[difficulty]
        val speed = ((AppConfig.Xonix.BALL_SPEED + AppConfig.Xonix.BALL_SPEED_PER_LEVEL * (level - 1)) * speedMul).coerceAtMost(AppConfig.Xonix.BALL_SPEED_MAX)
        ballCount = (difficulty + level).coerceIn(1, MAX_BALLS)
        for (i in 0 until ballCount) {
            bx[i] = border + 2 + rng.nextFloat() * (cols - border * 2 - 4)
            by[i] = border + 4 + rng.nextFloat() * (rows - border * 2 - 8)
            val v = speed * 0.7071f
            bvx[i] = if (rng.nextBoolean()) v else -v
            bvy[i] = if (rng.nextBoolean()) v else -v
        }
        hunterCount = when (difficulty) {
            0 -> if (level >= 4) 1 else 0
            1 -> if (level >= 6) 2 else if (level >= 2) 1 else 0
            else -> if (level >= 8) 3 else if (level >= 4) 2 else 1
        }.coerceAtMost(MAX_HUNTERS)
        hunterSpeed = AppConfig.Xonix.PLAYER_SPEED * floatArrayOf(0.5f, 0.6f, 0.7f)[difficulty]
        resetActors()
    }

    private fun resetActors() {
        px = cols / 2
        py = 0
        dx = 0
        dy = 0
        moveT = 0f
        inSea = false
        hasWant = false
        safeTime = AppConfig.Xonix.SAFE_SECONDS
        for (i in 0 until hunterCount) {
            hx[i] = if (i % 2 == 0) 0 else cols - 1
            hy[i] = rows - 1 - (i / 2)
            hnx[i] = hx[i]
            hny[i] = hy[i]
            ht[i] = 0f
        }
        pathTimer = 0f
    }

    /** Requests a direction; it is applied at the next cell boundary. (0, 0) stops on land. */
    fun steer(sx: Int, sy: Int) {
        wantDx = sx
        wantDy = sy
        hasWant = true
    }

    private fun applyWant() {
        if (!hasWant) return
        if (wantDx == 0 && wantDy == 0) {
            if (!inSea) {
                dx = 0
                dy = 0
            }
        } else if (!(inSea && wantDx == -dx && wantDy == -dy)) {
            dx = wantDx
            dy = wantDy
        }
        hasWant = false
    }

    /** Advances the simulation. Returns a bit mask of [EV_DIED], [EV_CLAIMED], [EV_LEVEL], [EV_OVER]. */
    fun step(dt: Float): Int {
        var events = 0
        if (safeTime > 0f) safeTime -= dt
        // Player.
        if (dx == 0 && dy == 0) applyWant()
        if (dx != 0 || dy != 0) {
            if (px + dx !in 0 until cols || py + dy !in 0 until rows) {
                dx = 0
                dy = 0
                moveT = 0f
            } else {
                moveT += AppConfig.Xonix.PLAYER_SPEED * dt
                while (moveT >= 1f && (dx != 0 || dy != 0)) {
                    moveT -= 1f
                    px += dx
                    py += dy
                    val i = py * cols + px
                    when (cells[i]) {
                        SEA -> {
                            if (!inSea) {
                                inSea = true
                                trailStart = (py - dy) * cols + (px - dx)
                            }
                            cells[i] = TRAIL
                        }
                        LAND -> if (inSea) {
                            inSea = false
                            val gained = claim()
                            score += gained.toLong() * level
                            events = events or EV_CLAIMED
                            dx = 0
                            dy = 0
                            hasWant = false
                        }
                        else -> events = events or EV_DIED
                    }
                    applyWant()
                    if (px + dx !in 0 until cols || py + dy !in 0 until rows) {
                        dx = 0
                        dy = 0
                    }
                }
                if (dx == 0 && dy == 0) moveT = 0f
            }
        }
        // Sea balls, in small sub-steps so fast balls cannot tunnel through thin land.
        var remaining = dt
        while (remaining > 0f) {
            val h = minOf(remaining, 0.02f)
            remaining -= h
            for (b in 0 until ballCount) {
                val nx = bx[b] + bvx[b] * h
                val cx = cellAt(nx, by[b])
                if (cx == LAND) bvx[b] = -bvx[b] else {
                    bx[b] = nx
                    if (cx == TRAIL) events = events or EV_DIED
                }
                val ny = by[b] + bvy[b] * h
                val cy = cellAt(bx[b], ny)
                if (cy == LAND) bvy[b] = -bvy[b] else {
                    by[b] = ny
                    if (cy == TRAIL) events = events or EV_DIED
                }
            }
        }
        // Land hunters.
        if (hunterCount > 0) {
            pathTimer -= dt
            if (pathTimer <= 0f) {
                pathTimer = AppConfig.Xonix.HUNTER_REPATH_SECONDS
                buildDistances(if (inSea) trailStart else py * cols + px)
            }
            for (k in 0 until hunterCount) {
                if (hnx[k] == hx[k] && hny[k] == hy[k]) chooseHunterStep(k)
                if (hnx[k] != hx[k] || hny[k] != hy[k]) {
                    ht[k] += hunterSpeed * dt
                    if (ht[k] >= 1f) {
                        ht[k] = 0f
                        hx[k] = hnx[k]
                        hy[k] = hny[k]
                    }
                }
                if (!inSea && safeTime <= 0f && hx[k] == px && hy[k] == py) events = events or EV_DIED
            }
        }
        if (events and EV_DIED != 0) {
            if (safeTime > 0f) {
                events = events and EV_DIED.inv()
            } else {
                loseLife()
                if (lives <= 0) events = events or EV_OVER
            }
        }
        if (events and EV_CLAIMED != 0 && percent >= AppConfig.Xonix.TARGET_PERCENT) events = events or EV_LEVEL
        return events
    }

    private fun cellAt(x: Float, y: Float): Byte {
        val c = floor(x).toInt()
        val r = floor(y).toInt()
        if (c < 0 || c >= cols || r < 0 || r >= rows) return LAND
        return cells[r * cols + c]
    }

    private fun loseLife() {
        lives--
        for (i in 0 until cols * rows) if (cells[i] == TRAIL) cells[i] = SEA
        resetActors()
    }

    /** Turns the trail and every ball-free sea region into land. Returns the number of new land cells. */
    private fun claim(): Int {
        var gained = 0
        for (i in 0 until cols * rows) if (cells[i] == TRAIL) {
            cells[i] = LAND
            gained++
        }
        // Flood from each ball; reached sea is temporarily marked.
        var tail: Int
        for (b in 0 until ballCount) {
            val start = floor(by[b]).toInt().coerceIn(0, rows - 1) * cols + floor(bx[b]).toInt().coerceIn(0, cols - 1)
            if (cells[start] != SEA) continue
            var head = 0
            tail = 0
            queue[tail++] = start
            cells[start] = MARK
            while (head < tail) {
                val i = queue[head++]
                val c = i % cols
                if (c > 0 && cells[i - 1] == SEA) { cells[i - 1] = MARK; queue[tail++] = i - 1 }
                if (c < cols - 1 && cells[i + 1] == SEA) { cells[i + 1] = MARK; queue[tail++] = i + 1 }
                if (i >= cols && cells[i - cols] == SEA) { cells[i - cols] = MARK; queue[tail++] = i - cols }
                if (i < cols * rows - cols && cells[i + cols] == SEA) { cells[i + cols] = MARK; queue[tail++] = i + cols }
            }
        }
        for (i in 0 until cols * rows) {
            if (cells[i] == SEA) {
                cells[i] = LAND
                gained++
            } else if (cells[i] == MARK) {
                cells[i] = SEA
            }
        }
        claimed += gained
        return gained
    }

    private fun buildDistances(target: Int) {
        dist.fill(Int.MAX_VALUE)
        if (cells[target] != LAND) return
        var head = 0
        var tail = 0
        queue[tail++] = target
        dist[target] = 0
        while (head < tail) {
            val i = queue[head++]
            val d = dist[i] + 1
            val c = i % cols
            if (c > 0 && cells[i - 1] == LAND && dist[i - 1] > d) { dist[i - 1] = d; queue[tail++] = i - 1 }
            if (c < cols - 1 && cells[i + 1] == LAND && dist[i + 1] > d) { dist[i + 1] = d; queue[tail++] = i + 1 }
            if (i >= cols && cells[i - cols] == LAND && dist[i - cols] > d) { dist[i - cols] = d; queue[tail++] = i - cols }
            if (i < cols * rows - cols && cells[i + cols] == LAND && dist[i + cols] > d) { dist[i + cols] = d; queue[tail++] = i + cols }
        }
    }

    private fun chooseHunterStep(k: Int) {
        val i = hy[k] * cols + hx[k]
        var best = dist[i]
        var bx2 = hx[k]
        var by2 = hy[k]
        // Hunters do not stack: a cell another hunter is heading to is skipped.
        for (d in 0 until 4) {
            val nx = hx[k] + DX[d]
            val ny = hy[k] + DY[d]
            if (nx !in 0 until cols || ny !in 0 until rows) continue
            val j = ny * cols + nx
            if (cells[j] != LAND || dist[j] >= best) continue
            var taken = false
            for (o in 0 until hunterCount) if (o != k && hnx[o] == nx && hny[o] == ny) taken = true
            if (taken) continue
            best = dist[j]
            bx2 = nx
            by2 = ny
        }
        hnx[k] = bx2
        hny[k] = by2
    }

    companion object {
        const val SEA: Byte = 0
        const val LAND: Byte = 1
        const val TRAIL: Byte = 2
        private const val MARK: Byte = 3
        const val MAX_BALLS = 10
        const val MAX_HUNTERS = 3
        const val EV_DIED = 1
        const val EV_CLAIMED = 2
        const val EV_LEVEL = 4
        const val EV_OVER = 8
        private val DX = intArrayOf(1, 0, -1, 0)
        private val DY = intArrayOf(0, 1, 0, -1)
    }
}
