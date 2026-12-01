package com.vislupus.pocketarcade.games.pirates

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** One vessel. Instances are pooled and reused; check [active]. */
class Ship {
    var active = false
    var enemy = false
    var type = 0
    var x = 0f
    var y = 0f
    var heading = 0f
    var speed = 0f
    var hp = 0f
    var maxHp = 0f
    var maxSpeed = 0f
    var turnRate = 0f
    var range = 0f
    var damage = 0f
    var reload = 0f
    var cooldown = 0f
    var radius = 0f
    var gold = 0

    /** Orders (player ships): a destination, or a ship to chase. AI ships use [targetShip] too. */
    var hasMove = false
    var moveX = 0f
    var moveY = 0f
    var targetShip = -1

    /** Seconds left of the sinking animation; the ship is removed when it reaches zero. */
    var sinking = 0f

    /** Per-ship phase so orbits and zig-zags are not synchronized. */
    var phase = 0f
    var orbitSign = 1f
    val alive: Boolean get() = active && sinking <= 0f
}

/**
 * Top-down island defence. The island with its fort sits in the middle of the sea, enemy ships
 * arrive in waves from every side, and the player commands a small fleet. All ships fire on
 * their own when a target is in range. Coordinates: x in 0..[width], y in 0..[height].
 */
class PiratesWorld(private val rng: Random) {
    /** Sea size in sea units. The width is fixed; the height follows the screen so the sea fills it. */
    var width = 84f
        private set
    var height = 126f
        private set
    val islandX: Float get() = width / 2f
    val islandY: Float get() = height / 2f

    /** Call between waves only: sets the sea height for a screen of the given height / width ratio. */
    fun setAspect(aspect: Float) {
        height = (width * aspect).coerceIn(70f, 190f)
    }

    val ships = Array(MAX_SHIPS) { Ship() }

    var shotCount = 0
        private set
    val shotX = FloatArray(MAX_SHOTS)
    val shotY = FloatArray(MAX_SHOTS)
    private val shotVx = FloatArray(MAX_SHOTS)
    private val shotVy = FloatArray(MAX_SHOTS)
    private val shotTtl = FloatArray(MAX_SHOTS)
    private val shotDamage = FloatArray(MAX_SHOTS)
    private val shotEnemy = BooleanArray(MAX_SHOTS)
    private val shotAtFort = BooleanArray(MAX_SHOTS)

    /** Visual effects: kind 0 = splash, 1 = hit, 2 = big explosion. */
    var fxCount = 0
        private set
    val fxX = FloatArray(MAX_FX)
    val fxY = FloatArray(MAX_FX)
    val fxT = FloatArray(MAX_FX)
    val fxKind = IntArray(MAX_FX)

    var wave = 1
    var gold = 0
    var kills = 0
    var difficulty = 1
    val upgrades = IntArray(UPGRADE_COUNT)
    var fortHp = 0f
    var fortMaxHp = 0f
        private set
    private var fortCooldown = 0f

    /** True while a wave is being fought; false between waves (shop). */
    var fighting = false
        private set
    private var toSpawn = IntArray(0)
    private var spawnIndex = 0
    private var spawnTimer = 0f
    private var spawnAngles = FloatArray(0)
    var time = 0f
        private set

    /** Hard difficulty: the player ship every hunter concentrates on. */
    private var focusTarget = -1
    private var focusTimer = 0f

    fun reset(diff: Int) {
        difficulty = diff
        wave = 1
        gold = 0
        kills = 0
        upgrades.fill(0)
        recomputeFort()
        fortHp = fortMaxHp
        prepare()
    }

    fun recomputeFort() {
        fortMaxHp = AppConfig.Pirates.FORT_HP + upgrades[UP_WALLS] * AppConfig.Pirates.WALLS_HP_PER_LEVEL
    }

    /** Clears the sea and puts the player's fleet around the island, fully repaired. */
    fun prepare() {
        fighting = false
        for (s in ships) s.active = false
        shotCount = 0
        fxCount = 0
        recomputeFort()
        fortHp = fortHp.coerceIn(1f, fortMaxHp)
        val n = AppConfig.Pirates.FLEET_SIZE
        for (i in 0 until n) {
            val s = ships[i]
            val ang = (-PI / 2 + 2 * PI * i / n).toFloat()
            s.active = true
            s.enemy = false
            s.type = TYPE_PLAYER
            s.x = islandX + cos(ang) * (ISLAND_R + 9f)
            s.y = islandY + sin(ang) * (ISLAND_R + 9f)
            s.heading = ang
            s.speed = 0f
            s.maxHp = AppConfig.Pirates.SHIP_HP * (1f + 0.2f * upgrades[UP_HULL])
            s.hp = s.maxHp
            s.maxSpeed = AppConfig.Pirates.SHIP_SPEED * (1f + 0.1f * upgrades[UP_SAILS])
            s.turnRate = 2.4f * (1f + 0.1f * upgrades[UP_SAILS])
            s.range = AppConfig.Pirates.SHIP_RANGE
            s.damage = AppConfig.Pirates.SHIP_DAMAGE * (1f + 0.18f * upgrades[UP_GUNS])
            s.reload = AppConfig.Pirates.SHIP_RELOAD * (1f - 0.09f * upgrades[UP_RELOAD])
            s.cooldown = 0f
            s.radius = 3f
            s.hasMove = false
            s.targetShip = -1
            s.sinking = 0f
            s.phase = i * 2.1f
            s.orbitSign = if (i % 2 == 0) 1f else -1f
        }
    }

    fun upgradeCost(u: Int): Int = AppConfig.Pirates.UPGRADE_BASE_COST[u] + AppConfig.Pirates.UPGRADE_STEP_COST[u] * upgrades[u]
    fun canUpgrade(u: Int): Boolean = upgrades[u] < AppConfig.Pirates.MAX_UPGRADE_LEVEL && gold >= upgradeCost(u)

    fun buy(u: Int): Boolean {
        if (!canUpgrade(u)) return false
        gold -= upgradeCost(u)
        upgrades[u]++
        if (u == UP_WALLS) {
            recomputeFort()
            fortHp = minOf(fortMaxHp, fortHp + AppConfig.Pirates.WALLS_HP_PER_LEVEL)
        }
        prepare()
        return true
    }

    fun repairCost(): Int = AppConfig.Pirates.REPAIR_COST

    fun repair(): Boolean {
        if (gold < repairCost() || fortHp >= fortMaxHp) return false
        gold -= repairCost()
        fortHp = fortMaxHp
        return true
    }

    fun startWave() {
        prepare()
        val mul = floatArrayOf(0.8f, 1f, 1.25f)[difficulty]
        var budget = ((AppConfig.Pirates.WAVE_BASE_BUDGET + wave * AppConfig.Pirates.WAVE_BUDGET_PER_WAVE + wave * wave * AppConfig.Pirates.WAVE_BUDGET_ACCELERATION) * mul).toInt().coerceAtLeast(2)
        val list = ArrayList<Int>()
        while (budget > 0 && list.size < MAX_SHIPS - AppConfig.Pirates.FLEET_SIZE - 2) {
            val roll = rng.nextInt(100)
            val t = when {
                wave >= 5 && budget >= 4 && roll < 18 -> TYPE_GALLEON
                wave >= 4 && budget >= 2 && roll < 34 -> TYPE_FIRESHIP
                wave >= 2 && budget >= 2 && roll < 68 -> TYPE_CORSAIR
                else -> TYPE_RAIDER
            }
            list.add(t)
            budget -= COST[t]
        }
        toSpawn = list.toIntArray()
        spawnIndex = 0
        spawnTimer = 1.2f
        // Later waves arrive from several sides at once.
        val dirs = (1 + wave / 2).coerceAtMost(4)
        val base = rng.nextFloat() * 6.2832f
        spawnAngles = FloatArray(dirs) { base + it * 6.2832f / dirs + (rng.nextFloat() - 0.5f) * 0.5f }
        focusTarget = -1
        fighting = true
    }

    private fun spawn(type: Int) {
        val s = ships.firstOrNull { !it.active } ?: return
        val ang = spawnAngles[rng.nextInt(spawnAngles.size)] + (rng.nextFloat() - 0.5f) * 0.35f
        // Start just outside the visible sea on the ray from the island.
        val dx = cos(ang)
        val dy = sin(ang)
        val tx = if (abs(dx) < 1e-4f) Float.MAX_VALUE else (if (dx > 0) (width - islandX + 5f) / dx else (-islandX - 5f) / dx)
        val ty = if (abs(dy) < 1e-4f) Float.MAX_VALUE else (if (dy > 0) (height - islandY + 5f) / dy else (-islandY - 5f) / dy)
        val t = minOf(tx, ty)
        val hpMul = floatArrayOf(0.8f, 1f, 1.2f)[difficulty] * (1f + (wave - 1) * AppConfig.Pirates.ENEMY_HP_GROWTH)
        val dmgMul = floatArrayOf(0.8f, 1f, 1.2f)[difficulty]
        s.active = true
        s.enemy = true
        s.type = type
        s.x = islandX + dx * t
        s.y = islandY + dy * t
        s.heading = ang + PI.toFloat()
        s.maxHp = STAT_HP[type] * hpMul
        s.hp = s.maxHp
        s.maxSpeed = STAT_SPEED[type]
        s.speed = s.maxSpeed
        s.turnRate = STAT_TURN[type]
        s.range = STAT_RANGE[type]
        s.damage = STAT_DAMAGE[type] * dmgMul
        s.reload = STAT_RELOAD[type]
        s.cooldown = s.reload * rng.nextFloat()
        s.radius = STAT_RADIUS[type]
        s.gold = STAT_GOLD[type]
        s.hasMove = false
        s.targetShip = -1
        s.sinking = 0f
        s.phase = rng.nextFloat() * 6.28f
        s.orbitSign = if (rng.nextBoolean()) 1f else -1f
    }

    fun enemiesLeft(): Int {
        var n = toSpawn.size - spawnIndex
        for (s in ships) if (s.active && s.enemy) n++
        return n
    }

    fun orderMove(i: Int, x: Float, y: Float) {
        val s = ships[i]
        if (!s.alive || s.enemy) return
        var tx = x.coerceIn(3f, width - 3f)
        var ty = y.coerceIn(3f, height - 3f)
        // A destination on the island becomes the nearest point of its shore.
        val dx = tx - islandX
        val dy = ty - islandY
        val d = sqrt(dx * dx + dy * dy)
        if (d < ISLAND_R + 5f) {
            val k = (ISLAND_R + 5f) / d.coerceAtLeast(0.01f)
            tx = islandX + dx * k
            ty = islandY + dy * k
        }
        s.hasMove = true
        s.moveX = tx
        s.moveY = ty
        s.targetShip = -1
    }

    fun orderAttack(i: Int, target: Int) {
        val s = ships[i]
        if (!s.alive || s.enemy || !ships[target].alive) return
        s.targetShip = target
        s.hasMove = false
    }

    /** Index of the ship of the given side nearest to (x, y) within [maxDist], or -1. */
    fun shipAt(x: Float, y: Float, enemy: Boolean, maxDist: Float): Int {
        var best = -1
        var bestD = maxDist
        for (i in ships.indices) {
            val s = ships[i]
            if (!s.alive || s.enemy != enemy) continue
            val d = dist(s.x, s.y, x, y) - s.radius
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    private fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        return sqrt(dx * dx + dy * dy)
    }

    private fun addFx(x: Float, y: Float, kind: Int) {
        if (fxCount >= MAX_FX) return
        fxX[fxCount] = x
        fxY[fxCount] = y
        fxT[fxCount] = 0f
        fxKind[fxCount] = kind
        fxCount++
    }

    /** Advances the battle. Returns [EV_WAVE_CLEARED], [EV_FORT_LOST] or 0. */
    fun step(dt: Float): Int {
        time += dt
        var i = 0
        while (i < fxCount) {
            fxT[i] += dt
            if (fxT[i] > FX_LIFE[fxKind[i]]) {
                val last = fxCount - 1
                fxX[i] = fxX[last]
                fxY[i] = fxY[last]
                fxT[i] = fxT[last]
                fxKind[i] = fxKind[last]
                fxCount = last
            } else {
                i++
            }
        }
        if (!fighting) return 0
        if (spawnIndex < toSpawn.size) {
            spawnTimer -= dt
            if (spawnTimer <= 0f) {
                spawn(toSpawn[spawnIndex++])
                spawnTimer = (AppConfig.Pirates.SPAWN_SECONDS - wave * 0.06f).coerceAtLeast(0.9f) * (0.7f + rng.nextFloat() * 0.6f)
            }
        }
        if (difficulty >= 2) updateFocus(dt)
        for (k in ships.indices) {
            val s = ships[k]
            if (!s.active) continue
            if (s.sinking > 0f) {
                s.sinking -= dt
                if (s.sinking <= 0f) s.active = false
                continue
            }
            if (s.enemy) PiratesAi.steer(this, k, dt) else steerPlayer(k, dt)
            s.cooldown -= dt
            if (s.cooldown <= 0f && s.damage > 0f) fireFrom(k)
            if (!s.enemy && !s.hasMove && s.targetShip < 0 && dist(s.x, s.y, islandX, islandY) < ISLAND_R + 9f) {
                s.hp = minOf(s.maxHp, s.hp + AppConfig.Pirates.DOCK_REPAIR_PER_SECOND * dt)
            }
        }
        fortCooldown -= dt
        if (fortCooldown <= 0f) fireFort()
        stepShots(dt)
        if (fortHp <= 0f) {
            fighting = false
            addFx(islandX, islandY, 2)
            return EV_FORT_LOST
        }
        if (spawnIndex >= toSpawn.size && enemiesLeft() == 0) {
            fighting = false
            gold += AppConfig.Pirates.WAVE_BONUS_GOLD + wave * AppConfig.Pirates.WAVE_BONUS_PER_WAVE
            wave++
            return EV_WAVE_CLEARED
        }
        return 0
    }

    private fun updateFocus(dt: Float) {
        focusTimer -= dt
        if (focusTimer > 0f && focusTarget >= 0 && ships[focusTarget].alive) return
        focusTimer = 2.5f
        // Pick the player ship that is cheapest to sink: low hull, close to the hunters.
        var cx = 0f
        var cy = 0f
        var n = 0
        for (s in ships) if (s.alive && s.enemy && s.type == TYPE_CORSAIR) {
            cx += s.x
            cy += s.y
            n++
        }
        focusTarget = -1
        if (n == 0) return
        cx /= n
        cy /= n
        var best = Float.MAX_VALUE
        for (k in ships.indices) {
            val s = ships[k]
            if (!s.alive || s.enemy) continue
            val v = s.hp + dist(s.x, s.y, cx, cy) * 1.2f
            if (v < best) {
                best = v
                focusTarget = k
            }
        }
    }

    fun focus(): Int = focusTarget

    private fun steerPlayer(k: Int, dt: Float) {
        val s = ships[k]
        if (s.targetShip >= 0 && !ships[s.targetShip].alive) s.targetShip = -1
        if (s.targetShip < 0 && !s.hasMove && AppConfig.Pirates.AUTO_ENGAGE_RANGE > 0f) {
            // Idle ships defend on their own against anything that comes close.
            val near = shipAt(s.x, s.y, true, AppConfig.Pirates.AUTO_ENGAGE_RANGE)
            if (near >= 0) s.targetShip = near
        }
        if (s.targetShip >= 0) {
            val t = ships[s.targetShip]
            PiratesAi.engage(this, s, t.x, t.y, s.range * 0.72f, dt)
        } else if (s.hasMove) {
            val d = dist(s.x, s.y, s.moveX, s.moveY)
            if (d < 1.5f) {
                s.hasMove = false
                s.speed = 0f
            } else {
                PiratesAi.sail(this, s, s.moveX - s.x, s.moveY - s.y, minOf(1f, d / 6f + 0.25f), dt, true)
            }
        } else {
            s.speed *= (1f - 3f * dt).coerceAtLeast(0f)
            PiratesAi.advance(this, s, dt)
        }
    }

    private fun fireFrom(k: Int) {
        val s = ships[k]
        // Preferred target first, then the nearest opponent in range, then (for enemies) the fort.
        var target = -1
        if (s.targetShip >= 0 && ships[s.targetShip].alive && dist(s.x, s.y, ships[s.targetShip].x, ships[s.targetShip].y) <= s.range) {
            target = s.targetShip
        }
        val fortInRange = s.enemy && dist(s.x, s.y, islandX, islandY) <= s.range + ISLAND_R * 0.6f
        val siege = s.enemy && (s.type == TYPE_RAIDER || s.type == TYPE_GALLEON)
        if (target < 0 && !(siege && fortInRange)) target = shipAt(s.x, s.y, !s.enemy, s.range + 3f)
        if (target >= 0) {
            val t = ships[target]
            val lead = !s.enemy || difficulty >= 1
            shootAt(s.x, s.y, t.x, t.y, if (lead) cos(t.heading) * t.speed else 0f, if (lead) sin(t.heading) * t.speed else 0f, s.damage, s.enemy, false, s.range)
            s.cooldown = s.reload
        } else if (fortInRange) {
            shootAt(s.x, s.y, islandX, islandY, 0f, 0f, s.damage, true, true, s.range + ISLAND_R)
            s.cooldown = s.reload
        }
    }

    private fun fireFort() {
        val range = AppConfig.Pirates.FORT_RANGE
        var best = -1
        var bestD = range + ISLAND_R
        for (k in ships.indices) {
            val s = ships[k]
            if (!s.alive || !s.enemy) continue
            // Fire ships first: they do the most damage on arrival.
            val d = dist(s.x, s.y, islandX, islandY) - (if (s.type == TYPE_FIRESHIP) 12f else 0f)
            if (d < bestD) {
                bestD = d
                best = k
            }
        }
        if (best < 0) return
        val t = ships[best]
        val a = atan2(t.y - islandY, t.x - islandX)
        val dmg = AppConfig.Pirates.FORT_DAMAGE + upgrades[UP_TOWER] * AppConfig.Pirates.TOWER_DAMAGE_PER_LEVEL
        shootAt(islandX + cos(a) * ISLAND_R * 0.4f, islandY + sin(a) * ISLAND_R * 0.4f, t.x, t.y, cos(t.heading) * t.speed, sin(t.heading) * t.speed, dmg, false, false, range + ISLAND_R)
        fortCooldown = AppConfig.Pirates.FORT_RELOAD * (1f - 0.08f * upgrades[UP_TOWER])
    }

    private fun shootAt(x: Float, y: Float, tx: Float, ty: Float, tvx: Float, tvy: Float, damage: Float, enemy: Boolean, atFort: Boolean, range: Float) {
        if (shotCount >= MAX_SHOTS) return
        val v = AppConfig.Pirates.SHOT_SPEED
        // Aim where the target will be after the flight time (one refinement step is plenty).
        var flight = dist(x, y, tx, ty) / v
        val ax = tx + tvx * flight
        val ay = ty + tvy * flight
        flight = dist(x, y, ax, ay) / v
        val bx = tx + tvx * flight
        val by = ty + tvy * flight
        val ang = atan2(by - y, bx - x) + (rng.nextFloat() - 0.5f) * AppConfig.Pirates.SHOT_SPREAD
        val n = shotCount++
        shotX[n] = x
        shotY[n] = y
        shotVx[n] = cos(ang) * v
        shotVy[n] = sin(ang) * v
        shotTtl[n] = range * 1.15f / v
        shotDamage[n] = damage
        shotEnemy[n] = enemy
        shotAtFort[n] = atFort
    }

    private fun stepShots(dt: Float) {
        var n = 0
        while (n < shotCount) {
            shotX[n] += shotVx[n] * dt
            shotY[n] += shotVy[n] * dt
            shotTtl[n] -= dt
            var done = false
            if (shotEnemy[n] && shotAtFort[n] && dist(shotX[n], shotY[n], islandX, islandY) < ISLAND_R * 0.7f) {
                fortHp -= shotDamage[n]
                addFx(shotX[n], shotY[n], 1)
                done = true
            }
            if (!done) {
                for (k in ships.indices) {
                    val s = ships[k]
                    if (!s.alive || s.enemy == shotEnemy[n]) continue
                    if (dist(shotX[n], shotY[n], s.x, s.y) < s.radius * 0.95f) {
                        damageShip(k, shotDamage[n])
                        addFx(shotX[n], shotY[n], 1)
                        done = true
                        break
                    }
                }
            }
            if (!done && shotTtl[n] <= 0f) {
                if (dist(shotX[n], shotY[n], islandX, islandY) > ISLAND_R) addFx(shotX[n], shotY[n], 0)
                done = true
            }
            if (done) {
                val last = shotCount - 1
                shotX[n] = shotX[last]
                shotY[n] = shotY[last]
                shotVx[n] = shotVx[last]
                shotVy[n] = shotVy[last]
                shotTtl[n] = shotTtl[last]
                shotDamage[n] = shotDamage[last]
                shotEnemy[n] = shotEnemy[last]
                shotAtFort[n] = shotAtFort[last]
                shotCount = last
            } else {
                n++
            }
        }
    }

    fun damageShip(k: Int, amount: Float) {
        val s = ships[k]
        if (!s.alive) return
        s.hp -= amount
        if (s.hp <= 0f) {
            s.sinking = 0.8f
            addFx(s.x, s.y, 2)
            if (s.enemy) {
                gold += s.gold
                kills++
            }
        }
    }

    /** A fire ship reached the shore. */
    fun ram(k: Int) {
        val s = ships[k]
        fortHp -= AppConfig.Pirates.FIRESHIP_DAMAGE * floatArrayOf(0.8f, 1f, 1.2f)[difficulty]
        s.hp = 0f
        s.sinking = 0.5f
        addFx(s.x, s.y, 2)
    }

    companion object {
        const val ISLAND_R = 10f
        const val MAX_SHIPS = 32
        const val MAX_SHOTS = 160
        const val MAX_FX = 64
        const val EV_WAVE_CLEARED = 1
        const val EV_FORT_LOST = 2

        const val TYPE_PLAYER = 0
        const val TYPE_RAIDER = 1
        const val TYPE_CORSAIR = 2
        const val TYPE_GALLEON = 3
        const val TYPE_FIRESHIP = 4

        const val UP_HULL = 0
        const val UP_GUNS = 1
        const val UP_RELOAD = 2
        const val UP_SAILS = 3
        const val UP_WALLS = 4
        const val UP_TOWER = 5
        const val UPGRADE_COUNT = 6

        // Enemy statistics by type (index 0 unused).
        val STAT_HP = floatArrayOf(0f, 26f, 46f, 115f, 30f)
        val STAT_SPEED = floatArrayOf(0f, 9f, 7.5f, 4.6f, 10.5f)
        val STAT_TURN = floatArrayOf(0f, 2.6f, 2.2f, 1.2f, 2.4f)
        val STAT_RANGE = floatArrayOf(0f, 15f, 19f, 26f, 0f)
        val STAT_DAMAGE = floatArrayOf(0f, 4f, 6f, 11f, 0f)
        val STAT_RELOAD = floatArrayOf(0f, 1.6f, 1.9f, 2.8f, 9f)
        val STAT_RADIUS = floatArrayOf(0f, 2.4f, 3f, 3.9f, 2.5f)
        val STAT_GOLD = intArrayOf(0, 8, 14, 30, 10)
        val COST = intArrayOf(0, 1, 2, 4, 2)
        val FX_LIFE = floatArrayOf(0.45f, 0.3f, 0.7f)
    }
}
