package com.vislupus.pocketarcade.games.invaders

import com.vislupus.pocketarcade.config.AppConfig
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Vertical space shooter. The ship follows the finger and fires on its own; enemies arrive in
 * generated waves with a boss every fifth wave. Field: [width] x [height] units, y grows downward.
 *
 * Ship state: three lives, a hull that every hit wears down (an empty hull costs a life), and a
 * weapon level from 1 to 12 that is the number of shots per volley; every hit taken also lowers
 * the weapon by one level. Destroyed enemies sometimes drop a gift: weapon upgrade, repair,
 * shield, double coins or an extra life.
 *
 * Enemies differ in how they attack (K_ constants):
 * grunt - holds formation, plain shots; diver - swoops at the ship; gunner - aimed shots;
 * brute - tough, triple shot; spinner - sprays a turning double stream; bomber - drops bombs
 * that burst into a ring of bullets; laser - marks a column, then fires a beam down it;
 * splitter - breaks into fast little chasers when destroyed.
 *
 * Four bosses take turns in a shuffled order: the saucer (rings and aimed bursts), the carrier
 * (launches chasers, wide fans), the core (beams and spirals) and the twins (two smaller ships
 * that cross over, bombs and aimed shots). Every boss attacks faster below half of its strength.
 */
class InvadersWorld(private val rng: Random) {
    var width = 100f
        private set
    var height = 170f
        private set

    var px = 50f
        private set
    var py = 150f
        private set
    private var tx = 50f
    private var ty = 150f
    var lives = 3
        private set
    var hull = 100f
        private set
    var weapon = 1
        private set
    var shield = 0f
        private set
    var doubleCoins = 0f
        private set
    var blink = 0f
        private set
    var coins = 0L
        private set
    var wave = 0
        private set
    var kills = 0
        private set
    var difficulty = 1
    var over = false
        private set
    private var fireTimer = 0f
    private var resumed = false

    var enemyCount = 0
        private set
    val eKind = IntArray(MAX_ENEMIES)
    val eX = FloatArray(MAX_ENEMIES)
    val eY = FloatArray(MAX_ENEMIES)
    val eHp = FloatArray(MAX_ENEMIES)
    val eMaxHp = FloatArray(MAX_ENEMIES)
    val eFlash = FloatArray(MAX_ENEMIES)

    /** Free-running angle per enemy, for spinning shapes and sway. */
    val ePhase = FloatArray(MAX_ENEMIES)

    /** Seconds a laser enemy has been charging (0 = idle); drawn as a glow. */
    val eCharge = FloatArray(MAX_ENEMIES)
    private val eSlotX = FloatArray(MAX_ENEMIES)
    private val eSlotY = FloatArray(MAX_ENEMIES)
    private val eCool = FloatArray(MAX_ENEMIES)
    private val eState = IntArray(MAX_ENEMIES)
    private val eVx = FloatArray(MAX_ENEMIES)
    private val eVy = FloatArray(MAX_ENEMIES)
    private val eId = IntArray(MAX_ENEMIES)
    private var nextId = 1

    var shotCount = 0
        private set
    val sX = FloatArray(MAX_SHOTS)
    val sY = FloatArray(MAX_SHOTS)
    private val sVx = FloatArray(MAX_SHOTS)
    private val sVy = FloatArray(MAX_SHOTS)

    /** Enemy bullets. Kind 0 = plain, 1 = bomb (bursts into a ring when its fuse ends), 2 = small spray bullet. */
    var bulletCount = 0
        private set
    val bX = FloatArray(MAX_BULLETS)
    val bY = FloatArray(MAX_BULLETS)
    val bKind = IntArray(MAX_BULLETS)
    val bFuse = FloatArray(MAX_BULLETS)
    private val bVx = FloatArray(MAX_BULLETS)
    private val bVy = FloatArray(MAX_BULLETS)

    /**
     * Beams: a column is marked for [lWarn] seconds (a thin line), then the beam burns for
     * [lFire] seconds from [lTop] down to the bottom of the field.
     */
    var laserCount = 0
        private set
    val lX = FloatArray(MAX_LASERS)
    val lTop = FloatArray(MAX_LASERS)
    val lWarn = FloatArray(MAX_LASERS)
    val lFire = FloatArray(MAX_LASERS)
    private val lOwner = IntArray(MAX_LASERS)

    var giftCount = 0
        private set
    val gX = FloatArray(MAX_GIFTS)
    val gY = FloatArray(MAX_GIFTS)
    val gKind = IntArray(MAX_GIFTS)

    /** Sparks: x, y, velocity, life (1 -> 0), color index (the enemy kind, or SPARK_SHIP). */
    var sparkCount = 0
        private set
    val kX = FloatArray(MAX_SPARKS)
    val kY = FloatArray(MAX_SPARKS)
    private val kVx = FloatArray(MAX_SPARKS)
    private val kVy = FloatArray(MAX_SPARKS)
    val kLife = FloatArray(MAX_SPARKS)
    val kColor = IntArray(MAX_SPARKS)

    private var formX = 0f
    private var formY = 0f
    private var formT = 0f
    private var pause = 0f
    var time = 0f
        private set
    var lastGift = -1
        private set

    /** Kind of the boss in this wave (a K_BOSS_ constant), or -1 in an ordinary wave. */
    var bossKind = -1
        private set
    private val bossOrder = intArrayOf(K_BOSS_SAUCER, K_BOSS_CARRIER, K_BOSS_CORE, K_BOSS_TWIN)

    val targetX: Float get() = tx
    val targetY: Float get() = ty

    fun setSize(w: Float, h: Float) {
        width = w
        height = h
    }

    fun start(diff: Int) {
        difficulty = diff
        lives = AppConfig.Invaders.LIVES
        hull = 100f
        weapon = 1
        shield = 0f
        doubleCoins = 0f
        blink = 1.5f
        coins = 0
        wave = 0
        kills = 0
        over = false
        resumed = false
        px = width / 2f
        py = height - 16f
        tx = px
        ty = py
        enemyCount = 0
        shotCount = 0
        bulletCount = 0
        laserCount = 0
        giftCount = 0
        sparkCount = 0
        pause = 1.2f
        time = 0f
        bossKind = -1
        // Every run meets the bosses in its own order.
        for (i in bossOrder.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = bossOrder[i]
            bossOrder[i] = bossOrder[j]
            bossOrder[j] = t
        }
    }

    /** Continues a saved run at the start of [atWave]. */
    fun resume(diff: Int, atWave: Int, savedCoins: Long, savedLives: Int, savedHull: Float, savedWeapon: Int, savedKills: Int) {
        start(diff)
        wave = (atWave - 1).coerceAtLeast(0)
        coins = savedCoins.coerceAtLeast(0)
        lives = savedLives.coerceIn(1, AppConfig.Invaders.MAX_LIVES)
        hull = savedHull.coerceIn(1f, 100f)
        weapon = savedWeapon.coerceIn(1, AppConfig.Invaders.MAX_WEAPON)
        kills = savedKills.coerceAtLeast(0)
        resumed = true
    }

    /**
     * Where the ship should fly to. The whole field can be reached; the ship gets there fast
     * enough to stay under a moving finger, but it does not jump.
     */
    fun steer(x: Float, y: Float) {
        tx = x.coerceIn(5f, width - 5f)
        ty = y.coerceIn(7f, height - 8f)
    }

    private fun hpScale(): Float = (1f + AppConfig.Invaders.HP_PER_WAVE * (wave - 1)) * floatArrayOf(0.8f, 1f, 1.25f)[difficulty]

    private fun addEnemy(kind: Int, x: Float, y: Float, slotX: Float, slotY: Float): Int {
        if (enemyCount >= MAX_ENEMIES) return -1
        val i = enemyCount++
        eKind[i] = kind
        eX[i] = x
        eY[i] = y
        eSlotX[i] = slotX
        eSlotY[i] = slotY
        eHp[i] = BASE_HP[kind] * hpScale() * (if (isBoss(kind)) 1f + wave * 0.12f else 1f)
        eMaxHp[i] = eHp[i]
        eFlash[i] = 0f
        eCool[i] = 1f + rng.nextFloat() * 3f
        eState[i] = 0
        eVx[i] = 0f
        eVy[i] = 0f
        ePhase[i] = rng.nextFloat() * 6.28f
        eCharge[i] = 0f
        eId[i] = nextId++
        return i
    }

    /** Builds the next wave: a formation whose size and mix of kinds grow with the wave number. */
    private fun nextWave() {
        wave++
        formX = 0f
        formY = 0f
        formT = 0f
        bossKind = -1
        if (wave % AppConfig.Invaders.BOSS_EVERY == 0) {
            val round = wave / AppConfig.Invaders.BOSS_EVERY - 1
            bossKind = bossOrder[round % bossOrder.size]
            if (bossKind == K_BOSS_TWIN) {
                val a = addEnemy(K_BOSS_TWIN, width * 0.3f, -14f, width * 0.3f, height * 0.16f)
                val b = addEnemy(K_BOSS_TWIN, width * 0.7f, -14f, width * 0.7f, height * 0.16f)
                if (a >= 0) eState[a] = 0
                if (b >= 0) {
                    eState[b] = 1
                    ePhase[b] = (if (a >= 0) ePhase[a] else 0f) + 3.1416f
                }
            } else {
                addEnemy(bossKind, width / 2f, -16f, width / 2f, height * 0.16f)
            }
            // A few escorts, more in later rounds.
            val escorts = min(2 + round, 5)
            for (k in 0 until escorts) {
                val x = width * (k + 1f) / (escorts + 1f)
                addEnemy(if (k % 2 == 0) K_GUNNER else K_SPINNER, x, -8f - k * 3f, x, height * 0.32f)
            }
            return
        }
        val cols = min(5 + wave / 3, 7)
        val rows = min(2 + (wave + 1) / 3, 5)
        val gapX = (width - 18f) / cols
        val layout = rng.nextInt(3)
        for (r in 0 until rows) for (c in 0 until cols) {
            // Layout 1 is a checkerboard, layout 2 a wedge: every wave looks a little different.
            if (layout == 1 && (r + c) % 2 == 1) continue
            if (layout == 2 && (c < r || c >= cols - r)) continue
            val sx = 9f + gapX * (c + 0.5f)
            val sy = height * 0.1f + r * 10.5f
            addEnemy(pickKind(r, rows), sx + (rng.nextFloat() - 0.5f) * 40f, -10f - r * 8f - rng.nextFloat() * 10f, sx, sy)
        }
    }

    /**
     * New kinds join one by one as the waves go on. The back rows prefer the ones that shoot
     * from a distance, the front rows the ones that come down at the ship.
     */
    private fun pickKind(row: Int, rows: Int): Int {
        val back = row < (rows + 1) / 2
        val roll = rng.nextInt(100)
        if (back) {
            if (wave >= 7 && roll < min(4 + wave, 14)) return K_LASER
            if (wave >= 6 && roll < min(10 + wave * 2, 30)) return K_BOMBER
            if (wave >= 4 && roll < min(18 + wave * 2, 46)) return K_SPINNER
            if (wave >= 3 && roll < min(34 + wave * 3, 72)) return K_GUNNER
        } else {
            if (wave >= 8 && roll < min(2 + wave, 12)) return K_SPLITTER
            if (wave >= 6 && roll < min(8 + wave, 24)) return K_BRUTE
            if (wave >= 2 && roll < min(30 + wave * 4, 66)) return K_DIVER
        }
        return K_GRUNT
    }

    // ---- Simulation ----------------------------------------------------------------------

    /** Advances time. Returns a bit mask of the EV_ constants. */
    fun step(dt: Float): Int {
        time += dt
        moveSparks(dt)
        if (over) return 0
        var ev = 0
        lastGift = -1
        if (shield > 0f) shield -= dt
        if (doubleCoins > 0f) doubleCoins -= dt
        if (blink > 0f) blink -= dt
        // Ship.
        val dx = tx - px
        val dy = ty - py
        val d = sqrt(dx * dx + dy * dy)
        val maxStep = AppConfig.Invaders.SHIP_SPEED * dt
        if (d <= maxStep) {
            px = tx
            py = ty
        } else {
            px += dx / d * maxStep
            py += dy / d * maxStep
        }
        fireTimer -= dt
        if (fireTimer <= 0f) {
            fireTimer = AppConfig.Invaders.FIRE_SECONDS
            volley()
        }
        // Waves.
        if (enemyCount == 0) {
            pause -= dt
            if (pause <= 0f) {
                if (wave > 0 && !resumed) {
                    coins += (AppConfig.Invaders.WAVE_BONUS * wave).toLong()
                    ev = ev or EV_WAVE
                }
                resumed = false
                laserCount = 0
                nextWave()
                if (bossKind >= 0) ev = ev or EV_BOSS
                pause = 1.6f
            }
        }
        ev = ev or moveEnemies(dt)
        ev = ev or moveShots(dt)
        ev = ev or moveBullets(dt)
        ev = ev or moveLasers(dt)
        ev = ev or moveGifts(dt)
        return ev
    }

    private fun moveSparks(dt: Float) {
        var k = 0
        while (k < sparkCount) {
            kLife[k] -= dt * 2.2f
            if (kLife[k] <= 0f) {
                val last = --sparkCount
                kX[k] = kX[last]; kY[k] = kY[last]; kVx[k] = kVx[last]; kVy[k] = kVy[last]; kLife[k] = kLife[last]; kColor[k] = kColor[last]
            } else {
                kX[k] += kVx[k] * dt
                kY[k] += kVy[k] * dt
                k++
            }
        }
    }

    /** Fires [weapon] shots at once: a tight fan that widens with the level. */
    private fun volley() {
        val n = weapon
        val v = AppConfig.Invaders.SHOT_SPEED
        for (i in 0 until n) {
            if (shotCount >= MAX_SHOTS) return
            val f = if (n == 1) 0f else i / (n - 1f) - 0.5f
            val a = f * min(0.9f, 0.09f * (n - 1))
            val s = shotCount++
            sX[s] = px + f * min(9f, 1.4f * (n - 1))
            sY[s] = py - 4f
            sVx[s] = sin(a) * v
            sVy[s] = -cos(a) * v
        }
    }

    private fun aimFactor(): Float = floatArrayOf(0.55f, 0.8f, 1f)[difficulty]

    private fun moveEnemies(dt: Float): Int {
        var ev = 0
        formT += dt
        formX = sin(formT * 0.7f) * 7f
        formY = min(formT * 1.1f, height * 0.14f)
        var i = 0
        while (i < enemyCount) {
            if (eFlash[i] > 0f) eFlash[i] -= dt
            ePhase[i] += dt
            val kind = eKind[i]
            val homeX = eSlotX[i] + formX
            val homeY = eSlotY[i] + (if (isBoss(kind)) 0f else formY)
            if ((kind == K_DIVER && eState[i] == 1) || kind == K_MINI) {
                chase(i, dt, homeX)
            } else {
                var gx = homeX
                var gy = homeY
                when (kind) {
                    K_GUNNER -> gx += sin(ePhase[i] * 1.3f) * 6f
                    K_BOMBER -> gx += sin(ePhase[i] * 0.5f) * 16f
                    K_LASER -> {
                        // Lines itself up with the ship while it is not charging.
                        if (eCharge[i] <= 0f) eSlotX[i] += ((px - formX) - eSlotX[i]).coerceIn(-14f * dt, 14f * dt)
                        gx = eSlotX[i] + formX
                    }
                    K_BOSS_SAUCER -> gx = width / 2f + sin(time * 0.6f) * (width * 0.3f)
                    K_BOSS_CARRIER -> {
                        gx = width / 2f + sin(time * 0.35f) * (width * 0.2f)
                        gy = height * 0.13f
                    }
                    K_BOSS_CORE -> {
                        gx = width / 2f + sin(time * 0.45f) * (width * 0.26f)
                        gy = height * 0.17f + sin(time * 0.9f) * 5f
                    }
                    K_BOSS_TWIN -> {
                        // The two fly the same figure of eight, half a turn apart.
                        gx = width / 2f + sin(ePhase[i] * 0.8f) * (width * 0.32f)
                        gy = height * 0.17f + sin(ePhase[i] * 1.6f) * 9f
                    }
                }
                gx = gx.coerceIn(6f, width - 6f)
                eX[i] += (gx - eX[i]) * min(1f, dt * 2.2f)
                eY[i] += (gy - eY[i]) * min(1f, dt * 2.2f)
                if (eCharge[i] > 0f) eCharge[i] += dt
                eCool[i] -= dt
                if (eCool[i] <= 0f && eY[i] > 0f) act(i)
            }
            // Ramming the ship hurts both.
            val ddx = eX[i] - px
            val ddy = eY[i] - py
            val reach = RADIUS[kind] + 3.4f
            if (ddx * ddx + ddy * ddy < reach * reach) {
                ev = ev or damageShip(if (kind == K_MINI) AppConfig.Invaders.RAM_DAMAGE * 0.5f else AppConfig.Invaders.RAM_DAMAGE)
                if (!isBoss(kind)) {
                    burst(eX[i], eY[i], 8, kind)
                    removeEnemy(i)
                    continue
                }
            }
            i++
        }
        return ev
    }

    /** Divers and chasers: keep the heading with limited steering toward the ship. */
    private fun chase(i: Int, dt: Float, homeX: Float) {
        val mini = eKind[i] == K_MINI
        val want = atan2(py - eY[i], px - eX[i])
        val cur = atan2(eVy[i], eVx[i])
        var diff = want - cur
        while (diff > 3.1416f) diff -= 6.2832f
        while (diff < -3.1416f) diff += 6.2832f
        val turn = (if (mini) 2.4f else 1.6f) * dt * aimFactor()
        val a = cur + diff.coerceIn(-turn, turn) + (if (mini) sin(ePhase[i] * 7f) * 2.2f * dt else 0f)
        val sp = AppConfig.Invaders.DIVE_SPEED * (0.85f + 0.15f * difficulty) * (if (mini) 1.2f else 1f)
        eVx[i] = cos(a) * sp
        eVy[i] = sin(a) * sp
        eX[i] += eVx[i] * dt
        eY[i] += eVy[i] * dt
        if (eY[i] > height + 8f || eX[i] < -12f || eX[i] > width + 12f || eY[i] < -30f) {
            // Left the field: come back in from the top (a diver rejoins the formation).
            eY[i] = -8f
            eX[i] = if (mini) 10f + rng.nextFloat() * (width - 20f) else homeX
            if (mini) {
                eVx[i] = 0f
                eVy[i] = 1f
            } else {
                eState[i] = 0
                eCool[i] = 2.5f + rng.nextFloat() * 4f
            }
        }
    }

    private fun act(i: Int) {
        // Pause between attacks: longer on easier levels, a little shorter every wave (up to wave 20).
        val rate = AppConfig.Invaders.FIRE_PAUSE[difficulty] / (1f + min(wave, 20) * 0.03f)
        // A boss below half strength attacks faster.
        val rage = if (isBoss(eKind[i]) && eHp[i] < eMaxHp[i] * 0.5f) 0.65f else 1f
        when (eKind[i]) {
            K_GRUNT -> {
                if (rng.nextInt(100) < 25 + difficulty * 15) aimed(eX[i], eY[i] + 3f) else fire(eX[i], eY[i] + 3f, 0f, 1f)
                eCool[i] = (4f + rng.nextFloat() * 6f) * rate
            }
            K_DIVER -> {
                eState[i] = 1
                eVx[i] = 0f
                eVy[i] = 1f
            }
            K_GUNNER -> {
                aimed(eX[i], eY[i] + 3f)
                eCool[i] = (2.2f + rng.nextFloat() * 2.5f) * rate
            }
            K_BRUTE -> {
                for (k in -1..1) fire(eX[i], eY[i] + 4f, k * 0.28f, 1f)
                eCool[i] = (3f + rng.nextFloat() * 2.5f) * rate
            }
            K_SPINNER -> {
                // A burst of eight double shots whose direction keeps turning, then a rest.
                val a = eState[i] * 0.42f + ePhase[i]
                fire(eX[i], eY[i], cos(a), sin(a), 2, 0.7f)
                fire(eX[i], eY[i], -cos(a), -sin(a), 2, 0.7f)
                eState[i]++
                eCool[i] = if (eState[i] % SPIN_BURST[difficulty] == 0) (2.6f + rng.nextFloat() * 2f) * rate else 0.16f
            }
            K_BOMBER -> {
                bomb(eX[i], eY[i] + 4f, 0f, 1f)
                eCool[i] = (3.4f + rng.nextFloat() * 2.4f) * rate
            }
            K_LASER -> {
                if (eCharge[i] <= 0f) {
                    eCharge[i] = 0.001f
                    beam(eX[i], eY[i], eId[i], AppConfig.Invaders.LASER_WARN_SECONDS)
                    eCool[i] = AppConfig.Invaders.LASER_WARN_SECONDS + AppConfig.Invaders.LASER_FIRE_SECONDS
                } else {
                    eCharge[i] = 0f
                    eCool[i] = (3.5f + rng.nextFloat() * 3f) * rate
                }
            }
            K_SPLITTER -> {
                fire(eX[i], eY[i] + 4f, 0f, 1f)
                eCool[i] = (4f + rng.nextFloat() * 3f) * rate
            }
            K_BOSS_SAUCER -> {
                // Alternates a ring of shots with aimed bursts.
                if (eState[i] % 2 == 0) {
                    val n = 9 + difficulty * 2
                    for (k in 0 until n) {
                        val a = 6.2832f * k / n + time
                        fire(eX[i], eY[i], cos(a), sin(a))
                    }
                } else {
                    for (k in -1..1) aimed(eX[i] + k * 6f, eY[i] + 6f)
                }
                eState[i]++
                eCool[i] = 1.5f * rate * rage
            }
            K_BOSS_CARRIER -> {
                // Launches a pair of chasers, then two wide fans, and repeats.
                var minis = 0
                for (e in 0 until enemyCount) if (eKind[e] == K_MINI) minis++
                if (eState[i] % 3 == 0 && minis < 6) {
                    for (side in -1..1 step 2) {
                        val m = addEnemy(K_MINI, eX[i] + side * 9f, eY[i] + 4f, 0f, 0f)
                        if (m >= 0) {
                            eVx[m] = side * 0.6f
                            eVy[m] = 1f
                        }
                    }
                } else {
                    val n = 5 + difficulty
                    for (k in 0 until n) fire(eX[i], eY[i] + 6f, (k - (n - 1) / 2f) * 0.22f, 1f)
                }
                eState[i]++
                eCool[i] = 1.7f * rate * rage
            }
            K_BOSS_CORE -> {
                // Three marked columns at once (one on the ship), then a slow spiral.
                if (eState[i] % 4 == 0) {
                    val spread = 16f + rng.nextFloat() * 10f
                    for (k in -1..1) beam((px + k * spread).coerceIn(4f, width - 4f), eY[i], eId[i], AppConfig.Invaders.LASER_WARN_SECONDS * 1.15f, false)
                    eCool[i] = 2.2f * rate * rage
                } else {
                    val a = eState[i] * 0.5f + time
                    for (k in 0 until 4) fire(eX[i], eY[i], cos(a + 1.5708f * k), sin(a + 1.5708f * k), 2, 0.75f)
                    eCool[i] = 0.4f * rate * rage
                }
                eState[i]++
            }
            K_BOSS_TWIN -> {
                // One twin drops bombs, the other fires aimed pairs; they swap after a while.
                val bomber = ((eState[i] and 1) == 0) == ((time * 0.12f).toInt() % 2 == 0)
                if (bomber) {
                    bomb(eX[i], eY[i] + 6f, (px - eX[i]) * 0.01f, 1f)
                    eCool[i] = 1.9f * rate * rage
                } else {
                    aimed(eX[i] - 3f, eY[i] + 5f)
                    aimed(eX[i] + 3f, eY[i] + 5f)
                    eCool[i] = 1.1f * rate * rage
                }
            }
        }
    }

    private fun fire(x: Float, y: Float, dx: Float, dy: Float, kind: Int = 0, speedFactor: Float = 1f) {
        if (bulletCount >= MAX_BULLETS) return
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        val v = AppConfig.Invaders.BULLET_SPEED * (0.9f + 0.12f * difficulty) * (1f + min(wave, 20) * 0.012f) * speedFactor
        val b = bulletCount++
        bX[b] = x
        bY[b] = y
        bVx[b] = dx / len * v
        bVy[b] = dy / len * v
        bKind[b] = kind
        bFuse[b] = 0f
    }

    /** A bomb falls slowly and bursts into a ring of bullets when its fuse runs out. */
    private fun bomb(x: Float, y: Float, dx: Float, dy: Float) {
        val before = bulletCount
        fire(x, y, dx, dy, 1, 0.55f)
        if (bulletCount > before) bFuse[before] = AppConfig.Invaders.BOMB_FUSE_SECONDS
    }

    /** Aimed shot; Normal and Hard lead the moving ship. */
    private fun aimed(x: Float, y: Float) {
        var ax = px
        if (difficulty >= 1) ax += (tx - px).coerceIn(-12f, 12f) * 0.5f * difficulty
        fire(x, y, ax - x, py - y)
    }

    private fun beam(x: Float, top: Float, owner: Int, warn: Float, follow: Boolean = true) {
        if (laserCount >= MAX_LASERS) return
        val l = laserCount++
        lX[l] = x
        lTop[l] = top
        lWarn[l] = warn
        lFire[l] = AppConfig.Invaders.LASER_FIRE_SECONDS
        // A negative owner marks a beam that stays where it was aimed.
        lOwner[l] = if (follow) owner else -owner
    }

    private fun moveLasers(dt: Float): Int {
        var ev = 0
        var l = 0
        while (l < laserCount) {
            // The beam belongs to an enemy: it follows it while charging and dies with it.
            val id = abs(lOwner[l])
            var owner = -1
            for (e in 0 until enemyCount) if (eId[e] == id) owner = e
            var gone = owner < 0
            if (!gone) {
                if (lWarn[l] > 0f) {
                    lWarn[l] -= dt
                    if (lOwner[l] > 0) lX[l] = eX[owner]
                    lTop[l] = eY[owner]
                } else {
                    lFire[l] -= dt
                    lTop[l] = eY[owner]
                    if (lFire[l] <= 0f) {
                        gone = true
                    } else if (abs(px - lX[l]) < LASER_HALF_WIDTH + 2.4f && py > lTop[l]) {
                        ev = ev or damageShip(AppConfig.Invaders.LASER_DAMAGE)
                    }
                }
            }
            if (gone) {
                val last = --laserCount
                lX[l] = lX[last]; lTop[l] = lTop[last]; lWarn[l] = lWarn[last]; lFire[l] = lFire[last]; lOwner[l] = lOwner[last]
            } else {
                l++
            }
        }
        return ev
    }

    private fun moveShots(dt: Float): Int {
        var ev = 0
        var s = 0
        while (s < shotCount) {
            sX[s] += sVx[s] * dt
            sY[s] += sVy[s] * dt
            var gone = sY[s] < -4f || sX[s] < -4f || sX[s] > width + 4f
            if (!gone) {
                for (e in 0 until enemyCount) {
                    val dx = eX[e] - sX[s]
                    val dy = eY[e] - sY[s]
                    val r = RADIUS[eKind[e]] + 0.8f
                    if (dx * dx + dy * dy < r * r) {
                        eHp[e] -= 1f
                        eFlash[e] = 0.08f
                        if (eHp[e] <= 0f) ev = ev or kill(e)
                        gone = true
                        break
                    }
                }
            }
            if (gone) {
                val last = --shotCount
                sX[s] = sX[last]; sY[s] = sY[last]; sVx[s] = sVx[last]; sVy[s] = sVy[last]
            } else {
                s++
            }
        }
        return ev
    }

    private fun kill(e: Int): Int {
        val kind = eKind[e]
        val x = eX[e]
        val y = eY[e]
        val gain = COINS[kind] * (if (doubleCoins > 0f) 2 else 1)
        coins += gain
        kills++
        burst(x, y, if (isBoss(kind)) 40 else 10, kind)
        // Gifts: bosses always drop one, others by chance; a little more often while the weapon is weak.
        val chance = if (isBoss(kind)) 100 else if (kind == K_MINI) 0 else AppConfig.Invaders.GIFT_PERCENT + (if (weapon < 4) 5 else 0)
        if (rng.nextInt(100) < chance && giftCount < MAX_GIFTS) {
            val roll = rng.nextInt(100)
            val g = giftCount++
            gX[g] = x
            gY[g] = y
            gKind[g] = when {
                roll < 48 -> GIFT_WEAPON
                roll < 64 -> GIFT_REPAIR
                roll < 80 -> GIFT_SHIELD
                roll < 96 -> GIFT_COINS
                else -> GIFT_LIFE
            }
        }
        removeEnemy(e)
        if (kind == K_SPLITTER) {
            // It breaks into two chasers that fly apart before they turn on the ship.
            for (side in -1..1 step 2) {
                val m = addEnemy(K_MINI, x + side * 3f, y, 0f, 0f)
                if (m >= 0) {
                    eVx[m] = side * 1f
                    eVy[m] = 0.4f
                }
            }
        }
        return if (isBoss(kind)) EV_KILL or EV_BOSS_DOWN else EV_KILL
    }

    private fun removeEnemy(i: Int) {
        val last = --enemyCount
        if (i == last) return
        eKind[i] = eKind[last]; eX[i] = eX[last]; eY[i] = eY[last]; eHp[i] = eHp[last]; eMaxHp[i] = eMaxHp[last]
        eFlash[i] = eFlash[last]; eSlotX[i] = eSlotX[last]; eSlotY[i] = eSlotY[last]; eCool[i] = eCool[last]
        eState[i] = eState[last]; eVx[i] = eVx[last]; eVy[i] = eVy[last]; ePhase[i] = ePhase[last]
        eCharge[i] = eCharge[last]; eId[i] = eId[last]
    }

    private fun moveBullets(dt: Float): Int {
        var ev = 0
        var b = 0
        while (b < bulletCount) {
            bX[b] += bVx[b] * dt
            bY[b] += bVy[b] * dt
            var gone = bY[b] > height + 4f || bY[b] < -20f || bX[b] < -4f || bX[b] > width + 4f
            if (!gone && bKind[b] == 1) {
                bFuse[b] -= dt
                if (bFuse[b] <= 0f) {
                    // The bomb bursts: a ring of plain bullets, and the bomb itself is gone.
                    val x = bX[b]
                    val y = bY[b]
                    val n = 7 + difficulty
                    for (k in 0 until n) {
                        val a = 6.2832f * k / n + 0.3f
                        fire(x, y, cos(a), sin(a), 0, 0.85f)
                    }
                    burst(x, y, 8, K_BOMBER)
                    ev = ev or EV_BOMB
                    gone = true
                }
            }
            if (!gone) {
                val dx = bX[b] - px
                val dy = bY[b] - py
                val r = (if (shield > 0f) 6.5f else 3f) + (if (bKind[b] == 1) 1.6f else 0f)
                if (dx * dx + dy * dy < r * r) {
                    gone = true
                    ev = ev or damageShip(if (bKind[b] == 1) AppConfig.Invaders.BULLET_DAMAGE * 1.5f else AppConfig.Invaders.BULLET_DAMAGE)
                    // Losing a life clears the sky, so there is nothing left to walk through.
                    if (bulletCount == 0) return ev
                }
            }
            if (gone) {
                val last = --bulletCount
                bX[b] = bX[last]; bY[b] = bY[last]; bVx[b] = bVx[last]; bVy[b] = bVy[last]; bKind[b] = bKind[last]; bFuse[b] = bFuse[last]
            } else {
                b++
            }
        }
        return ev
    }

    /** A hit: the shield absorbs it; otherwise the hull and the weapon level both suffer. */
    private fun damageShip(amount: Float): Int {
        if (shield > 0f || blink > 0f || over) return 0
        hull -= amount
        if (weapon > 1) weapon--
        burst(px, py, 6, SPARK_SHIP)
        if (hull > 0f) {
            blink = 0.35f
            return EV_HIT
        }
        lives--
        burst(px, py, 30, SPARK_SHIP)
        if (lives <= 0) {
            over = true
            return EV_HIT or EV_OVER
        }
        hull = 100f
        blink = 2.2f
        bulletCount = 0
        laserCount = 0
        return EV_HIT or EV_LIFE
    }

    private fun moveGifts(dt: Float): Int {
        var ev = 0
        var g = 0
        while (g < giftCount) {
            gY[g] += AppConfig.Invaders.GIFT_FALL_SPEED * dt
            val dx = gX[g] - px
            val dy = gY[g] - py
            var gone = gY[g] > height + 5f
            if (dx * dx + dy * dy < 49f) {
                gone = true
                lastGift = gKind[g]
                ev = ev or EV_GIFT
                when (gKind[g]) {
                    GIFT_WEAPON -> weapon = min(AppConfig.Invaders.MAX_WEAPON, weapon + 1)
                    GIFT_REPAIR -> hull = min(100f, hull + 45f)
                    GIFT_SHIELD -> shield = AppConfig.Invaders.SHIELD_SECONDS
                    GIFT_COINS -> doubleCoins = AppConfig.Invaders.DOUBLE_SECONDS
                    else -> if (lives < AppConfig.Invaders.MAX_LIVES) lives++ else coins += 50
                }
            }
            if (gone) {
                val last = --giftCount
                gX[g] = gX[last]; gY[g] = gY[last]; gKind[g] = gKind[last]
            } else {
                g++
            }
        }
        return ev
    }

    private fun burst(x: Float, y: Float, n: Int, color: Int) {
        for (i in 0 until n) {
            if (sparkCount >= MAX_SPARKS) return
            val a = rng.nextFloat() * 6.2832f
            val v = 8f + rng.nextFloat() * 34f
            val k = sparkCount++
            kX[k] = x
            kY[k] = y
            kVx[k] = cos(a) * v
            kVy[k] = sin(a) * v
            kLife[k] = 0.6f + rng.nextFloat() * 0.4f
            kColor[k] = color
        }
    }

    companion object {
        const val MAX_ENEMIES = 64
        const val MAX_SHOTS = 320
        const val MAX_BULLETS = 260
        const val MAX_LASERS = 8
        const val MAX_GIFTS = 8
        const val MAX_SPARKS = 180
        const val EV_HIT = 1
        const val EV_LIFE = 2
        const val EV_OVER = 4
        const val EV_WAVE = 8
        const val EV_GIFT = 16
        const val EV_KILL = 32
        const val EV_BOSS = 64
        const val EV_BOSS_DOWN = 128
        const val EV_BOMB = 256
        const val GIFT_WEAPON = 0
        const val GIFT_REPAIR = 1
        const val GIFT_SHIELD = 2
        const val GIFT_COINS = 3
        const val GIFT_LIFE = 4

        const val K_GRUNT = 0
        const val K_DIVER = 1
        const val K_GUNNER = 2
        const val K_BRUTE = 3
        const val K_BOSS_SAUCER = 4
        const val K_SPINNER = 5
        const val K_BOMBER = 6
        const val K_LASER = 7
        const val K_SPLITTER = 8
        const val K_MINI = 9
        const val K_BOSS_CARRIER = 10
        const val K_BOSS_CORE = 11
        const val K_BOSS_TWIN = 12
        const val KINDS = 13
        const val SPARK_SHIP = KINDS

        /** Half the width of a beam, in field units. */
        const val LASER_HALF_WIDTH = 2.2f

        /** Double shots in one burst of a pinwheel, per difficulty. */
        val SPIN_BURST = intArrayOf(5, 6, 8)

        fun isBoss(kind: Int): Boolean = kind == K_BOSS_SAUCER || kind >= K_BOSS_CARRIER

        val RADIUS = floatArrayOf(4.1f, 4.1f, 4.5f, 5.4f, 12f, 4.6f, 5f, 4.8f, 5.6f, 2.7f, 13f, 11f, 8.5f)
        val BASE_HP = floatArrayOf(2f, 3f, 5f, 12f, 110f, 7f, 8f, 9f, 10f, 1.5f, 125f, 115f, 62f)
        val COINS = intArrayOf(1, 2, 3, 5, 60, 4, 4, 5, 4, 1, 70, 70, 35)
    }
}
