package com.vislupus.pocketarcade.games.chomp

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.abs
import kotlin.random.Random

/**
 * Maze chase. The player eats every pellet of a generated maze while four chasers hunt it, each
 * in its own way. A power pellet turns the chasers pale for a while and they can be eaten.
 *
 * Mazes are made on a lattice of junctions three tiles apart: every junction starts connected to
 * its four neighbours, then corridors are removed at random (mirrored, so the maze is symmetric)
 * as long as no junction becomes a dead end and everything stays connected. The result has walls
 * of many sizes and never a dead end. The nest in the middle is where chasers hatch.
 *
 * Positions: an actor stands on tile ([tx], [ty]) and moves [t] of the way (0..1) toward the
 * next tile in its direction. Decisions are made on arrival at a tile.
 */
class ChompWorld(private val rng: Random) {
    var cols = AppConfig.Chomp.COLS
        private set
    var rows = 27
        private set
    val wall = BooleanArray(AppConfig.Chomp.COLS * MAX_ROWS)

    /** 0 = nothing, 1 = pellet, 2 = power pellet. */
    val pellet = ByteArray(AppConfig.Chomp.COLS * MAX_ROWS)
    var pelletsLeft = 0
        private set
    var pelletsTotal = 0
        private set
    var nestX = 10
        private set
    var nestY = 10
        private set
    var tunnelRow = -1
        private set
    private var startX = 10
    private var startY = 13

    // Player.
    var ptx = 0
        private set
    var pty = 0
        private set
    var pdir = 0
        private set
    var pt = 0f
        private set
    private var want = 0

    // Chasers: tile, direction, progress, state.
    val ctx = IntArray(CHASERS)
    val cty = IntArray(CHASERS)
    val cdir = IntArray(CHASERS)
    val ct = FloatArray(CHASERS)

    /** STATE_ constants. */
    val cstate = IntArray(CHASERS)
    private val release = FloatArray(CHASERS)

    var level = 1
        private set
    var lives = 0
        private set
    var score = 0L
        private set
    var difficulty = 1

    /** Seconds of pale chasers left. */
    var fright = 0f
        private set
    private var frightChain = 0
    private var modeTimer = 0f
    private var modeIndex = 0
    var scatter = true
        private set

    /** Pause before a life starts, and the running death / level-clear animations (seconds left). */
    var ready = 0f
        private set
    var dying = 0f
        private set
    var clearing = 0f
        private set
    var over = false
        private set

    /** The bonus gem in the nest: seconds left (0 = none). */
    var bonus = 0f
        private set
    private var bonusShown = 0
    private var extraGiven = false

    /** Details of the latest events for the screen: where a chaser was eaten and for how much. */
    var lastX = 0f
        private set
    var lastY = 0f
        private set
    var lastPoints = 0
        private set

    val playerX: Float get() = ptx + DX[pdir] * pt
    val playerY: Float get() = pty + DY[pdir] * pt
    fun chaserX(i: Int): Float = ctx[i] + DX[cdir[i]] * ct[i]
    fun chaserY(i: Int): Float = cty[i] + DY[cdir[i]] * ct[i]
    val frightTotal: Float get() = frightSeconds()

    /** Takes effect at the next level. Rows are always 3k + 3, so the junction lattice fits with a wall all round. */
    fun setRows(r: Int) {
        val k = ((r - 3) / 3).coerceIn(7, (MAX_ROWS - 3) / 3)
        rows = 3 * k + 3
    }

    fun newGame(diff: Int) {
        difficulty = diff
        score = 0
        lives = AppConfig.Chomp.LIVES
        extraGiven = false
        over = false
        startLevel(1)
    }

    fun resume(diff: Int, lvl: Int, sc: Long, lv: Int) {
        difficulty = diff
        score = sc
        lives = lv.coerceIn(1, 9)
        extraGiven = sc >= AppConfig.Chomp.EXTRA_LIFE_SCORE
        over = false
        startLevel(lvl.coerceAtLeast(1))
    }

    fun startLevel(lvl: Int) {
        level = lvl
        generate()
        bonus = 0f
        bonusShown = 0
        clearing = 0f
        resetActors()
    }

    fun isOpen(x: Int, y: Int): Boolean {
        if (y < 0 || y >= rows) return false
        if (x < 0 || x >= cols) return y == tunnelRow
        return !wall[y * cols + x]
    }

    // ---- Maze ---------------------------------------------------------------------------

    private fun generate() {
        val nx = (cols - 3) / 3 + 1
        val ny = (rows - 3) / 3 + 1
        val half = nx / 2
        // h[j][i]: corridor from junction (i, j) to (i + 1, j); v[j][i]: from (i, j) to (i, j + 1).
        val h = Array(ny) { BooleanArray(nx - 1) { true } }
        val v = Array(ny - 1) { BooleanArray(nx) { true } }
        val nestJ = ny / 2
        val candidates = ArrayList<Int>()
        for (j in 0 until ny) for (i in 0 until half) candidates.add(j * 64 + i)
        for (j in 0 until ny - 1) for (i in 0..half) candidates.add(10000 + j * 64 + i)
        candidates.shuffle(rng)
        for (code in candidates) {
            if (rng.nextFloat() > AppConfig.Chomp.REMOVE_CHANCE) continue
            val vertical = code >= 10000
            val j = (code % 10000) / 64
            val i = (code % 10000) % 64
            // The nest keeps its side corridors so the chasers can always get out.
            if (!vertical && j == nestJ && (i == half - 1)) continue
            setEdge(h, v, vertical, i, j, nx, false)
            if (!valid(h, v, nx, ny)) setEdge(h, v, vertical, i, j, nx, true)
        }
        // Tiles.
        wall.fill(true, 0, cols * rows)
        for (j in 0 until ny) for (i in 0 until nx) {
            val x = 1 + i * 3
            val y = 1 + j * 3
            wall[y * cols + x] = false
            if (i < nx - 1 && h[j][i]) for (k in 1..2) wall[y * cols + x + k] = false
            if (j < ny - 1 && v[j][i]) for (k in 1..2) wall[(y + k) * cols + x] = false
        }
        // A tunnel through the side walls on one row, away from the top, bottom and nest.
        val tj = (1 + rng.nextInt(maxOf(1, ny - 3))).let { if (it == nestJ) (it + 1).coerceAtMost(ny - 2) else it }
        tunnelRow = 1 + tj * 3
        wall[tunnelRow * cols] = false
        wall[tunnelRow * cols + cols - 1] = false
        nestX = 1 + half * 3
        nestY = 1 + nestJ * 3
        startX = nestX
        startY = 1 + minOf(ny - 1, nestJ + 2) * 3
        // Pellets everywhere except around the nest; power pellets near the four corners.
        pelletsTotal = 0
        for (i in 0 until cols * rows) {
            val x = i % cols
            val y = i / cols
            val nearNest = abs(x - nestX) <= 1 && abs(y - nestY) <= 1
            pellet[i] = if (wall[i] || nearNest || (y == startY && x == startX)) 0 else 1
            if (pellet[i] > 0) pelletsTotal++
        }
        for ((i, j) in listOf(0 to 1, nx - 1 to 1, 0 to ny - 2, nx - 1 to ny - 2)) {
            val at = (1 + j * 3) * cols + 1 + i * 3
            if (pellet[at] == 0.toByte()) pelletsTotal++
            pellet[at] = 2
        }
        pelletsLeft = pelletsTotal
    }

    private fun setEdge(h: Array<BooleanArray>, v: Array<BooleanArray>, vertical: Boolean, i: Int, j: Int, nx: Int, on: Boolean) {
        if (vertical) {
            v[j][i] = on
            v[j][nx - 1 - i] = on
        } else {
            h[j][i] = on
            h[j][nx - 2 - i] = on
        }
    }

    /** Every junction keeps at least two corridors and all junctions stay reachable. */
    private fun valid(h: Array<BooleanArray>, v: Array<BooleanArray>, nx: Int, ny: Int): Boolean {
        for (j in 0 until ny) for (i in 0 until nx) {
            var d = 0
            if (i > 0 && h[j][i - 1]) d++
            if (i < nx - 1 && h[j][i]) d++
            if (j > 0 && v[j - 1][i]) d++
            if (j < ny - 1 && v[j][i]) d++
            if (d < 2) return false
        }
        val seen = BooleanArray(nx * ny)
        val queue = IntArray(nx * ny)
        var head = 0
        var tail = 0
        queue[tail++] = 0
        seen[0] = true
        while (head < tail) {
            val n = queue[head++]
            val i = n % nx
            val j = n / nx
            if (i > 0 && h[j][i - 1] && !seen[n - 1]) { seen[n - 1] = true; queue[tail++] = n - 1 }
            if (i < nx - 1 && h[j][i] && !seen[n + 1]) { seen[n + 1] = true; queue[tail++] = n + 1 }
            if (j > 0 && v[j - 1][i] && !seen[n - nx]) { seen[n - nx] = true; queue[tail++] = n - nx }
            if (j < ny - 1 && v[j][i] && !seen[n + nx]) { seen[n + nx] = true; queue[tail++] = n + nx }
        }
        return tail == nx * ny
    }

    // ---- Lives and timing ---------------------------------------------------------------

    private fun resetActors() {
        ptx = startX
        pty = startY
        pdir = 0
        pt = 0f
        want = 0
        for (i in 0 until CHASERS) {
            ctx[i] = nestX
            cty[i] = nestY
            cdir[i] = 0
            ct[i] = 0f
            cstate[i] = STATE_NEST
            release[i] = AppConfig.Chomp.RELEASE_SECONDS[i] * floatArrayOf(1.4f, 1f, 0.7f)[difficulty]
        }
        fright = 0f
        modeTimer = 0f
        modeIndex = 0
        scatter = true
        ready = AppConfig.Chomp.READY_SECONDS
        dying = 0f
    }

    private fun frightSeconds(): Float =
        (AppConfig.Chomp.FRIGHT_SECONDS[difficulty] - AppConfig.Chomp.FRIGHT_LOSS_PER_LEVEL * (level - 1)).coerceAtLeast(AppConfig.Chomp.FRIGHT_MIN)

    /** Requests a direction (1 right, 2 down, 3 left, 4 up); it is taken as soon as the way is open. */
    fun steer(dir: Int) {
        want = dir
        // Turning around is allowed at any moment.
        if (pdir != 0 && dir == OPPOSITE[pdir] && dying <= 0f) {
            ptx += DX[pdir]
            pty += DY[pdir]
            wrapPlayer()
            pt = 1f - pt
            pdir = dir
        }
    }

    // ---- Simulation ---------------------------------------------------------------------

    /** Advances the world; returns a bit mask of EV_ constants. */
    fun step(dt: Float): Int {
        if (over) return 0
        if (clearing > 0f) {
            clearing -= dt
            if (clearing <= 0f) {
                startLevel(level + 1)
                return EV_LEVEL_START
            }
            return 0
        }
        if (dying > 0f) {
            dying -= dt
            if (dying <= 0f) {
                lives--
                if (lives <= 0) {
                    over = true
                    return EV_OVER
                }
                resetActors()
                return EV_LIFE_START
            }
            return 0
        }
        if (ready > 0f) {
            ready -= dt
            return 0
        }
        var ev = 0
        // Scatter and chase take turns; every switch makes the chasers turn around.
        if (fright <= 0f) {
            modeTimer += dt
            val table = AppConfig.Chomp.MODE_SECONDS
            if (modeIndex < table.size && modeTimer >= table[modeIndex]) {
                modeTimer = 0f
                modeIndex++
                scatter = modeIndex % 2 == 0 && modeIndex < table.size
                for (i in 0 until CHASERS) if (cstate[i] == STATE_OUT) reverse(i)
            }
        } else {
            fright -= dt
            if (fright <= 0f) {
                for (i in 0 until CHASERS) if (cstate[i] == STATE_PALE) cstate[i] = STATE_OUT
            }
        }
        ev = ev or movePlayer(dt)
        for (i in 0 until CHASERS) moveChaser(i, dt)
        ev = ev or collide()
        if (bonus > 0f) {
            bonus -= dt
            if (abs(playerX - nestX) < 0.6f && abs(playerY - nestY) < 0.6f) {
                bonus = 0f
                lastPoints = AppConfig.Chomp.BONUS_POINTS * minOf(level, 8)
                addScore(lastPoints)
                lastX = nestX.toFloat()
                lastY = nestY.toFloat()
                ev = ev or EV_BONUS
            }
        }
        if (!extraGiven && score >= AppConfig.Chomp.EXTRA_LIFE_SCORE) {
            extraGiven = true
            lives++
            ev = ev or EV_EXTRA
        }
        if (pelletsLeft == 0 && dying <= 0f) {
            clearing = AppConfig.Chomp.CLEAR_SECONDS
            ev = ev or EV_CLEARED
        }
        return ev
    }

    private fun addScore(p: Int) {
        score += p
    }

    private fun wrapPlayer() {
        if (ptx < 0) ptx = cols - 1 else if (ptx >= cols) ptx = 0
    }

    private fun speedPlayer(): Float = AppConfig.Chomp.PLAYER_SPEED * (1f + 0.04f * minOf(level - 1, 6))

    private fun movePlayer(dt: Float): Int {
        var ev = 0
        if (pdir == 0) {
            if (want != 0 && isOpen(ptx + DX[want], pty + DY[want])) pdir = want
            if (pdir == 0) return 0
        }
        pt += speedPlayer() * dt
        while (pt >= 1f) {
            pt -= 1f
            ptx += DX[pdir]
            pty += DY[pdir]
            wrapPlayer()
            ev = ev or eat()
            // On arrival: take the wanted turn if it is open, else go on, else stop.
            if (want != 0 && want != pdir && isOpen(ptx + DX[want], pty + DY[want])) {
                pdir = want
            } else if (!isOpen(ptx + DX[pdir], pty + DY[pdir])) {
                pdir = 0
                pt = 0f
                break
            }
        }
        return ev
    }

    private fun eat(): Int {
        if (ptx !in 0 until cols) return 0
        val i = pty * cols + ptx
        val p = pellet[i].toInt()
        if (p == 0) return 0
        pellet[i] = 0
        pelletsLeft--
        val eaten = pelletsTotal - pelletsLeft
        // The bonus gem appears in the nest twice per maze.
        if ((bonusShown == 0 && eaten >= pelletsTotal * 3 / 10) || (bonusShown == 1 && eaten >= pelletsTotal * 7 / 10)) {
            bonusShown++
            bonus = AppConfig.Chomp.BONUS_SECONDS
        }
        if (p == 2) {
            addScore(AppConfig.Chomp.POWER_POINTS)
            fright = frightSeconds()
            frightChain = 0
            for (k in 0 until CHASERS) if (cstate[k] == STATE_OUT || cstate[k] == STATE_PALE) {
                if (cstate[k] == STATE_OUT) reverse(k)
                cstate[k] = STATE_PALE
            }
            lastX = ptx.toFloat()
            lastY = pty.toFloat()
            return EV_POWER
        }
        addScore(AppConfig.Chomp.PELLET_POINTS)
        return EV_PELLET
    }

    private fun reverse(i: Int) {
        if (cdir[i] == 0) return
        ctx[i] += DX[cdir[i]]
        cty[i] += DY[cdir[i]]
        if (ctx[i] < 0) ctx[i] = cols - 1 else if (ctx[i] >= cols) ctx[i] = 0
        ct[i] = 1f - ct[i]
        cdir[i] = OPPOSITE[cdir[i]]
    }

    private fun speedChaser(i: Int): Float {
        val base = AppConfig.Chomp.CHASER_SPEED * AppConfig.Chomp.CHASER_SPEED_FACTOR[difficulty] * (1f + 0.035f * minOf(level - 1, 8))
        return when (cstate[i]) {
            STATE_EYES -> AppConfig.Chomp.EYES_SPEED
            STATE_PALE -> base * 0.58f
            else -> {
                var s = base
                // The hunter speeds up when few pellets are left.
                if (i == 0 && pelletsLeft < pelletsTotal / 8) s *= 1.08f
                // Everyone is slower in the side tunnel.
                if (cty[i] == tunnelRow && (ctx[i] < 3 || ctx[i] > cols - 4)) s *= 0.6f
                s
            }
        }
    }

    private fun moveChaser(i: Int, dt: Float) {
        if (cstate[i] == STATE_NEST) {
            release[i] -= dt
            // A chaser does not hatch while the player is right next to the nest.
            val near = abs(playerX - nestX) + abs(playerY - nestY) < 3f
            if (release[i] <= 0f && !near) {
                cstate[i] = if (fright > 0f) STATE_PALE else STATE_OUT
                cdir[i] = 0
                ct[i] = 0f
                choose(i)
            }
            return
        }
        if (cdir[i] == 0) {
            choose(i)
            if (cdir[i] == 0) return
        }
        ct[i] += speedChaser(i) * dt
        var guard = 0
        while (ct[i] >= 1f && guard++ < 4) {
            ct[i] -= 1f
            ctx[i] += DX[cdir[i]]
            cty[i] += DY[cdir[i]]
            if (ctx[i] < 0) ctx[i] = cols - 1 else if (ctx[i] >= cols) ctx[i] = 0
            if (cstate[i] == STATE_EYES && ctx[i] == nestX && cty[i] == nestY) {
                // Back in the nest: it rests a moment, then hatches again.
                cstate[i] = STATE_NEST
                release[i] = 1.2f
                cdir[i] = 0
                ct[i] = 0f
                return
            }
            choose(i)
        }
    }

    /** Picks the next direction at a tile: never back, the open way closest to the target. */
    private fun choose(i: Int) {
        val x = ctx[i]
        val y = cty[i]
        val back = OPPOSITE[cdir[i]]
        var tx: Float
        var ty: Float
        when {
            cstate[i] == STATE_EYES -> { tx = nestX.toFloat(); ty = nestY.toFloat() }
            cstate[i] == STATE_PALE -> { tx = -1f; ty = -1f }
            scatter -> { tx = CORNER_X[i] * (cols - 1f); ty = CORNER_Y[i] * (rows - 1f) }
            else -> {
                val px = ptx.toFloat()
                val py = pty.toFloat()
                when (i) {
                    0 -> { tx = px; ty = py }
                    1 -> { tx = px + DX[pdir] * 4f; ty = py + DY[pdir] * 4f }
                    2 -> {
                        val ax = px + DX[pdir] * 2f
                        val ay = py + DY[pdir] * 2f
                        tx = ax * 2f - ctx[0]
                        ty = ay * 2f - cty[0]
                    }
                    else -> {
                        val d = abs(px - x) + abs(py - y)
                        if (d > 8f) { tx = px; ty = py } else { tx = CORNER_X[i] * (cols - 1f); ty = CORNER_Y[i] * (rows - 1f) }
                    }
                }
            }
        }
        var best = 0
        var bestD = Float.MAX_VALUE
        var options = 0
        val pick = if (tx < 0f) rng.nextInt(4) else 0
        for (k in 0 until 4) {
            val d = 1 + (k + pick) % 4
            if (d == back) continue
            if (!isOpen(x + DX[d], y + DY[d])) continue
            options++
            if (tx < 0f) {
                // Pale chasers wander at random.
                if (best == 0) best = d
                continue
            }
            val ex = x + DX[d] - tx
            val ey = y + DY[d] - ty
            val dist = ex * ex + ey * ey
            if (dist < bestD) {
                bestD = dist
                best = d
            }
        }
        if (options == 0 && back != 0 && isOpen(x + DX[back], y + DY[back])) best = back
        cdir[i] = best
    }

    private fun collide(): Int {
        var ev = 0
        val px = playerX
        val py = playerY
        for (i in 0 until CHASERS) {
            if (cstate[i] == STATE_NEST || cstate[i] == STATE_EYES) continue
            var dx = abs(chaserX(i) - px)
            if (dx > cols / 2f) dx = cols - dx
            val dy = abs(chaserY(i) - py)
            if (dx + dy > 0.7f) continue
            if (cstate[i] == STATE_PALE) {
                cstate[i] = STATE_EYES
                lastPoints = AppConfig.Chomp.CHASER_POINTS shl minOf(frightChain, 3)
                frightChain++
                addScore(lastPoints)
                lastX = chaserX(i)
                lastY = chaserY(i)
                ev = ev or EV_ATE_CHASER
            } else {
                dying = AppConfig.Chomp.DEATH_SECONDS
                lastX = px
                lastY = py
                return ev or EV_CAUGHT
            }
        }
        return ev
    }

    companion object {
        const val MAX_ROWS = 38
        const val CHASERS = 4
        const val STATE_NEST = 0
        const val STATE_OUT = 1
        const val STATE_PALE = 2
        const val STATE_EYES = 3
        const val EV_PELLET = 1
        const val EV_POWER = 2
        const val EV_ATE_CHASER = 4
        const val EV_CAUGHT = 8
        const val EV_CLEARED = 16
        const val EV_LEVEL_START = 32
        const val EV_LIFE_START = 64
        const val EV_OVER = 128
        const val EV_BONUS = 256
        const val EV_EXTRA = 512

        /** Directions: 0 none, 1 right, 2 down, 3 left, 4 up. */
        val DX = intArrayOf(0, 1, 0, -1, 0)
        val DY = intArrayOf(0, 0, 1, 0, -1)
        val OPPOSITE = intArrayOf(0, 3, 4, 1, 2)

        /** Home corners for the scatter phases, as fractions of the maze. */
        val CORNER_X = floatArrayOf(1f, 0f, 1f, 0f)
        val CORNER_Y = floatArrayOf(0f, 0f, 1f, 1f)
    }
}
