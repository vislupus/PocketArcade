package com.vislupus.pocketarcade.games.tanks

import android.graphics.Canvas
import android.graphics.Path
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.engine.Screen
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tank Battle: drive with the pad, hold the fire button, and keep the enemy tanks away from the
 * headquarters at the bottom. Maps are generated and as tall as the screen allows.
 */
class TanksScreen : GameScreen(Games.TANKS) {
    private val world = TankWorld(Random(System.nanoTime()))
    private val path = Path()
    private var pending = true
    private var saved: Kv? = null
    private var cell = 0f
    private var left = 0f
    private var top = 0f
    private var time = 0f
    private val tread = FloatArray(TankWorld.MAX_TANKS)

    // Controls below the map: a pad on the left, the fire button on the right.
    private var ctrlTop = 0f
    private var padX = 0f
    private var padY = 0f
    private var padR = 0f
    private var fireX = 0f
    private var fireY = 0f
    private var fireR = 0f
    private var padId = -1
    private var fireId = -1
    private var padDir = 0

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val multiTouch = true
    override val mode: String get() = "d" + opt(diffOpt)

    override fun newGame() {
        saved = null
        pending = true
        tryStart()
    }

    /** The map is as tall as the screen allows, so the game starts once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        val c = floor(play.width() / world.cols)
        world.setRows(floor((play.height() - controlHeight()) / c).toInt())
        val kv = saved
        saved = null
        if (kv != null) {
            world.resume(opt(diffOpt), kv.int("stage", 1), kv.long("score"), kv.int("lives", AppConfig.Tanks.LIVES), kv.int("star"))
        } else {
            world.newGame(opt(diffOpt))
        }
        releaseControls()
        layoutMap()
        shown = -1L
        refreshStats()
        announceStage()
    }

    /** Stage, score, lives and the star level are kept: a resumed game starts the stage on a fresh map. */
    override fun snapshot(): Kv? {
        if (pending || world.over) return null
        return Kv().put("stage", world.stage).put("score", world.score).put("lives", world.lives).put("star", world.level).put("diff", world.difficulty)
    }

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt) || kv.int("lives") <= 0) return false
        saved = kv
        pending = true
        tryStart()
        return true
    }

    private var shown = -1L

    private fun refreshStats() {
        val key = world.score * 1000 + world.stage * 10 + world.lives
        if (key == shown) return
        shown = key
        setStats(
            texts.get(R.string.label_score), world.score.toString(),
            texts.get(R.string.label_stage), world.stage.toString(),
            texts.get(R.string.label_lives), world.lives.toString(),
        )
    }

    private fun controlHeight(): Float = (play.height() * 0.22f).coerceIn(ui.dp(124f), ui.dp(176f))

    override fun layoutPlay() {
        if (pending) tryStart() else layoutMap()
    }

    private fun layoutMap() {
        val ch = controlHeight()
        val mapH = play.height() - ch
        cell = floor(minOf(play.width() / world.cols, mapH / world.rows))
        left = floor(play.left + (play.width() - cell * world.cols) / 2f)
        top = floor(play.top + (mapH - cell * world.rows) / 2f)
        ctrlTop = top + cell * world.rows + ui.dp(6f)
        val cy = (ctrlTop + play.bottom) / 2f
        val h = play.bottom - ctrlTop
        padR = minOf(h * 0.44f, play.width() * 0.2f)
        padX = play.left + ui.dp(14f) + padR
        padY = cy
        fireR = minOf(h * 0.38f, play.width() * 0.16f)
        fireX = play.right - ui.dp(18f) - fireR
        fireY = cy
    }

    private fun announceStage() {
        fx.text(left + cell * world.cols / 2f, top + cell * world.rows * 0.4f, texts.format(R.string.tanks_stage, world.stage), ui.pal.accent, ui.sp(30f), 1.6f)
    }

    private fun mx(x: Float): Float = left + x * cell
    private fun my(y: Float): Float = top + y * cell

    override fun updatePlay(dt: Float) {
        if (pending) return
        time += dt
        for (i in 0 until TankWorld.MAX_TANKS) if (world.tAlive[i] && world.tdir[i] != 0) tread[i] += dt
        val ev = world.step(dt)
        if (over || ev == 0) return
        if (ev and TankWorld.EV_ENEMY_DOWN != 0) {
            ui.haptic(Host.HAPTIC_TICK)
            fx.burst(mx(world.lastX), my(world.lastY), DEBRIS, 14, cell * 10f, cell * 0.22f)
            fx.text(mx(world.lastX), my(world.lastY) - cell, world.lastPoints.toString(), ui.pal.text, ui.sp(16f))
        }
        if (ev and TankWorld.EV_ARMOR_HIT != 0) ui.haptic(Host.HAPTIC_TICK)
        if (ev and TankWorld.EV_BONUS_DROP != 0) fx.ring(mx(world.bonusX + 1f), my(world.bonusY + 1f), cell * 0.5f, cell * 3f, BONUS_FLASH, cell * 0.25f, 0.5f)
        if (ev and TankWorld.EV_BONUS != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.ring(mx(world.lastX), my(world.lastY), cell, cell * 4f, ui.pal.accent, cell * 0.3f, 0.45f)
            fx.text(mx(world.lastX), my(world.lastY) - cell * 1.6f, texts.get(BONUS_NAMES[world.lastKind]), ui.pal.accent, ui.sp(18f), 1.2f)
            if (world.lastKind == TankWorld.BONUS_TANK) pulseStat(2)
        }
        if (ev and TankWorld.EV_GRENADE != 0) ui.haptic(Host.HAPTIC_STRONG)
        if (ev and TankWorld.EV_PLAYER_HIT != 0) {
            ui.haptic(Host.HAPTIC_STRONG)
            fx.burst(mx(world.lastX), my(world.lastY), PLAYER, 20, cell * 12f, cell * 0.25f)
            pulseStat(2)
        }
        if (ev and TankWorld.EV_BASE_LOST != 0) {
            ui.haptic(Host.HAPTIC_STRONG)
            fx.burst(mx(world.lastX), my(world.lastY), BASE_GOLD, 26, cell * 14f, cell * 0.3f)
            fx.ring(mx(world.lastX), my(world.lastY), cell, cell * 7f, BOOM_OUT, cell * 0.4f, 0.6f)
        }
        if (ev and TankWorld.EV_CLEARED != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.text(left + cell * world.cols / 2f, top + cell * world.rows * 0.4f, texts.get(R.string.tanks_cleared), ui.pal.accent, ui.sp(28f), 1.8f)
        }
        if (ev and TankWorld.EV_STAGE != 0) {
            refreshStats()
            pulseStat(1)
            announceStage()
        }
        refreshStats()
        if (ev and TankWorld.EV_OVER != 0) {
            releaseControls()
            finish(
                texts.get(if (world.baseAlive) R.string.result_game_over else R.string.tanks_base_lost),
                texts.get(R.string.label_score) + ": " + world.score + "\n" + texts.get(R.string.label_stage) + ": " + world.stage,
                world.score,
            )
        }
    }

    override fun animating(): Boolean = world.boomCount > 0

    // ---- Controls ----------------------------------------------------------------------------

    override fun playPointer(action: Int, id: Int, x: Float, y: Float) {
        if (pending) return
        when (action) {
            Screen.TOUCH_DOWN -> {
                if (y < ctrlTop - ui.dp(8f)) return
                if (x < (padX + padR + fireX - fireR) / 2f) {
                    padId = id
                    steer(x, y)
                } else {
                    fireId = id
                    world.firing = true
                }
            }
            Screen.TOUCH_MOVE -> if (id == padId) steer(x, y)
            else -> {
                if (id == padId) {
                    padId = -1
                    padDir = 0
                    world.drive(0)
                }
                if (id == fireId) {
                    fireId = -1
                    world.firing = false
                }
            }
        }
    }

    /** The finger's direction from the middle of the pad; the current way is kept near diagonals. */
    private fun steer(x: Float, y: Float) {
        val dx = x - padX
        val dy = y - padY
        if (abs(dx) < ui.dp(8f) && abs(dy) < ui.dp(8f)) return
        val horizontal = padDir == TankWorld.LEFT || padDir == TankWorld.RIGHT
        val bias = if (padDir == 0) 1f else 1.25f
        val useX = if (horizontal) abs(dx) * bias >= abs(dy) else abs(dx) > abs(dy) * bias
        val d = if (useX) (if (dx > 0) TankWorld.RIGHT else TankWorld.LEFT) else (if (dy > 0) TankWorld.DOWN else TankWorld.UP)
        if (d != padDir) {
            padDir = d
            world.drive(d)
        }
    }

    private fun releaseControls() {
        padId = -1
        fireId = -1
        padDir = 0
        world.drive(0)
        world.firing = false
    }

    // ---- Drawing -----------------------------------------------------------------------------

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val w = cell * world.cols
        val h = cell * world.rows
        ui.round(c, left - ui.dp(4f), top - ui.dp(4f), left + w + ui.dp(4f), top + h + ui.dp(4f), ui.dp(8f), FLOOR)
        c.save()
        c.clipRect(left, top, left + w, top + h)
        drawGround(c)
        drawBase(c)
        drawBonus(c)
        for (i in 1 until TankWorld.MAX_TANKS) drawTank(c, i)
        drawTank(c, 0)
        drawShells(c)
        drawTrees(c)
        drawBooms(c)
        c.restore()
        drawControls(c)
    }

    private fun drawGround(c: Canvas) {
        val cols = world.cols
        for (y in 0 until world.rows) for (x in 0 until cols) {
            val x0 = left + x * cell
            val y0 = top + y * cell
            when (world.cells[y * cols + x].toInt()) {
                TankWorld.BRICK -> drawBrick(c, x, y, x0, y0)
                TankWorld.STEEL -> {
                    ui.rect(c, x0, y0, x0 + cell, y0 + cell, STEEL_DARK)
                    ui.rect(c, x0, y0, x0 + cell * 0.88f, y0 + cell * 0.88f, STEEL)
                    ui.rect(c, x0 + cell * 0.24f, y0 + cell * 0.24f, x0 + cell * 0.66f, y0 + cell * 0.66f, STEEL_LIGHT)
                }
                TankWorld.WATER -> {
                    ui.rect(c, x0, y0, x0 + cell, y0 + cell, WATER)
                    // Little waves drifting sideways.
                    val p = ((time * 0.8f + (x * 7 + y * 3) * 0.13f) % 1f)
                    val wx = x0 + p * cell
                    ui.line(c, wx - cell * 0.25f, y0 + cell * 0.35f, wx + cell * 0.1f, y0 + cell * 0.35f, WATER_LIGHT, cell * 0.1f)
                    val q = (p + 0.5f) % 1f
                    ui.line(c, x0 + q * cell - cell * 0.2f, y0 + cell * 0.75f, x0 + q * cell + cell * 0.12f, y0 + cell * 0.75f, WATER_LIGHT, cell * 0.1f)
                }
            }
        }
    }

    /** Bricks in a running bond: each cell holds two courses, offset on alternate rows. */
    private fun drawBrick(c: Canvas, x: Int, y: Int, x0: Float, y0: Float) {
        ui.rect(c, x0, y0, x0 + cell, y0 + cell, MORTAR)
        val g = maxOf(1f, cell * 0.07f)
        val hh = cell / 2f
        for (row in 0..1) {
            val by = y0 + row * hh
            val shift = if ((y * 2 + row) % 2 == 0) 0f else hh
            var bx = x0 - shift + (if (x % 2 == 1) -hh else 0f)
            while (bx < x0 + cell) {
                val l = maxOf(bx, x0)
                val r = minOf(bx + cell - g, x0 + cell)
                if (r > l + 0.5f) {
                    ui.rect(c, l, by, r, by + hh - g, BRICK)
                    ui.rect(c, l, by, r, by + g * 0.9f, BRICK_LIGHT)
                }
                bx += cell
            }
        }
    }

    private fun drawTrees(c: Canvas) {
        val cols = world.cols
        for (y in 0 until world.rows) for (x in 0 until cols) {
            if (world.cells[y * cols + x].toInt() != TankWorld.TREES) continue
            val x0 = left + x * cell
            val y0 = top + y * cell
            ui.circle(c, x0 + cell * 0.3f, y0 + cell * 0.32f, cell * 0.36f, TREE_DARK)
            ui.circle(c, x0 + cell * 0.72f, y0 + cell * 0.4f, cell * 0.34f, TREE_DARK)
            ui.circle(c, x0 + cell * 0.45f, y0 + cell * 0.72f, cell * 0.38f, TREE_DARK)
            ui.circle(c, x0 + cell * 0.3f, y0 + cell * 0.28f, cell * 0.22f, TREE)
            ui.circle(c, x0 + cell * 0.7f, y0 + cell * 0.36f, cell * 0.2f, TREE)
            ui.circle(c, x0 + cell * 0.45f, y0 + cell * 0.66f, cell * 0.24f, TREE)
        }
    }

    /** The headquarters: a gold star on a blue plate under a pennant; grey rubble once it is hit. */
    private fun drawBase(c: Canvas) {
        val x = mx(world.baseX + 1f)
        val y = my(world.baseY + 1f)
        val s = cell
        if (!world.baseAlive) {
            ui.round(c, x - s * 0.9f, y - s * 0.55f, x + s * 0.9f, y + s * 0.9f, s * 0.2f, RUBBLE_DARK)
            star(c, x, y + s * 0.15f, s * 0.6f, RUBBLE, 0.3f)
            ui.line(c, x - s * 0.5f, y - s * 0.2f, x + s * 0.4f, y + s * 0.6f, RUBBLE_DARK, s * 0.1f)
            return
        }
        ui.round(c, x - s * 0.92f, y - s * 0.5f, x + s * 0.92f, y + s * 0.95f, s * 0.24f, BASE_SHADOW)
        ui.round(c, x - s * 0.92f, y - s * 0.58f, x + s * 0.92f, y + s * 0.85f, s * 0.24f, BASE_PLATE)
        star(c, x, y + s * 0.16f, s * 0.58f, BASE_GOLD, 0f)
        // The pennant waves a little.
        val poleX = x + s * 0.62f
        ui.line(c, poleX, y - s * 0.95f, poleX, y - s * 0.4f, BASE_GOLD, s * 0.09f)
        val wave = sin(time * 5f) * s * 0.06f
        poly(c, PENNANT, poleX, y - s * 0.95f, poleX - s * 0.55f, y - s * 0.82f + wave, poleX, y - s * 0.66f)
    }

    private fun star(c: Canvas, x: Float, y: Float, r: Float, color: Int, turn: Float) {
        path.rewind()
        for (k in 0 until 10) {
            val a = -1.5708f + turn + k * 0.6283f
            val rr = if (k % 2 == 0) r else r * 0.45f
            if (k == 0) path.moveTo(x + cos(a) * rr, y + sin(a) * rr) else path.lineTo(x + cos(a) * rr, y + sin(a) * rr)
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    private fun poly(c: Canvas, color: Int, vararg p: Float) {
        path.rewind()
        path.moveTo(p[0], p[1])
        var i = 2
        while (i < p.size) {
            path.lineTo(p[i], p[i + 1])
            i += 2
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    private fun drawBonus(c: Canvas) {
        val k = world.bonusKind
        if (k < 0) return
        // Blinks faster when it is about to vanish.
        val rate = if (world.bonusTime < 3f) 10f else 4f
        if ((time * rate).toInt() % 3 == 0) return
        val x = mx(world.bonusX + 1f)
        val y = my(world.bonusY + 1f)
        val s = cell * 0.95f
        ui.round(c, x - s, y - s, x + s, y + s, s * 0.3f, BONUS_BG)
        ui.roundStroke(c, x - s, y - s, x + s, y + s, s * 0.3f, BONUS_FLASH, s * 0.12f)
        ui.icon(c, BONUS_ICONS[k], x, y, s * 1.3f, BONUS_FLASH, 2.4f)
    }

    private fun tankColor(i: Int): Int {
        if (i == 0) return PLAYER
        val kind = world.tKind[i]
        var color = when (kind) {
            TankWorld.KIND_FAST -> FAST
            TankWorld.KIND_POWER -> POWER
            TankWorld.KIND_ARMOR -> ARMOR[world.tHp[i].coerceIn(1, 4)]
            else -> BASIC
        }
        // Bonus carriers flash red.
        if (world.tCarrier[i] && (time * 6f).toInt() % 2 == 0) color = CARRIER
        if (world.freeze > 0f) color = GameColors.mix(color, ICE, 0.45f)
        if (world.tHit[i] > 0f) color = GameColors.mix(color, WHITE, world.tHit[i] * 0.8f)
        return color
    }

    private fun drawTank(c: Canvas, i: Int) {
        if (!world.tAlive[i]) return
        val d = world.tdir[i]
        val px = world.tx[i] + TankWorld.DX[d] * world.tt[i] + 1f
        val py = world.ty[i] + TankWorld.DY[d] * world.tt[i] + 1f
        val x = mx(px)
        val y = my(py)
        val s = cell * 2f
        if (world.tSpawn[i] > 0f) {
            // Appearing: a twinkling star that grows and shrinks.
            val t = world.tSpawn[i]
            val r = s * (0.22f + 0.22f * abs(sin(t * 9f)))
            star(c, x, y, r * 1.6f, GameColors.withAlpha(SPAWN, 120), t * 4f)
            star(c, x, y, r, WHITE, -t * 6f)
            return
        }
        val face = world.tface[i]
        c.save()
        c.rotate(ROTATION[face], x, y)
        val color = tankColor(i)
        val dark = GameColors.shade(color, 0.55f)
        val kind = if (i == 0) -1 else world.tKind[i]
        // Tracks with treads that roll while the tank drives.
        val trackW = s * (if (kind == TankWorld.KIND_FAST) 0.16f else 0.19f)
        val bodyW = s * when (kind) {
            TankWorld.KIND_FAST -> 0.26f
            TankWorld.KIND_ARMOR -> 0.34f
            else -> 0.3f
        }
        val half = s * 0.46f
        for (side in -1..1 step 2) {
            val tx0 = x + side * (bodyW + trackW * 0.45f) - trackW / 2f
            ui.round(c, tx0, y - half, tx0 + trackW, y + half, trackW * 0.35f, TRACK)
            val step = s * 0.15f
            val off = (tread[i] * cell * 6f) % step
            var ty0 = y - half + off
            while (ty0 < y + half - s * 0.03f) {
                ui.rect(c, tx0 + trackW * 0.15f, ty0, tx0 + trackW * 0.85f, ty0 + s * 0.04f, TRACK_LIGHT)
                ty0 += step
            }
        }
        // Hull.
        ui.round(c, x - bodyW, y - s * 0.36f + s * 0.03f, x + bodyW, y + s * 0.38f + s * 0.03f, s * 0.08f, dark)
        ui.round(c, x - bodyW, y - s * 0.36f, x + bodyW, y + s * 0.38f, s * 0.08f, color)
        if (kind == TankWorld.KIND_ARMOR) {
            // Armour plates and dots showing hits left.
            ui.rect(c, x - bodyW, y + s * 0.12f, x + bodyW, y + s * 0.18f, dark)
            ui.rect(c, x - bodyW, y - s * 0.24f, x + bodyW, y - s * 0.18f, dark)
        }
        // Barrel (it jerks back when firing) and turret.
        val kick = world.tKick[i] * s * 0.08f
        val barrelW = s * when (kind) {
            TankWorld.KIND_POWER -> 0.075f
            TankWorld.KIND_FAST -> 0.045f
            else -> 0.055f
        }
        val barrelEnd = y - s * (if (kind == TankWorld.KIND_ARMOR) 0.44f else 0.52f) + kick
        ui.round(c, x - barrelW, barrelEnd, x + barrelW, y, barrelW * 0.6f, dark)
        ui.rect(c, x - barrelW * 1.4f, barrelEnd, x + barrelW * 1.4f, barrelEnd + s * 0.06f, dark)
        val turret = s * when (kind) {
            TankWorld.KIND_POWER -> 0.2f
            TankWorld.KIND_FAST -> 0.14f
            else -> 0.17f
        }
        ui.circle(c, x, y + s * 0.04f, turret, dark)
        ui.ball(c, x, y + s * 0.02f, turret * 0.86f, color)
        if (i == 0 && world.level > 0) {
            // Stars on the turret for each upgrade.
            for (k in 0 until world.level) {
                val sx = x + (k - (world.level - 1) / 2f) * turret * 0.7f
                star(c, sx, y + s * 0.02f, turret * 0.36f, STAR_MARK, 0f)
            }
        }
        c.restore()
        if (i == 0 && world.shield > 0f) {
            // Shield: a ring of turning dashes.
            val r = s * 0.62f
            val a0 = time * 4f
            for (k in 0 until 8) {
                val a = a0 + k * 0.7854f
                ui.line(c, x + cos(a) * r, y + sin(a) * r, x + cos(a + 0.4f) * r, y + sin(a + 0.4f) * r, SHIELD, s * 0.05f)
            }
        }
    }

    private fun drawShells(c: Canvas) {
        val r = cell * 0.17f
        for (s in 0 until world.shellCount) {
            val x = mx(world.sx[s])
            val y = my(world.sy[s])
            val vertical = world.sdir[s] == TankWorld.UP || world.sdir[s] == TankWorld.DOWN
            val lx = if (vertical) r else r * 1.6f
            val ly = if (vertical) r * 1.6f else r
            ui.round(c, x - lx, y - ly, x + lx, y + ly, r, SHELL)
            ui.circle(c, x, y, r * 0.55f, WHITE)
        }
    }

    private fun drawBooms(c: Canvas) {
        for (b in 0 until world.boomCount) {
            val big = world.boomSize[b] == 2
            val life = if (big) 0.6f else 0.25f
            val t = (world.boomAge[b] / life).coerceIn(0f, 1f)
            val x = mx(world.boomX[b])
            val y = my(world.boomY[b])
            val r = cell * (if (big) 1.8f else 0.8f) * (0.4f + 0.6f * t)
            val a = ((1f - t) * 255).toInt()
            ui.circle(c, x, y, r, GameColors.withAlpha(BOOM_OUT, a))
            ui.circle(c, x, y, r * 0.65f, GameColors.withAlpha(BOOM_MID, a))
            ui.circle(c, x, y, r * 0.3f, GameColors.withAlpha(WHITE, a))
        }
    }

    /** The pad, the fire button and, between them, the enemy tanks still to come. */
    private fun drawControls(c: Canvas) {
        val pal = ui.pal
        // Pad: a disc with four arrows; the held way lights up.
        ui.circle(c, padX, padY + ui.dp(3f), padR, GameColors.shade(pal.surface, 0.8f))
        ui.circle(c, padX, padY, padR, pal.surface)
        ui.circle(c, padX, padY, padR * 0.34f, pal.surfaceAlt)
        for (d in 1..4) {
            val on = padDir == d
            val ax = TankWorld.DX[d].toFloat()
            val ay = TankWorld.DY[d].toFloat()
            val tipX = padX + ax * padR * 0.86f
            val tipY = padY + ay * padR * 0.86f
            val baseX = padX + ax * padR * 0.5f
            val baseY = padY + ay * padR * 0.5f
            val wx = -ay * padR * 0.24f
            val wy = ax * padR * 0.24f
            poly(c, if (on) pal.accent else pal.textDim, tipX, tipY, baseX + wx, baseY + wy, baseX - wx, baseY - wy)
        }
        // Fire button.
        val pressed = fireId >= 0
        val off = if (pressed) ui.dp(2f) else 0f
        ui.circle(c, fireX, fireY + ui.dp(4f), fireR, GameColors.shade(pal.bad, 0.6f))
        ui.circle(c, fireX, fireY + off, fireR, if (pressed) GameColors.shade(pal.bad, 0.85f) else pal.bad)
        ui.icon(c, Icons.CROSSHAIR, fireX, fireY + off, fireR * 0.9f, WHITE, 2.2f)
        // Reserve: one small tank mark per enemy still to come, in rows of five.
        val n = world.reserve
        if (n <= 0) return
        val areaL = padX + padR + ui.dp(12f)
        val areaR = fireX - fireR - ui.dp(12f)
        if (areaR - areaL < ui.dp(40f)) return
        val size = minOf((areaR - areaL) / 5f, (play.bottom - ctrlTop) / 4.4f, ui.dp(22f))
        val startX = (areaL + areaR) / 2f - size * 2.5f
        val startY = padY - size * 2f
        for (k in 0 until n) {
            val cx = startX + (k % 5 + 0.5f) * size
            val cy = startY + (k / 5 + 0.5f) * size
            val m = size * 0.32f
            ui.round(c, cx - m, cy - m * 0.7f, cx + m, cy + m, m * 0.3f, pal.textDim)
            ui.rect(c, cx - m * 0.18f, cy - m * 1.25f, cx + m * 0.18f, cy, pal.textDim)
        }
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val FLOOR = 0xFF0D0F14.toInt()
        const val MORTAR = 0xFF5E2E1E.toInt()
        const val BRICK = 0xFFB8562E.toInt()
        const val BRICK_LIGHT = 0xFFD9784B.toInt()
        const val STEEL = 0xFFA7B1BE.toInt()
        const val STEEL_DARK = 0xFF5D6673.toInt()
        const val STEEL_LIGHT = 0xFFE3E8EE.toInt()
        const val WATER = 0xFF1F5FC4.toInt()
        const val WATER_LIGHT = 0xFF7DB4FF.toInt()
        const val TREE = 0xFF4FB84F.toInt()
        const val TREE_DARK = 0xFF26782F.toInt()
        const val PLAYER = 0xFFF2C14E.toInt()
        const val BASIC = 0xFFC3CAD4.toInt()
        const val FAST = 0xFF8FD3FF.toInt()
        const val POWER = 0xFFE8916A.toInt()
        const val CARRIER = 0xFFFF4D5E.toInt()
        const val ICE = 0xFFB8E4FF.toInt()
        const val TRACK = 0xFF2A2D35.toInt()
        const val TRACK_LIGHT = 0xFF5A606C.toInt()
        const val STAR_MARK = 0xFFFFFFFF.toInt()
        const val SHIELD = 0xFF8FE3FF.toInt()
        const val SHELL = 0xFFFFE08A.toInt()
        const val SPAWN = 0xFF9FD6FF.toInt()
        const val BOOM_OUT = 0xFFFF7A3D.toInt()
        const val BOOM_MID = 0xFFFFD36B.toInt()
        const val DEBRIS = 0xFFFFB067.toInt()
        const val BASE_PLATE = 0xFF2C4F9E.toInt()
        const val BASE_SHADOW = 0xFF1A2F63.toInt()
        const val BASE_GOLD = 0xFFFFCF4A.toInt()
        const val PENNANT = 0xFFFF5C6C.toInt()
        const val RUBBLE = 0xFF6D7380.toInt()
        const val RUBBLE_DARK = 0xFF3A3F4A.toInt()
        const val BONUS_BG = 0xFF1E2A44.toInt()
        const val BONUS_FLASH = 0xFFFFE27A.toInt()

        /** Colour of an armoured tank by the hits it can still take. */
        val ARMOR = intArrayOf(0, 0xFFC3CAD4.toInt(), 0xFFF2A65A.toInt(), 0xFFE3D45E.toInt(), 0xFF6CCB7E.toInt())

        /** Canvas rotation for directions 0..4 (the tank is drawn facing up). */
        val ROTATION = floatArrayOf(0f, 90f, 180f, 270f, 0f)
        val BONUS_ICONS = arrayOf(Icons.SHIELD, Icons.CLOCK, Icons.SHOVEL, Icons.STAR, Icons.BOMB, Icons.HEART)
        val BONUS_NAMES = intArrayOf(
            R.string.tanks_bonus_helmet, R.string.tanks_bonus_clock, R.string.tanks_bonus_shovel,
            R.string.tanks_bonus_star, R.string.tanks_bonus_grenade, R.string.tanks_bonus_tank,
        )
    }
}
