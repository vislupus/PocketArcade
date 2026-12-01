package com.vislupus.pocketarcade.games.tanks

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.abs
import kotlin.random.Random

/**
 * Tank battle on a grid of half-block cells. The player defends the headquarters at the bottom;
 * enemy tanks come from the top. Bricks can be shot away, steel only by a fully upgraded player,
 * water stops tanks but not shells, trees hide tanks.
 *
 * Tanks are 2 x 2 cells and move cell by cell: [tx], [ty] is the top-left cell, [tdir] the
 * direction and [tt] how far (0..1) the tank is into its next cell. Enemy tanks follow distance
 * maps toward their goal (the headquarters or the player) and shoot bricks out of their way.
 */
class TankWorld(private val rng: Random) {
    val cols = 26
    var rows = 26
        private set
    val cells = ByteArray(cols * MAX_ROWS)
    var baseX = 12
        private set
    var baseY = 24
        private set
    var baseAlive = true
        private set

    // Tanks. Index 0 is the player.
    val tx = IntArray(MAX_TANKS)
    val ty = IntArray(MAX_TANKS)
    val tdir = IntArray(MAX_TANKS)

    /** Direction the tank faces (it keeps facing it when it stops). */
    val tface = IntArray(MAX_TANKS)
    val tt = FloatArray(MAX_TANKS)
    val tAlive = BooleanArray(MAX_TANKS)

    /** Enemy kind (KIND_ constants) or -1 for the player. */
    val tKind = IntArray(MAX_TANKS)
    val tHp = IntArray(MAX_TANKS)
    val tCarrier = BooleanArray(MAX_TANKS)

    /** Seconds until an enemy has finished appearing (it cannot move or be hit before that). */
    val tSpawn = FloatArray(MAX_TANKS)
    private val tCool = FloatArray(MAX_TANKS)
    private val tThink = FloatArray(MAX_TANKS)
    /** Seconds an enemy has been on the field, and its own pace (x 0.7..1.3) for changing goals. */
    private val tAge = FloatArray(MAX_TANKS)
    private val tPace = FloatArray(MAX_TANKS)
    private val tShots = IntArray(MAX_TANKS)

    /** Recoil of the barrel after firing, 1 -> 0, and a short flash after being hit. */
    val tKick = FloatArray(MAX_TANKS)
    val tHit = FloatArray(MAX_TANKS)

    // Shells.
    var shellCount = 0
        private set
    val sx = FloatArray(MAX_SHELLS)
    val sy = FloatArray(MAX_SHELLS)
    val sdir = IntArray(MAX_SHELLS)
    private val sOwner = IntArray(MAX_SHELLS)
    private val sSpeed = FloatArray(MAX_SHELLS)
    private val sSteel = BooleanArray(MAX_SHELLS)
    private val sDead = BooleanArray(MAX_SHELLS)

    // Player state.
    var lives = 0
        private set
    var level = 0
        private set
    var shield = 0f
        private set
    private var wantDir = 0
    var firing = false

    // Stage state.
    var stage = 1
        private set
    var score = 0L
        private set
    var difficulty = 1
    var enemiesLeft = 0
        private set
    private var spawned = 0
    private var spawnTimer = 0f
    private var spawnPoint = 0
    var freeze = 0f
        private set
    var fortress = 0f
        private set
    var over = false
        private set
    var cleared = 0f
        private set
    private var respawn = 0f

    /** Power-up on the field: kind (-1 none), position (top-left cell) and seconds left. */
    var bonusKind = -1
        private set
    var bonusX = 0
        private set
    var bonusY = 0
        private set
    var bonusTime = 0f
        private set

    /** Latest event details for the screen: position (cell units, centre) and points. */
    var lastX = 0f
        private set
    var lastY = 0f
        private set
    var lastPoints = 0
        private set
    var lastKind = 0
        private set

    // Explosions for the screen to animate: centre, size (1 small, 2 big), age.
    var boomCount = 0
        private set
    val boomX = FloatArray(MAX_BOOMS)
    val boomY = FloatArray(MAX_BOOMS)
    val boomSize = IntArray(MAX_BOOMS)
    val boomAge = FloatArray(MAX_BOOMS)

    private val distBase = IntArray(cols * MAX_ROWS)
    private val distPlayer = IntArray(cols * MAX_ROWS)
    private val buckets = Array(4) { IntArray(cols * MAX_ROWS) }
    private val bucketCount = IntArray(4)
    private val goals = IntArray(3)
    private var mapTimer = 0f

    fun setRows(r: Int) {
        rows = (r / 2 * 2).coerceIn(MIN_ROWS, MAX_ROWS)
    }

    fun newGame(diff: Int) {
        difficulty = diff
        score = 0
        lives = AppConfig.Tanks.LIVES
        level = 0
        over = false
        startStage(1)
    }

    fun resume(diff: Int, st: Int, sc: Long, lv: Int, lvl: Int) {
        difficulty = diff
        score = sc.coerceAtLeast(0)
        lives = lv.coerceIn(1, 9)
        level = lvl.coerceIn(0, 3)
        over = false
        startStage(st.coerceAtLeast(1))
    }

    fun startStage(n: Int) {
        stage = n
        generate()
        for (i in 0 until MAX_TANKS) tAlive[i] = false
        shellCount = 0
        boomCount = 0
        enemiesLeft = AppConfig.Tanks.ENEMIES_PER_STAGE
        spawned = 0
        spawnTimer = 1.2f
        spawnPoint = 0
        freeze = 0f
        fortress = 0f
        cleared = 0f
        bonusKind = -1
        baseAlive = true
        respawn = 0f
        placePlayer()
        mapTimer = 0f
        buildDistances()
    }

    private fun placePlayer() {
        tx[0] = baseX - 4
        ty[0] = rows - 2
        tdir[0] = 0
        tface[0] = UP
        tt[0] = 0f
        tAlive[0] = true
        tKind[0] = -1
        tHp[0] = 1
        tSpawn[0] = 0f
        tCool[0] = 0f
        tShots[0] = 0
        shield = AppConfig.Tanks.SPAWN_SHIELD_SECONDS
        wantDir = 0
    }

    // ---- Map -----------------------------------------------------------------------------

    fun cell(x: Int, y: Int): Int = if (x < 0 || y < 0 || x >= cols || y >= rows) STEEL else cells[y * cols + x].toInt()

    private fun set(x: Int, y: Int, v: Int) {
        if (x in 0 until cols && y in 0 until rows) cells[y * cols + x] = v.toByte()
    }

    /**
     * Builds a mirrored map on the block grid (2 x 2 cells per block). Walls stand in broken
     * columns on every other block column, with some cross bars, so there are always corridors
     * in between; some pieces are steel or water, and trees grow over the corridors.
     */
    private fun generate() {
        val bw = cols / 2
        val bh = rows / 2
        val block = IntArray(bw * bh)
        baseX = cols / 2 - 1
        baseY = rows - 2
        val steelShare = minOf(0.06f + stage * 0.012f, 0.2f)
        val mid = bw / 2
        fun material(): Int {
            val roll = rng.nextFloat()
            return when {
                roll < steelShare -> STEEL
                roll < steelShare + 0.1f -> WATER
                else -> BRICK
            }
        }
        fun put(bx: Int, by: Int, k: Int) {
            if (bx < 0 || bx > mid || by < 1 || by > bh - 2) return
            block[by * bw + bx] = k
            block[by * bw + bw - 1 - bx] = k
        }
        // Broken columns on the odd block columns (and sometimes the middle one).
        var bx = 1
        while (bx <= mid) {
            var by = 1 + rng.nextInt(2)
            while (by < bh - 2) {
                val len = 1 + rng.nextInt(4)
                val k = material()
                for (j in 0 until len) put(bx, by + j, k)
                by += len + 1 + rng.nextInt(2)
            }
            bx += 2
        }
        // Cross bars: short horizontal pieces in the corridors between the columns.
        repeat(bh / 2 + rng.nextInt(bh / 2 + 1)) {
            val cx = rng.nextInt(mid / 2 + 1) * 2
            val cy = 2 + rng.nextInt(maxOf(1, bh - 5))
            put(cx, cy, if (rng.nextFloat() < steelShare * 0.5f) STEEL else BRICK)
        }
        // Trees over some corridors (they block nothing).
        repeat(2 + rng.nextInt(4)) {
            val tx0 = rng.nextInt(mid + 1)
            val ty0 = 1 + rng.nextInt(maxOf(1, bh - 4))
            for (dy in 0..rng.nextInt(2)) for (dx in 0..rng.nextInt(2)) {
                val x = tx0 + dx
                val y = ty0 + dy
                if (x <= mid && y in 1..bh - 3 && block[y * bw + x] == EMPTY) put(x, y, TREES)
            }
        }
        // Keep the top row free for the spawn points and the bottom row around the base open.
        for (x in 0 until bw) block[x] = EMPTY
        for (x in mid - 3..mid + 3) block[(bh - 1) * bw + x] = EMPTY
        for (x in mid - 1..mid + 1) block[(bh - 2) * bw + x] = EMPTY
        // Blocks become cells; some brick blocks are only half built for variety.
        java.util.Arrays.fill(cells, 0, cols * rows, EMPTY.toByte())
        for (by in 0 until bh) for (bx in 0 until bw) {
            val k = block[by * bw + bx]
            if (k == EMPTY) continue
            val half = if (k == BRICK && rng.nextInt(5) == 0) 1 + rng.nextInt(4) else 0
            for (dy in 0..1) for (dx in 0..1) {
                val skip = when (half) {
                    1 -> dy == 0
                    2 -> dy == 1
                    3 -> dx == 0
                    4 -> dx == 1
                    else -> false
                }
                if (!skip) set(bx * 2 + dx, by * 2 + dy, k)
            }
        }
        // Mirror the half-bricks too.
        for (y in 0 until rows) for (x in 0 until cols / 2) set(cols - 1 - x, y, cell(x, y))
        buildWalls(BRICK)
        // Every spawn point and the player's start must reach the area in front of the base.
        var guard = 0
        while (!reachable() && guard++ < 200) {
            // Turn a random blocking cell (and its mirror) into brick until a way exists.
            val x = rng.nextInt(cols / 2)
            val y = 2 + rng.nextInt(rows - 4)
            if (cell(x, y) == STEEL || cell(x, y) == WATER) {
                set(x, y, BRICK)
                set(cols - 1 - x, y, BRICK)
            }
        }
        if (!reachable()) {
            for (i in 0 until cols * rows) if (cells[i] == STEEL.toByte() || cells[i] == WATER.toByte()) cells[i] = BRICK.toByte()
        }
    }

    /** The ring of walls around the headquarters, in brick normally or steel while the shovel lasts. */
    private fun buildWalls(kind: Int) {
        for (y in baseY - 1..baseY + 1) for (x in baseX - 1..baseX + 2) {
            val inside = x in baseX..baseX + 1 && y >= baseY
            if (!inside && y < rows) set(x, y, kind)
        }
    }

    private fun tankFree(x: Int, y: Int, bricksOk: Boolean): Boolean {
        for (dy in 0..1) for (dx in 0..1) {
            val c = cell(x + dx, y + dy)
            if (c == STEEL || c == WATER) return false
            if (c == BRICK && !bricksOk) return false
            if (x + dx in baseX..baseX + 1 && y + dy in baseY..baseY + 1) return false
        }
        return true
    }

    private fun reachable(): Boolean {
        baseGoals(distBase, true)
        for (x in spawnXs()) if (distBase[x] == Int.MAX_VALUE) return false
        return distBase[(rows - 2) * cols + baseX - 4] != Int.MAX_VALUE
    }

    private fun spawnXs(): IntArray = SPAWN_XS

    /** The three spots from which the headquarters can be shot: above it and on both sides. */
    private fun baseGoals(out: IntArray, bricksOk: Boolean) {
        goals[0] = (baseY - 3) * cols + baseX
        goals[1] = baseY * cols + baseX - 3
        goals[2] = baseY * cols + baseX + 3
        bfs(out, goals, 3, bricksOk)
    }

    /**
     * Distance (in tank moves) from every top-left position to the nearest goal. Bricks are
     * passable but count three moves, because they have to be shot first.
     */
    private fun bfs(out: IntArray, from: IntArray, count: Int, bricksOk: Boolean) {
        java.util.Arrays.fill(out, 0, cols * rows, Int.MAX_VALUE)
        // A bucket queue: costs are 1 or 3, so four buckets never mix distances.
        java.util.Arrays.fill(bucketCount, 0)
        var left = 0
        for (k in 0 until count) {
            val g = from[k]
            val gx = (g % cols).coerceIn(0, cols - 2)
            val gy = (g / cols).coerceIn(0, rows - 2)
            val p = gy * cols + gx
            if (out[p] == 0) continue
            out[p] = 0
            buckets[0][bucketCount[0]++] = p
            left++
        }
        var d = 0
        while (left > 0 && d <= cols * rows * 3) {
            val b = d and 3
            val list = buckets[b]
            var k = 0
            while (k < bucketCount[b]) {
                val p = list[k++]
                left--
                if (out[p] != d) continue
                val px = p % cols
                val py = p / cols
                for (dir in 1..4) {
                    val nx = px + DX[dir]
                    val ny = py + DY[dir]
                    if (nx < 0 || ny < 0 || nx > cols - 2 || ny > rows - 2) continue
                    if (!tankFree(nx, ny, bricksOk)) continue
                    val nd = d + if (tankFree(nx, ny, false)) 1 else 3
                    val q = ny * cols + nx
                    if (nd < out[q]) {
                        out[q] = nd
                        val nb = nd and 3
                        buckets[nb][bucketCount[nb]++] = q
                        left++
                    }
                }
            }
            bucketCount[b] = 0
            d++
        }
    }

    private fun buildDistances() {
        baseGoals(distBase, true)
        goals[0] = ty[0] * cols + tx[0]
        bfs(distPlayer, goals, 1, true)
    }

    // ---- Control -------------------------------------------------------------------------

    /** Direction the player wants to drive (0 = stop). */
    fun drive(dir: Int) {
        if (dir != 0 && tdir[0] != 0 && dir == OPPOSITE[tdir[0]] && tAlive[0]) {
            // Turning around works at once, mid-cell.
            tx[0] += DX[tdir[0]]
            ty[0] += DY[tdir[0]]
            tt[0] = 1f - tt[0]
            tdir[0] = dir
            tface[0] = dir
        }
        wantDir = dir
        if (dir != 0 && tdir[0] == 0) tface[0] = dir
    }

    // ---- Simulation ----------------------------------------------------------------------

    fun step(dt: Float): Int {
        ageBooms(dt)
        if (over) return 0
        var ev = 0
        if (cleared > 0f) {
            cleared -= dt
            if (cleared <= 0f) {
                startStage(stage + 1)
                return EV_STAGE
            }
        }
        if (shield > 0f) shield -= dt
        if (freeze > 0f) freeze -= dt
        if (fortress > 0f) {
            fortress -= dt
            if (fortress <= 0f) buildWalls(BRICK)
        }
        if (bonusKind >= 0) {
            bonusTime -= dt
            if (bonusTime <= 0f) bonusKind = -1
        }
        mapTimer -= dt
        if (mapTimer <= 0f) {
            mapTimer = 0.5f
            buildDistances()
        }
        if (!tAlive[0] && lives > 0 && baseAlive) {
            respawn -= dt
            if (respawn <= 0f && canEnter(0, baseX - 4, rows - 2)) placePlayer()
        }
        spawnEnemies(dt)
        for (i in 0 until MAX_TANKS) {
            if (!tAlive[i]) continue
            if (tKick[i] > 0f) tKick[i] = (tKick[i] - dt * 6f).coerceAtLeast(0f)
            if (tHit[i] > 0f) tHit[i] = (tHit[i] - dt * 5f).coerceAtLeast(0f)
            if (tSpawn[i] > 0f) {
                tSpawn[i] -= dt
                continue
            }
            if (i == 0) {
                ev = ev or movePlayer(dt)
            } else if (freeze <= 0f) {
                tAge[i] += dt
                think(i, dt)
                moveTank(i, dt, speedOf(i))
            }
            tCool[i] -= dt
        }
        ev = ev or moveShells(dt)
        if (!over && enemiesLeft == 0 && cleared <= 0f && baseAlive) {
            cleared = AppConfig.Tanks.CLEAR_SECONDS
            ev = ev or EV_CLEARED
        }
        return ev
    }

    private fun speedOf(i: Int): Float =
        if (i == 0) AppConfig.Tanks.PLAYER_SPEED else AppConfig.Tanks.ENEMY_SPEED[tKind[i]] * AppConfig.Tanks.ENEMY_SPEED_FACTOR[difficulty]

    private fun movePlayer(dt: Float): Int {
        var ev = pickBonus()
        if (firing && tCool[0] <= 0f) fire(0)
        if (tdir[0] == 0) {
            if (wantDir != 0) {
                tface[0] = wantDir
                if (canEnter(0, tx[0] + DX[wantDir], ty[0] + DY[wantDir])) tdir[0] = wantDir
            }
        }
        if (tdir[0] != 0) {
            tt[0] += AppConfig.Tanks.PLAYER_SPEED * dt
            while (tt[0] >= 1f) {
                tt[0] -= 1f
                tx[0] += DX[tdir[0]]
                ty[0] += DY[tdir[0]]
                val d = if (wantDir != 0) wantDir else 0
                if (d == 0) {
                    tdir[0] = 0
                    tt[0] = 0f
                    break
                }
                tface[0] = d
                if (canEnter(0, tx[0] + DX[d], ty[0] + DY[d])) {
                    tdir[0] = d
                } else {
                    tdir[0] = 0
                    tt[0] = 0f
                    break
                }
            }
        }
        return ev
    }

    /** True when tank [i] may move its top-left corner to ([x], [y]). */
    private fun canEnter(i: Int, x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x > cols - 2 || y > rows - 2) return false
        if (!tankFree(x, y, false)) return false
        for (j in 0 until MAX_TANKS) {
            if (j == i || !tAlive[j]) continue
            // Another tank's current cells and the cells it is moving into are both taken.
            if (overlap(x, y, tx[j], ty[j])) return false
            if (tdir[j] != 0 && overlap(x, y, tx[j] + DX[tdir[j]], ty[j] + DY[tdir[j]])) return false
        }
        return true
    }

    private fun overlap(ax: Int, ay: Int, bx: Int, by: Int): Boolean = abs(ax - bx) < 2 && abs(ay - by) < 2

    private fun moveTank(i: Int, dt: Float, speed: Float) {
        if (tdir[i] == 0) return
        tt[i] += speed * dt
        while (tt[i] >= 1f) {
            tt[i] -= 1f
            tx[i] += DX[tdir[i]]
            ty[i] += DY[tdir[i]]
            tThink[i] = 0f
            decide(i)
            if (tdir[i] == 0) {
                tt[i] = 0f
                break
            }
        }
    }

    /** Between cells an enemy only shoots; on a cell it also picks where to go next. */
    private fun think(i: Int, dt: Float) {
        tThink[i] -= dt
        if (tdir[i] == 0 && tThink[i] <= 0f) decide(i)
        // Shoot when the player or the base is in line, otherwise now and then.
        if (tCool[i] <= 0f) {
            val aim = inLine(i)
            if (aim != 0) {
                tface[i] = if (tdir[i] == 0) aim else tface[i]
                if (aim == tface[i]) fire(i)
            } else if (rng.nextFloat() < dt * AppConfig.Tanks.RANDOM_FIRE_PER_SECOND[difficulty]) {
                fire(i)
            }
        }
    }

    /** Direction in which the player or the headquarters can be hit from here, or 0. */
    private fun inLine(i: Int): Int {
        val cx = tx[i] + 1
        val cy = ty[i] + 1
        val targets = if (tAlive[0] && tSpawn[0] <= 0f) 2 else 1
        for (t in 0 until targets) {
            val gx = if (t == 0) baseX + 1 else tx[0] + 1
            val gy = if (t == 0) baseY + 1 else ty[0] + 1
            // Only tanks that go for the headquarters aim at it, and only from close by.
            if (t == 0 && (goalOf(i) != GOAL_BASE || abs(gx - cx) + abs(gy - cy) > AppConfig.Tanks.BASE_SIGHT)) continue
            val dir = when {
                abs(gx - cx) <= 1 && gy < cy -> UP
                abs(gx - cx) <= 1 && gy > cy -> DOWN
                abs(gy - cy) <= 1 && gx < cx -> LEFT
                abs(gy - cy) <= 1 && gx > cx -> RIGHT
                else -> 0
            }
            if (dir != 0 && noSteelBetween(cx, cy, gx, gy, dir)) return dir
        }
        return 0
    }

    /** True when no steel lies between two tank-sized things lined up in [dir]. Bricks can be shot through. */
    private fun noSteelBetween(cx: Int, cy: Int, gx: Int, gy: Int, dir: Int): Boolean {
        if (dir == UP || dir == DOWN) {
            val from = minOf(cy, gy) + 1
            val to = maxOf(cy, gy) - 2
            for (y in from..to) if (cell(cx - 1, y) == STEEL || cell(cx, y) == STEEL) return false
        } else {
            val from = minOf(cx, gx) + 1
            val to = maxOf(cx, gx) - 2
            for (x in from..to) if (cell(x, cy - 1) == STEEL || cell(x, cy) == STEEL) return false
        }
        return true
    }

    /**
     * On a cell an enemy mostly drives on straight. Now and then, or when it is blocked, it picks
     * a new way: down the distance map of its goal (how often depends on the difficulty) or at
     * random with a pull toward the bottom. Bricks in the chosen way are shot away first.
     */
    private fun decide(i: Int) {
        tThink[i] = 0.25f
        val goal = goalOf(i)
        val toBase = goal != GOAL_PLAYER
        val map = if (toBase) distBase else distPlayer
        val here = map[ty[i] * cols + tx[i]]
        if (here == 0 && goal == GOAL_BASE) {
            // In position: turn to the headquarters and keep shooting.
            tdir[i] = 0
            tface[i] = when {
                ty[i] + 1 < baseY -> DOWN
                tx[i] < baseX -> RIGHT
                else -> LEFT
            }
            if (tCool[i] <= 0f) fire(i)
            tThink[i] = 0.3f
            return
        }
        val cur = tdir[i]
        if (cur != 0 && canEnter(i, tx[i] + DX[cur], ty[i] + DY[cur]) && rng.nextFloat() >= AppConfig.Tanks.TURN_CHANCE) return
        val focus = if (goal == GOAL_WANDER) 0f else AppConfig.Tanks.FOCUS[difficulty]
        if (rng.nextFloat() < focus) {
            var best = 0
            var bestD = here
            var bestBrick = 0
            var bestBrickD = here
            val start = rng.nextInt(4)
            for (k in 0 until 4) {
                val d = 1 + (k + start) % 4
                val nx = tx[i] + DX[d]
                val ny = ty[i] + DY[d]
                if (nx < 0 || ny < 0 || nx > cols - 2 || ny > rows - 2) continue
                val v = map[ny * cols + nx]
                if (canEnter(i, nx, ny)) {
                    if (v < bestD) {
                        bestD = v
                        best = d
                    }
                } else if (tankFree(nx, ny, true) && !tankFree(nx, ny, false) && v < bestBrickD) {
                    bestBrickD = v
                    bestBrick = d
                }
            }
            if (best != 0) {
                tdir[i] = best
                tface[i] = best
                return
            }
            if (bestBrick != 0) {
                shootBricks(i, bestBrick)
                return
            }
        }
        // At random: open ways and ways through bricks, with down counting double.
        val opts = IntArray(8)
        var n = 0
        for (d in 1..4) {
            val nx = tx[i] + DX[d]
            val ny = ty[i] + DY[d]
            val open = canEnter(i, nx, ny)
            val brick = !open && nx in 0..cols - 2 && ny in 0..rows - 2 && tankFree(nx, ny, true) && !tankFree(nx, ny, false)
            if (!open && !brick) continue
            opts[n++] = if (open) d else -d
            if (d == DOWN) opts[n++] = if (open) d else -d
        }
        if (n == 0) {
            tdir[i] = 0
            return
        }
        val pick = opts[rng.nextInt(n)]
        if (pick < 0) {
            shootBricks(i, -pick)
            return
        }
        tdir[i] = pick
        tface[i] = pick
    }

    private fun shootBricks(i: Int, d: Int) {
        tdir[i] = 0
        tface[i] = d
        if (tCool[i] <= 0f) fire(i)
        tThink[i] = 0.35f
    }

    /**
     * Like the old arcade tanks, an enemy first roams, then hunts the player for a while and
     * finally heads for the headquarters. The times depend on the difficulty.
     */
    private fun goalOf(i: Int): Int {
        val t = tAge[i] / tPace[i]
        return when {
            t < AppConfig.Tanks.ROAM_SECONDS[difficulty] -> GOAL_WANDER
            t < AppConfig.Tanks.ROAM_SECONDS[difficulty] + AppConfig.Tanks.HUNT_SECONDS[difficulty] && tAlive[0] -> GOAL_PLAYER
            else -> GOAL_BASE
        }
    }

    private fun spawnEnemies(dt: Float) {
        if (spawned >= AppConfig.Tanks.ENEMIES_PER_STAGE) return
        var onField = 0
        for (i in 1 until MAX_TANKS) if (tAlive[i]) onField++
        if (onField >= AppConfig.Tanks.MAX_ON_FIELD[difficulty]) return
        spawnTimer -= dt
        if (spawnTimer > 0f) return
        val x = spawnXs()[spawnPoint]
        if (!canEnter(-1, x, 0)) {
            spawnPoint = (spawnPoint + 1) % 3
            return
        }
        var slot = -1
        for (i in 1 until MAX_TANKS) if (!tAlive[i]) {
            slot = i
            break
        }
        if (slot < 0) return
        spawnPoint = (spawnPoint + 1) % 3
        spawned++
        val kind = pickKind()
        tx[slot] = x
        ty[slot] = 0
        tdir[slot] = 0
        tface[slot] = DOWN
        tt[slot] = 0f
        tAlive[slot] = true
        tKind[slot] = kind
        tHp[slot] = if (kind == KIND_ARMOR) 4 else 1
        tCarrier[slot] = spawned == 4 || spawned == 11 || spawned == 18
        tSpawn[slot] = AppConfig.Tanks.SPAWN_SECONDS
        tCool[slot] = 1f + rng.nextFloat()
        tThink[slot] = 0f
        tShots[slot] = 0
        tKick[slot] = 0f
        tHit[slot] = 0f
        tAge[slot] = 0f
        tPace[slot] = 0.7f + rng.nextFloat() * 0.6f
        spawnTimer = (AppConfig.Tanks.SPAWN_EVERY_SECONDS - stage * 0.08f).coerceAtLeast(1.2f)
    }

    /** More armoured and fast tanks in later stages. */
    private fun pickKind(): Int {
        val r = rng.nextInt(100)
        val armor = minOf(5 + stage * 4, 35)
        val power = minOf(10 + stage * 3, 25)
        val fast = minOf(12 + stage * 3, 25)
        return when {
            r < armor -> KIND_ARMOR
            r < armor + power -> KIND_POWER
            r < armor + power + fast -> KIND_FAST
            else -> KIND_BASIC
        }
    }

    private fun fire(i: Int) {
        val maxShots = if (i == 0 && level >= 2) 2 else 1
        if (tShots[i] >= maxShots || shellCount >= MAX_SHELLS) return
        val d = if (tdir[i] != 0) tdir[i] else tface[i]
        if (d == 0) return
        val s = shellCount++
        // From the middle of the front edge of the tank.
        val cx = tx[i] + DX[tdir[i]] * tt[i] + 1f
        val cy = ty[i] + DY[tdir[i]] * tt[i] + 1f
        sx[s] = cx + DX[d] * 1f
        sy[s] = cy + DY[d] * 1f
        sdir[s] = d
        sOwner[s] = i
        val fast = (i == 0 && level >= 1) || (i > 0 && tKind[i] == KIND_POWER)
        sSpeed[s] = if (fast) AppConfig.Tanks.SHELL_SPEED_FAST else AppConfig.Tanks.SHELL_SPEED
        sSteel[s] = i == 0 && level >= 3
        sDead[s] = false
        tShots[i]++
        tKick[i] = 1f
        tCool[i] = if (i == 0) AppConfig.Tanks.PLAYER_RELOAD else AppConfig.Tanks.ENEMY_RELOAD[tKind[i]] * (0.8f + rng.nextFloat() * 0.5f)
    }

    private fun moveShells(dt: Float): Int {
        var ev = 0
        var s = 0
        while (s < shellCount) {
            var gone = sDead[s]
            var remaining = if (gone) 0f else sSpeed[s] * dt
            while (remaining > 0f && !gone) {
                val stepLen = minOf(remaining, 0.25f)
                remaining -= stepLen
                sx[s] += DX[sdir[s]] * stepLen
                sy[s] += DY[sdir[s]] * stepLen
                val r = shellHit(s)
                if (r != 0) {
                    gone = true
                    ev = ev or (r and 0xFFFF.inv())
                }
            }
            if (gone) {
                val owner = sOwner[s]
                if (owner in 0 until MAX_TANKS && tShots[owner] > 0) tShots[owner]--
                removeShell(s)
            } else {
                s++
            }
        }
        return ev
    }

    private fun removeShell(s: Int) {
        val last = --shellCount
        sx[s] = sx[last]
        sy[s] = sy[last]
        sdir[s] = sdir[last]
        sOwner[s] = sOwner[last]
        sSpeed[s] = sSpeed[last]
        sSteel[s] = sSteel[last]
        sDead[s] = sDead[last]
    }

    /** Checks what shell [s] hits at its current point. Returns 0, or 1 plus event bits. */
    private fun shellHit(s: Int): Int {
        val x = sx[s]
        val y = sy[s]
        if (x < 0f || y < 0f || x >= cols || y >= rows) {
            boom(x.coerceIn(0f, cols.toFloat()), y.coerceIn(0f, rows.toFloat()), 1)
            return 1
        }
        // The two cells under the shell's front, across its line of flight.
        val vertical = sdir[s] == UP || sdir[s] == DOWN
        val c1x = if (vertical) Math.floor(x - 0.5).toInt() else x.toInt()
        val c1y = if (vertical) y.toInt() else Math.floor(y - 0.5).toInt()
        val c2x = if (vertical) c1x + 1 else c1x
        val c2y = if (vertical) c1y else c1y + 1
        var hitWall = false
        for (k in 0..1) {
            val cx = if (k == 0) c1x else c2x
            val cy = if (k == 0) c1y else c2y
            val v = cell(cx, cy)
            if (v == BRICK || (v == STEEL && cx in 0 until cols && cy in 0 until rows)) hitWall = true
        }
        if (hitWall) {
            for (k in 0..1) {
                val cx = if (k == 0) c1x else c2x
                val cy = if (k == 0) c1y else c2y
                val v = cell(cx, cy)
                if (v == BRICK || (v == STEEL && sSteel[s])) set(cx, cy, EMPTY)
            }
            boom(x, y, 1)
            return 1
        }
        // The headquarters.
        if (baseAlive && x >= baseX && x < baseX + 2 && y >= baseY && y < baseY + 2) {
            baseAlive = false
            boom(baseX + 1f, baseY + 1f, 2)
            over = true
            lastX = baseX + 1f
            lastY = baseY + 1f
            return 1 or EV_BASE_LOST or EV_OVER
        }
        val owner = sOwner[s]
        // Tanks.
        for (i in 0 until MAX_TANKS) {
            if (!tAlive[i] || i == owner || tSpawn[i] > 0f) continue
            // Enemy shells pass through enemies.
            if (owner != 0 && i != 0) continue
            val px = tx[i] + DX[tdir[i]] * tt[i]
            val py = ty[i] + DY[tdir[i]] * tt[i]
            if (x < px || x > px + 2f || y < py || y > py + 2f) continue
            if (i == 0) {
                if (shield > 0f) return 1
                return 1 or hitPlayer()
            }
            if (owner != 0) return 1
            return 1 or hitEnemy(i)
        }
        // Shells of the two sides cancel each other out.
        for (o in 0 until shellCount) {
            if (o == s || sDead[o] || (sOwner[o] == 0) == (owner == 0)) continue
            if (abs(sx[o] - x) < 0.6f && abs(sy[o] - y) < 0.6f) {
                val other = sOwner[o]
                if (other in 0 until MAX_TANKS && tShots[other] > 0) tShots[other]--
                sOwner[o] = ORPHAN
                sDead[o] = true
                boom(x, y, 1)
                return 1
            }
        }
        return 0
    }

    private fun hitPlayer(): Int {
        val x = tx[0] + DX[tdir[0]] * tt[0] + 1f
        val y = ty[0] + DY[tdir[0]] * tt[0] + 1f
        tAlive[0] = false
        boom(x, y, 2)
        lastX = x
        lastY = y
        lives--
        level = 0
        respawn = AppConfig.Tanks.RESPAWN_SECONDS
        if (lives <= 0) {
            over = true
            return EV_PLAYER_HIT or EV_OVER
        }
        return EV_PLAYER_HIT
    }

    private fun hitEnemy(i: Int): Int {
        var ev = 0
        val x = tx[i] + DX[tdir[i]] * tt[i] + 1f
        val y = ty[i] + DY[tdir[i]] * tt[i] + 1f
        if (tCarrier[i]) {
            tCarrier[i] = false
            dropBonus()
            ev = ev or EV_BONUS_DROP
        }
        tHp[i]--
        tHit[i] = 1f
        if (tHp[i] > 0) {
            boom(x, y, 1)
            return ev or EV_ARMOR_HIT
        }
        kill(i)
        lastPoints = AppConfig.Tanks.POINTS[tKind[i]]
        score += lastPoints
        lastX = x
        lastY = y
        boom(x, y, 2)
        return ev or EV_ENEMY_DOWN
    }

    /** Removes enemy [i]; its shells in flight fly on without an owner. */
    private fun kill(i: Int) {
        tAlive[i] = false
        enemiesLeft--
        for (s in 0 until shellCount) if (sOwner[s] == i) sOwner[s] = ORPHAN
    }

    /** Enemies still waiting to come out at the top (for the reserve display). */
    val reserve: Int get() = AppConfig.Tanks.ENEMIES_PER_STAGE - spawned

    private fun dropBonus() {
        bonusKind = rng.nextInt(BONUS_KINDS)
        // Somewhere the player can drive to.
        for (k in 0 until 40) {
            val x = rng.nextInt(cols - 2)
            val y = 2 + rng.nextInt(rows - 6)
            if (tankFree(x, y, false)) {
                bonusX = x
                bonusY = y
                break
            }
        }
        bonusTime = AppConfig.Tanks.BONUS_SECONDS
    }

    private fun pickBonus(): Int {
        if (bonusKind < 0 || !overlap(tx[0], ty[0], bonusX, bonusY)) return 0
        lastKind = bonusKind
        lastX = bonusX + 1f
        lastY = bonusY + 1f
        lastPoints = AppConfig.Tanks.BONUS_POINTS
        score += lastPoints
        var ev = EV_BONUS
        when (bonusKind) {
            BONUS_HELMET -> shield = AppConfig.Tanks.HELMET_SECONDS
            BONUS_CLOCK -> freeze = AppConfig.Tanks.CLOCK_SECONDS
            BONUS_SHOVEL -> {
                fortress = AppConfig.Tanks.SHOVEL_SECONDS
                buildWalls(STEEL)
            }
            BONUS_STAR -> level = minOf(3, level + 1)
            BONUS_GRENADE -> {
                for (i in 1 until MAX_TANKS) if (tAlive[i] && tSpawn[i] <= 0f) {
                    kill(i)
                    boom(tx[i] + DX[tdir[i]] * tt[i] + 1f, ty[i] + DY[tdir[i]] * tt[i] + 1f, 2)
                }
                ev = ev or EV_GRENADE
            }
            else -> lives++
        }
        bonusKind = -1
        return ev
    }

    private fun boom(x: Float, y: Float, size: Int) {
        if (boomCount >= MAX_BOOMS) return
        boomX[boomCount] = x
        boomY[boomCount] = y
        boomSize[boomCount] = size
        boomAge[boomCount] = 0f
        boomCount++
    }

    private fun ageBooms(dt: Float) {
        var b = 0
        while (b < boomCount) {
            boomAge[b] += dt
            if (boomAge[b] > (if (boomSize[b] == 2) 0.6f else 0.25f)) {
                val last = --boomCount
                boomX[b] = boomX[last]; boomY[b] = boomY[last]; boomSize[b] = boomSize[last]; boomAge[b] = boomAge[last]
            } else {
                b++
            }
        }
    }

    companion object {
        const val MIN_ROWS = 22
        const val MAX_ROWS = 38
        const val MAX_TANKS = 7
        const val MAX_SHELLS = 24
        const val MAX_BOOMS = 24

        /** Owner of a shell whose tank is gone: it still counts as an enemy shell. */
        const val ORPHAN = MAX_TANKS
        private val SPAWN_XS = intArrayOf(0, 12, 24)
        const val EMPTY = 0
        const val BRICK = 1
        const val STEEL = 2
        const val WATER = 3
        const val TREES = 4
        const val KIND_BASIC = 0
        const val KIND_FAST = 1
        const val KIND_POWER = 2
        const val KIND_ARMOR = 3
        const val GOAL_BASE = 0
        const val GOAL_PLAYER = 1
        const val GOAL_WANDER = 2
        const val BONUS_HELMET = 0
        const val BONUS_CLOCK = 1
        const val BONUS_SHOVEL = 2
        const val BONUS_STAR = 3
        const val BONUS_GRENADE = 4
        const val BONUS_TANK = 5
        const val BONUS_KINDS = 6
        const val EV_ENEMY_DOWN = 1 shl 16
        const val EV_PLAYER_HIT = 1 shl 17
        const val EV_BASE_LOST = 1 shl 18
        const val EV_OVER = 1 shl 19
        const val EV_CLEARED = 1 shl 20
        const val EV_STAGE = 1 shl 21
        const val EV_BONUS = 1 shl 22
        const val EV_BONUS_DROP = 1 shl 23
        const val EV_ARMOR_HIT = 1 shl 24
        const val EV_GRENADE = 1 shl 25
        const val RIGHT = 1
        const val DOWN = 2
        const val LEFT = 3
        const val UP = 4

        /** Directions: 0 none, 1 right, 2 down, 3 left, 4 up. */
        val DX = intArrayOf(0, 1, 0, -1, 0)
        val DY = intArrayOf(0, 0, 1, 0, -1)
        val OPPOSITE = intArrayOf(0, 3, 4, 1, 2)
    }
}
