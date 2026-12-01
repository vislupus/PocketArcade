package com.vislupus.pocketarcade.games.towers

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Tower defence on a grid. Every mission gets a freshly generated winding road from the top
 * edge to the bottom edge. Enemies (simple shapes) walk the road; towers stand on any other
 * cell, shoot on their own and can be upgraded or sold. Distances are in cells.
 *
 * Towers, each with its own way of hitting:
 * 0 gun     - a stream of fast bullets at one enemy;
 * 1 sniper  - an instant beam at long range, heavy hit;
 * 2 pulse   - no projectile: a shock ring around the tower hurts everything in range;
 * 3 frost   - an ice shard that bursts into a cloud and slows what it touches;
 * 4 rocket  - a homing rocket with a smoke trail; its explosion hurts everything nearby.
 * Enemies: 0 runner, 1 sprinter (fast, fragile), 2 block (slow, tough), 3 boss.
 */
class TowersWorld(private val rng: Random) {
    var cols = AppConfig.Towers.COLS
        private set
    var rows = 12
        private set

    /** Road cells in walking order; [onRoad] marks them for quick lookup. */
    var road = IntArray(0)
        private set
    var onRoad = BooleanArray(0)
        private set

    var towerType = IntArray(0)
        private set
    var towerLevel = IntArray(0)
        private set
    var towerAngle = FloatArray(0)
        private set
    private var towerCool = FloatArray(0)
    private var towerSpent = IntArray(0)

    /** Recoil of a tower that just fired, 1 -> 0, and seconds a new or moved tower still needs to set up. */
    var towerKick = FloatArray(0)
        private set
    var towerBusy = FloatArray(0)
        private set

    var enemyCount = 0
        private set
    val eType = IntArray(MAX_ENEMIES)
    val eHp = FloatArray(MAX_ENEMIES)
    val eMaxHp = FloatArray(MAX_ENEMIES)
    val eDist = FloatArray(MAX_ENEMIES)
    val eSlow = FloatArray(MAX_ENEMIES)
    val eX = FloatArray(MAX_ENEMIES)
    val eY = FloatArray(MAX_ENEMIES)

    /** Seconds an enemy still flashes after being hit. */
    val eFlash = FloatArray(MAX_ENEMIES)

    var shotCount = 0
        private set
    val sX = FloatArray(MAX_SHOTS)
    val sY = FloatArray(MAX_SHOTS)
    val sKind = IntArray(MAX_SHOTS)
    private val sTarget = IntArray(MAX_SHOTS)
    private val sDamage = FloatArray(MAX_SHOTS)
    private val sTx = FloatArray(MAX_SHOTS)
    private val sTy = FloatArray(MAX_SHOTS)

    /** Flight direction (for drawing rockets and shards), age and smoke timer of each shot. */
    val sAngle = FloatArray(MAX_SHOTS)
    private val sAge = FloatArray(MAX_SHOTS)
    private val sPuff = FloatArray(MAX_SHOTS)

    /**
     * Short-lived effects for the screen to draw: position, a second value pair (beam end,
     * radius, enemy type...), age, life time and kind (FX_ constants).
     */
    var fxCount = 0
        private set
    val fxX = FloatArray(MAX_FX)
    val fxY = FloatArray(MAX_FX)
    val fxA = FloatArray(MAX_FX)
    val fxB = FloatArray(MAX_FX)
    val fxT = FloatArray(MAX_FX)
    val fxLife = FloatArray(MAX_FX)
    val fxKind = IntArray(MAX_FX)

    var mission = 1
        private set
    var difficulty = 1
    var wave = 0
        private set
    var waves = 10
        private set
    var lives = 0
        private set
    var gold = 0
        private set
    var kills = 0
        private set

    /** True while enemies of the current wave are still coming or alive. */
    var fighting = false
        private set

    /** Seconds until the next wave starts by itself; negative = waiting for the player. */
    var countdown = -1f
        private set
    private var toSpawn = IntArray(0)
    private var spawnIndex = 0
    private var spawnTimer = 0f

    fun setSize(c: Int, r: Int) {
        cols = c
        rows = r.coerceIn(8, 24)
    }

    fun startMission(m: Int, diff: Int) {
        mission = m
        difficulty = diff
        val n = cols * rows
        onRoad = BooleanArray(n)
        towerType = IntArray(n) { -1 }
        towerLevel = IntArray(n)
        towerAngle = FloatArray(n) { -1.5708f }
        towerCool = FloatArray(n)
        towerSpent = IntArray(n)
        towerKick = FloatArray(n)
        towerBusy = FloatArray(n)
        buildRoad()
        enemyCount = 0
        shotCount = 0
        fxCount = 0
        wave = 0
        waves = AppConfig.Towers.BASE_WAVES + min(m, 8)
        lives = AppConfig.Towers.LIVES
        gold = AppConfig.Towers.START_GOLD + (m - 1) * 10
        kills = 0
        fighting = false
        countdown = -1f
    }

    /**
     * Winding road: go down two rows, then run sideways to a new column, and repeat. The free
     * row between two sideways runs keeps the road from touching itself and leaves room to build.
     */
    private fun buildRoad() {
        val list = ArrayList<Int>()
        var c = 1 + rng.nextInt(cols - 2)
        var r = 0
        list.add(c)
        while (r < rows - 1) {
            val down = min(2, rows - 1 - r)
            for (k in 0 until down) {
                r++
                list.add(r * cols + c)
            }
            if (r >= rows - 1) break
            var target = rng.nextInt(cols)
            var guard = 0
            while (kotlin.math.abs(target - c) < 2 && guard++ < 50) target = rng.nextInt(cols)
            while (c != target) {
                c += if (target > c) 1 else -1
                list.add(r * cols + c)
            }
        }
        road = list.toIntArray()
        for (cell in road) onRoad[cell] = true
    }

    // ---- Player actions ------------------------------------------------------------------

    fun cost(type: Int): Int = AppConfig.Towers.COST[type]
    fun upgradeCost(cell: Int): Int = (cost(towerType[cell]) * (0.7f + 0.5f * towerLevel[cell])).toInt()
    fun sellValue(cell: Int): Int = towerSpent[cell] * 6 / 10
    fun canBuild(cell: Int): Boolean = cell in onRoad.indices && !onRoad[cell] && towerType[cell] < 0

    fun build(cell: Int, type: Int): Boolean {
        if (!canBuild(cell) || gold < cost(type)) return false
        gold -= cost(type)
        towerType[cell] = type
        towerLevel[cell] = 1
        towerSpent[cell] = cost(type)
        towerCool[cell] = 0.2f
        towerBusy[cell] = AppConfig.Towers.BUILD_SECONDS
        towerKick[cell] = 0f
        return true
    }

    /**
     * Moves a tower to another free cell. It keeps its level and costs nothing, but needs
     * MOVE_SECONDS to set up before it fires again.
     */
    fun move(from: Int, to: Int): Boolean {
        if (from !in towerType.indices || towerType[from] < 0 || from == to || !canBuild(to)) return false
        towerType[to] = towerType[from]
        towerLevel[to] = towerLevel[from]
        towerSpent[to] = towerSpent[from]
        towerAngle[to] = towerAngle[from]
        towerCool[to] = 0f
        towerKick[to] = 0f
        towerBusy[to] = AppConfig.Towers.MOVE_SECONDS
        towerType[from] = -1
        towerLevel[from] = 0
        towerSpent[from] = 0
        towerBusy[from] = 0f
        return true
    }

    fun upgrade(cell: Int): Boolean {
        if (cell !in towerType.indices || towerType[cell] < 0 || towerLevel[cell] >= AppConfig.Towers.MAX_LEVEL) return false
        val price = upgradeCost(cell)
        if (gold < price) return false
        gold -= price
        towerSpent[cell] += price
        towerLevel[cell]++
        return true
    }

    fun sell(cell: Int): Boolean {
        if (cell !in towerType.indices || towerType[cell] < 0) return false
        gold += sellValue(cell)
        towerType[cell] = -1
        towerLevel[cell] = 0
        towerSpent[cell] = 0
        return true
    }

    fun range(type: Int, level: Int): Float = AppConfig.Towers.RANGE[type] * (1f + 0.08f * (level - 1))
    fun damage(type: Int, level: Int): Float {
        var d = AppConfig.Towers.DAMAGE[type]
        for (i in 1 until level) d *= 1.55f
        return d
    }
    private fun reload(type: Int, level: Int): Float {
        var t = AppConfig.Towers.RELOAD[type]
        for (i in 1 until level) t *= 0.92f
        return t
    }

    /** Starts the next wave now. Sending it before the countdown ends pays a small bonus. */
    fun sendWave(): Boolean {
        if (fighting || wave >= waves) return false
        if (countdown > 0f) gold += (countdown * 2f).toInt()
        wave++
        val list = ArrayList<Int>()
        val n = 6 + (wave * 1.6f).toInt() + mission
        when {
            wave % 5 == 0 -> {
                for (i in 0 until 1 + wave / 10 + mission / 4) list.add(3)
                for (i in 0 until n / 2) list.add(if (i % 3 == 0) 2 else 0)
            }
            wave % 3 == 0 -> for (i in 0 until n + 3) list.add(1)
            else -> for (i in 0 until n) list.add(if (wave >= 4 && i % 4 == 3) 2 else if (wave >= 2 && i % 5 == 4) 1 else 0)
        }
        toSpawn = list.toIntArray()
        spawnIndex = 0
        spawnTimer = 0.3f
        fighting = true
        countdown = -1f
        return true
    }

    private fun spawn(type: Int) {
        if (enemyCount >= MAX_ENEMIES) return
        val i = enemyCount++
        val grow = 1f + AppConfig.Towers.HP_PER_WAVE * (wave - 1) + AppConfig.Towers.HP_WAVE_SQUARED * wave * wave
        val hp = AppConfig.Towers.BASE_HP * grow * (1f + AppConfig.Towers.HP_PER_MISSION * (mission - 1)) *
            floatArrayOf(0.8f, 1f, 1.25f)[difficulty] * ENEMY_HP[type]
        eType[i] = type
        eHp[i] = hp
        eMaxHp[i] = hp
        eDist[i] = -0.9f
        eSlow[i] = 0f
        eFlash[i] = 0f
        place(i)
    }

    /** Converts the distance walked into a position (cell units, cell centers at +0.5). */
    private fun place(i: Int) {
        val d = eDist[i]
        if (d <= 0f) {
            eX[i] = road[0] % cols + 0.5f
            eY[i] = d + 0.5f
            return
        }
        val k = d.toInt().coerceAtMost(road.size - 1)
        val f = d - k
        val a = road[k]
        val ax = a % cols + 0.5f
        val ay = a / cols + 0.5f
        if (k >= road.size - 1) {
            eX[i] = ax
            eY[i] = ay + f
        } else {
            val b = road[k + 1]
            eX[i] = ax + (b % cols + 0.5f - ax) * f
            eY[i] = ay + (b / cols + 0.5f - ay) * f
        }
    }

    // ---- Simulation ----------------------------------------------------------------------

    /** Advances time. Returns a bit mask of the EV_ constants. */
    fun step(dt: Float): Int {
        var ev = 0
        var f = 0
        while (f < fxCount) {
            fxT[f] += dt
            if (fxT[f] > fxLife[f]) {
                val last = --fxCount
                fxX[f] = fxX[last]; fxY[f] = fxY[last]; fxA[f] = fxA[last]; fxB[f] = fxB[last]
                fxT[f] = fxT[last]; fxLife[f] = fxLife[last]; fxKind[f] = fxKind[last]
            } else {
                f++
            }
        }
        for (cell in towerType.indices) {
            if (towerKick[cell] > 0f) towerKick[cell] = (towerKick[cell] - dt * 7f).coerceAtLeast(0f)
            if (towerBusy[cell] > 0f) towerBusy[cell] = (towerBusy[cell] - dt).coerceAtLeast(0f)
        }
        if (!fighting) {
            if (countdown > 0f) {
                countdown -= dt
                if (countdown <= 0f) sendWave()
            }
            return 0
        }
        if (spawnIndex < toSpawn.size) {
            spawnTimer -= dt
            if (spawnTimer <= 0f) {
                val t = toSpawn[spawnIndex++]
                spawn(t)
                spawnTimer = if (t == 1) 0.42f else if (t == 3) 1.6f else 0.7f
            }
        }
        // Enemies walk.
        var i = 0
        while (i < enemyCount) {
            var v = ENEMY_SPEED[eType[i]]
            if (eFlash[i] > 0f) eFlash[i] -= dt
            if (eSlow[i] > 0f) {
                eSlow[i] -= dt
                v *= AppConfig.Towers.FROST_SLOW
            }
            eDist[i] += v * dt
            if (eDist[i] >= road.size - 0.2f) {
                lives -= if (eType[i] == 3) 5 else 1
                ev = ev or EV_LEAK
                removeEnemy(i)
                continue
            }
            place(i)
            i++
        }
        // Towers aim at the enemy that is furthest along the road inside their range.
        for (cell in towerType.indices) {
            val type = towerType[cell]
            if (type < 0 || towerBusy[cell] > 0f) continue
            towerCool[cell] -= dt
            val tx = cell % cols + 0.5f
            val ty = cell / cols + 0.5f
            val r = range(type, towerLevel[cell])
            var best = -1
            var bestD = -10f
            for (e in 0 until enemyCount) {
                val dx = eX[e] - tx
                val dy = eY[e] - ty
                if (dx * dx + dy * dy > r * r) continue
                // Frost prefers enemies that are not slowed yet.
                val score = eDist[e] - (if (type == FROST && eSlow[e] > 0.3f) 100f else 0f)
                if (score > bestD) {
                    bestD = score
                    best = e
                }
            }
            if (best < 0) continue
            towerAngle[cell] = atan2(eY[best] - ty, eX[best] - tx)
            if (towerCool[cell] > 0f) continue
            towerCool[cell] = reload(type, towerLevel[cell])
            towerKick[cell] = 1f
            val dmg = damage(type, towerLevel[cell])
            when (type) {
                SNIPER -> {
                    // Instant: the beam is only a picture, the hit lands at once.
                    addFx(tx, ty, FX_BEAM, 0.2f, eX[best], eY[best])
                    addFx(eX[best], eY[best], FX_HIT, 0.25f, 1f)
                    ev = ev or hurt(best, dmg)
                }
                PULSE -> {
                    addFx(tx, ty, FX_PULSE, 0.4f, r)
                    var e = enemyCount - 1
                    while (e >= 0) {
                        val dx = eX[e] - tx
                        val dy = eY[e] - ty
                        if (dx * dx + dy * dy <= r * r) ev = ev or hurt(e, dmg)
                        e--
                    }
                }
                else -> if (shotCount < MAX_SHOTS) {
                    val s = shotCount++
                    val a = towerAngle[cell]
                    // Shots leave from the muzzle, not from the middle of the tower.
                    sX[s] = tx + kotlin.math.cos(a) * 0.3f
                    sY[s] = ty + kotlin.math.sin(a) * 0.3f
                    sKind[s] = type
                    sTarget[s] = best
                    sDamage[s] = dmg
                    sTx[s] = eX[best]
                    sTy[s] = eY[best]
                    sAngle[s] = a
                    sAge[s] = 0f
                    sPuff[s] = 0f
                }
            }
        }
        // Shots home in on their target; if it is gone they finish at its last position.
        var s = 0
        while (s < shotCount) {
            val t = sTarget[s]
            if (t in 0 until enemyCount) {
                sTx[s] = eX[t]
                sTy[s] = eY[t]
            }
            sAge[s] += dt
            val dx = sTx[s] - sX[s]
            val dy = sTy[s] - sY[s]
            val d = sqrt(dx * dx + dy * dy)
            var arrived: Boolean
            if (sKind[s] == ROCKET) {
                // A rocket starts slowly, speeds up and can only turn so fast, so it flies an arc.
                val speed = min(AppConfig.Towers.ROCKET_SPEED, 2.2f + sAge[s] * 16f)
                var turn = atan2(dy, dx) - sAngle[s]
                while (turn > 3.1416f) turn -= 6.2832f
                while (turn < -3.1416f) turn += 6.2832f
                val maxTurn = (5f + sAge[s] * 14f) * dt
                sAngle[s] += turn.coerceIn(-maxTurn, maxTurn)
                val stepLen = speed * dt
                sX[s] += kotlin.math.cos(sAngle[s]) * stepLen
                sY[s] += kotlin.math.sin(sAngle[s]) * stepLen
                sPuff[s] -= dt
                if (sPuff[s] <= 0f) {
                    sPuff[s] = 0.035f
                    addFx(sX[s] - kotlin.math.cos(sAngle[s]) * 0.18f, sY[s] - kotlin.math.sin(sAngle[s]) * 0.18f, FX_SMOKE, 0.5f)
                }
                arrived = d <= stepLen + 0.22f || sAge[s] > 4f
            } else {
                val stepLen = (if (sKind[s] == GUN) AppConfig.Towers.BULLET_SPEED else AppConfig.Towers.SHARD_SPEED) * dt
                arrived = d <= stepLen
                if (!arrived) {
                    sX[s] += dx / d * stepLen
                    sY[s] += dy / d * stepLen
                    sAngle[s] = atan2(dy, dx)
                }
            }
            if (arrived) {
                ev = ev or hit(s)
                val last = --shotCount
                sX[s] = sX[last]; sY[s] = sY[last]; sKind[s] = sKind[last]; sTarget[s] = sTarget[last]
                sDamage[s] = sDamage[last]; sTx[s] = sTx[last]; sTy[s] = sTy[last]
                sAngle[s] = sAngle[last]; sAge[s] = sAge[last]; sPuff[s] = sPuff[last]
            } else {
                s++
            }
        }
        if (lives <= 0) {
            fighting = false
            return ev or EV_LOST
        }
        if (spawnIndex >= toSpawn.size && enemyCount == 0) {
            fighting = false
            shotCount = 0
            gold += AppConfig.Towers.WAVE_BONUS + wave * 2
            if (wave >= waves) return ev or EV_MISSION_DONE
            countdown = AppConfig.Towers.WAVE_PAUSE_SECONDS
            return ev or EV_WAVE_DONE
        }
        return ev
    }

    private fun hit(s: Int): Int {
        var ev = 0
        when (sKind[s]) {
            FROST -> {
                val x = sTx[s]
                val y = sTy[s]
                val radius = AppConfig.Towers.FROST_RADIUS
                addFx(x, y, FX_FROST, 0.55f, radius)
                var e = enemyCount - 1
                while (e >= 0) {
                    val dx = eX[e] - x
                    val dy = eY[e] - y
                    if (dx * dx + dy * dy <= radius * radius) {
                        eSlow[e] = AppConfig.Towers.FROST_SECONDS
                        ev = ev or hurt(e, sDamage[s])
                    }
                    e--
                }
            }
            ROCKET -> {
                // The blast is strongest in the middle and half as strong at its rim.
                val x = sX[s]
                val y = sY[s]
                val radius = AppConfig.Towers.BLAST_RADIUS
                addFx(x, y, FX_SCORCH, 3f, radius)
                addFx(x, y, FX_BLAST, 0.5f, radius)
                var e = enemyCount - 1
                while (e >= 0) {
                    val dx = eX[e] - x
                    val dy = eY[e] - y
                    val d2 = dx * dx + dy * dy
                    if (d2 <= radius * radius) ev = ev or hurt(e, sDamage[s] * (1f - 0.5f * sqrt(d2) / radius))
                    e--
                }
            }
            else -> {
                val t = sTarget[s]
                if (t in 0 until enemyCount) {
                    val dx = eX[t] - sTx[s]
                    val dy = eY[t] - sTy[s]
                    if (dx * dx + dy * dy < 0.5f) {
                        addFx(eX[t], eY[t], FX_HIT, 0.18f, 0f)
                        ev = hurt(t, sDamage[s])
                    }
                }
            }
        }
        return ev
    }

    private fun hurt(e: Int, amount: Float): Int {
        eHp[e] -= amount
        eFlash[e] = 0.1f
        if (eHp[e] > 0f) return 0
        gold += ENEMY_GOLD[eType[e]]
        kills++
        addFx(eX[e], eY[e], FX_POP, 0.6f, eType[e].toFloat(), ENEMY_GOLD[eType[e]].toFloat())
        removeEnemy(e)
        return EV_KILL
    }

    private fun removeEnemy(i: Int) {
        val last = --enemyCount
        if (i != last) {
            eType[i] = eType[last]; eHp[i] = eHp[last]; eMaxHp[i] = eMaxHp[last]; eDist[i] = eDist[last]
            eSlow[i] = eSlow[last]; eX[i] = eX[last]; eY[i] = eY[last]; eFlash[i] = eFlash[last]
        }
        // Shots follow indices: retarget the ones that pointed at the moved or removed enemy.
        for (s in 0 until shotCount) {
            if (sTarget[s] == i) sTarget[s] = -1 else if (sTarget[s] == last) sTarget[s] = i
        }
    }

    private fun addFx(x: Float, y: Float, kind: Int, life: Float, a: Float = 0f, b: Float = 0f) {
        // Smoke is the first thing to go when the pool is nearly full.
        if (fxCount >= MAX_FX || (kind == FX_SMOKE && fxCount >= MAX_FX - 24)) return
        fxX[fxCount] = x
        fxY[fxCount] = y
        fxA[fxCount] = a
        fxB[fxCount] = b
        fxT[fxCount] = 0f
        fxLife[fxCount] = life
        fxKind[fxCount] = kind
        fxCount++
    }

    companion object {
        const val MAX_ENEMIES = 96
        const val MAX_SHOTS = 160
        const val MAX_FX = 220
        const val TYPES = 5
        const val GUN = 0
        const val SNIPER = 1
        const val PULSE = 2
        const val FROST = 3
        const val ROCKET = 4

        /** Effect kinds. A/B hold: beam end x/y; ring or cloud radius; enemy type and gold. */
        const val FX_BEAM = 1
        const val FX_PULSE = 2
        const val FX_FROST = 3
        const val FX_BLAST = 4
        const val FX_SCORCH = 5
        const val FX_SMOKE = 6
        const val FX_HIT = 7
        const val FX_POP = 8
        const val EV_LEAK = 1
        const val EV_KILL = 2
        const val EV_WAVE_DONE = 4
        const val EV_MISSION_DONE = 8
        const val EV_LOST = 16
        val ENEMY_HP = floatArrayOf(1f, 0.55f, 2.8f, 10f)
        val ENEMY_SPEED = floatArrayOf(1.15f, 2.0f, 0.75f, 0.55f)
        val ENEMY_GOLD = intArrayOf(3, 3, 6, 35)
    }
}
