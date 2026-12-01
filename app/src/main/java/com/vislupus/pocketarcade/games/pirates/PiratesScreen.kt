package com.vislupus.pocketarcade.games.pirates

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Button
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Island Fleet: tap one of your ships, then tap the sea to sail there or an enemy to attack it.
 * Between waves the harbor panel sells upgrades, split into "your ships" and "island and fort".
 */
class PiratesScreen : GameScreen(Games.PIRATES) {
    private val world = PiratesWorld(Random(System.nanoTime()))
    private val path = Path()
    private var scale = 1f
    private var ox = 0f
    private var oy = 0f
    private var selected = -1
    private var downX = 0f
    private var downY = 0f
    private var downShip = -1
    private var dragging = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var inShop = true
    private var shopK = 1f
    private var shopDelay = 0f
    private var shownLeft = -1
    private var leftText = ""
    private var sized = false

    // Harbor rows: six upgrades plus the fort repair.
    private val rows = Array(ROWS) { RectF() }
    private val buy = Array(ROWS) { i -> Button(icon = Icons.COINS, label = "") { purchase(i) } }
    private val startBtn = Button(icon = Icons.SWORDS, label = "", style = Button.STYLE_ACCENT) { startWave() }
    private val panel = RectF()
    private var headerH = 0f
    private var sectionH = 0f

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val mode: String get() = "d" + opt(diffOpt)

    override fun onEnter() {
        super.onEnter()
        for (b in buy) buttons.add(b)
        buttons.add(startBtn)
    }

    override fun newGame() {
        world.reset(opt(diffOpt))
        selected = -1
        sized = false
        openShop()
    }

    override fun snapshot(): Kv = Kv().put("wave", world.wave).put("gold", world.gold).put("kills", world.kills)
        .put("up", world.upgrades).put("fort", world.fortHp).put("diff", world.difficulty)

    override fun restore(kv: Kv): Boolean {
        val up = kv.ints("up") ?: return false
        if (up.size != PiratesWorld.UPGRADE_COUNT || up.any { it !in 0..9 } || kv.int("diff", -1) != opt(diffOpt)) return false
        world.reset(opt(diffOpt))
        world.wave = kv.int("wave", 1).coerceAtLeast(1)
        world.gold = kv.int("gold").coerceAtLeast(0)
        world.kills = kv.int("kills").coerceAtLeast(0)
        up.copyInto(world.upgrades)
        world.recomputeFort()
        world.fortHp = kv.float("fort", world.fortMaxHp).coerceIn(1f, world.fortMaxHp)
        sized = false
        openShop()
        return true
    }

    private var shownWave = -1
    private var shownGold = -1
    private var shownFort = -1
    private var shownFortMax = -1

    /** Called every frame; rebuilds the stat texts only when a number actually changed. */
    private fun refreshStats() {
        val fort = world.fortHp.toInt().coerceAtLeast(0)
        val fortMax = world.fortMaxHp.toInt()
        if (world.wave == shownWave && world.gold == shownGold && fort == shownFort && fortMax == shownFortMax) return
        shownWave = world.wave
        shownGold = world.gold
        shownFort = fort
        shownFortMax = fortMax
        setStats(
            texts.get(R.string.label_wave), world.wave.toString(),
            texts.get(R.string.label_gold), world.gold.toString(),
            texts.get(R.string.pirates_fort), "$fort / $fortMax",
        )
    }

    // ---- Harbor --------------------------------------------------------------------------

    private fun openShop() {
        inShop = true
        shopDelay = 0f
        selected = -1
        fitSea()
        world.prepare()
        refreshShop()
        refreshStats()
    }

    /** The sea takes the shape of the screen. Only done between waves, when nothing is at sea. */
    private fun fitSea() {
        if (play.width() <= 0f) return
        world.setAspect(play.height() / play.width())
        sized = true
        scale = minOf(play.width() / world.width, play.height() / world.height)
        ox = play.left + (play.width() - world.width * scale) / 2f
        oy = play.top + (play.height() - world.height * scale) / 2f
    }

    private fun refreshShop() {
        for (i in 0 until ROWS) {
            val b = buy[i]
            b.visible = inShop
            if (i < PiratesWorld.UPGRADE_COUNT) {
                val maxed = world.upgrades[i] >= AppConfig.Pirates.MAX_UPGRADE_LEVEL
                b.label = if (maxed) texts.get(R.string.pirates_max) else world.upgradeCost(i).toString()
                b.icon = if (maxed) null else Icons.COINS
                b.enabled = world.canUpgrade(i)
            } else {
                b.label = world.repairCost().toString()
                b.enabled = world.gold >= world.repairCost() && world.fortHp < world.fortMaxHp
            }
            b.style = if (b.enabled) Button.STYLE_ACCENT else Button.STYLE_SURFACE
        }
        startBtn.visible = inShop
        startBtn.label = texts.format(R.string.pirates_start_wave, world.wave)
    }

    private fun purchase(i: Int) {
        val ok = if (i < PiratesWorld.UPGRADE_COUNT) world.buy(i) else world.repair()
        if (ok) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            // The bought row answers with a ring and a few coins.
            val r = buy[i].r
            fx.ring(r.centerX(), r.centerY(), r.height() * 0.4f, r.height() * 1.3f, GameColors.YELLOW, ui.dp(3f), 0.4f)
            fx.burst(r.centerX(), r.centerY(), GameColors.YELLOW, 8, ui.dp(160f), ui.dp(3f), ui.dp(500f), 0.6f)
            refreshStats()
        }
        refreshShop()
    }

    private fun startWave() {
        fitSea()
        inShop = false
        refreshShop()
        world.startWave()
        selected = -1
        toast(texts.get(R.string.label_wave) + " " + world.wave)
    }

    override fun layoutPlay() {
        if (!sized || inShop) fitSea() else {
            scale = minOf(play.width() / world.width, play.height() / world.height)
            ox = play.left + (play.width() - world.width * scale) / 2f
            oy = play.top + (play.height() - world.height * scale) / 2f
        }
        if (inShop && play.width() > 0f) world.prepare()
        // Harbor panel geometry: header, two captioned groups of rows, start button.
        val pad = ui.dp(12f)
        panel.set(play.left + ui.dp(4f), play.top + ui.dp(4f), play.right - ui.dp(4f), play.bottom - ui.dp(4f))
        // Natural sizes; on a short screen (or with large fonts) everything shrinks by one factor
        // so that all seven rows and the start button always fit without scrolling.
        val natural = ui.dp(54f) + ui.sp(13f) * 4.2f + ui.dp(56f) + pad * 2 + ui.dp(7f) * (ROWS - 1) + ui.dp(10f) + ui.dp(50f) * ROWS
        shopK = (panel.height() / natural).coerceIn(0.5f, 1f)
        headerH = ui.dp(54f) * shopK
        sectionH = ui.sp(13f) * 2.1f * shopK
        val startH = ui.dp(56f) * maxOf(shopK, 0.8f)
        val gap = ui.dp(7f) * shopK
        val avail = panel.height() - headerH - sectionH * 2 - startH - pad * 2 - gap * (ROWS - 1) - ui.dp(10f) * shopK
        val rowH = (avail / ROWS).coerceAtMost(ui.dp(64f))
        var y = panel.top + headerH + sectionH
        for (i in 0 until ROWS) {
            if (i == FLEET_ROWS) y += sectionH
            rows[i].set(panel.left + pad, y, panel.right - pad, y + rowH)
            val bw = ui.dp(86f)
            buy[i].r.set(rows[i].right - bw - ui.dp(6f), y + rowH * 0.14f, rows[i].right - ui.dp(6f), y + rowH * 0.86f)
            y += rowH + gap
        }
        startBtn.r.set(panel.left + pad, panel.bottom - pad - startH, panel.right - pad, panel.bottom - pad)
    }

    private fun wx(x: Float): Float = (x - ox) / scale
    private fun wy(y: Float): Float = (y - oy) / scale

    override fun updatePlay(dt: Float) {
        if (inShop) {
            world.step(dt)
            refreshStats()
            return
        }
        if (shopDelay > 0f) {
            // The sea calms down for a moment before the harbor opens.
            world.step(dt)
            shopDelay -= dt
            if (shopDelay <= 0f) openShop()
            return
        }
        val goldBefore = world.gold
        val ev = world.step(dt)
        if (selected >= 0 && !world.ships[selected].alive) selected = -1
        // Every sunk enemy pays out where it goes down.
        if (world.gold > goldBefore) {
            for (s in world.ships) {
                if (s.active && s.enemy && s.sinking > 0.7f && s.gold > 0) {
                    fx.text(sx(s.x), sy(s.y) - scale * 3f, "+" + s.gold, GameColors.YELLOW, ui.sp(17f))
                    fx.ring(sx(s.x), sy(s.y), scale * 2f, scale * 7f, GameColors.withAlpha(WHITE, 200), scale * 0.6f, 0.5f)
                }
            }
        }
        refreshStats()
        if (ev == PiratesWorld.EV_WAVE_CLEARED) {
            headline((world.wave - 1).toLong())
            pulseStat(0)
            ui.haptic(Host.HAPTIC_STRONG)
            if (motion) {
                shopDelay = 1.3f
                fx.text(sx(world.islandX), sy(world.islandY) - scale * 20f, texts.get(R.string.pirates_wave_cleared), GameColors.YELLOW, ui.sp(26f), 1.3f)
                for (k in 0 until 5) fx.burst(sx(world.islandX) + (k - 2) * scale * 9f, sy(world.islandY) - scale * (14f + (k % 2) * 6f), if (k % 2 == 0) GameColors.YELLOW else WHITE, 12, scale * 26f, scale * 0.5f, scale * 30f, 0.9f)
            } else {
                openShop()
            }
        } else if (ev == PiratesWorld.EV_FORT_LOST) {
            // The fort goes up in smoke before the result appears.
            for (k in 0 until 4) fx.burst(sx(world.islandX), sy(world.islandY), if (k % 2 == 0) GameColors.ORANGE else GameColors.RED, 16, scale * (18f + k * 6f), scale * 0.7f)
            fx.ring(sx(world.islandX), sy(world.islandY), scale * 3f, scale * 22f, GameColors.ORANGE, scale * 1.2f, 0.8f)
            val reached = world.wave
            finish(
                texts.get(R.string.pirates_fort_lost),
                texts.get(R.string.label_wave) + ": " + reached + "\n" + texts.get(R.string.pirates_sunk) + ": " + world.kills,
                (reached - 1).toLong(),
            )
        }
    }

    override fun playDown(x: Float, y: Float) {
        if (inShop) return
        downX = x
        downY = y
        fingerX = x
        fingerY = y
        dragging = false
        downShip = world.shipAt(wx(x), wy(y), false, 4.5f)
        if (downShip >= 0) {
            selected = downShip
            ui.haptic(Host.HAPTIC_TICK)
        }
    }

    override fun playMove(x: Float, y: Float) {
        if (inShop) return
        fingerX = x
        fingerY = y
        if (abs(x - downX) > ui.dp(14f) || abs(y - downY) > ui.dp(14f)) dragging = true
    }

    override fun playUp(x: Float, y: Float) {
        if (inShop) return
        // A tap on one of your ships only selects it; a drag from a ship gives an order where it ends.
        if (downShip >= 0 && !dragging) return
        if (selected < 0) {
            toast(texts.get(R.string.pirates_select_first))
            return
        }
        val tx = wx(x)
        val ty = wy(y)
        val enemy = world.shipAt(tx, ty, true, 5f)
        if (enemy >= 0) world.orderAttack(selected, enemy) else world.orderMove(selected, tx, ty)
        ui.haptic(Host.HAPTIC_TICK)
        dragging = false
    }

    private fun sx(x: Float): Float = ox + x * scale
    private fun sy(y: Float): Float = oy + y * scale

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        val w = world.width * scale
        val h = world.height * scale
        c.save()
        c.clipRect(ox, oy, ox + w, oy + h)
        ui.rect(c, ox, oy, ox + w, oy + h, GameColors.SEA)
        // Gentle wave marks drifting sideways.
        ui.stroke.color = GameColors.withAlpha(GameColors.SEA_LIGHT, 150)
        ui.stroke.strokeWidth = scale * 0.5f
        for (i in 0 until 30) {
            val bx = (i * 37 % world.width.toInt()) + sin(world.time * 0.35f + i) * 2.5f
            val by = (i * 53 % world.height.toInt()).toFloat() + 3f
            path.reset()
            path.moveTo(sx(bx - 2.2f), sy(by))
            path.quadTo(sx(bx - 1.1f), sy(by - 1f), sx(bx), sy(by))
            path.quadTo(sx(bx + 1.1f), sy(by + 1f), sx(bx + 2.2f), sy(by))
            c.drawPath(path, ui.stroke)
        }
        drawIsland(c)
        if (selected >= 0 && !inShop) {
            val s = world.ships[selected]
            if (s.targetShip >= 0 && world.ships[s.targetShip].alive) {
                val t = world.ships[s.targetShip]
                ui.ring(c, sx(t.x), sy(t.y), (t.radius + 2f) * scale, GameColors.withAlpha(pal.bad, 220), scale * 0.5f)
            } else if (s.hasMove) {
                ui.line(c, sx(s.x), sy(s.y), sx(s.moveX), sy(s.moveY), GameColors.withAlpha(WHITE, 70), scale * 0.4f)
                ui.ring(c, sx(s.moveX), sy(s.moveY), scale * 1.4f, GameColors.withAlpha(WHITE, 200), scale * 0.45f)
            }
            if (dragging && downShip >= 0) ui.line(c, sx(s.x), sy(s.y), fingerX, fingerY, GameColors.withAlpha(WHITE, 160), scale * 0.5f)
        }
        for (k in world.ships.indices) {
            val s = world.ships[k]
            if (s.active) drawShip(c, s, k == selected)
        }
        for (n in 0 until world.shotCount) {
            ui.circle(c, sx(world.shotX[n]), sy(world.shotY[n]), scale * 0.62f, SHOT)
        }
        for (i in 0 until world.fxCount) {
            val t = world.fxT[i] / PiratesWorld.FX_LIFE[world.fxKind[i]]
            val a = ((1f - t) * 255).toInt().coerceIn(0, 255)
            when (world.fxKind[i]) {
                0 -> ui.ring(c, sx(world.fxX[i]), sy(world.fxY[i]), scale * (0.6f + t * 1.8f), GameColors.withAlpha(WHITE, a), scale * 0.35f)
                1 -> ui.circle(c, sx(world.fxX[i]), sy(world.fxY[i]), scale * (0.8f + t * 1.6f), GameColors.withAlpha(GameColors.YELLOW, a))
                else -> {
                    ui.circle(c, sx(world.fxX[i]), sy(world.fxY[i]), scale * (1.5f + t * 4.5f), GameColors.withAlpha(GameColors.ORANGE, a * 3 / 4))
                    ui.circle(c, sx(world.fxX[i]), sy(world.fxY[i]), scale * (1f + t * 2.5f), GameColors.withAlpha(GameColors.YELLOW, a))
                }
            }
        }
        if (!inShop && world.fighting) {
            // The text is rebuilt only when the number changes, not on every frame.
            val left = world.enemiesLeft()
            if (left != shownLeft) {
                shownLeft = left
                leftText = texts.get(R.string.pirates_enemies) + ": " + left
            }
            ui.text(c, leftText, ox + w - ui.dp(8f), oy + ui.dp(14f), ui.sp(13f), GameColors.withAlpha(WHITE, 220), Paint.Align.RIGHT, true)
        }
        c.restore()
        ui.roundStroke(c, ox, oy, ox + w, oy + h, ui.dp(4f), pal.outline, ui.dp(2f))
        if (inShop) drawHarbor(c)
    }

    private fun drawHarbor(c: Canvas) {
        val pal = ui.pal
        val t = texts
        ui.rect(c, play.left, play.top, play.right, play.bottom, GameColors.withAlpha(pal.bg, 150))
        ui.round(c, panel.left, panel.top, panel.right, panel.bottom, ui.dp(20f), pal.surface)
        ui.roundStroke(c, panel.left, panel.top, panel.right, panel.bottom, ui.dp(20f), pal.outline, ui.dp(1.5f))
        val pad = ui.dp(12f)
        // Header: title on the left, the purse on the right.
        val hy = panel.top + headerH / 2f + ui.dp(2f)
        ui.icon(c, Icons.SAILBOAT, panel.left + pad + ui.dp(12f), hy, ui.dp(24f), pal.accent, 2.2f)
        ui.text(c, t.get(R.string.pirates_harbor), panel.left + pad + ui.dp(30f), hy, minOf(ui.sp(20f), headerH * 0.42f), pal.text, Paint.Align.LEFT, true, panel.width() * 0.45f)
        val gold = world.gold.toString()
        val gw = ui.measure(gold, ui.sp(19f), true) + ui.dp(48f)
        val ph = minOf(ui.dp(18f), headerH * 0.38f)
        ui.round(c, panel.right - pad - gw, hy - ph, panel.right - pad, hy + ph, ph, GameColors.withAlpha(GameColors.YELLOW, 46))
        ui.icon(c, Icons.COINS, panel.right - pad - gw + ui.dp(20f), hy, ui.dp(20f), GameColors.YELLOW, 2.4f)
        ui.text(c, gold, panel.right - pad - ui.dp(14f), hy, minOf(ui.sp(19f), headerH * 0.42f), GameColors.YELLOW, Paint.Align.RIGHT, true)
        section(c, rows[0].top, Icons.SAILBOAT, t.get(R.string.pirates_shop_fleet), GameColors.BLUE)
        section(c, rows[FLEET_ROWS].top, Icons.CASTLE, t.get(R.string.pirates_shop_island), GameColors.ORANGE)
        for (i in 0 until ROWS) {
            val r = rows[i]
            val tint = if (i < FLEET_ROWS) GameColors.BLUE else GameColors.ORANGE
            ui.round(c, r.left, r.top, r.right, r.bottom, ui.dp(14f), pal.surfaceAlt)
            val ic = r.height() * 0.34f
            val cx = r.left + ui.dp(8f) + ic
            ui.circle(c, cx, r.centerY(), ic, GameColors.withAlpha(tint, 60))
            ui.icon(c, ROW_ICONS[i], cx, r.centerY(), ic * 1.15f, tint, 2.3f)
            val textL = cx + ic + ui.dp(10f)
            val textW = buy[i].r.left - textL - ui.dp(8f)
            ui.text(c, t.get(ROW_NAMES[i]), textL, r.top + r.height() * 0.3f, minOf(ui.sp(15f), r.height() * 0.32f), pal.text, Paint.Align.LEFT, true, textW)
            ui.text(c, t.get(ROW_EFFECTS[i]), textL, r.top + r.height() * 0.62f, minOf(ui.sp(11.5f), r.height() * 0.24f), pal.textDim, Paint.Align.LEFT, false, textW)
            if (i < PiratesWorld.UPGRADE_COUNT) {
                // Level pips: how far this upgrade has been taken.
                val lv = world.upgrades[i]
                for (k in 0 until AppConfig.Pirates.MAX_UPGRADE_LEVEL) {
                    val px = textL + ui.dp(4f) + k * ui.dp(11f)
                    ui.round(c, px - ui.dp(4f), r.bottom - r.height() * 0.17f, px + ui.dp(4f), r.bottom - r.height() * 0.09f, ui.dp(1.5f), if (k < lv) tint else pal.outline)
                }
            }
        }
    }

    private fun section(c: Canvas, rowTop: Float, icon: String, label: String, color: Int) {
        val y = rowTop - sectionH / 2f
        ui.icon(c, icon, panel.left + ui.dp(22f), y, ui.dp(15f), color, 2.4f)
        ui.text(c, label, panel.left + ui.dp(36f), y, ui.sp(13f) * shopK, color, Paint.Align.LEFT, true, panel.width() - ui.dp(50f))
    }

    private fun drawIsland(c: Canvas) {
        val cx = sx(world.islandX)
        val cy = sy(world.islandY)
        val r = PiratesWorld.ISLAND_R * scale
        ui.circle(c, cx, cy, r * 1.16f, GameColors.withAlpha(GameColors.SEA_LIGHT, 200))
        ui.circle(c, cx, cy + r * 0.05f, r, GameColors.shade(GameColors.SAND, 0.8f))
        ui.circle(c, cx, cy, r * 0.97f, GameColors.SAND)
        ui.circle(c, cx - r * 0.12f, cy + r * 0.05f, r * 0.7f, GameColors.GRASS)
        ui.circle(c, cx + r * 0.38f, cy - r * 0.3f, r * 0.36f, GameColors.GRASS)
        ui.circle(c, cx - r * 0.3f, cy - r * 0.2f, r * 0.3f, GameColors.shade(GameColors.GRASS, 1.12f))
        // Fort: square keep with four corner towers.
        val f = r * 0.34f
        ui.round(c, cx - f, cy - f + r * 0.06f, cx + f, cy + f + r * 0.06f, f * 0.25f, STONE_DARK)
        ui.round(c, cx - f, cy - f, cx + f, cy + f, f * 0.25f, STONE)
        for (i in 0 until 4) {
            val tx = cx + (if (i % 2 == 0) -f else f)
            val ty = cy + (if (i < 2) -f else f)
            ui.circle(c, tx, ty + r * 0.05f, f * 0.42f, STONE_DARK)
            ui.circle(c, tx, ty, f * 0.42f, STONE_LIGHT)
        }
        ui.circle(c, cx, cy, f * 0.3f, GameColors.RED)
        val bw = r * 1.7f
        val by = cy - r * 1.42f
        val frac = (world.fortHp / world.fortMaxHp).coerceIn(0f, 1f)
        ui.round(c, cx - bw / 2f, by - scale * 0.6f, cx + bw / 2f, by + scale * 0.6f, scale * 0.6f, BAR_BG)
        if (frac > 0f) {
            ui.round(c, cx - bw / 2f, by - scale * 0.6f, cx - bw / 2f + bw * frac, by + scale * 0.6f, scale * 0.6f, if (frac > 0.35f) GameColors.GREEN else GameColors.RED)
        }
    }

    private fun drawShip(c: Canvas, s: Ship, isSelected: Boolean) {
        val x = sx(s.x)
        val y = sy(s.y)
        val l = s.radius * scale * 1.35f
        val wd = l * 0.46f
        val fade = if (s.sinking > 0f) (s.sinking / 0.8f).coerceIn(0f, 1f) else 1f
        val alpha = (fade * 255).toInt()
        if (isSelected) ui.ring(c, x, y, l * 1.25f, GameColors.withAlpha(WHITE, 230), scale * 0.5f)
        c.save()
        c.translate(x, y)
        c.rotate(Math.toDegrees(s.heading.toDouble()).toFloat())
        c.scale(0.6f + 0.4f * fade, 0.6f + 0.4f * fade)
        if (s.speed > 1f && s.sinking <= 0f) {
            ui.stroke.color = GameColors.withAlpha(WHITE, 70)
            ui.stroke.strokeWidth = scale * 0.4f
            c.drawLine(-l, -wd * 0.5f, -l * 1.7f, -wd * 1.1f, ui.stroke)
            c.drawLine(-l, wd * 0.5f, -l * 1.7f, wd * 1.1f, ui.stroke)
        }
        hull(l, wd)
        ui.fill.color = GameColors.withAlpha(HULL_DARK, alpha)
        c.drawPath(path, ui.fill)
        hull(l * 0.82f, wd * 0.7f)
        ui.fill.color = GameColors.withAlpha(GameColors.WOOD, alpha)
        c.drawPath(path, ui.fill)
        val sail = when {
            !s.enemy -> GameColors.SAIL
            s.type == PiratesWorld.TYPE_FIRESHIP -> GameColors.ORANGE
            else -> SAIL_DARK
        }
        val stripe = if (s.enemy) GameColors.RED else GameColors.BLUE
        val masts = if (s.type == PiratesWorld.TYPE_GALLEON) 3 else 2
        for (m in 0 until masts) {
            val mx = l * (if (masts == 3) (0.45f - m * 0.5f) else (0.3f - m * 0.6f))
            val sw = l * 0.2f
            val sh = wd * (1.25f - m * 0.08f)
            ui.round(c, mx - sw, -sh, mx + sw, sh, sw * 0.8f, GameColors.withAlpha(sail, alpha))
            ui.rect(c, mx - sw * 0.28f, -sh * 0.86f, mx + sw * 0.28f, sh * 0.86f, GameColors.withAlpha(stripe, alpha))
        }
        c.restore()
        if (s.sinking <= 0f && (s.hp < s.maxHp || isSelected)) {
            val bw = l * 1.7f
            val by = y - l * 1.25f
            val frac = (s.hp / s.maxHp).coerceIn(0f, 1f)
            ui.round(c, x - bw / 2f, by - scale * 0.4f, x + bw / 2f, by + scale * 0.4f, scale * 0.4f, BAR_BG)
            ui.round(c, x - bw / 2f, by - scale * 0.4f, x - bw / 2f + bw * frac, by + scale * 0.4f, scale * 0.4f, if (s.enemy) GameColors.RED else GameColors.GREEN)
        }
    }

    /** Hull outline pointing along +x: pointed bow, squared stern. */
    private fun hull(l: Float, w: Float) {
        path.reset()
        path.moveTo(l, 0f)
        path.quadTo(l * 0.35f, w, -l * 0.55f, w * 0.92f)
        path.quadTo(-l, w * 0.8f, -l, 0f)
        path.quadTo(-l, -w * 0.8f, -l * 0.55f, -w * 0.92f)
        path.quadTo(l * 0.35f, -w, l, 0f)
        path.close()
    }

    private companion object {
        const val ROWS = 7
        const val FLEET_ROWS = 4
        const val WHITE = 0xFFFFFFFF.toInt()
        const val SHOT = 0xFF1B2230.toInt()
        const val STONE = 0xFFB9C0CC.toInt()
        const val STONE_LIGHT = 0xFFD5DAE3.toInt()
        const val STONE_DARK = 0xFF7F8898.toInt()
        const val HULL_DARK = 0xFF5E3B25.toInt()
        const val SAIL_DARK = 0xFF2B3040.toInt()
        const val BAR_BG = 0xAA101826.toInt()
        val ROW_ICONS = arrayOf(Icons.SHIELD, Icons.CROSSHAIR, Icons.ZAP, Icons.SAILBOAT, Icons.CASTLE, Icons.BOMB, Icons.WRENCH)
        val ROW_NAMES = intArrayOf(
            R.string.pirates_up_hull, R.string.pirates_up_guns, R.string.pirates_up_reload, R.string.pirates_up_sails,
            R.string.pirates_up_walls, R.string.pirates_up_tower, R.string.pirates_repair,
        )
        val ROW_EFFECTS = intArrayOf(
            R.string.pirates_fx_hull, R.string.pirates_fx_guns, R.string.pirates_fx_reload, R.string.pirates_fx_sails,
            R.string.pirates_fx_walls, R.string.pirates_fx_tower, R.string.pirates_fx_repair,
        )
    }
}
