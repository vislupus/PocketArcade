package com.vislupus.pocketarcade.games.towers

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Button
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Towers: pick a tower type in the bar, tap a free cell to build it; tap a tower to upgrade,
 * move or sell it. Every mission has a new road.
 *
 * Each tower type has its own silhouette, turret and kind of shot, so it is clear at a glance
 * what stands where and what it is doing.
 */
class TowersScreen : GameScreen(Games.TOWERS) {
    private val world = TowersWorld(Random(System.nanoTime()))
    private val path = Path()
    private var pending = true
    private var mission = 1
    private var cell = 0f
    private var gx = 0f
    private var gy = 0f
    private val bar = RectF()
    private var noteY = 0f
    private var speed = 1
    private var time = 0f

    private var armed = 0
    private var selected = -1
    private var hover = -1

    /** A tower waiting to be put down somewhere else (after the Move button), or -1. */
    private var moving = -1

    /** A moved tower slides to its new cell: where it came from and 1 -> 0. */
    private var slideFrom = -1
    private var slideTo = -1
    private var slide = 0f

    /** Red flash on the exit when an enemy gets through, 1 -> 0. */
    private var leak = 0f

    private val typeBtn = Array(TowersWorld.TYPES) { i ->
        Button { armed = i; selected = -1; moving = -1; syncBar() }.also { b ->
            b.content = { c, cy, fg -> drawTypeFace(c, b, cy, fg, i) }
        }
    }
    private val waveBtn = Button(icon = Icons.PLAY, label = "", style = Button.STYLE_ACCENT) {
        if (world.sendWave()) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            announceWave()
        }
    }
    private val upBtn = Button(icon = Icons.CIRCLE_ARROW_UP, label = "", style = Button.STYLE_ACCENT) {
        if (selected >= 0 && world.upgrade(selected)) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.ring(cx(selected), cy(selected), cell * 0.3f, cell * 0.9f, ui.pal.accent, cell * 0.1f, 0.45f)
            fx.burst(cx(selected), cy(selected), ui.pal.accent, 10, cell * 4f, cell * 0.06f)
        } else {
            ui.haptic(Host.HAPTIC_REJECT)
        }
        syncBar()
    }
    private val moveBtn = Button(icon = Icons.MOVE, label = "") {
        if (selected >= 0) {
            moving = if (moving == selected) -1 else selected
            if (moving >= 0) toast(texts.get(R.string.towers_move_tip))
        }
        syncBar()
    }
    private val sellBtn = Button(icon = Icons.COINS, label = "") {
        if (selected >= 0) {
            val x = cx(selected)
            val y = cy(selected)
            val value = world.sellValue(selected)
            val color = TOWER_COLORS[world.towerType[selected].coerceAtLeast(0)]
            if (world.sell(selected)) {
                fx.pop(x, y, cell * 0.36f, color, seconds = 0.3f)
                fx.text(x, y - cell * 0.3f, "+$value", GameColors.YELLOW, ui.sp(18f))
                selected = -1
                moving = -1
                ui.haptic(Host.HAPTIC_TICK)
            }
        }
        syncBar()
    }
    private val speedBtn = Button(icon = Icons.FAST_FORWARD) {
        speed = if (speed == 1) 2 else 1
        toast(texts.get(R.string.cells_speed) + " x" + speed)
    }
    override val extraButton: Button get() = speedBtn

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val mode: String get() = "d" + opt(diffOpt)

    private fun missionKey(): String = "mission_d" + opt(diffOpt)

    override fun onEnter() {
        super.onEnter()
        for (b in typeBtn) buttons.add(b)
        buttons.add(waveBtn)
        buttons.add(upBtn)
        buttons.add(moveBtn)
        buttons.add(sellBtn)
        syncBar()
    }

    override fun newGame() {
        mission = (store.getState(info.id, missionKey())?.toIntOrNull() ?: 1).coerceIn(1, 999)
        pending = true
        tryStart()
    }

    private fun barHeight(): Float = ui.dp(74f)
    private fun noteHeight(): Float = ui.sp(12f) * 2f

    /** The grid fills the screen, so the mission is generated once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        val c = AppConfig.Towers.COLS
        val size = play.width() / c
        world.setSize(c, floor((play.height() - barHeight() - noteHeight() - ui.dp(8f)) / size).toInt())
        world.startMission(mission, opt(diffOpt))
        selected = -1
        hover = -1
        moving = -1
        slide = 0f
        leak = 0f
        shownGold = -1
        layoutPlay()
        syncBar()
        toast(texts.get(R.string.towers_mission) + " " + mission)
    }

    /** Only the mission number is saved; a resumed game starts that mission on a new map. */
    override fun snapshot(): Kv = Kv().put("mission", mission).put("diff", opt(diffOpt))

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt)) return false
        newGame()
        return true
    }

    private var shownGold = -1
    private var shownLives = -1
    private var shownWave = -1

    private fun refreshStats() {
        if (world.gold == shownGold && world.lives == shownLives && world.wave == shownWave) return
        shownGold = world.gold
        shownLives = world.lives
        shownWave = world.wave
        setStats(
            texts.get(R.string.label_wave), world.wave.toString() + " / " + world.waves,
            texts.get(R.string.label_lives), world.lives.coerceAtLeast(0).toString(),
            texts.get(R.string.label_gold), world.gold.toString(),
        )
        syncBar()
    }

    override fun layoutPlay() {
        tryStart()
        val barH = barHeight()
        val noteH = noteHeight()
        val fieldH = play.height() - barH - noteH - ui.dp(8f)
        cell = floor(minOf(play.width() / world.cols, fieldH / world.rows))
        gx = play.left + (play.width() - cell * world.cols) / 2f
        gy = play.top + (fieldH - cell * world.rows) / 2f
        bar.set(play.left, play.bottom - barH, play.right, play.bottom)
        noteY = bar.top - noteH / 2f
        val gap = ui.dp(5f)
        val n = TowersWorld.TYPES + 1
        val bw = (bar.width() - gap * (n - 1)) / n
        for (i in 0 until TowersWorld.TYPES) typeBtn[i].r.set(bar.left + i * (bw + gap), bar.top + ui.dp(4f), bar.left + i * (bw + gap) + bw, bar.bottom - ui.dp(2f))
        waveBtn.r.set(bar.right - bw, bar.top + ui.dp(4f), bar.right, bar.bottom - ui.dp(2f))
        // Tower panel: info on the left, then upgrade, move and sell.
        val pw = bar.width() * 0.2f
        sellBtn.r.set(bar.right - pw, bar.top + ui.dp(4f), bar.right, bar.bottom - ui.dp(2f))
        moveBtn.r.set(bar.right - pw * 2 - gap, bar.top + ui.dp(4f), bar.right - pw - gap, bar.bottom - ui.dp(2f))
        upBtn.r.set(bar.right - pw * 3 - gap * 2, bar.top + ui.dp(4f), bar.right - pw * 2 - gap * 2, bar.bottom - ui.dp(2f))
    }

    private fun syncBar() {
        val tower = selected >= 0 && !pending && world.towerType[selected] >= 0
        for (i in 0 until TowersWorld.TYPES) {
            typeBtn[i].visible = !tower
            typeBtn[i].color = 0
        }
        waveBtn.visible = !tower
        upBtn.visible = tower
        moveBtn.visible = tower
        sellBtn.visible = tower
        if (pending) return
        waveBtn.enabled = !world.fighting && world.wave < world.waves
        waveBtn.label = if (world.countdown > 0f) world.countdown.toInt().toString() else ""
        if (tower) {
            val maxed = world.towerLevel[selected] >= AppConfig.Towers.MAX_LEVEL
            upBtn.label = if (maxed) texts.get(R.string.pirates_max) else world.upgradeCost(selected).toString()
            upBtn.enabled = !maxed && world.gold >= world.upgradeCost(selected)
            upBtn.style = if (upBtn.enabled) Button.STYLE_ACCENT else Button.STYLE_SURFACE
            sellBtn.label = "+" + world.sellValue(selected)
            moveBtn.color = if (moving == selected) ui.pal.accent else 0
        }
    }

    private fun announceWave() {
        val boss = world.wave % 5 == 0
        toast(texts.get(R.string.label_wave) + " " + world.wave + " / " + world.waves + (if (boss) "  -  " + texts.get(R.string.towers_boss) else ""))
        // The entrance flares up when a wave starts.
        val entry = world.road[0]
        fx.ring(cx(entry), cy(entry), cell * 0.2f, cell * 1.1f, if (boss) ui.pal.bad else ui.pal.accent, cell * 0.12f, 0.6f)
    }

    private var lastCountdown = -1
    private var lastWave = 0

    override fun updatePlay(dt: Float) {
        if (pending) return
        time += dt
        if (slide > 0f) slide = (slide - dt / SLIDE_SECONDS).coerceAtLeast(0f)
        if (leak > 0f) leak = (leak - dt * 2.5f).coerceAtLeast(0f)
        if (over) {
            // The battle keeps playing out behind the pause before the result card.
            world.step(dt)
            return
        }
        var ev = 0
        repeat(speed) { ev = ev or world.step(dt) }
        if (world.wave != lastWave) {
            // A wave that started by itself (the countdown ran out) is announced as well.
            if (world.wave > lastWave && world.fighting && ev and TowersWorld.EV_WAVE_DONE == 0 && lastWave != 0 || (lastWave == 0 && world.wave == 1 && false)) announceWave()
            lastWave = world.wave
        }
        if (ev and TowersWorld.EV_LEAK != 0) {
            ui.haptic(Host.HAPTIC_REJECT)
            leak = 1f
            val exit = world.road[world.road.size - 1]
            fx.text(cx(exit), cy(exit) - cell * 0.4f, "-1", ui.pal.bad, ui.sp(22f))
        }
        if (ev and TowersWorld.EV_WAVE_DONE != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            refreshStats()
            pulseStat(0)
            fx.text(gx + cell * world.cols / 2f, gy + cell * world.rows * 0.4f, "+" + (AppConfig.Towers.WAVE_BONUS + world.wave * 2), GameColors.YELLOW, ui.sp(28f), 1.2f)
        }
        refreshStats()
        val cd = world.countdown.toInt()
        if (cd != lastCountdown || ev != 0) {
            lastCountdown = cd
            syncBar()
        }
        if (ev and TowersWorld.EV_LOST != 0) {
            finish(
                texts.get(R.string.result_defeat),
                texts.get(R.string.towers_mission) + ": " + mission + "\n" + texts.get(R.string.label_wave) + ": " + world.wave + " / " + world.waves,
                -1, texts.get(R.string.action_retry), Icons.ROTATE_CCW,
            ) {
                pending = true
                tryStart()
            }
        } else if (ev and TowersWorld.EV_MISSION_DONE != 0) {
            val done = mission
            headline(done.toLong())
            store.putState(info.id, missionKey(), (done + 1).toString())
            // Victory: every tower fires a salute.
            for (i in world.towerType.indices) if (world.towerType[i] >= 0) {
                fx.burst(cx(i), cy(i) - cell * 0.3f, TOWER_COLORS[world.towerType[i]], 8, cell * 5f, cell * 0.07f, cell * 8f, 0.9f)
            }
            finish(
                texts.get(R.string.towers_mission_done),
                texts.get(R.string.towers_mission) + ": " + done + "\n" + texts.get(R.string.label_lives) + ": " + world.lives,
                done.toLong(), texts.get(R.string.towers_next_mission), delay = 1.3f,
            ) {
                mission = done + 1
                pending = true
                tryStart()
            }
        }
    }

    private fun cellAt(x: Float, y: Float): Int {
        val c = floor((x - gx) / cell).toInt()
        val r = floor((y - gy) / cell).toInt()
        return if (c in 0 until world.cols && r in 0 until world.rows) r * world.cols + c else -1
    }

    override fun playDown(x: Float, y: Float) {
        if (pending) return
        hover = cellAt(x, y)
    }

    override fun playMove(x: Float, y: Float) {
        if (pending) return
        hover = cellAt(x, y)
    }

    override fun playUp(x: Float, y: Float) {
        if (pending) return
        val at = cellAt(x, y)
        hover = -1
        if (moving >= 0) {
            // Move mode: a tap on a free cell puts the tower there, anything else cancels.
            val from = moving
            moving = -1
            if (at >= 0 && world.move(from, at)) {
                slideFrom = from
                slideTo = at
                slide = if (motion) 1f else 0f
                selected = at
                ui.haptic(Host.HAPTIC_CONFIRM)
            } else if (at >= 0 && world.towerType[at] >= 0 && at != from) {
                selected = at
            } else if (at >= 0 && at != from) {
                ui.haptic(Host.HAPTIC_REJECT)
            }
            syncBar()
            return
        }
        if (at < 0) {
            selected = -1
        } else if (world.towerType[at] >= 0) {
            selected = if (selected == at) -1 else at
            ui.haptic(Host.HAPTIC_TICK)
        } else if (selected >= 0) {
            selected = -1
        } else if (world.canBuild(at)) {
            if (world.build(at, armed)) {
                ui.haptic(Host.HAPTIC_CONFIRM)
                fx.ring(cx(at), cy(at), cell * 0.2f, cell * 0.75f, TOWER_COLORS[armed], cell * 0.1f, 0.4f)
            } else {
                ui.haptic(Host.HAPTIC_REJECT)
                toast(texts.get(R.string.towers_no_gold))
            }
        }
        syncBar()
    }

    private fun cx(cellIndex: Int): Float = gx + (cellIndex % world.cols + 0.5f) * cell
    private fun cy(cellIndex: Int): Float = gy + (cellIndex / world.cols + 0.5f) * cell

    /** Regular polygon with [n] corners; n = 0 draws a circle. Drawn with a darker base for depth. */
    private fun shape(c: Canvas, n: Int, x: Float, y: Float, r: Float, color: Int, angle: Float) {
        val dark = GameColors.shade(color, 0.66f)
        if (n == 0) {
            ui.ball(c, x, y, r * 0.9f, color)
            return
        }
        for (pass in 0 until 2) {
            path.reset()
            val oy = if (pass == 0) r * 0.14f else 0f
            for (i in 0 until n) {
                val a = angle + 6.2832f * i / n
                val px = x + cos(a) * r
                val py = y + oy + sin(a) * r
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            ui.fill.color = if (pass == 0) dark else color
            c.drawPath(path, ui.fill)
        }
        ui.circle(c, x - r * 0.22f, y - r * 0.3f, r * 0.13f, GameColors.withAlpha(WHITE, (color ushr 24) * 110 / 255))
    }

    /**
     * One tower, drawn around (x, y) with [u] = cell size. [angle] is where it aims, [kick] its
     * recoil 1 -> 0, [alpha] below 255 for previews.
     */
    private fun drawTower(c: Canvas, type: Int, x: Float, y: Float, u: Float, angle: Float, kick: Float, alpha: Int) {
        val color = GameColors.withAlpha(TOWER_COLORS[type], alpha)
        val dark = GameColors.withAlpha(GameColors.shade(TOWER_COLORS[type], 0.55f), alpha)
        val metal = GameColors.withAlpha(METAL, alpha)
        val ca = cos(angle)
        val sa = sin(angle)
        when (type) {
            TowersWorld.GUN -> {
                // Square body, two short barrels that jump back when it fires.
                shape(c, 4, x, y, u * 0.27f, color, 0.7854f)
                val back = kick * u * 0.06f
                for (side in -1..1 step 2) {
                    val ox = -sa * u * 0.07f * side
                    val oy = ca * u * 0.07f * side
                    ui.line(c, x + ox + ca * (u * 0.05f - back), y + oy + sa * (u * 0.05f - back), x + ox + ca * (u * 0.36f - back), y + oy + sa * (u * 0.36f - back), metal, u * 0.085f)
                }
                ui.circle(c, x, y, u * 0.12f, dark)
                if (kick > 0.55f) ui.circle(c, x + ca * u * 0.42f, y + sa * u * 0.42f, u * 0.09f * kick, GameColors.withAlpha(FLASH, alpha))
            }
            TowersWorld.SNIPER -> {
                // A long thin barrel on a triangle that points at the target.
                val back = kick * u * 0.09f
                ui.line(c, x + ca * (u * 0.1f - back), y + sa * (u * 0.1f - back), x + ca * (u * 0.5f - back), y + sa * (u * 0.5f - back), metal, u * 0.07f)
                shape(c, 3, x - ca * back * 0.5f, y - sa * back * 0.5f, u * 0.27f, color, angle)
                ui.circle(c, x, y, u * 0.08f, dark)
                ui.circle(c, x + ca * (u * 0.5f - back), y + sa * (u * 0.5f - back), u * 0.045f, GameColors.withAlpha(FLASH, alpha))
            }
            TowersWorld.PULSE -> {
                // A round emitter with a coil that lights up when it fires.
                ui.ball(c, x, y, u * 0.27f, color)
                ui.ring(c, x, y, u * 0.16f, GameColors.withAlpha(GameColors.mix(TOWER_COLORS[type], WHITE, 0.3f + 0.7f * kick), alpha), u * 0.05f)
                ui.circle(c, x, y, u * 0.06f, GameColors.withAlpha(WHITE, alpha))
                for (k in 0 until 4) {
                    val a = 0.7854f + 1.5708f * k
                    ui.circle(c, x + cos(a) * u * 0.33f, y + sin(a) * u * 0.33f, u * 0.045f, metal)
                }
            }
            TowersWorld.FROST -> {
                // A hexagon with a slowly turning ice crystal.
                shape(c, 6, x, y, u * 0.28f, color, 0.5236f)
                val spin = time * 0.6f
                for (k in 0 until 3) {
                    val a = spin + 1.0472f * k
                    ui.line(c, x - cos(a) * u * 0.17f, y - sin(a) * u * 0.17f, x + cos(a) * u * 0.17f, y + sin(a) * u * 0.17f, GameColors.withAlpha(WHITE, alpha), u * 0.04f)
                }
                ui.circle(c, x, y, u * (0.05f + 0.05f * kick), GameColors.withAlpha(ICE, alpha))
            }
            else -> {
                // A launcher box that turns toward the target, with two rockets in their tubes.
                val nx = -sa
                val ny = ca
                path.reset()
                path.moveTo(x - ca * u * 0.24f + nx * u * 0.2f, y - sa * u * 0.24f + ny * u * 0.2f)
                path.lineTo(x + ca * u * 0.22f + nx * u * 0.2f, y + sa * u * 0.22f + ny * u * 0.2f)
                path.lineTo(x + ca * u * 0.22f - nx * u * 0.2f, y + sa * u * 0.22f - ny * u * 0.2f)
                path.lineTo(x - ca * u * 0.24f - nx * u * 0.2f, y - sa * u * 0.24f - ny * u * 0.2f)
                path.close()
                c.save()
                c.translate(0f, u * 0.04f)
                ui.fill.color = dark
                c.drawPath(path, ui.fill)
                c.restore()
                ui.fill.color = color
                c.drawPath(path, ui.fill)
                for (side in -1..1 step 2) {
                    val bx = x + nx * u * 0.1f * side
                    val by = y + ny * u * 0.1f * side
                    ui.line(c, bx - ca * u * 0.14f, by - sa * u * 0.14f, bx + ca * u * 0.2f, by + sa * u * 0.2f, dark, u * 0.11f)
                    // The tube that just fired stays empty for a moment.
                    if (kick < 0.4f || side < 0) rocket(c, bx + ca * u * 0.12f, by + sa * u * 0.12f, u * 0.75f, angle, false, alpha)
                }
            }
        }
    }

    /** A small rocket: grey body, red nose, and a flame when it is flying. */
    private fun rocket(c: Canvas, x: Float, y: Float, u: Float, angle: Float, flying: Boolean, alpha: Int = 255) {
        val ca = cos(angle)
        val sa = sin(angle)
        if (flying) {
            val f = 0.75f + 0.25f * sin(time * 50f)
            ui.circle(c, x - ca * u * 0.2f, y - sa * u * 0.2f, u * 0.09f * f, FLAME)
            ui.circle(c, x - ca * u * 0.15f, y - sa * u * 0.15f, u * 0.05f, FLASH)
        }
        ui.line(c, x - ca * u * 0.12f, y - sa * u * 0.12f, x + ca * u * 0.08f, y + sa * u * 0.08f, GameColors.withAlpha(ROCKET_BODY, alpha), u * 0.1f)
        ui.circle(c, x + ca * u * 0.12f, y + sa * u * 0.12f, u * 0.055f, GameColors.withAlpha(GameColors.RED, alpha))
    }

    private fun drawTypeFace(c: Canvas, b: Button, cy: Float, fg: Int, type: Int) {
        val pal = ui.pal
        val on = armed == type
        if (on) ui.roundStroke(c, b.r.left + ui.dp(1.5f), b.r.top + ui.dp(1.5f), b.r.right - ui.dp(1.5f), b.r.bottom - ui.dp(5.5f), ui.dp(13f), pal.accent, ui.dp(3f))
        val afford = !pending && world.gold >= world.cost(type)
        drawTower(c, type, b.r.centerX(), cy - ui.dp(9f), minOf(ui.dp(40f), b.r.width() * 0.78f), -0.7854f, 0f, if (afford) 255 else 110)
        ui.text(c, world.cost(type).toString(), b.r.centerX(), cy + ui.dp(18f), ui.sp(13f), if (afford) fg else pal.textDim, Paint.Align.CENTER, true)
    }

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val pal = ui.pal
        val gw = cell * world.cols
        val gh = cell * world.rows
        ui.round(c, gx - ui.dp(3f), gy - ui.dp(3f), gx + gw + ui.dp(3f), gy + gh + ui.dp(3f), ui.dp(10f), pal.surface)
        // Road.
        val roadColor = GameColors.mix(pal.surfaceAlt, GameColors.SAND, if (pal.dark) 0.28f else 0.55f)
        for (k in world.road.indices) {
            val rc = world.road[k]
            ui.rect(c, cx(rc) - cell / 2f, cy(rc) - cell / 2f, cx(rc) + cell / 2f + 0.5f, cy(rc) + cell / 2f + 0.5f, roadColor)
        }
        val mark = GameColors.shade(roadColor, if (pal.dark) 1.25f else 0.85f)
        for (k in 1 until world.road.size) {
            ui.line(c, cx(world.road[k - 1]), cy(world.road[k - 1]), cx(world.road[k]), cy(world.road[k]), mark, cell * 0.06f)
        }
        // Entrance and exit arrows; the exit flashes red when an enemy gets through.
        val entry = world.road[0]
        val exit = world.road[world.road.size - 1]
        arrow(c, cx(entry), cy(entry) - cell * 0.12f, cell * 0.2f, pal.accent)
        if (leak > 0f) ui.rect(c, cx(exit) - cell / 2f, cy(exit) - cell / 2f, cx(exit) + cell / 2f, cy(exit) + cell / 2f, GameColors.withAlpha(pal.bad, (leak * 170).toInt()))
        arrow(c, cx(exit), cy(exit) + cell * 0.12f, cell * 0.2f, pal.bad)
        c.save()
        c.clipRect(gx - ui.dp(3f), gy - ui.dp(3f), gx + gw + ui.dp(3f), gy + gh + ui.dp(3f))
        // Scorch marks of explosions stay on the ground for a while.
        for (f in 0 until world.fxCount) {
            if (world.fxKind[f] != TowersWorld.FX_SCORCH) continue
            val t = world.fxT[f] / world.fxLife[f]
            ui.circle(c, gx + world.fxX[f] * cell, gy + world.fxY[f] * cell, world.fxA[f] * cell * 0.62f, GameColors.withAlpha(SCORCH, ((1f - t) * 90).toInt()))
        }
        // Free cells: a faint dot each; in move mode they light up as landing spots.
        val dot = GameColors.withAlpha(pal.outline, 150)
        for (i in world.towerType.indices) {
            if (world.onRoad[i] || world.towerType[i] >= 0) continue
            if (moving >= 0) {
                ui.circle(c, cx(i), cy(i), cell * (0.09f + 0.02f * sin(time * 5f)), GameColors.withAlpha(pal.accent, 170))
            } else {
                ui.circle(c, cx(i), cy(i), cell * 0.045f, dot)
            }
        }
        // Range of the selected tower, or of the armed type under the finger.
        if (selected >= 0 && world.towerType[selected] >= 0) {
            val t = world.towerType[selected]
            val at = if (moving == selected && hover >= 0 && world.canBuild(hover)) hover else selected
            val r = world.range(t, world.towerLevel[selected]) * cell
            ui.circle(c, cx(at), cy(at), r, GameColors.withAlpha(TOWER_COLORS[t], 30))
            ui.ring(c, cx(at), cy(at), r, GameColors.withAlpha(TOWER_COLORS[t], 190), ui.dp(1.5f))
            if (at != selected) drawTower(c, t, cx(at), cy(at), cell, world.towerAngle[selected], 0f, 140)
        } else if (hover >= 0 && world.canBuild(hover)) {
            val r = world.range(armed, 1) * cell
            ui.circle(c, cx(hover), cy(hover), r, GameColors.withAlpha(TOWER_COLORS[armed], 34))
            ui.ring(c, cx(hover), cy(hover), r, GameColors.withAlpha(TOWER_COLORS[armed], 190), ui.dp(1.5f))
            drawTower(c, armed, cx(hover), cy(hover), cell, -1.5708f, 0f, 150)
        }
        c.restore()
        // Towers on their base plates.
        for (i in world.towerType.indices) {
            val t = world.towerType[i]
            if (t < 0) continue
            var x = cx(i)
            var y = cy(i)
            if (i == slideTo && slide > 0f && slideFrom >= 0) {
                val e = Ease.inOut(slide)
                x += (cx(slideFrom) - x) * e
                y += (cy(slideFrom) - y) * e
            }
            val lv = world.towerLevel[i]
            val g = cell * 0.08f
            val busy = world.towerBusy[i]
            // A new tower rises out of its plate; a moved one is dim until it is set up.
            val rising = busy > 0f && busy <= AppConfig.Towers.BUILD_SECONDS
            val k = if (rising) Ease.outBack(1f - busy / AppConfig.Towers.BUILD_SECONDS) else 1f
            ui.chunky(c, x - cell / 2f + g, y - cell / 2f + g, x + cell / 2f - g, y + cell / 2f - g, cell * 0.2f, pal.surfaceAlt, cell * 0.08f)
            if (lv >= 3) ui.roundStroke(c, x - cell / 2f + g, y - cell / 2f + g, x + cell / 2f - g, y + cell / 2f - g - cell * 0.08f, cell * 0.2f, GameColors.withAlpha(pal.accent, if (lv >= 4) 255 else 130), cell * 0.035f)
            if (i == selected) ui.roundStroke(c, x - cell / 2f + g, y - cell / 2f + g, x + cell / 2f - g, y + cell / 2f - g - cell * 0.08f, cell * 0.2f, pal.text, cell * 0.045f)
            drawTower(c, t, x, y - cell * 0.05f, cell * k * (1f + 0.04f * (lv - 1)), world.towerAngle[i], world.towerKick[i], if (busy > 0f && !rising) 120 else 255)
            if (busy > 0f && !rising) {
                // Setting up after a move: a ring that closes.
                val f = busy / AppConfig.Towers.MOVE_SECONDS
                ui.ring(c, x, y - cell * 0.05f, cell * 0.36f * (0.4f + 0.6f * f), pal.accent, cell * 0.04f)
            }
            for (p in 0 until lv) {
                ui.circle(c, x + (p - (lv - 1) / 2f) * cell * 0.13f, y + cell * 0.31f, cell * 0.04f, pal.accent)
            }
        }
        c.save()
        c.clipRect(gx - ui.dp(3f), gy - ui.dp(3f), gx + gw + ui.dp(3f), gy + gh + ui.dp(3f))
        drawEnemies(c)
        drawShots(c)
        drawEffects(c)
        c.restore()
        ui.text(c, texts.get(R.string.towers_mission) + " " + mission, gx + ui.dp(8f), gy + ui.dp(13f), ui.sp(12f), pal.textDim, Paint.Align.LEFT, true)
        // One line above the bar says what the chosen tower does.
        val tower = selected >= 0 && world.towerType[selected] >= 0
        val shownType = if (tower) world.towerType[selected] else armed
        val note = if (moving >= 0) texts.get(R.string.towers_move_tip) else texts.get(TOWER_NAMES[shownType]) + ": " + texts.get(TOWER_NOTES[shownType])
        ui.circle(c, bar.left + ui.dp(8f), noteY, ui.dp(4.5f), TOWER_COLORS[shownType])
        ui.text(c, note, bar.left + ui.dp(18f), noteY, ui.sp(12f), pal.text, Paint.Align.LEFT, false, bar.width() - ui.dp(22f))
        // Tower panel text (the buttons draw themselves).
        if (tower) {
            val t = world.towerType[selected]
            val lv = world.towerLevel[selected]
            ui.round(c, bar.left, bar.top + ui.dp(4f), upBtn.r.left - ui.dp(5f), bar.bottom - ui.dp(2f), ui.dp(14f), pal.surface)
            val boxW = upBtn.r.left - ui.dp(5f) - bar.left
            drawTower(c, t, bar.left + boxW / 2f, bar.top + ui.dp(27f), ui.dp(38f), -0.7854f, 0f, 255)
            ui.text(c, texts.get(TOWER_NAMES[t]), bar.left + boxW / 2f, bar.bottom - ui.dp(27f), ui.sp(12f), pal.text, Paint.Align.CENTER, true, boxW - ui.dp(8f))
            ui.text(c, texts.get(R.string.label_level) + " " + lv + " / " + AppConfig.Towers.MAX_LEVEL, bar.left + boxW / 2f, bar.bottom - ui.dp(13f), ui.sp(10.5f), pal.textDim, Paint.Align.CENTER, false, boxW - ui.dp(8f))
        }
        speedBtn.color = if (speed == 2) pal.accent else 0
    }

    private fun arrow(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        path.reset()
        path.moveTo(x - r, y - r * 0.5f)
        path.lineTo(x, y + r * 0.5f)
        path.lineTo(x + r, y - r * 0.5f)
        ui.stroke.color = GameColors.withAlpha(color, 200)
        ui.stroke.strokeWidth = r * 0.34f
        c.drawPath(path, ui.stroke)
    }

    private fun drawEnemies(c: Canvas) {
        val pal = ui.pal
        for (e in 0 until world.enemyCount) {
            val x = gx + world.eX[e] * cell
            val y = gy + world.eY[e] * cell
            val t = world.eType[e]
            val r = cell * ENEMY_SIZE[t]
            val frozen = world.eSlow[e] > 0f
            // A slowed enemy turns icy blue and carries a rim of frost.
            var color = ENEMY_COLORS[t]
            if (frozen) color = GameColors.mix(color, ICE, 0.62f)
            if (world.eFlash[e] > 0f) color = GameColors.mix(color, WHITE, 0.75f)
            val wobble = if (frozen) 0f else sin(time * 9f + e) * 0.12f
            shape(c, ENEMY_SIDES[t], x, y, r, color, (if (t == 1) 1.5708f else if (t == 2) 0.7854f else 0f) + wobble)
            if (frozen) {
                ui.ring(c, x, y, r * 1.12f, GameColors.withAlpha(WHITE, 200), cell * 0.03f)
                for (k in 0 until 3) {
                    val a = 2.0944f * k + e
                    ui.circle(c, x + cos(a) * r * 1.12f, y + sin(a) * r * 1.12f, cell * 0.035f, WHITE)
                }
            }
            val frac = world.eHp[e] / world.eMaxHp[e]
            if (frac < 0.999f) {
                val bw = r * 1.9f
                ui.rect(c, x - bw / 2f, y - r - cell * 0.14f, x + bw / 2f, y - r - cell * 0.08f, BAR_BG)
                ui.rect(c, x - bw / 2f, y - r - cell * 0.14f, x - bw / 2f + bw * frac.coerceIn(0f, 1f), y - r - cell * 0.08f, pal.good)
            }
        }
    }

    private fun drawShots(c: Canvas) {
        for (s in 0 until world.shotCount) {
            val x = gx + world.sX[s] * cell
            val y = gy + world.sY[s] * cell
            val a = world.sAngle[s]
            when (world.sKind[s]) {
                TowersWorld.ROCKET -> rocket(c, x, y, cell * 1.15f, a, true)
                TowersWorld.FROST -> {
                    // An ice shard: a pale diamond with a short tail.
                    ui.line(c, x - cos(a) * cell * 0.22f, y - sin(a) * cell * 0.22f, x, y, GameColors.withAlpha(ICE, 120), cell * 0.07f)
                    shape(c, 4, x, y, cell * 0.09f, ICE, a)
                }
                else -> ui.line(c, x - cos(a) * cell * 0.2f, y - sin(a) * cell * 0.2f, x, y, FLASH, cell * 0.06f)
            }
        }
    }

    private fun drawEffects(c: Canvas) {
        for (f in 0 until world.fxCount) {
            val t = (world.fxT[f] / world.fxLife[f]).coerceIn(0f, 1f)
            val x = gx + world.fxX[f] * cell
            val y = gy + world.fxY[f] * cell
            when (world.fxKind[f]) {
                TowersWorld.FX_BEAM -> {
                    // The sniper's shot: a bright line that thins out.
                    val x2 = gx + world.fxA[f] * cell
                    val y2 = gy + world.fxB[f] * cell
                    ui.line(c, x, y, x2, y2, GameColors.withAlpha(GameColors.ORANGE, ((1f - t) * 170).toInt()), cell * 0.14f * (1f - t))
                    ui.line(c, x, y, x2, y2, GameColors.withAlpha(WHITE, ((1f - t) * 255).toInt()), cell * 0.045f * (1f - t * 0.5f))
                }
                TowersWorld.FX_PULSE -> {
                    val r = world.fxA[f] * cell * (0.25f + 0.75f * Ease.outCubic(t))
                    ui.circle(c, x, y, r, GameColors.withAlpha(GameColors.RED, ((1f - t) * 60).toInt()))
                    ui.ring(c, x, y, r, GameColors.withAlpha(GameColors.RED, ((1f - t) * 255).toInt()), cell * 0.09f * (1f - t * 0.6f))
                }
                TowersWorld.FX_FROST -> {
                    val r = world.fxA[f] * cell * (0.4f + 0.6f * Ease.outCubic(t))
                    ui.circle(c, x, y, r, GameColors.withAlpha(ICE, ((1f - t) * 110).toInt()))
                    ui.ring(c, x, y, r, GameColors.withAlpha(WHITE, ((1f - t) * 220).toInt()), cell * 0.04f)
                    for (k in 0 until 6) {
                        val a = 1.0472f * k + f
                        ui.circle(c, x + cos(a) * r * 0.7f, y + sin(a) * r * 0.7f, cell * 0.04f * (1f - t), WHITE)
                    }
                }
                TowersWorld.FX_BLAST -> {
                    // Explosion: white flash, a fireball that swells and fades, a shock ring and debris.
                    val r = world.fxA[f] * cell
                    val e = Ease.outCubic(t)
                    ui.circle(c, x, y, r * (0.35f + 0.65f * e), GameColors.withAlpha(FLAME, ((1f - t) * 200).toInt()))
                    ui.circle(c, x, y, r * (0.2f + 0.45f * e), GameColors.withAlpha(FLASH, ((1f - t) * 230).toInt()))
                    if (t < 0.25f) ui.circle(c, x, y, r * 0.5f, GameColors.withAlpha(WHITE, ((1f - t * 4f) * 255).toInt()))
                    ui.ring(c, x, y, r * (0.4f + 0.7f * e), GameColors.withAlpha(WHITE, ((1f - t) * 200).toInt()), cell * 0.06f * (1f - t))
                    for (k in 0 until 8) {
                        val a = 0.7854f * k + f * 1.3f
                        val d = r * (0.3f + 1.0f * e)
                        ui.circle(c, x + cos(a) * d, y + sin(a) * d, cell * 0.05f * (1f - t), FLAME)
                    }
                }
                TowersWorld.FX_SMOKE -> ui.circle(c, x, y, cell * (0.05f + 0.1f * t), GameColors.withAlpha(SMOKE, ((1f - t) * 150).toInt()))
                TowersWorld.FX_HIT -> {
                    val big = world.fxA[f] > 0.5f
                    ui.ring(c, x, y, cell * (if (big) 0.12f + 0.3f * t else 0.06f + 0.14f * t), GameColors.withAlpha(if (big) GameColors.ORANGE else FLASH, ((1f - t) * 255).toInt()), cell * (if (big) 0.07f else 0.04f))
                }
                TowersWorld.FX_POP -> {
                    // A destroyed enemy bursts into pieces of its color.
                    val type = world.fxA[f].toInt().coerceIn(0, 3)
                    val r = cell * ENEMY_SIZE[type]
                    val e = Ease.outCubic(t)
                    for (k in 0 until 6) {
                        val a = 1.0472f * k + f
                        ui.circle(c, x + cos(a) * r * (0.5f + 2.2f * e), y + sin(a) * r * (0.5f + 2.2f * e), r * 0.32f * (1f - t), GameColors.withAlpha(ENEMY_COLORS[type], ((1f - t) * 255).toInt()))
                    }
                    ui.ring(c, x, y, r * (0.8f + 1.4f * e), GameColors.withAlpha(WHITE, ((1f - t) * 160).toInt()), cell * 0.03f)
                    // Only a boss shows its gold; ordinary kills would make the field flicker with numbers.
                    if (type == 3) ui.text(c, "+" + world.fxB[f].toInt(), x, y - r - cell * 0.5f * e, cell * 0.3f, GameColors.withAlpha(GameColors.YELLOW, ((1f - t * t) * 255).toInt()), Paint.Align.CENTER, true)
                }
            }
        }
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BAR_BG = 0xAA101826.toInt()
        const val METAL = 0xFFC9D3E3.toInt()
        const val FLASH = 0xFFFFF0A8.toInt()
        const val FLAME = 0xFFFF9A3C.toInt()
        const val ICE = 0xFF9FE3FF.toInt()
        const val SMOKE = 0xFFB9C2D0.toInt()
        const val SCORCH = 0xFF05080F.toInt()
        const val ROCKET_BODY = 0xFFE9EDF5.toInt()
        const val SLIDE_SECONDS = 0.3f
        val TOWER_COLORS = intArrayOf(GameColors.BLUE, GameColors.ORANGE, GameColors.RED, GameColors.TEAL, GameColors.PURPLE)
        val TOWER_NAMES = intArrayOf(R.string.towers_gun, R.string.towers_sniper, R.string.towers_pulse, R.string.towers_frost, R.string.towers_rocket)
        val TOWER_NOTES = intArrayOf(R.string.towers_gun_note, R.string.towers_sniper_note, R.string.towers_pulse_note, R.string.towers_frost_note, R.string.towers_rocket_note)
        val ENEMY_SIDES = intArrayOf(0, 3, 4, 6)
        val ENEMY_SIZE = floatArrayOf(0.2f, 0.2f, 0.24f, 0.36f)
        val ENEMY_COLORS = intArrayOf(GameColors.PINK, GameColors.YELLOW, GameColors.PURPLE, GameColors.GREEN)
    }
}
