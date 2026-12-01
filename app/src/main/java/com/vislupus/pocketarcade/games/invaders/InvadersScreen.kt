package com.vislupus.pocketarcade.games.invaders

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Star Guard: put a finger anywhere on the field and the ship flies to just above it and stays
 * there while the finger moves; the guns fire on their own. The field fills the whole play area
 * and the ship can go everywhere on it.
 */
class InvadersScreen : GameScreen(Games.INVADERS) {
    private val world = InvadersWorld(Random(System.nanoTime()))
    private val path = Path()
    private var pending = true
    private var saved: Kv? = null
    private var scale = 1f

    /** Background stars: x and y in 0..1, depth 0..1 (deeper = slower and dimmer). */
    private val starX = FloatArray(STARS)
    private val starY = FloatArray(STARS)
    private val starZ = FloatArray(STARS)

    private var dragging = false
    private var shake = 0f

    /** White flash over the field when a boss goes down, 1 -> 0. */
    private var flash = 0f

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val mode: String get() = "d" + opt(diffOpt)

    init {
        val rng = Random(7)
        for (i in 0 until STARS) {
            starX[i] = rng.nextFloat()
            starY[i] = rng.nextFloat()
            starZ[i] = rng.nextFloat()
        }
    }

    override fun newGame() {
        saved = null
        pending = true
        tryStart()
    }

    /** The field is as tall as the screen allows, so the run starts once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        scale = play.width() / FIELD_W
        world.setSize(FIELD_W, play.height() / scale)
        val kv = saved
        saved = null
        if (kv != null) {
            world.resume(opt(diffOpt), kv.int("wave", 1), kv.long("coins"), kv.int("lives", 3), kv.float("hull", 100f), kv.int("weapon", 1), kv.int("kills"))
        } else {
            world.start(opt(diffOpt))
        }
        shownCoins = -1
        dragging = false
        flash = 0f
    }

    /** A saved run continues at the start of the wave it was left in. */
    override fun snapshot(): Kv? {
        if (pending || world.over) return null
        return Kv().put("wave", world.wave.coerceAtLeast(1)).put("coins", world.coins).put("lives", world.lives)
            .put("hull", world.hull).put("weapon", world.weapon).put("kills", world.kills).put("diff", world.difficulty)
    }

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt) || kv.int("lives", 0) <= 0) return false
        saved = kv
        pending = true
        tryStart()
        return true
    }

    override fun layoutPlay() {
        if (pending) {
            tryStart()
        } else {
            // Rotation or a resized window: keep the run, only refit the field.
            scale = play.width() / FIELD_W
            world.setSize(FIELD_W, play.height() / scale)
        }
    }

    private var shownCoins = -1L
    private var shownWave = -1
    private var shownWeapon = -1

    private fun refreshStats() {
        if (world.coins == shownCoins && world.wave == shownWave && world.weapon == shownWeapon) return
        shownCoins = world.coins
        shownWave = world.wave
        shownWeapon = world.weapon
        setStats(
            texts.get(R.string.invaders_coins), world.coins.toString(),
            texts.get(R.string.label_wave), world.wave.toString(),
            texts.get(R.string.invaders_weapon), world.weapon.toString() + " / " + AppConfig.Invaders.MAX_WEAPON,
        )
    }

    override fun animating(): Boolean = world.sparkCount > 0 || flash > 0f

    override fun updatePlay(dt: Float) {
        if (pending) return
        val waveBefore = world.wave
        val ev = world.step(dt)
        if (shake > 0f) shake -= dt
        if (flash > 0f) flash = (flash - dt * 2.5f).coerceAtLeast(0f)
        if (over) return
        if (ev and InvadersWorld.EV_GIFT != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            if (world.lastGift == InvadersWorld.GIFT_WEAPON) {
                refreshStats()
                pulseStat(2)
            }
            val color = GIFT_COLORS[world.lastGift.coerceIn(0, 4)]
            fx.ring(sx(world.px), sy(world.py), scale * 4f, scale * 13f, color, scale * 1.2f, 0.45f)
            fx.text(
                sx(world.px), sy(world.py) - scale * 9f,
                when (world.lastGift) {
                    InvadersWorld.GIFT_WEAPON -> texts.get(R.string.invaders_gift_weapon) + " " + world.weapon
                    InvadersWorld.GIFT_REPAIR -> texts.get(R.string.invaders_gift_repair)
                    InvadersWorld.GIFT_SHIELD -> texts.get(R.string.invaders_gift_shield)
                    InvadersWorld.GIFT_COINS -> texts.get(R.string.invaders_gift_coins)
                    else -> texts.get(R.string.invaders_gift_life)
                },
                color, ui.sp(17f), 1.1f,
            )
        }
        if (ev and InvadersWorld.EV_HIT != 0) {
            shake = 0.25f
            ui.haptic(if (ev and InvadersWorld.EV_LIFE != 0) Host.HAPTIC_STRONG else Host.HAPTIC_REJECT)
        }
        if (ev and InvadersWorld.EV_LIFE != 0) toast(texts.get(R.string.invaders_life_lost))
        if (ev and InvadersWorld.EV_WAVE != 0) {
            refreshStats()
            pulseStat(1)
            fx.text(play.centerX(), play.top + play.height() * 0.3f, texts.get(R.string.label_wave) + " " + waveBefore + "  +" + AppConfig.Invaders.WAVE_BONUS * waveBefore, GameColors.YELLOW, ui.sp(24f), 1.4f)
        }
        if (ev and InvadersWorld.EV_BOSS != 0) {
            toast(texts.get(R.string.invaders_boss) + ": " + texts.get(BOSS_NAMES[bossIndex(world.bossKind)]))
            ui.haptic(Host.HAPTIC_STRONG)
        }
        if (ev and InvadersWorld.EV_BOSS_DOWN != 0) {
            flash = 1f
            shake = 0.5f
            ui.haptic(Host.HAPTIC_STRONG)
        }
        refreshStats()
        if (ev and InvadersWorld.EV_OVER != 0) {
            headline(world.coins)
            flash = 0.6f
            finish(
                texts.get(R.string.result_game_over),
                texts.get(R.string.label_wave) + ": " + world.wave + "\n" + texts.get(R.string.invaders_destroyed) + ": " + world.kills,
                world.coins, delay = 1.3f,
            )
        }
    }

    private fun bossIndex(kind: Int): Int = when (kind) {
        InvadersWorld.K_BOSS_CARRIER -> 1
        InvadersWorld.K_BOSS_CORE -> 2
        InvadersWorld.K_BOSS_TWIN -> 3
        else -> 0
    }

    // ---- Touch: the ship stays just above the finger ----------------------------------------

    /**
     * The finger position is the target itself, so nothing can drift or add up. The ship is
     * held a little above the finger to stay visible; near the lower edge that lift shrinks to
     * zero so the bottom rows can be reached as well.
     */
    private fun follow(x: Float, y: Float) {
        val fx = (x - play.left) / scale
        val fy = (y - play.top) / scale
        val lift = FINGER_LIFT * ((world.height - fy) / 24f).coerceIn(0f, 1f)
        world.steer(fx, fy - lift)
    }

    override fun playDown(x: Float, y: Float) {
        if (pending) return
        dragging = true
        follow(x, y)
    }

    override fun playMove(x: Float, y: Float) {
        if (dragging && !pending) follow(x, y)
    }

    override fun playUp(x: Float, y: Float) {
        dragging = false
    }

    // ---- Drawing ---------------------------------------------------------------------------

    private fun sx(x: Float): Float = play.left + x * scale
    private fun sy(y: Float): Float = play.top + y * scale

    private fun poly(c: Canvas, color: Int, vararg pts: Float) {
        path.rewind()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            path.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    private fun ngon(c: Canvas, n: Int, x: Float, y: Float, r: Float, color: Int, turn: Float = 0f) {
        path.rewind()
        for (i in 0 until n) {
            val a = turn + 6.2832f * i / n
            if (i == 0) path.moveTo(x + cos(a) * r, y + sin(a) * r) else path.lineTo(x + cos(a) * r, y + sin(a) * r)
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val u = scale
        c.save()
        path.rewind()
        path.addRoundRect(play, ui.dp(14f), ui.dp(14f), Path.Direction.CW)
        c.clipPath(path)
        ui.rect(c, play.left, play.top, play.right, play.bottom, SPACE)
        // Stars drift down at three depths.
        val h = play.height()
        for (i in 0 until STARS) {
            val z = starZ[i]
            val y = (starY[i] + world.time * (0.012f + z * 0.05f)) % 1f
            ui.circle(c, play.left + starX[i] * play.width(), play.top + y * h, ui.dp(0.6f + z * 1.1f), GameColors.withAlpha(STAR, (60 + z * 150).toInt()))
        }
        if (shake > 0f) c.translate(sin(world.time * 90f) * shake * u * 2.4f, cos(world.time * 70f) * shake * u * 1.6f)

        drawLasers(c, u)
        for (g in 0 until world.giftCount) drawGift(c, sx(world.gX[g]), sy(world.gY[g]), world.gKind[g], u)
        for (e in 0 until world.enemyCount) drawEnemy(c, e, u)
        // Player shots: short bright streaks.
        for (s in 0 until world.shotCount) {
            val x = sx(world.sX[s])
            val y = sy(world.sY[s])
            ui.line(c, x, y, x, y + u * 2.6f, SHOT, u * 0.9f)
        }
        // Enemy bullets: a dark rim keeps them readable against explosions.
        for (b in 0 until world.bulletCount) {
            val x = sx(world.bX[b])
            val y = sy(world.bY[b])
            when (world.bKind[b]) {
                1 -> {
                    // A bomb: it blinks faster and faster until it bursts.
                    val fuse = world.bFuse[b]
                    val on = sin(world.time * (10f + 30f / (fuse + 0.3f))) > 0f
                    ui.circle(c, x, y, u * 2.7f, BULLET_RIM)
                    ui.circle(c, x, y, u * 2.1f, BOMB)
                    ui.circle(c, x, y, u * 1f, if (on) SHOT else BULLET)
                }
                2 -> {
                    ui.circle(c, x, y, u * 1.2f, BULLET_RIM)
                    ui.circle(c, x, y, u * 0.75f, SPRAY)
                }
                else -> {
                    ui.circle(c, x, y, u * 1.5f, BULLET_RIM)
                    ui.circle(c, x, y, u * 0.95f, BULLET)
                }
            }
        }
        // Sparks.
        for (k in 0 until world.sparkCount) {
            val life = world.kLife[k]
            ui.circle(c, sx(world.kX[k]), sy(world.kY[k]), u * (0.4f + life * 0.7f), GameColors.withAlpha(SPARK_COLORS[world.kColor[k].coerceIn(0, SPARK_COLORS.size - 1)], (life * 255).toInt()))
        }
        if (!world.over) drawShip(c, sx(world.px), sy(world.py), u * 1.2f)
        if (flash > 0f) ui.rect(c, play.left - u * 4f, play.top - u * 4f, play.right + u * 4f, play.bottom + u * 4f, GameColors.withAlpha(WHITE, (flash * 150).toInt()))
        c.restore()
        drawOverlay(c)
    }

    /** Marked columns blink as a thin line; a firing beam is a wide bar with a white core. */
    private fun drawLasers(c: Canvas, u: Float) {
        for (l in 0 until world.laserCount) {
            val x = sx(world.lX[l])
            val top = sy(world.lTop[l])
            if (world.lWarn[l] > 0f) {
                val blink = 0.5f + 0.5f * sin(world.time * 26f)
                ui.line(c, x, top, x, play.bottom, GameColors.withAlpha(GameColors.RED, (70 + 110 * blink).toInt()), u * 0.5f)
                // Brackets at the bottom show how wide the beam will be.
                val half = InvadersWorld.LASER_HALF_WIDTH * u
                ui.line(c, x - half, play.bottom - u * 4f, x - half, play.bottom, GameColors.withAlpha(GameColors.RED, 220), u * 0.5f)
                ui.line(c, x + half, play.bottom - u * 4f, x + half, play.bottom, GameColors.withAlpha(GameColors.RED, 220), u * 0.5f)
            } else {
                val f = (world.lFire[l] / AppConfig.Invaders.LASER_FIRE_SECONDS).coerceIn(0f, 1f)
                val half = InvadersWorld.LASER_HALF_WIDTH * u * (0.6f + 0.4f * f) * (0.9f + 0.1f * sin(world.time * 80f))
                ui.rect(c, x - half * 1.7f, top, x + half * 1.7f, play.bottom, GameColors.withAlpha(GameColors.RED, 70))
                ui.rect(c, x - half, top, x + half, play.bottom, GameColors.withAlpha(BULLET, 230))
                ui.rect(c, x - half * 0.4f, top, x + half * 0.4f, play.bottom, WHITE)
            }
        }
    }

    private fun drawShip(c: Canvas, x: Float, y: Float, u: Float) {
        // Blink while invulnerable after a hit.
        if (world.blink > 0f && (world.time * 14f).toInt() % 2 == 0 && world.shield <= 0f) return
        val flame = 2.2f + sin(world.time * 40f) * 0.7f
        poly(c, FLAME, x - u * 1.1f, y + u * 3f, x + u * 1.1f, y + u * 3f, x, y + u * (3f + flame))
        // Wings, then the hull on top; a lighter left half gives a little depth.
        poly(c, GameColors.shade(SHIP, 0.62f), x, y - u * 1f, x + u * 5f, y + u * 3.4f, x + u * 1.6f, y + u * 2.4f, x - u * 1.6f, y + u * 2.4f, x - u * 5f, y + u * 3.4f)
        poly(c, SHIP, x, y - u * 4.6f, x + u * 2f, y + u * 3f, x - u * 2f, y + u * 3f)
        poly(c, GameColors.shade(SHIP, 1.35f), x, y - u * 4.6f, x, y + u * 3f, x - u * 2f, y + u * 3f)
        ui.circle(c, x, y - u * 0.4f, u * 0.95f, COCKPIT)
        if (world.shield > 0f) {
            // The shield ring fades over its last two seconds.
            val a = if (world.shield < 2f) (0.35f + 0.65f * ((world.shield * 5f) % 1f)) else 1f
            ui.circle(c, x, y, u * 6.4f, GameColors.withAlpha(GameColors.BLUE, (46 * a).toInt()))
            ui.ring(c, x, y, u * 6.4f, GameColors.withAlpha(GameColors.BLUE, (220 * a).toInt()), u * 0.5f)
        }
    }

    private fun drawEnemy(c: Canvas, e: Int, u: Float) {
        val kind = world.eKind[e]
        val x = sx(world.eX[e])
        val y = sy(world.eY[e])
        val r = InvadersWorld.RADIUS[kind] * u
        val hit = world.eFlash[e] > 0f
        val base = if (hit) (if (kind == InvadersWorld.K_LASER) SHOT else WHITE) else ENEMY_COLORS[kind]
        val dark = GameColors.shade(ENEMY_COLORS[kind], 0.6f)
        val spin = world.ePhase[e]
        when (kind) {
            InvadersWorld.K_GRUNT -> {
                // A rounded pod with two eyes.
                ui.circle(c, x, y + r * 0.16f, r, dark)
                ui.circle(c, x, y, r, base)
                ui.circle(c, x - r * 0.36f, y + r * 0.1f, r * 0.2f, SPACE)
                ui.circle(c, x + r * 0.36f, y + r * 0.1f, r * 0.2f, SPACE)
            }
            InvadersWorld.K_DIVER -> {
                // An arrowhead pointing down.
                poly(c, dark, x, y + r * 1.3f, x + r * 1.1f, y - r * 0.75f, x, y - r * 0.2f, x - r * 1.1f, y - r * 0.75f)
                poly(c, base, x, y + r * 1.1f, x + r * 1.1f, y - r * 0.95f, x, y - r * 0.4f, x - r * 1.1f, y - r * 0.95f)
            }
            InvadersWorld.K_GUNNER -> {
                // A diamond with a barrel.
                ui.line(c, x, y, x, y + r * 1.25f, dark, r * 0.34f)
                poly(c, dark, x, y - r + r * 0.16f, x + r, y + r * 0.16f, x, y + r + r * 0.16f, x - r, y + r * 0.16f)
                poly(c, base, x, y - r, x + r, y, x, y + r, x - r, y)
                ui.circle(c, x, y, r * 0.26f, SPACE)
            }
            InvadersWorld.K_BRUTE -> {
                // A heavy hexagon.
                ngon(c, 6, x, y + r * 0.14f, r, dark)
                ngon(c, 6, x, y, r, base)
                ngon(c, 6, x, y, r * 0.5f, dark)
            }
            InvadersWorld.K_SPINNER -> {
                // A pinwheel that never stops turning.
                ngon(c, 4, x, y + r * 0.12f, r, dark, spin * 2.4f)
                ngon(c, 4, x, y, r, base, spin * 2.4f)
                ngon(c, 4, x, y, r * 0.62f, dark, spin * 2.4f + 0.7854f)
                ui.circle(c, x, y, r * 0.22f, WHITE)
            }
            InvadersWorld.K_BOMBER -> {
                // A round belly with a bomb hanging under it.
                poly(c, dark, x - r * 1.25f, y - r * 0.2f, x + r * 1.25f, y - r * 0.2f, x + r * 0.7f, y + r * 0.35f, x - r * 0.7f, y + r * 0.35f)
                ui.circle(c, x, y + r * 0.12f, r * 0.86f, dark)
                ui.circle(c, x, y, r * 0.86f, base)
                ui.circle(c, x, y + r * 0.62f, r * 0.36f, BOMB)
                ui.circle(c, x, y + r * 0.62f, r * 0.14f, BULLET)
            }
            InvadersWorld.K_LASER -> {
                // A tall crystal; its lens glows while it charges.
                poly(c, dark, x, y - r * 1.05f, x + r * 0.72f, y - r * 0.1f, x, y + r * 1.3f, x - r * 0.72f, y - r * 0.1f)
                poly(c, base, x, y - r * 1.2f, x + r * 0.72f, y - r * 0.25f, x, y + r * 1.15f, x - r * 0.72f, y - r * 0.25f)
                val charge = (world.eCharge[e] / AppConfig.Invaders.LASER_WARN_SECONDS).coerceIn(0f, 1f)
                if (charge > 0f) ui.circle(c, x, y + r * 0.2f, r * (0.6f + 0.6f * charge), GameColors.withAlpha(GameColors.RED, (charge * 130).toInt()))
                ui.circle(c, x, y + r * 0.2f, r * (0.24f + 0.14f * charge), BULLET)
            }
            InvadersWorld.K_SPLITTER -> {
                // Two bodies joined in the middle: it will come apart.
                for (side in -1..1 step 2) {
                    ui.circle(c, x + side * r * 0.42f, y + r * 0.14f, r * 0.68f, dark)
                    ui.circle(c, x + side * r * 0.42f, y, r * 0.68f, base)
                    ui.circle(c, x + side * r * 0.42f, y + r * 0.06f, r * 0.2f, SPACE)
                }
                ui.line(c, x, y - r * 0.5f, x, y + r * 0.5f, GameColors.withAlpha(WHITE, 150), r * 0.08f)
            }
            InvadersWorld.K_MINI -> {
                poly(c, base, x, y + r * 1.2f, x + r, y - r * 0.8f, x - r, y - r * 0.8f)
                ui.circle(c, x, y - r * 0.1f, r * 0.3f, SPACE)
            }
            InvadersWorld.K_BOSS_CARRIER -> {
                // A broad deck with two launch bays and a bridge.
                poly(c, dark, x - r * 1.05f, y - r * 0.3f, x + r * 1.05f, y - r * 0.3f, x + r * 0.85f, y + r * 0.56f, x - r * 0.85f, y + r * 0.56f)
                poly(c, base, x - r * 1.05f, y - r * 0.42f, x + r * 1.05f, y - r * 0.42f, x + r * 0.85f, y + r * 0.42f, x - r * 0.85f, y + r * 0.42f)
                poly(c, GameColors.shade(ENEMY_COLORS[kind], 1.3f), x - r * 0.3f, y - r * 0.7f, x + r * 0.3f, y - r * 0.7f, x + r * 0.22f, y - r * 0.3f, x - r * 0.22f, y - r * 0.3f)
                for (side in -1..1 step 2) {
                    ui.round(c, x + side * r * 0.6f - r * 0.2f, y - r * 0.12f, x + side * r * 0.6f + r * 0.2f, y + r * 0.34f, r * 0.06f, SPACE)
                    ui.circle(c, x + side * r * 0.6f, y + r * 0.12f, r * 0.08f, BULLET)
                }
            }
            InvadersWorld.K_BOSS_CORE -> {
                // A hexagonal core inside a ring of turning plates, with one eye.
                for (k in 0 until 6) {
                    val a = spin * 0.7f + 1.0472f * k
                    ngon(c, 4, x + cos(a) * r * 0.95f, y + sin(a) * r * 0.95f, r * 0.24f, dark, a)
                }
                ngon(c, 6, x, y + r * 0.1f, r * 0.8f, dark, 0.5236f)
                ngon(c, 6, x, y, r * 0.8f, base, 0.5236f)
                ui.circle(c, x, y, r * 0.42f, SPACE)
                ui.circle(c, x, y, r * (0.2f + 0.05f * sin(world.time * 6f)), BULLET)
            }
            InvadersWorld.K_BOSS_TWIN -> {
                // A crescent-winged fighter.
                poly(c, dark, x, y + r * 0.9f, x + r * 1.1f, y - r * 0.5f, x + r * 0.45f, y - r * 0.05f, x, y - r * 0.5f, x - r * 0.45f, y - r * 0.05f, x - r * 1.1f, y - r * 0.5f)
                poly(c, base, x, y + r * 0.76f, x + r * 1.1f, y - r * 0.66f, x + r * 0.45f, y - r * 0.2f, x, y - r * 0.66f, x - r * 0.45f, y - r * 0.2f, x - r * 1.1f, y - r * 0.66f)
                ui.circle(c, x, y + r * 0.1f, r * 0.2f, SPACE)
                ui.circle(c, x, y + r * 0.1f, r * 0.09f, WHITE)
            }
            else -> {
                // The saucer.
                poly(c, dark, x - r, y, x - r * 0.5f, y - r * 0.5f, x + r * 0.5f, y - r * 0.5f, x + r, y, x + r * 0.55f, y + r * 0.62f, x - r * 0.55f, y + r * 0.62f)
                poly(c, base, x - r, y - r * 0.08f, x - r * 0.5f, y - r * 0.58f, x + r * 0.5f, y - r * 0.58f, x + r, y - r * 0.08f, x + r * 0.55f, y + r * 0.46f, x - r * 0.55f, y + r * 0.46f)
                ui.circle(c, x, y - r * 0.5f, r * 0.34f, GameColors.shade(ENEMY_COLORS[kind], 1.4f))
                for (k in -1..1) ui.circle(c, x + k * r * 0.48f, y + r * 0.06f, r * 0.11f, SPACE)
            }
        }
        if (!InvadersWorld.isBoss(kind) && kind != InvadersWorld.K_MINI) {
            ui.circle(c, x - r * 0.3f, y - r * 0.42f, r * 0.15f, GameColors.withAlpha(WHITE, 120))
            // Tough ones show how much is left once they have been hit.
            val f = world.eHp[e] / world.eMaxHp[e]
            if (f < 0.999f && world.eMaxHp[e] >= 6f) {
                ui.rect(c, x - r * 0.8f, y - r * 1.35f, x + r * 0.8f, y - r * 1.35f + u * 0.7f, BAR_BACK)
                ui.rect(c, x - r * 0.8f, y - r * 1.35f, x - r * 0.8f + r * 1.6f * f.coerceIn(0f, 1f), y - r * 1.35f + u * 0.7f, GameColors.RED)
            }
        }
    }

    private fun drawGift(c: Canvas, x: Float, y: Float, kind: Int, u: Float) {
        val r = u * 3.6f
        val color = GIFT_COLORS[kind]
        val pulse = 1f + sin(world.time * 6f) * 0.08f
        ui.circle(c, x, y, r * 1.35f * pulse, GameColors.withAlpha(color, 50))
        ui.ball(c, x, y, r, color, spot = false)
        if (kind == InvadersWorld.GIFT_REPAIR) {
            ui.line(c, x - r * 0.45f, y, x + r * 0.45f, y, SPACE, r * 0.24f)
            ui.line(c, x, y - r * 0.45f, x, y + r * 0.45f, SPACE, r * 0.24f)
        } else {
            ui.icon(c, GIFT_ICONS[kind], x, y, r * 1.25f, SPACE, 2.4f)
        }
    }

    /** Lives, hull, weapon level, running timers and the boss bar, drawn over the field. */
    private fun drawOverlay(c: Canvas) {
        val pad = ui.dp(10f)
        val left = play.left + pad
        val right = play.right - pad
        val base = play.bottom - pad
        // Hull bar with its label; it turns red when low.
        val barH = ui.dp(9f)
        val barW = (right - left) * 0.46f
        val f = (world.hull / 100f).coerceIn(0f, 1f)
        val hullColor = if (f > 0.5f) GameColors.GREEN else if (f > 0.25f) GameColors.YELLOW else GameColors.RED
        ui.text(c, texts.get(R.string.invaders_hull), left, base - barH - ui.dp(9f), ui.sp(11f), HUD_TEXT, Paint.Align.LEFT, true)
        ui.round(c, left, base - barH, left + barW, base, barH / 2f, BAR_BACK)
        if (f > 0f) ui.round(c, left, base - barH, left + maxOf(barH, barW * f), base, barH / 2f, hullColor)
        // Weapon level: twelve pips.
        val n = AppConfig.Invaders.MAX_WEAPON
        val pipGap = ui.dp(2f)
        val pipsW = (right - left) * 0.46f
        val pw = (pipsW - pipGap * (n - 1)) / n
        val px0 = right - pipsW
        ui.text(c, texts.get(R.string.invaders_weapon), px0, base - barH - ui.dp(9f), ui.sp(11f), HUD_TEXT, Paint.Align.LEFT, true)
        for (i in 0 until n) {
            val l = px0 + i * (pw + pipGap)
            ui.round(c, l, base - barH, l + pw, base, ui.dp(2f), if (i < world.weapon) GameColors.YELLOW else BAR_BACK)
        }
        // Lives as hearts in the top left corner; timers of running gifts in the top right.
        val hs = ui.dp(18f)
        for (i in 0 until world.lives) ui.icon(c, Icons.HEART, left + hs * 0.5f + i * (hs + ui.dp(3f)), play.top + pad + hs * 0.5f, hs, GameColors.RED, 2.6f)
        var ty = play.top + pad + ui.dp(4f)
        if (world.shield > 0f) {
            timer(c, right, ty, Icons.SHIELD, GameColors.BLUE, world.shield / AppConfig.Invaders.SHIELD_SECONDS)
            ty += ui.dp(22f)
        }
        if (world.doubleCoins > 0f) timer(c, right, ty, Icons.COINS, GameColors.ORANGE, world.doubleCoins / AppConfig.Invaders.DOUBLE_SECONDS)
        // Boss strength: one wide bar under the hearts (both twins share it).
        if (world.bossKind >= 0) {
            var hp = 0f
            var max = 0f
            for (e in 0 until world.enemyCount) if (InvadersWorld.isBoss(world.eKind[e])) {
                hp += world.eHp[e]
                max += world.eMaxHp[e]
            }
            if (world.bossKind == InvadersWorld.K_BOSS_TWIN && max > 0f) {
                // A destroyed twin keeps its share of the bar empty.
                var alive = 0
                for (e in 0 until world.enemyCount) if (InvadersWorld.isBoss(world.eKind[e])) alive++
                if (alive == 1) max *= 2f
            }
            if (max > 0f) {
                val by = play.top + pad + hs + ui.dp(12f)
                val bh = ui.dp(7f)
                val bf = (hp / max).coerceIn(0f, 1f)
                ui.round(c, left, by, right, by + bh, bh / 2f, BAR_BACK)
                ui.round(c, left, by, left + maxOf(bh, (right - left) * bf), by + bh, bh / 2f, if (bf < 0.5f) GameColors.ORANGE else GameColors.RED)
                ui.text(c, texts.get(BOSS_NAMES[bossIndex(world.bossKind)]), play.centerX(), by + bh + ui.dp(10f), ui.sp(11f), HUD_TEXT, Paint.Align.CENTER, true)
            }
        }
    }

    private fun timer(c: Canvas, right: Float, cy: Float, icon: String, color: Int, f: Float) {
        val w = ui.dp(64f)
        val hh = ui.dp(6f)
        ui.icon(c, icon, right - w - ui.dp(13f), cy, ui.dp(16f), color, 2.4f)
        ui.round(c, right - w, cy - hh / 2f, right, cy + hh / 2f, hh / 2f, BAR_BACK)
        ui.round(c, right - w, cy - hh / 2f, right - w + maxOf(hh, w * f.coerceIn(0f, 1f)), cy + hh / 2f, hh / 2f, color)
    }

    private companion object {
        const val FIELD_W = 100f
        const val STARS = 70

        /** How far above the finger the ship is held, in field units. */
        const val FINGER_LIFT = 9f
        const val WHITE = 0xFFFFFFFF.toInt()
        const val SPACE = 0xFF0B1220.toInt()
        const val STAR = 0xFFBFD4FF.toInt()
        const val SHIP = 0xFF5FD4F4.toInt()
        const val COCKPIT = 0xFF10304A.toInt()
        const val FLAME = 0xFFFFB03A.toInt()
        const val SHOT = 0xFFFFF2A8.toInt()
        const val BULLET = 0xFFFF6B5E.toInt()
        const val BULLET_RIM = 0xFF5A1420.toInt()
        const val SPRAY = 0xFFE79BFF.toInt()
        const val BOMB = 0xFF2B3346.toInt()
        const val BAR_BACK = 0x66FFFFFF
        const val HUD_TEXT = 0xFFDCE6F7.toInt()

        /** Colors by enemy kind (see the K_ constants of [InvadersWorld]). */
        val ENEMY_COLORS = intArrayOf(
            GameColors.GREEN, GameColors.PINK, GameColors.PURPLE, GameColors.ORANGE, GameColors.RED,
            GameColors.TEAL, GameColors.YELLOW, 0xFFE4E9F4.toInt(), GameColors.BLUE, 0xFF8FC2FF.toInt(),
            0xFFB58CFF.toInt(), 0xFF45D6C8.toInt(), 0xFFFFA54F.toInt(),
        )
        val SPARK_COLORS = ENEMY_COLORS + intArrayOf(SHIP)
        val BOSS_NAMES = intArrayOf(R.string.invaders_boss_saucer, R.string.invaders_boss_carrier, R.string.invaders_boss_core, R.string.invaders_boss_twins)
        val GIFT_COLORS = intArrayOf(GameColors.YELLOW, GameColors.GREEN, GameColors.BLUE, GameColors.ORANGE, GameColors.PINK)
        val GIFT_ICONS = arrayOf(Icons.ZAP, "", Icons.SHIELD, Icons.COINS, Icons.HEART)
    }
}
