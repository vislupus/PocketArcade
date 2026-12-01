package com.vislupus.pocketarcade.games.arena

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A free-for-all tank arena: shoot shapes for experience, level up, spend points on eight stats,
 * pick stronger tank classes, and survive the bot tanks that do the same.
 *
 * Tank 0 is the player, the others are bots. World units: the arena is [size] across; a fresh
 * tank has a radius of about 24.
 */
class ArenaWorld(private val rng: Random) {
    val size = AppConfig.Arena.SIZE
    var difficulty = 1
        private set
    var time = 0f
        private set
    var over = false
        private set
    var botCount = 0
        private set

    // ---- Tanks -------------------------------------------------------------------------------
    val tx = FloatArray(MAX_TANKS)
    val ty = FloatArray(MAX_TANKS)
    val tvx = FloatArray(MAX_TANKS)
    val tvy = FloatArray(MAX_TANKS)
    val tAim = FloatArray(MAX_TANKS)
    val tHp = FloatArray(MAX_TANKS)
    val tAlive = BooleanArray(MAX_TANKS)
    val tLevel = IntArray(MAX_TANKS)
    val tScore = IntArray(MAX_TANKS)
    val tClass = IntArray(MAX_TANKS)
    val tStats = IntArray(MAX_TANKS * STATS)
    val tPoints = IntArray(MAX_TANKS)
    val tKills = IntArray(MAX_TANKS)
    val tName = IntArray(MAX_TANKS)
    val tColor = IntArray(MAX_TANKS)

    /** Spawn protection, hit flash and the fade after death (1 -> 0), in seconds / parts. */
    val tShield = FloatArray(MAX_TANKS)
    val tFlash = FloatArray(MAX_TANKS)
    val tFade = FloatArray(MAX_TANKS)

    /** Barrel recoil for drawing, per barrel (1 right after a shot). */
    val tKick = FloatArray(MAX_TANKS * ArenaClasses.MAX_BARRELS)
    private val tCool = FloatArray(MAX_TANKS * ArenaClasses.MAX_BARRELS)
    private val tNoHit = FloatArray(MAX_TANKS)
    private val tRespawn = FloatArray(MAX_TANKS)
    private val tFiring = BooleanArray(MAX_TANKS)
    private val tMoveX = FloatArray(MAX_TANKS)
    private val tMoveY = FloatArray(MAX_TANKS)

    // Bot brains.
    private val bThink = FloatArray(MAX_TANKS)
    private val bTargetTank = IntArray(MAX_TANKS)
    private val bTargetShape = IntArray(MAX_TANKS)
    private val bRoamX = FloatArray(MAX_TANKS)
    private val bRoamY = FloatArray(MAX_TANKS)
    private val bNoise = FloatArray(MAX_TANKS)
    private val bStrafe = FloatArray(MAX_TANKS)
    private val bFlee = BooleanArray(MAX_TANKS)

    /** A bot that was hit goes after the shooter for a while. */
    private val bAnger = FloatArray(MAX_TANKS)
    private val bAngerAt = IntArray(MAX_TANKS)

    /** Who destroyed the player (tank index), for the result. */
    var killer = -1
        private set

    // ---- Shapes ------------------------------------------------------------------------------
    val shKind = IntArray(MAX_SHAPES)
    val shX = FloatArray(MAX_SHAPES)
    val shY = FloatArray(MAX_SHAPES)
    private val shVx = FloatArray(MAX_SHAPES)
    private val shVy = FloatArray(MAX_SHAPES)
    val shAngle = FloatArray(MAX_SHAPES)
    private val shSpin = FloatArray(MAX_SHAPES)
    val shHp = FloatArray(MAX_SHAPES)
    val shAlive = BooleanArray(MAX_SHAPES)
    val shFlash = FloatArray(MAX_SHAPES)

    /** Fade after a shape breaks (1 -> 0); the slot is free again when it reaches 0. */
    val shFade = FloatArray(MAX_SHAPES)
    private var shapeTimer = 0f

    // ---- Bullets -----------------------------------------------------------------------------
    var bulletCount = 0
        private set
    val bx = FloatArray(MAX_BULLETS)
    val by = FloatArray(MAX_BULLETS)
    private val bvx = FloatArray(MAX_BULLETS)
    private val bvy = FloatArray(MAX_BULLETS)
    val br = FloatArray(MAX_BULLETS)
    private val bHp = FloatArray(MAX_BULLETS)
    private val bDmg = FloatArray(MAX_BULLETS)
    private val bLife = FloatArray(MAX_BULLETS)
    val bOwner = IntArray(MAX_BULLETS)
    private val bLastHit = IntArray(MAX_BULLETS)

    /** Fade of a spent bullet (1 -> 0); 0 while it still flies. */
    val bFade = FloatArray(MAX_BULLETS)

    // Spatial grid for collisions (bullets and shapes).
    private val gridN = (size / GRID).toInt() + 1
    private val bulletHead = IntArray(gridN * gridN)
    private val bulletNext = IntArray(MAX_BULLETS)
    private val shapeHead = IntArray(gridN * gridN)
    private val shapeNext = IntArray(MAX_SHAPES)

    /** Latest event details for the screen. */
    var lastX = 0f
        private set
    var lastY = 0f
        private set
    var lastXp = 0
        private set
    var lastVictim = -1
        private set

    // ---- Player control ----------------------------------------------------------------------

    fun move(x: Float, y: Float) {
        val len = hypot(x, y)
        if (len > 1f) {
            tMoveX[0] = x / len
            tMoveY[0] = y / len
        } else {
            tMoveX[0] = x
            tMoveY[0] = y
        }
    }

    fun aim(angle: Float) {
        tAim[0] = angle
    }

    fun fire(on: Boolean) {
        tFiring[0] = on
    }

    // ---- Setup -------------------------------------------------------------------------------

    fun newGame(diff: Int) {
        start(diff, 0, ArenaClasses.TANK, null)
    }

    /** Continues with the player's score, class and stats in a fresh arena. */
    fun resume(diff: Int, score: Int, cls: Int, stats: IntArray?) {
        start(diff, score.coerceAtLeast(0), cls.coerceIn(0, ArenaClasses.ALL.size - 1), stats)
    }

    private fun start(diff: Int, score: Int, cls: Int, stats: IntArray?) {
        difficulty = diff
        time = 0f
        over = false
        killer = -1
        bulletCount = 0
        for (s in 0 until MAX_SHAPES) {
            shAlive[s] = false
            shFade[s] = 0f
        }
        for (k in 0 until SHAPE_TARGET) spawnShape(true)
        botCount = AppConfig.Arena.BOTS[diff]
        for (i in 0 until MAX_TANKS) {
            tAlive[i] = false
            tFade[i] = 0f
        }
        // The player starts somewhere away from the middle.
        val a = rng.nextFloat() * 6.2832f
        setupTank(0, size / 2f + cos(a) * size * 0.32f, size / 2f + sin(a) * size * 0.32f, score, cls)
        tName[0] = -1
        tColor[0] = 0
        if (stats != null) {
            var spent = 0
            for (k in 0 until STATS) {
                tStats[k] = stats.getOrElse(k) { 0 }.coerceIn(0, MAX_STAT)
                spent += tStats[k]
            }
            tPoints[0] = (pointsFor(tLevel[0]) - spent).coerceAtLeast(0)
        }
        tHp[0] = maxHp(0)
        tShield[0] = AppConfig.Arena.SPAWN_SHIELD_SECONDS
        val names = IntArray(BOT_NAMES.size) { it }
        for (k in names.indices.reversed()) {
            val j = rng.nextInt(k + 1)
            val t = names[k]
            names[k] = names[j]
            names[j] = t
        }
        for (i in 1..botCount) {
            tName[i] = names[i % names.size]
            tColor[i] = i
            spawnBot(i, AppConfig.Arena.START_BOT_LEVEL[diff])
        }
    }

    private fun setupTank(i: Int, x: Float, y: Float, score: Int, cls: Int) {
        tx[i] = x
        ty[i] = y
        tvx[i] = 0f
        tvy[i] = 0f
        tScore[i] = score
        tLevel[i] = levelFor(score)
        tClass[i] = cls
        for (k in 0 until STATS) tStats[i * STATS + k] = 0
        tPoints[i] = pointsFor(tLevel[i])
        tKills[i] = 0
        tAlive[i] = true
        tFade[i] = 0f
        tFlash[i] = 0f
        tNoHit[i] = 0f
        tFiring[i] = false
        tMoveX[i] = 0f
        tMoveY[i] = 0f
        tShield[i] = 0f
        for (k in 0 until ArenaClasses.MAX_BARRELS) {
            tCool[i * ArenaClasses.MAX_BARRELS + k] = 0f
            tKick[i * ArenaClasses.MAX_BARRELS + k] = 0f
        }
        tHp[i] = maxHp(i)
    }

    /** A bot appears far from the player with a level up to [maxLevel]. */
    private fun spawnBot(i: Int, maxLevel: Int) {
        var x = 0f
        var y = 0f
        for (tries in 0 until 30) {
            x = 200f + rng.nextFloat() * (size - 400f)
            y = 200f + rng.nextFloat() * (size - 400f)
            if (!tAlive[0] || hypot(x - tx[0], y - ty[0]) > AppConfig.Arena.BOT_SPAWN_DISTANCE) break
        }
        val level = 1 + rng.nextInt(maxLevel.coerceAtLeast(1))
        setupTank(i, x, y, xpFor(level), ArenaClasses.TANK)
        // Class choices and points as if the bot had played up to here.
        while (true) {
            val up = upgrades(i)
            if (up.isEmpty()) break
            tClass[i] = up[rng.nextInt(up.size)]
        }
        while (tPoints[i] > 0) botSpend(i)
        tHp[i] = maxHp(i)
        tShield[i] = 1f
        bThink[i] = 0f
        bTargetTank[i] = -1
        bTargetShape[i] = -1
        bAnger[i] = 0f
        bAngerAt[i] = -1
        bNoise[i] = 0f
        bStrafe[i] = if (rng.nextBoolean()) 1f else -1f
        bRoamX[i] = x
        bRoamY[i] = y
        tAim[i] = rng.nextFloat() * 6.2832f
    }

    // ---- Levels and stats --------------------------------------------------------------------

    /** Total experience needed to reach [level]. */
    fun xpFor(level: Int): Int = if (level <= 1) 0 else (AppConfig.Arena.XP_SCALE * (level - 1f).pow(AppConfig.Arena.XP_POWER)).toInt()

    fun levelFor(score: Int): Int {
        var l = 1
        while (l < MAX_LEVEL && score >= xpFor(l + 1)) l++
        return l
    }

    /** Skill points earned by [level]: one per level up to 28, then one every third level. */
    fun pointsFor(level: Int): Int {
        var p = 0
        for (l in 2..level) if (l <= 28 || l % 3 == 0) p++
        return p
    }

    fun stat(i: Int, k: Int): Int = tStats[i * STATS + k]

    fun upgradeStat(i: Int, k: Int): Boolean {
        if (tPoints[i] <= 0 || stat(i, k) >= MAX_STAT || !tAlive[i]) return false
        val before = maxHp(i)
        tStats[i * STATS + k]++
        tPoints[i]--
        // More maximum health also fills up the new part.
        if (k == STAT_MAX_HP) tHp[i] += maxHp(i) - before
        return true
    }

    /** Classes tank [i] may switch to now (empty when none). */
    fun upgrades(i: Int): IntArray {
        val kind = ArenaClasses.ALL[tClass[i]]
        if (kind.tier >= ArenaClasses.tierFor(tLevel[i])) return EMPTY
        return ArenaClasses.children(tClass[i])
    }

    fun chooseClass(i: Int, cls: Int): Boolean {
        if (cls !in upgrades(i)) return false
        tClass[i] = cls
        for (k in 0 until ArenaClasses.MAX_BARRELS) tCool[i * ArenaClasses.MAX_BARRELS + k] = 0f
        return true
    }

    fun radius(i: Int): Float = AppConfig.Arena.TANK_RADIUS * (1f + 0.012f * (tLevel[i] - 1))
    fun maxHp(i: Int): Float = 50f + 2f * (tLevel[i] - 1) + 20f * stat(i, STAT_MAX_HP)
    private fun regen(i: Int): Float = maxHp(i) * (0.004f + 0.011f * stat(i, STAT_REGEN))
    fun bodyDamage(i: Int): Float = 20f + 6f * stat(i, STAT_BODY) + (if (ArenaClasses.ALL[tClass[i]].rammer) 6f else 0f)
    private fun bulletSpeed(i: Int): Float = AppConfig.Arena.BULLET_SPEED * (1f + 0.1f * stat(i, STAT_BULLET_SPEED))
    private fun bulletPen(i: Int): Float = 8f + 6f * stat(i, STAT_PEN)
    private fun bulletDamage(i: Int): Float = 7f + 3f * stat(i, STAT_DAMAGE)
    private fun reload(i: Int): Float = AppConfig.Arena.RELOAD_SECONDS * 0.92f.pow(stat(i, STAT_RELOAD))
    fun speed(i: Int): Float =
        AppConfig.Arena.TANK_SPEED * (1f + 0.07f * stat(i, STAT_SPEED)) * ArenaClasses.ALL[tClass[i]].speed * (1f - 0.006f * (tLevel[i] - 1))

    /** How far a tank sees (view width in world units). */
    fun view(i: Int): Float = AppConfig.Arena.VIEW_WIDTH * ArenaClasses.ALL[tClass[i]].fov * (1f + 0.006f * (tLevel[i] - 1))

    private fun addScore(i: Int, xp: Int): Int {
        if (!tAlive[i]) return 0
        val before = tLevel[i]
        tScore[i] += xp
        val after = levelFor(tScore[i])
        if (after == before) return 0
        val hpPart = tHp[i] / maxHp(i)
        tLevel[i] = after
        tPoints[i] += pointsFor(after) - pointsFor(before)
        tHp[i] = hpPart * maxHp(i)
        if (i > 0) {
            while (tPoints[i] > 0) botSpend(i)
            val up = upgrades(i)
            if (up.isNotEmpty()) chooseClass(i, up[rng.nextInt(up.size)])
            return 0
        }
        return EV_LEVEL_UP or (if (upgrades(0).isNotEmpty()) EV_CLASS_READY else 0)
    }

    /** Bots put points where their class wants them, a little at random. */
    private fun botSpend(i: Int) {
        val w = if (ArenaClasses.ALL[tClass[i]].rammer) RAM_BUILD else GUN_BUILD
        var total = 0f
        for (k in 0 until STATS) if (stat(i, k) < MAX_STAT) total += w[k]
        if (total <= 0f) {
            tPoints[i] = 0
            return
        }
        var r = rng.nextFloat() * total
        for (k in 0 until STATS) {
            if (stat(i, k) >= MAX_STAT) continue
            r -= w[k]
            if (r <= 0f) {
                upgradeStat(i, k)
                return
            }
        }
        for (k in STATS - 1 downTo 0) if (upgradeStat(i, k)) return
    }

    // ---- Shapes ------------------------------------------------------------------------------

    private fun spawnShape(anywhere: Boolean) {
        var slot = -1
        for (s in 0 until MAX_SHAPES) if (!shAlive[s] && shFade[s] <= 0f) {
            slot = s
            break
        }
        if (slot < 0) return
        // The middle of the arena is a nest that grows pentagons; elsewhere mostly squares.
        val nest = rng.nextFloat() < 0.18f
        val c = size / 2f
        var x = 0f
        var y = 0f
        for (tries in 0 until 12) {
            if (nest) {
                val a = rng.nextFloat() * 6.2832f
                val d = sqrt(rng.nextFloat()) * AppConfig.Arena.NEST_RADIUS
                x = c + cos(a) * d
                y = c + sin(a) * d
            } else {
                x = 60f + rng.nextFloat() * (size - 120f)
                y = 60f + rng.nextFloat() * (size - 120f)
            }
            // Not right next to a tank (unless the arena is being filled at the start).
            if (anywhere || nearestTank(x, y, -1) > 420f) break
        }
        val roll = rng.nextFloat()
        val kind = if (nest) {
            when {
                roll < 0.02f && !alphaAlive() -> ALPHA
                roll < 0.7f -> PENTAGON
                else -> TRIANGLE
            }
        } else {
            when {
                roll < 0.04f -> PENTAGON
                roll < 0.26f -> TRIANGLE
                else -> SQUARE
            }
        }
        shKind[slot] = kind
        shX[slot] = x
        shY[slot] = y
        val a = rng.nextFloat() * 6.2832f
        val v = 4f + rng.nextFloat() * 6f
        shVx[slot] = cos(a) * v
        shVy[slot] = sin(a) * v
        shAngle[slot] = rng.nextFloat() * 6.2832f
        shSpin[slot] = (rng.nextFloat() - 0.5f) * (if (kind == ALPHA) 0.2f else 0.8f)
        shHp[slot] = SHAPE_HP[kind]
        shAlive[slot] = true
        shFlash[slot] = 0f
        shFade[slot] = 0f
    }

    private fun alphaAlive(): Boolean {
        for (s in 0 until MAX_SHAPES) if (shAlive[s] && shKind[s] == ALPHA) return true
        return false
    }

    private fun nearestTank(x: Float, y: Float, skip: Int): Float {
        var best = Float.MAX_VALUE
        for (i in 0 until MAX_TANKS) if (tAlive[i] && i != skip) {
            val d = hypot(tx[i] - x, ty[i] - y)
            if (d < best) best = d
        }
        return best
    }

    // ---- Simulation --------------------------------------------------------------------------

    fun step(dt: Float): Int {
        var ev = 0
        time += dt
        fade(dt)
        if (over) {
            moveBullets(dt)
            return 0
        }
        shapeTimer -= dt
        var alive = 0
        for (s in 0 until MAX_SHAPES) if (shAlive[s]) alive++
        if (shapeTimer <= 0f && alive < SHAPE_TARGET) {
            shapeTimer = AppConfig.Arena.SHAPE_RESPAWN_SECONDS
            spawnShape(false)
        }
        for (i in 1..botCount) {
            if (tAlive[i]) {
                think(i, dt)
            } else if (tFade[i] <= 0f) {
                tRespawn[i] -= dt
                if (tRespawn[i] <= 0f) spawnBot(i, (tLevel[0] + AppConfig.Arena.BOT_LEVEL_LEAD[difficulty]).coerceIn(1, MAX_LEVEL))
            }
        }
        for (i in 0 until MAX_TANKS) if (tAlive[i]) ev = ev or moveTank(i, dt)
        moveShapes(dt)
        ev = ev or moveBullets(dt)
        buildGrids()
        ev = ev or collide(dt)
        return ev
    }

    private fun fade(dt: Float) {
        for (i in 0 until MAX_TANKS) {
            if (tFade[i] > 0f) tFade[i] = (tFade[i] - dt * 3f).coerceAtLeast(0f)
            if (tFlash[i] > 0f) tFlash[i] = (tFlash[i] - dt * 6f).coerceAtLeast(0f)
        }
        for (k in tKick.indices) if (tKick[k] > 0f) tKick[k] = (tKick[k] - dt * 7f).coerceAtLeast(0f)
        for (s in 0 until MAX_SHAPES) {
            if (shFade[s] > 0f) shFade[s] = (shFade[s] - dt * 4f).coerceAtLeast(0f)
            if (shFlash[s] > 0f) shFlash[s] = (shFlash[s] - dt * 8f).coerceAtLeast(0f)
        }
    }

    private fun moveTank(i: Int, dt: Float): Int {
        // Velocity eases toward the wanted direction; shots push the tank back.
        val sp = speed(i)
        val k = 1f - exp(-AppConfig.Arena.GRIP * dt)
        tvx[i] += (tMoveX[i] * sp - tvx[i]) * k
        tvy[i] += (tMoveY[i] * sp - tvy[i]) * k
        tx[i] = (tx[i] + tvx[i] * dt).coerceIn(-BORDER_SLACK, size + BORDER_SLACK)
        ty[i] = (ty[i] + tvy[i] * dt).coerceIn(-BORDER_SLACK, size + BORDER_SLACK)
        if (tShield[i] > 0f) {
            tShield[i] -= dt
            // The player's spawn protection ends as soon as the player shoots.
            if (i == 0 && tFiring[0]) tShield[0] = 0f
        }
        tNoHit[i] += dt
        val hpMax = maxHp(i)
        if (tHp[i] < hpMax) {
            // Health comes back slowly, and much faster after a while without hits.
            val boost = if (tNoHit[i] > AppConfig.Arena.QUIET_SECONDS) 4f else 1f
            tHp[i] = minOf(hpMax, tHp[i] + regen(i) * boost * dt)
        }
        // Guns.
        val kind = ArenaClasses.ALL[tClass[i]]
        val n = kind.barrelCount
        val base = i * ArenaClasses.MAX_BARRELS
        val rl = reload(i)
        for (b in 0 until n) {
            val o = b * ArenaClasses.F
            val c = base + b
            if (tFiring[i]) {
                if (tCool[c] <= -1f) tCool[c] = kind.barrels[o + ArenaClasses.DELAY] * rl * kind.barrels[o + ArenaClasses.RELOAD]
                tCool[c] -= dt
                if (tCool[c] <= 0f) {
                    shoot(i, b)
                    tCool[c] += rl * kind.barrels[o + ArenaClasses.RELOAD]
                    if (tCool[c] < 0f) tCool[c] = 0f
                }
            } else if (tCool[c] > 0f) {
                tCool[c] = maxOf(0f, tCool[c] - dt)
            } else {
                // Idle guns are ready; the first shot of a volley keeps each barrel's delay.
                tCool[c] = -1f
            }
        }
        return 0
    }

    private fun shoot(i: Int, b: Int) {
        if (bulletCount >= MAX_BULLETS) return
        val kind = ArenaClasses.ALL[tClass[i]]
        val o = b * ArenaClasses.F
        val bar = kind.barrels
        val r = radius(i)
        val spread = bar[o + ArenaClasses.SPREAD]
        val a = tAim[i] + bar[o + ArenaClasses.ANGLE] + (if (spread > 0f) (rng.nextFloat() - 0.5f) * spread else 0f)
        val ca = cos(tAim[i] + bar[o + ArenaClasses.ANGLE])
        val sa = sin(tAim[i] + bar[o + ArenaClasses.ANGLE])
        val len = bar[o + ArenaClasses.LENGTH] * r
        val side = bar[o + ArenaClasses.SIDE] * r
        val k = bulletCount++
        val radiusB = bar[o + ArenaClasses.WIDTH] * r * 0.5f * bar[o + ArenaClasses.SIZE]
        bx[k] = tx[i] + ca * (len - radiusB) - sa * side
        by[k] = ty[i] + sa * (len - radiusB) + ca * side
        val v = bulletSpeed(i) * bar[o + ArenaClasses.SPEED]
        bvx[k] = cos(a) * v + tvx[i] * 0.3f
        bvy[k] = sin(a) * v + tvy[i] * 0.3f
        br[k] = radiusB
        bHp[k] = bulletPen(i) * bar[o + ArenaClasses.PEN]
        bDmg[k] = bulletDamage(i) * bar[o + ArenaClasses.DAMAGE]
        bLife[k] = AppConfig.Arena.BULLET_SECONDS
        bOwner[k] = i
        bLastHit[k] = -1
        bFade[k] = 0f
        tKick[i * ArenaClasses.MAX_BARRELS + b] = 1f
        val recoil = AppConfig.Arena.RECOIL * bar[o + ArenaClasses.RECOIL] * bar[o + ArenaClasses.WIDTH]
        tvx[i] -= ca * recoil
        tvy[i] -= sa * recoil
    }

    private fun moveShapes(dt: Float) {
        val drag = exp(-1.5f * dt)
        for (s in 0 until MAX_SHAPES) {
            if (!shAlive[s]) continue
            shAngle[s] += shSpin[s] * dt
            // Shapes drift slowly; knocks die down again.
            val vx = shVx[s]
            val vy = shVy[s]
            val v = hypot(vx, vy)
            if (v > DRIFT) {
                shVx[s] = vx * drag
                shVy[s] = vy * drag
            }
            shX[s] += shVx[s] * dt
            shY[s] += shVy[s] * dt
            val r = SHAPE_R[shKind[s]]
            if (shX[s] < r) shVx[s] = abs(shVx[s])
            if (shY[s] < r) shVy[s] = abs(shVy[s])
            if (shX[s] > size - r) shVx[s] = -abs(shVx[s])
            if (shY[s] > size - r) shVy[s] = -abs(shVy[s])
        }
    }

    private fun moveBullets(dt: Float): Int {
        var k = 0
        while (k < bulletCount) {
            if (bFade[k] > 0f) {
                bFade[k] -= dt * 6f
                bx[k] += bvx[k] * dt * 0.3f
                by[k] += bvy[k] * dt * 0.3f
                if (bFade[k] <= 0f) {
                    removeBullet(k)
                    continue
                }
                k++
                continue
            }
            bx[k] += bvx[k] * dt
            by[k] += bvy[k] * dt
            bLife[k] -= dt
            if (bLife[k] <= 0f || bx[k] < -200f || by[k] < -200f || bx[k] > size + 200f || by[k] > size + 200f) {
                bFade[k] = 1f
            }
            k++
        }
        return 0
    }

    private fun removeBullet(k: Int) {
        val last = --bulletCount
        if (k == last) return
        bx[k] = bx[last]
        by[k] = by[last]
        bvx[k] = bvx[last]
        bvy[k] = bvy[last]
        br[k] = br[last]
        bHp[k] = bHp[last]
        bDmg[k] = bDmg[last]
        bLife[k] = bLife[last]
        bOwner[k] = bOwner[last]
        bLastHit[k] = bLastHit[last]
        bFade[k] = bFade[last]
    }

    private fun cellOf(x: Float, y: Float): Int {
        val cx = (x / GRID).toInt().coerceIn(0, gridN - 1)
        val cy = (y / GRID).toInt().coerceIn(0, gridN - 1)
        return cy * gridN + cx
    }

    private fun buildGrids() {
        java.util.Arrays.fill(bulletHead, -1)
        java.util.Arrays.fill(shapeHead, -1)
        for (k in 0 until bulletCount) {
            if (bFade[k] > 0f) continue
            val c = cellOf(bx[k], by[k])
            bulletNext[k] = bulletHead[c]
            bulletHead[c] = k
        }
        for (s in 0 until MAX_SHAPES) {
            if (!shAlive[s]) continue
            val c = cellOf(shX[s], shY[s])
            shapeNext[s] = shapeHead[c]
            shapeHead[c] = s
        }
    }

    private fun collide(dt: Float): Int {
        var ev = 0
        // Bullets against bullets of other tanks.
        for (k in 0 until bulletCount) {
            if (bFade[k] > 0f) continue
            val cx = (bx[k] / GRID).toInt().coerceIn(0, gridN - 1)
            val cy = (by[k] / GRID).toInt().coerceIn(0, gridN - 1)
            for (gy in maxOf(0, cy - 1)..minOf(gridN - 1, cy + 1)) for (gx in maxOf(0, cx - 1)..minOf(gridN - 1, cx + 1)) {
                var o = bulletHead[gy * gridN + gx]
                while (o >= 0) {
                    if (o > k && bOwner[o] != bOwner[k] && bFade[o] <= 0f && bFade[k] <= 0f && bLastHit[k] != BULLET_HIT + o) {
                        val rr = br[k] + br[o]
                        if (abs(bx[o] - bx[k]) < rr && abs(by[o] - by[k]) < rr && hypot(bx[o] - bx[k], by[o] - by[k]) < rr) {
                            val dk = bDmg[k]
                            bHp[k] -= bDmg[o]
                            bHp[o] -= dk
                            bLastHit[k] = BULLET_HIT + o
                            bLastHit[o] = BULLET_HIT + k
                            if (bHp[k] <= 0f) bFade[k] = 1f
                            if (bHp[o] <= 0f) bFade[o] = 1f
                        }
                    }
                    o = bulletNext[o]
                }
            }
        }
        // Bullets against shapes.
        for (s in 0 until MAX_SHAPES) {
            if (!shAlive[s]) continue
            val rS = SHAPE_R[shKind[s]]
            val cx = (shX[s] / GRID).toInt().coerceIn(0, gridN - 1)
            val cy = (shY[s] / GRID).toInt().coerceIn(0, gridN - 1)
            for (gy in maxOf(0, cy - 1)..minOf(gridN - 1, cy + 1)) for (gx in maxOf(0, cx - 1)..minOf(gridN - 1, cx + 1)) {
                var k = bulletHead[gy * gridN + gx]
                while (k >= 0 && shAlive[s]) {
                    if (bFade[k] <= 0f && bLastHit[k] != SHAPE_HIT + s) {
                        val rr = rS + br[k]
                        val dx = bx[k] - shX[s]
                        val dy = by[k] - shY[s]
                        if (dx * dx + dy * dy < rr * rr) {
                            bLastHit[k] = SHAPE_HIT + s
                            bHp[k] -= SHAPE_DAMAGE[shKind[s]]
                            if (bHp[k] <= 0f) bFade[k] = 1f
                            // The hit nudges the shape.
                            val push = bDmg[k] * 3f / SHAPE_MASS[shKind[s]]
                            val v = hypot(bvx[k], bvy[k]).coerceAtLeast(1f)
                            shVx[s] += bvx[k] / v * push
                            shVy[s] += bvy[k] / v * push
                            ev = ev or hurtShape(s, bDmg[k], bOwner[k])
                        }
                    }
                    k = bulletNext[k]
                }
            }
        }
        // Tanks against bullets, shapes and other tanks.
        for (i in 0 until MAX_TANKS) {
            if (!tAlive[i]) continue
            val r = radius(i)
            val cx = (tx[i] / GRID).toInt().coerceIn(0, gridN - 1)
            val cy = (ty[i] / GRID).toInt().coerceIn(0, gridN - 1)
            for (gy in maxOf(0, cy - 1)..minOf(gridN - 1, cy + 1)) for (gx in maxOf(0, cx - 1)..minOf(gridN - 1, cx + 1)) {
                var k = bulletHead[gy * gridN + gx]
                while (k >= 0 && tAlive[i]) {
                    if (bOwner[k] != i && bFade[k] <= 0f && bLastHit[k] != TANK_HIT + i) {
                        val rr = r + br[k]
                        val dx = bx[k] - tx[i]
                        val dy = by[k] - ty[i]
                        if (dx * dx + dy * dy < rr * rr) {
                            bLastHit[k] = TANK_HIT + i
                            bHp[k] -= bodyDamage(i)
                            if (bHp[k] <= 0f) bFade[k] = 1f
                            val v = hypot(bvx[k], bvy[k]).coerceAtLeast(1f)
                            tvx[i] += bvx[k] / v * bDmg[k] * 2.5f
                            tvy[i] += bvy[k] / v * bDmg[k] * 2.5f
                            ev = ev or hurtTank(i, bDmg[k], bOwner[k])
                        }
                    }
                    k = bulletNext[k]
                }
                var s = shapeHead[gy * gridN + gx]
                while (s >= 0 && tAlive[i]) {
                    if (shAlive[s]) {
                        val rr = r + SHAPE_R[shKind[s]]
                        val dx = shX[s] - tx[i]
                        val dy = shY[s] - ty[i]
                        val d2 = dx * dx + dy * dy
                        if (d2 < rr * rr) {
                            val d = sqrt(d2).coerceAtLeast(0.01f)
                            val nx = dx / d
                            val ny = dy / d
                            // Push apart: the shape moves more than the tank.
                            val over = rr - d
                            val mass = SHAPE_MASS[shKind[s]]
                            val share = mass / (mass + 8f)
                            shX[s] += nx * over * (1f - share)
                            shY[s] += ny * over * (1f - share)
                            tx[i] -= nx * over * share
                            ty[i] -= ny * over * share
                            shVx[s] += nx * 60f / mass
                            shVy[s] += ny * 60f / mass
                            // The tank bounces off a little, so a bump is short.
                            val vn = tvx[i] * nx + tvy[i] * ny
                            if (vn > 0f) {
                                tvx[i] -= nx * vn * 1.4f
                                tvy[i] -= ny * vn * 1.4f
                            }
                            ev = ev or hurtShape(s, bodyDamage(i) * CONTACT_RATE * dt, i)
                            ev = ev or hurtTank(i, SHAPE_DAMAGE[shKind[s]] * SHAPE_CONTACT_RATE * dt, -1)
                        }
                    }
                    s = shapeNext[s]
                }
            }
            for (j in i + 1 until MAX_TANKS) {
                if (!tAlive[j] || !tAlive[i]) continue
                val rr = r + radius(j)
                val dx = tx[j] - tx[i]
                val dy = ty[j] - ty[i]
                val d2 = dx * dx + dy * dy
                if (d2 >= rr * rr) continue
                val d = sqrt(d2).coerceAtLeast(0.01f)
                val nx = dx / d
                val ny = dy / d
                val over = (rr - d) / 2f
                tx[i] -= nx * over
                ty[i] -= ny * over
                tx[j] += nx * over
                ty[j] += ny * over
                tvx[i] -= nx * 80f
                tvy[i] -= ny * 80f
                tvx[j] += nx * 80f
                tvy[j] += ny * 80f
                val di = bodyDamage(i) * CONTACT_RATE * dt
                val dj = bodyDamage(j) * CONTACT_RATE * dt
                ev = ev or hurtTank(j, di, i)
                ev = ev or hurtTank(i, dj, j)
            }
        }
        // Shapes push each other apart a little.
        for (s in 0 until MAX_SHAPES) {
            if (!shAlive[s]) continue
            val cx = (shX[s] / GRID).toInt().coerceIn(0, gridN - 1)
            val cy = (shY[s] / GRID).toInt().coerceIn(0, gridN - 1)
            for (gy in maxOf(0, cy - 1)..minOf(gridN - 1, cy + 1)) for (gx in maxOf(0, cx - 1)..minOf(gridN - 1, cx + 1)) {
                var o = shapeHead[gy * gridN + gx]
                while (o >= 0) {
                    if (o > s && shAlive[o]) {
                        val rr = SHAPE_R[shKind[s]] + SHAPE_R[shKind[o]]
                        val dx = shX[o] - shX[s]
                        val dy = shY[o] - shY[s]
                        val d2 = dx * dx + dy * dy
                        if (d2 < rr * rr && d2 > 0.0001f) {
                            val d = sqrt(d2)
                            val push = (rr - d) * 0.5f
                            shX[s] -= dx / d * push
                            shY[s] -= dy / d * push
                            shX[o] += dx / d * push
                            shY[o] += dy / d * push
                        }
                    }
                    o = shapeNext[o]
                }
            }
        }
        return ev
    }

    private fun hurtShape(s: Int, dmg: Float, by: Int): Int {
        if (!shAlive[s]) return 0
        shHp[s] -= dmg
        shFlash[s] = 1f
        if (shHp[s] > 0f) return 0
        shAlive[s] = false
        shFade[s] = 1f
        if (by !in 0 until MAX_TANKS) return 0
        val xp = SHAPE_XP[shKind[s]]
        var ev = addScore(by, xp)
        if (by == 0) {
            lastX = shX[s]
            lastY = shY[s]
            lastXp = xp
            ev = ev or EV_SHAPE
        }
        return ev
    }

    private fun hurtTank(i: Int, dmg: Float, by: Int): Int {
        if (!tAlive[i] || tShield[i] > 0f || dmg <= 0f) return 0
        tHp[i] -= dmg
        if (i > 0 && by in 0 until MAX_TANKS && by != i) {
            bAngerAt[i] = by
            bAnger[i] = AppConfig.Arena.ANGER_SECONDS
        }
        tNoHit[i] = 0f
        tFlash[i] = 1f
        var ev = if (i == 0) EV_HURT else 0
        if (tHp[i] > 0f) return ev
        tAlive[i] = false
        tFade[i] = 1f
        tFiring[i] = false
        lastX = tx[i]
        lastY = ty[i]
        lastVictim = i
        if (by in 0 until MAX_TANKS && tAlive[by]) {
            tKills[by]++
            val xp = (tScore[i] * AppConfig.Arena.KILL_SHARE).toInt().coerceAtLeast(AppConfig.Arena.KILL_MIN_XP)
            ev = ev or addScore(by, xp)
            if (by == 0) {
                lastXp = xp
                ev = ev or EV_KILL
            }
        }
        if (i == 0) {
            killer = by
            over = true
            for (k in 1 until MAX_TANKS) tFiring[k] = false
            ev = ev or EV_DEAD
        } else {
            tRespawn[i] = AppConfig.Arena.BOT_RESPAWN_SECONDS * (0.7f + rng.nextFloat() * 0.6f)
        }
        return ev
    }

    // ---- Bots --------------------------------------------------------------------------------

    private fun think(i: Int, dt: Float) {
        bThink[i] -= dt
        if (bAnger[i] > 0f) bAnger[i] -= dt
        if (bThink[i] <= 0f) {
            bThink[i] = 0.25f + rng.nextFloat() * 0.2f
            pickTarget(i)
        }
        // Aim wobble wanders slowly; better bots wobble less.
        bNoise[i] += (rng.nextFloat() - 0.5f) * dt * 4f
        bNoise[i] *= exp(-dt * 1.5f)
        val noise = bNoise[i] * AppConfig.Arena.AIM_NOISE[difficulty]
        val t = bTargetTank[i]
        val s = bTargetShape[i]
        val r = radius(i)
        var wantX: Float
        var wantY: Float
        if (t >= 0 && tAlive[t]) {
            val dx = tx[t] - tx[i]
            val dy = ty[t] - ty[i]
            val d = hypot(dx, dy).coerceAtLeast(1f)
            // Lead the target by its speed.
            val travel = d / (bulletSpeed(i) * 1.1f)
            val lead = AppConfig.Arena.LEAD[difficulty]
            val ax = tx[t] + tvx[t] * travel * lead
            val ay = ty[t] + tvy[t] * travel * lead
            tAim[i] = atan2(ay - ty[i], ax - tx[i]) + noise
            val keep = keepDistance(i)
            val nx = dx / d
            val ny = dy / d
            if (bFlee[i]) {
                wantX = -nx
                wantY = -ny
            } else {
                // Close in or back off to the wanted range, circling sideways while at it.
                val radial = ((d - keep) / 150f).coerceIn(-1f, 1f)
                wantX = nx * radial - ny * bStrafe[i] * 0.7f
                wantY = ny * radial + nx * bStrafe[i] * 0.7f
            }
            tFiring[i] = d < view(i) * 0.8f
        } else if (s >= 0 && shAlive[s]) {
            val dx = shX[s] - tx[i]
            val dy = shY[s] - ty[i]
            val d = hypot(dx, dy).coerceAtLeast(1f)
            tAim[i] = atan2(dy, dx) + noise * 0.5f
            val keep = if (ArenaClasses.ALL[tClass[i]].rammer) 0f else 160f + r * 2f
            val radial = ((d - keep) / 120f).coerceIn(-1f, 1f)
            wantX = dx / d * radial
            wantY = dy / d * radial
            tFiring[i] = d < 650f
        } else {
            val dx = bRoamX[i] - tx[i]
            val dy = bRoamY[i] - ty[i]
            val d = hypot(dx, dy)
            if (d < 80f) {
                bRoamX[i] = 200f + rng.nextFloat() * (size - 400f)
                bRoamY[i] = 200f + rng.nextFloat() * (size - 400f)
            }
            wantX = dx / d.coerceAtLeast(1f)
            wantY = dy / d.coerceAtLeast(1f)
            tFiring[i] = false
        }
        // Keep away from the walls.
        if (tx[i] < 150f) wantX += 1f
        if (ty[i] < 150f) wantY += 1f
        if (tx[i] > size - 150f) wantX -= 1f
        if (ty[i] > size - 150f) wantY -= 1f
        val len = hypot(wantX, wantY)
        if (len > 1f) {
            wantX /= len
            wantY /= len
        }
        tMoveX[i] = wantX
        tMoveY[i] = wantY
    }

    private fun keepDistance(i: Int): Float {
        val c = tClass[i]
        val kind = ArenaClasses.ALL[c]
        if (kind.rammer) return 0f
        return when (c) {
            ArenaClasses.SNIPER, ArenaClasses.RANGER, ArenaClasses.DEADEYE, ArenaClasses.HUNTER, ArenaClasses.PREDATOR -> 560f
            ArenaClasses.CANNON, ArenaClasses.TITAN -> 300f
            else -> 380f
        }
    }

    /** Fights a tank in sight if healthy enough, runs when hurt, otherwise farms the best shape around. */
    private fun pickTarget(i: Int) {
        val sight = view(i) * 0.95f
        var best = -1
        var bestD = Float.MAX_VALUE
        for (j in 0 until MAX_TANKS) {
            if (j == i || !tAlive[j]) continue
            var d = hypot(tx[j] - tx[i], ty[j] - ty[i])
            if (d > sight) continue
            // The player looks closer than it is on harder levels, and is ignored while shielded.
            val angry = bAnger[i] > 0f && bAngerAt[i] == j
            if (j == 0 && !angry) {
                // A shielded or still small player is left alone (on Hard only the shield counts).
                if (tShield[0] > 0f || tLevel[0] < AppConfig.Arena.MERCY_LEVEL[difficulty]) continue
                d *= AppConfig.Arena.PLAYER_FOCUS[difficulty]
            }
            // Whoever just shot this bot comes first.
            if (angry) d *= 0.4f
            if (d < bestD) {
                bestD = d
                best = j
            }
        }
        val hpPart = tHp[i] / maxHp(i)
        bFlee[i] = best >= 0 && hpPart < AppConfig.Arena.FLEE_HEALTH && tLevel[best] >= tLevel[i] - 5
        // Only some bots pick a fight with a much stronger tank.
        if (best >= 0 && !bFlee[i] && tLevel[best] > tLevel[i] + 10 && rng.nextFloat() < 0.6f) best = -1
        bTargetTank[i] = if (best >= 0 && (bFlee[i] || hpPart > AppConfig.Arena.FIGHT_HEALTH[difficulty])) best else -1
        if (bTargetTank[i] >= 0) {
            if (rng.nextFloat() < 0.1f) bStrafe[i] = -bStrafe[i]
            return
        }
        bFlee[i] = false
        // Shapes: the most experience for the way.
        var bestS = -1
        var bestScore = 0f
        val cx = tx[i]
        val cy = ty[i]
        for (s in 0 until MAX_SHAPES) {
            if (!shAlive[s]) continue
            val d = hypot(shX[s] - cx, shY[s] - cy)
            if (d > 1100f) continue
            // Small tanks leave big pentagons alone.
            if (shKind[s] == ALPHA && tLevel[i] < 30) continue
            val score = SHAPE_XP[shKind[s]] / (d + 250f) / (if (shKind[s] == ALPHA) 3f else 1f)
            if (score > bestScore) {
                bestScore = score
                bestS = s
            }
        }
        bTargetShape[i] = bestS
    }

    companion object {
        const val MAX_TANKS = 10
        const val MAX_SHAPES = 150
        const val MAX_BULLETS = 520
        const val MAX_LEVEL = 45
        const val STATS = 8
        const val MAX_STAT = 7
        const val STAT_REGEN = 0
        const val STAT_MAX_HP = 1
        const val STAT_BODY = 2
        const val STAT_BULLET_SPEED = 3
        const val STAT_PEN = 4
        const val STAT_DAMAGE = 5
        const val STAT_RELOAD = 6
        const val STAT_SPEED = 7
        const val SQUARE = 0
        const val TRIANGLE = 1
        const val PENTAGON = 2
        const val ALPHA = 3
        val SHAPE_HP = floatArrayOf(10f, 30f, 100f, 3000f)
        val SHAPE_XP = intArrayOf(10, 25, 130, 3000)
        val SHAPE_R = floatArrayOf(17f, 17f, 30f, 92f)
        val SHAPE_DAMAGE = floatArrayOf(8f, 8f, 12f, 20f)
        val SHAPE_MASS = floatArrayOf(1f, 1.2f, 4f, 40f)
        const val SHAPE_TARGET = 120
        const val EV_LEVEL_UP = 1
        const val EV_CLASS_READY = 2
        const val EV_SHAPE = 4
        const val EV_KILL = 8
        const val EV_HURT = 16
        const val EV_DEAD = 32
        private const val GRID = 140f
        private const val BORDER_SLACK = 40f
        private const val DRIFT = 10f

        /** Contact damage is body damage this many times per second. */
        private const val CONTACT_RATE = 6f
        private const val SHAPE_CONTACT_RATE = 3f
        private const val BULLET_HIT = 0
        private const val SHAPE_HIT = 1_000_000
        private const val TANK_HIT = 2_000_000
        private val EMPTY = IntArray(0)

        /** Stat weights of bot builds: gunners and rammers. */
        private val GUN_BUILD = floatArrayOf(0.6f, 1.2f, 0.2f, 1f, 1.6f, 1.8f, 1.8f, 1f)
        private val RAM_BUILD = floatArrayOf(1.4f, 1.8f, 2f, 0.2f, 0.4f, 0.4f, 0.6f, 1.8f)

        /** Made-up bot names (shown as they are in every language). */
        val BOT_NAMES = arrayOf(
            "Nova", "Bolt", "Rex", "Pixel", "Comet", "Blaze", "Orbit", "Zed", "Mika", "Spark",
            "Vex", "Juno", "Tango", "Echo", "Rook", "Kiwi", "Ziggy", "Luna", "Brick", "Dash",
        )
    }
}
