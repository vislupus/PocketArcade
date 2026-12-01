package com.vislupus.pocketarcade.games.arena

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
import com.vislupus.pocketarcade.engine.Screen
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tank Arena: move with the left thumb, aim and shoot with the right one. Shapes give
 * experience; levels give points for eight stats and, at 15, 30 and 45, a stronger class.
 */
class ArenaScreen : GameScreen(Games.ARENA) {
    private val world = ArenaWorld(Random(System.nanoTime()))
    private val path = Path()
    private var started = false
    private var camX = 0f
    private var camY = 0f
    private var scale = 1f
    private var viewW = 0f
    private var aliveTime = 0f

    // Sticks: where each finger went down and where it is now.
    private var moveId = -1
    private var moveX0 = 0f
    private var moveY0 = 0f
    private var moveX = 0f
    private var moveY = 0f
    private var aimId = -1
    private var aimX0 = 0f
    private var aimY0 = 0f
    private var aimX = 0f
    private var aimY = 0f

    // Overlays.
    private var panelOpen = true
    private var panelLeft = 0f
    private var panelTop = 0f
    private var panelRow = 0f
    private var panelW = 0f
    private val cardRects = Array(4) { RectF() }
    private var cardCount = 0
    private var choices = IntArray(0)
    private val order = IntArray(ArenaWorld.MAX_TANKS)
    private val boardText = arrayOfNulls<String>(ArenaWorld.MAX_TANKS)
    private val boardScore = IntArray(ArenaWorld.MAX_TANKS) { -1 }
    private var scoreText = ""
    private var scoreShown = -1
    private var levelText = ""
    private var levelShown = -1

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val multiTouch = true
    override val mode: String get() = "d" + opt(diffOpt)

    private val statsBtn = Button(icon = Icons.CIRCLE_ARROW_UP) { panelOpen = !panelOpen }
    override val extraButton: Button get() = statsBtn

    override fun newGame() {
        world.newGame(opt(diffOpt))
        begin()
    }

    private fun begin() {
        started = true
        aliveTime = 0f
        panelOpen = true
        camX = world.tx[0]
        camY = world.ty[0]
        viewW = world.view(0)
        releaseSticks()
        refreshChoices()
        shown = -1L
        refreshStats()
    }

    /** Score, class and stats are kept; a resumed game starts in a fresh arena. */
    override fun snapshot(): Kv? {
        if (!started || world.over) return null
        val stats = IntArray(ArenaWorld.STATS) { world.stat(0, it) }
        return Kv().put("score", world.tScore[0]).put("class", world.tClass[0]).put("stats", stats).put("diff", world.difficulty)
    }

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt)) return false
        world.resume(opt(diffOpt), kv.int("score"), kv.int("class"), kv.ints("stats"))
        begin()
        return true
    }

    private var shown = -1L

    private fun refreshStats() {
        statsBtn.badge = if (world.tPoints[0] > 0) world.tPoints[0] else -1
        val key = (world.tScore[0].toLong() shl 24) or (world.tKills[0].toLong() shl 8) or world.tLevel[0].toLong()
        if (key == shown) return
        shown = key
        setStats(
            texts.get(R.string.label_score), world.tScore[0].toString(),
            texts.get(R.string.label_level), world.tLevel[0].toString(),
            texts.get(R.string.label_kills), world.tKills[0].toString(),
        )
    }

    private fun refreshChoices() {
        choices = world.upgrades(0)
        cardCount = choices.size
    }

    override fun layoutPlay() {}

    // ---- Update ------------------------------------------------------------------------------

    override fun updatePlay(dt: Float) {
        if (!started) return
        if (!over) aliveTime += dt
        applySticks()
        val ev = world.step(dt)
        // The camera follows the tank and widens its view with the class and level.
        val k = 1f - exp(-dt * 8f)
        camX += (world.tx[0] - camX) * k
        camY += (world.ty[0] - camY) * k
        viewW += (world.view(0) - viewW) * k
        if (ev == 0) return
        if (ev and ArenaWorld.EV_SHAPE != 0 && world.lastXp >= 100) {
            fx.text(sx(world.lastX), sy(world.lastY), "+" + world.lastXp, ui.pal.accent, ui.sp(16f))
        }
        if (ev and ArenaWorld.EV_KILL != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.ring(sx(world.lastX), sy(world.lastY), ui.dp(10f), ui.dp(70f), ui.pal.accent, ui.dp(4f), 0.45f)
            fx.text(sx(world.lastX), sy(world.lastY) - ui.dp(24f), "+" + world.lastXp, ui.pal.accent, ui.sp(20f), 1.2f)
        }
        if (ev and ArenaWorld.EV_HURT != 0 && world.tHp[0] < world.maxHp(0) * 0.3f) ui.haptic(Host.HAPTIC_TICK)
        if (ev and ArenaWorld.EV_LEVEL_UP != 0) {
            ui.haptic(Host.HAPTIC_TICK)
            pulseStat(1)
            if (world.tPoints[0] > 0 && statsBtn.badge <= 0) panelOpen = true
        }
        if (ev and ArenaWorld.EV_CLASS_READY != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            refreshChoices()
            toast(texts.get(R.string.arena_class_ready))
        }
        refreshStats()
        if (ev and ArenaWorld.EV_DEAD != 0) {
            ui.haptic(Host.HAPTIC_STRONG)
            releaseSticks()
            val by = world.killer
            val cause = if (by > 0) {
                texts.format(R.string.arena_killed_by, ArenaWorld.BOT_NAMES[world.tName[by]] + " (" + texts.get(ArenaClasses.ALL[world.tClass[by]].nameId) + ")")
            } else {
                texts.get(R.string.arena_killed_shape)
            }
            finish(
                texts.get(R.string.result_game_over),
                cause + "\n" + texts.get(R.string.label_score) + ": " + world.tScore[0] + "\n" + texts.get(R.string.label_level) + ": " + world.tLevel[0] +
                    " · " + texts.get(ArenaClasses.ALL[world.tClass[0]].nameId) + "\n" + texts.get(R.string.label_kills) + ": " + world.tKills[0] +
                    "\n" + texts.get(R.string.label_time) + ": " + formatTime((aliveTime * 1000).toLong()),
                world.tScore[0].toLong(),
            )
        }
    }

    override fun animating(): Boolean = world.bulletCount > 0

    private fun applySticks() {
        val full = ui.dp(48f)
        if (moveId >= 0) {
            val dx = moveX - moveX0
            val dy = moveY - moveY0
            val len = hypot(dx, dy)
            if (len > ui.dp(6f)) {
                val m = (len / full).coerceAtMost(1f)
                world.move(dx / len * m, dy / len * m)
            } else {
                world.move(0f, 0f)
            }
        } else {
            world.move(0f, 0f)
        }
        if (aimId >= 0) {
            val dx = aimX - aimX0
            val dy = aimY - aimY0
            if (hypot(dx, dy) > ui.dp(8f)) world.aim(atan2(dy, dx))
            world.fire(true)
        } else {
            world.fire(false)
        }
    }

    private fun releaseSticks() {
        moveId = -1
        aimId = -1
        world.move(0f, 0f)
        world.fire(false)
    }

    // ---- Input -------------------------------------------------------------------------------

    override fun playPointer(action: Int, id: Int, x: Float, y: Float) {
        if (!started) return
        when (action) {
            Screen.TOUCH_DOWN -> {
                if (tapOverlay(x, y)) return
                if (x < play.centerX()) {
                    if (moveId < 0) {
                        moveId = id
                        moveX0 = x
                        moveY0 = y
                        moveX = x
                        moveY = y
                    }
                } else if (aimId < 0) {
                    aimId = id
                    aimX0 = x
                    aimY0 = y
                    aimX = x
                    aimY = y
                }
            }
            Screen.TOUCH_MOVE -> {
                if (id == moveId) {
                    moveX = x
                    moveY = y
                    // The stick's base follows a finger that goes far, so it never runs out.
                    val dx = moveX - moveX0
                    val dy = moveY - moveY0
                    val len = hypot(dx, dy)
                    val max = ui.dp(64f)
                    if (len > max) {
                        moveX0 = moveX - dx / len * max
                        moveY0 = moveY - dy / len * max
                    }
                }
                if (id == aimId) {
                    aimX = x
                    aimY = y
                }
            }
            else -> {
                if (id == moveId) moveId = -1
                if (id == aimId) aimId = -1
            }
        }
    }

    /** Taps on the class cards or the stats panel. */
    private fun tapOverlay(x: Float, y: Float): Boolean {
        for (k in 0 until cardCount) {
            if (cardRects[k].contains(x, y)) {
                if (world.chooseClass(0, choices[k])) {
                    ui.haptic(Host.HAPTIC_CONFIRM)
                    fx.ring(sx(world.tx[0]), sy(world.ty[0]), ui.dp(10f), ui.dp(60f), PLAYER, ui.dp(4f), 0.4f)
                }
                refreshChoices()
                return true
            }
        }
        if (panelShown() && x >= panelLeft && x <= panelLeft + panelW && y >= panelTop && y < panelTop + panelRow * ArenaWorld.STATS) {
            val k = ((y - panelTop) / panelRow).toInt().coerceIn(0, ArenaWorld.STATS - 1)
            if (world.upgradeStat(0, k)) {
                ui.haptic(Host.HAPTIC_TICK)
                refreshStats()
            } else {
                ui.haptic(Host.HAPTIC_REJECT)
            }
            return true
        }
        return false
    }

    private fun panelShown(): Boolean = panelOpen && world.tPoints[0] > 0 && !over

    // ---- Drawing -----------------------------------------------------------------------------

    private fun sx(x: Float): Float = play.centerX() + (x - camX) * scale
    private fun sy(y: Float): Float = play.centerY() + (y - camY) * scale

    override fun drawPlay(c: Canvas) {
        if (!started) return
        scale = play.width() / (if (viewW > 0f) viewW else world.view(0))
        c.save()
        c.clipRect(play)
        drawGround(c)
        drawShapes(c)
        drawBullets(c)
        for (i in ArenaWorld.MAX_TANKS - 1 downTo 0) drawTank(c, i)
        for (i in 1 until ArenaWorld.MAX_TANKS) drawLabel(c, i)
        drawLabel(c, 0)
        drawSticks(c)
        c.restore()
        drawMinimap(c)
        drawBoard(c)
        drawBars(c)
        drawCards(c)
        drawPanel(c)
    }

    private fun drawGround(c: Canvas) {
        val dark = ui.pal.dark
        ui.rect(c, play.left, play.top, play.right, play.bottom, if (dark) OUTSIDE_DARK else OUTSIDE_LIGHT)
        val l = maxOf(play.left, sx(0f))
        val t = maxOf(play.top, sy(0f))
        val r = minOf(play.right, sx(world.size))
        val b = minOf(play.bottom, sy(world.size))
        if (r > l && b > t) ui.rect(c, l, t, r, b, if (dark) FLOOR_DARK else FLOOR_LIGHT)
        // Grid lines every GRID units across the visible part.
        val step = GRID * scale
        if (step < ui.dp(6f)) return
        val lineColor = if (dark) GRID_DARK else GRID_LIGHT
        val w = maxOf(1f, ui.dp(1f))
        val left = camX - play.width() / 2f / scale
        val top = camY - play.height() / 2f / scale
        var gx = floor(left / GRID) * GRID
        while (sx(gx) <= play.right) {
            val x = sx(gx)
            ui.rect(c, x, play.top, x + w, play.bottom, lineColor)
            gx += GRID
        }
        var gy = floor(top / GRID) * GRID
        while (sy(gy) <= play.bottom) {
            val y = sy(gy)
            ui.rect(c, play.left, y, play.right, y + w, lineColor)
            gy += GRID
        }
    }

    private fun visible(x: Float, y: Float, r: Float): Boolean {
        val px = sx(x)
        val py = sy(y)
        val rr = r * scale
        return px + rr >= play.left && px - rr <= play.right && py + rr >= play.top && py - rr <= play.bottom
    }

    private fun outline(): Float = maxOf(ui.dp(1.2f), 3f * scale)

    private fun polygon(c: Canvas, n: Int, x: Float, y: Float, r: Float, angle: Float, color: Int, edge: Int, width: Float) {
        path.rewind()
        for (k in 0 until n) {
            val a = angle + 6.2832f * k / n
            val px = x + cos(a) * r
            val py = y + sin(a) * r
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
        ui.stroke.color = edge
        ui.stroke.strokeWidth = width
        ui.stroke.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, ui.stroke)
    }

    private fun drawShapes(c: Canvas) {
        val w = outline()
        for (s in 0 until ArenaWorld.MAX_SHAPES) {
            val alive = world.shAlive[s]
            val fade = world.shFade[s]
            if (!alive && fade <= 0f) continue
            val kind = world.shKind[s]
            val r0 = ArenaWorld.SHAPE_R[kind]
            if (!visible(world.shX[s], world.shY[s], r0 * 1.6f)) continue
            var color = SHAPE_COLORS[kind]
            var r = r0
            var alpha = 255
            if (!alive) {
                // Breaking: it swells and fades.
                r *= 1f + 0.5f * (1f - fade)
                alpha = (fade * 255).toInt()
            }
            if (world.shFlash[s] > 0f) color = GameColors.mix(color, 0xFFFF4040.toInt(), world.shFlash[s] * 0.35f)
            val n = if (kind == ArenaWorld.SQUARE) 4 else if (kind == ArenaWorld.TRIANGLE) 3 else 5
            // Circumradius so the shapes look about as big as their collision circle.
            val rr = r * (if (n == 3) 1.25f else if (n == 4) 1.12f else 1.05f) * scale
            val x = sx(world.shX[s])
            val y = sy(world.shY[s])
            polygon(c, n, x, y, rr, world.shAngle[s], GameColors.withAlpha(color, alpha), GameColors.withAlpha(GameColors.shade(SHAPE_COLORS[kind], 0.72f), alpha), w)
            if (alive && world.shHp[s] < ArenaWorld.SHAPE_HP[kind]) {
                bar(c, x, y + rr + ui.dp(5f), maxOf(rr * 1.6f, ui.dp(22f)), world.shHp[s] / ArenaWorld.SHAPE_HP[kind])
            }
        }
    }

    private fun bar(c: Canvas, cx: Float, cy: Float, width: Float, part: Float) {
        val h = ui.dp(4f)
        ui.round(c, cx - width / 2f, cy - h / 2f, cx + width / 2f, cy + h / 2f, h / 2f, BAR_BG)
        val inner = (width - ui.dp(2f)) * part.coerceIn(0f, 1f)
        if (inner > 0f) ui.round(c, cx - width / 2f + ui.dp(1f), cy - h / 2f + ui.dp(1f), cx - width / 2f + ui.dp(1f) + inner, cy + h / 2f - ui.dp(1f), h / 2f, BAR_FILL)
    }

    private fun tankColor(i: Int): Int = if (i == 0) PLAYER else BOT_COLORS[world.tColor[i] % BOT_COLORS.size]

    private fun drawBullets(c: Canvas) {
        val w = outline()
        for (k in 0 until world.bulletCount) {
            val r0 = world.br[k]
            if (!visible(world.bx[k], world.by[k], r0 * 2f)) continue
            val fade = world.bFade[k]
            val alpha = if (fade > 0f) (fade * 255).toInt() else 255
            val r = r0 * scale * (if (fade > 0f) 1f + 0.6f * (1f - fade) else 1f)
            val color = tankColor(world.bOwner[k].coerceIn(0, ArenaWorld.MAX_TANKS - 1))
            val x = sx(world.bx[k])
            val y = sy(world.by[k])
            ui.circle(c, x, y, r, GameColors.withAlpha(color, alpha))
            ui.ring(c, x, y, r, GameColors.withAlpha(GameColors.shade(color, 0.72f), alpha), w)
        }
    }

    private fun drawTank(c: Canvas, i: Int) {
        val alive = world.tAlive[i]
        val fade = world.tFade[i]
        if (!alive && fade <= 0f) return
        val r0 = world.radius(i)
        if (!visible(world.tx[i], world.ty[i], r0 * 3.2f)) return
        val x = sx(world.tx[i])
        val y = sy(world.ty[i])
        var r = r0 * scale
        var alpha = 255
        if (!alive) {
            r *= 1f + 0.5f * (1f - fade)
            alpha = (fade * 255).toInt()
        } else if (world.tShield[i] > 0f && (world.time * 8f).toInt() % 2 == 0) {
            alpha = 150
        }
        drawTankShape(c, i, world.tClass[i], x, y, r, world.tAim[i], tankColor(i), alpha)
    }

    /** A tank of [cls]: barrels under a round body, all with dark outlines. */
    private fun drawTankShape(c: Canvas, i: Int, cls: Int, x: Float, y: Float, r: Float, aim: Float, baseColor: Int, alpha: Int) {
        val kind = ArenaClasses.ALL[cls]
        val w = if (i >= 0) outline() else maxOf(ui.dp(1f), r * 0.12f)
        val barrel = GameColors.withAlpha(BARREL, alpha)
        val barrelEdge = GameColors.withAlpha(BARREL_EDGE, alpha)
        ui.stroke.strokeJoin = Paint.Join.ROUND
        for (b in 0 until kind.barrelCount) {
            val o = b * ArenaClasses.F
            val bar = kind.barrels
            val kick = if (i >= 0) world.tKick[i * ArenaClasses.MAX_BARRELS + b] * 0.12f else 0f
            val len = (bar[o + ArenaClasses.LENGTH] - kick) * r
            val half = bar[o + ArenaClasses.WIDTH] * r / 2f
            val flare = bar[o + ArenaClasses.FLARE]
            val side = bar[o + ArenaClasses.SIDE] * r
            c.save()
            c.rotate(Math.toDegrees((aim + bar[o + ArenaClasses.ANGLE]).toDouble()).toFloat(), x, y)
            path.rewind()
            path.moveTo(x, y + side - half)
            path.lineTo(x + len, y + side - half * flare)
            path.lineTo(x + len, y + side + half * flare)
            path.lineTo(x, y + side + half)
            path.close()
            ui.fill.color = barrel
            c.drawPath(path, ui.fill)
            ui.stroke.color = barrelEdge
            ui.stroke.strokeWidth = w
            c.drawPath(path, ui.stroke)
            c.restore()
        }
        var color = baseColor
        if (i >= 0 && world.tFlash[i] > 0f) color = GameColors.mix(color, 0xFFFF5050.toInt(), world.tFlash[i] * 0.45f)
        ui.circle(c, x, y, r, GameColors.withAlpha(color, alpha))
        ui.ring(c, x, y, r, GameColors.withAlpha(GameColors.shade(baseColor, 0.72f), alpha), w)
    }

    /** Health bar under every hurt tank and names over bots. */
    private fun drawLabel(c: Canvas, i: Int) {
        if (!world.tAlive[i]) return
        val r = world.radius(i) * scale
        if (!visible(world.tx[i], world.ty[i], world.radius(i) * 3f)) return
        val x = sx(world.tx[i])
        val y = sy(world.ty[i])
        val hp = world.tHp[i] / world.maxHp(i)
        if (hp < 0.999f) bar(c, x, y + r + ui.dp(8f), maxOf(r * 2f, ui.dp(30f)), hp)
        if (i > 0) {
            val name = ArenaWorld.BOT_NAMES[world.tName[i]]
            ui.text(c, name, x + ui.dp(1f), y - r - ui.dp(11f), ui.sp(12f), 0x66000000, Paint.Align.CENTER, true)
            ui.text(c, name, x, y - r - ui.dp(12f), ui.sp(12f), 0xFFFFFFFF.toInt(), Paint.Align.CENTER, true)
        }
    }

    private fun drawSticks(c: Canvas) {
        if (moveId >= 0) {
            ui.circle(c, moveX0, moveY0, ui.dp(56f), STICK_BASE)
            val dx = moveX - moveX0
            val dy = moveY - moveY0
            val len = hypot(dx, dy)
            val m = minOf(len, ui.dp(48f))
            val kx = if (len > 0f) moveX0 + dx / len * m else moveX0
            val ky = if (len > 0f) moveY0 + dy / len * m else moveY0
            ui.circle(c, kx, ky, ui.dp(24f), STICK_KNOB)
        }
        if (aimId >= 0) {
            ui.circle(c, aimX0, aimY0, ui.dp(56f), STICK_BASE)
            val a = world.tAim[0]
            ui.circle(c, aimX0 + cos(a) * ui.dp(40f), aimY0 + sin(a) * ui.dp(40f), ui.dp(24f), STICK_FIRE)
        }
    }

    private fun drawMinimap(c: Canvas) {
        val s = ui.dp(76f)
        val l = play.right - ui.dp(8f) - s
        val t = play.top + ui.dp(8f)
        ui.round(c, l, t, l + s, t + s, ui.dp(6f), MAP_BG)
        ui.roundStroke(c, l, t, l + s, t + s, ui.dp(6f), MAP_EDGE, ui.dp(1.5f))
        val k = s / world.size
        // The pentagon nest in the middle.
        ui.circle(c, l + s / 2f, t + s / 2f, AppConfig.Arena.NEST_RADIUS * k, MAP_NEST)
        if (world.tAlive[0]) ui.circle(c, l + world.tx[0].coerceIn(0f, world.size) * k, t + world.ty[0].coerceIn(0f, world.size) * k, ui.dp(3f), PLAYER)
    }

    private fun shortScore(v: Int): String = when {
        v >= 1_000_000 -> ((v / 100_000) / 10f).toString() + "m"
        v >= 10_000 -> (v / 1000).toString() + "k"
        v >= 1_000 -> ((v / 100) / 10f).toString() + "k"
        else -> v.toString()
    }

    /** The five best tanks by score, the player marked. */
    private fun drawBoard(c: Canvas) {
        var n = 0
        for (i in 0 until ArenaWorld.MAX_TANKS) if (world.tAlive[i] || i == 0) order[n++] = i
        // Insertion sort by score, highest first.
        for (a in 1 until n) {
            val v = order[a]
            var b = a - 1
            while (b >= 0 && world.tScore[order[b]] < world.tScore[v]) {
                order[b + 1] = order[b]
                b--
            }
            order[b + 1] = v
        }
        val rows = minOf(5, n)
        val w = ui.dp(128f)
        val h = ui.dp(17f)
        val l = play.right - ui.dp(8f) - w
        var t = play.top + ui.dp(92f)
        val top = maxOf(1, world.tScore[order[0]])
        var playerShown = false
        for (k in 0 until rows) {
            val i = order[k]
            if (i == 0) playerShown = true
            boardRow(c, i, k + 1, l, t, w, h, top)
            t += h + ui.dp(3f)
        }
        if (!playerShown) {
            var place = 1
            for (k in 0 until n) if (order[k] == 0) place = k + 1
            boardRow(c, 0, place, l, t + ui.dp(4f), w, h, top)
        }
    }

    private fun boardRow(c: Canvas, i: Int, place: Int, l: Float, t: Float, w: Float, h: Float, top: Int) {
        ui.round(c, l, t, l + w, t + h, h / 2f, BOARD_BG)
        val part = (world.tScore[i].toFloat() / top).coerceIn(0.08f, 1f)
        ui.round(c, l, t, l + w * part, t + h, h / 2f, GameColors.withAlpha(tankColor(i), 210))
        if (boardScore[i] != world.tScore[i] || boardText[i] == null) {
            boardScore[i] = world.tScore[i]
            val name = if (i == 0) texts.get(R.string.arena_you) else ArenaWorld.BOT_NAMES[world.tName[i]]
            boardText[i] = name + " · " + shortScore(world.tScore[i])
        }
        ui.text(c, place.toString() + ". " + boardText[i], l + ui.dp(7f), t + h / 2f, ui.sp(10.5f), 0xFFFFFFFF.toInt(), Paint.Align.LEFT, i == 0, w - ui.dp(12f))
    }

    /** Score and level bars at the bottom, like a status line. */
    private fun drawBars(c: Canvas) {
        val w = minOf(play.width() * 0.56f, ui.dp(260f))
        val l = play.centerX() - w / 2f
        val h = ui.dp(18f)
        val levelTop = play.bottom - ui.dp(10f) - h
        val scoreTop = levelTop - ui.dp(4f) - h * 0.85f
        val lv = world.tLevel[0]
        val from = world.xpFor(lv)
        val to = world.xpFor(lv + 1)
        val part = if (lv >= ArenaWorld.MAX_LEVEL) 1f else ((world.tScore[0] - from).toFloat() / (to - from)).coerceIn(0f, 1f)
        ui.round(c, l, levelTop, l + w, levelTop + h, h / 2f, BOARD_BG)
        if (part > 0f) ui.round(c, l, levelTop, l + maxOf(h, w * part), levelTop + h, h / 2f, XP_FILL)
        val levelKey = lv * 100 + world.tClass[0]
        if (levelKey != levelShown) {
            levelShown = levelKey
            levelText = texts.format(R.string.arena_level, lv, texts.get(ArenaClasses.ALL[world.tClass[0]].nameId))
        }
        ui.text(c, levelText, l + w / 2f, levelTop + h / 2f, ui.sp(11f), 0xFFFFFFFF.toInt(), Paint.Align.CENTER, true, w - ui.dp(12f))
        ui.round(c, l + w * 0.12f, scoreTop, l + w * 0.88f, scoreTop + h * 0.85f, h / 2f, BOARD_BG)
        if (world.tScore[0] != scoreShown) {
            scoreShown = world.tScore[0]
            scoreText = texts.get(R.string.label_score) + ": " + world.tScore[0]
        }
        ui.text(c, scoreText, l + w / 2f, scoreTop + h * 0.425f, ui.sp(10.5f), 0xFFFFFFFF.toInt(), Paint.Align.CENTER, true, w * 0.7f)
    }

    /** The class choice: small cards with a picture of each tank. */
    private fun drawCards(c: Canvas) {
        if (cardCount == 0 || over) {
            for (r in cardRects) r.set(0f, 0f, 0f, 0f)
            return
        }
        val size = ui.dp(66f)
        val gap = ui.dp(6f)
        val l0 = play.left + ui.dp(8f)
        val t0 = play.top + ui.dp(26f)
        ui.text(c, texts.get(R.string.arena_choose), l0, play.top + ui.dp(14f), ui.sp(12f), if (ui.pal.dark) 0xFFFFFFFF.toInt() else 0xFF20242C.toInt(), Paint.Align.LEFT, true)
        for (k in 0 until cardCount) {
            val l = l0 + (k % 2) * (size + gap)
            val t = t0 + (k / 2) * (size + gap)
            cardRects[k].set(l, t, l + size, t + size)
            ui.round(c, l, t, l + size, t + size, ui.dp(10f), CARD_COLORS[k % CARD_COLORS.size])
            ui.roundStroke(c, l, t, l + size, t + size, ui.dp(10f), GameColors.shade(CARD_COLORS[k % CARD_COLORS.size], 0.7f), ui.dp(2f))
            // The tank, turning slowly so all its barrels show.
            val cls = choices[k]
            val r = size * 0.4f / (maxBarrelReach(cls) + 0.3f)
            c.save()
            c.clipRect(l + ui.dp(2f), t + ui.dp(2f), l + size - ui.dp(2f), t + size - ui.dp(16f))
            drawTankShape(c, -1, cls, l + size / 2f, t + size * 0.4f, r, -0.785f + world.time * 0.4f, PLAYER, 255)
            c.restore()
            ui.text(c, texts.get(ArenaClasses.ALL[cls].nameId), l + size / 2f, t + size - ui.dp(9f), ui.sp(10f), 0xFFFFFFFF.toInt(), Paint.Align.CENTER, true, size - ui.dp(6f))
        }
        for (k in cardCount until cardRects.size) cardRects[k].set(0f, 0f, 0f, 0f)
    }

    private fun maxBarrelReach(cls: Int): Float {
        val kind = ArenaClasses.ALL[cls]
        var m = 1f
        for (b in 0 until kind.barrelCount) m = maxOf(m, kind.barrels[b * ArenaClasses.F + ArenaClasses.LENGTH])
        return m
    }

    /** Eight stat rows with their level; a tap on a row spends a point on it. */
    private fun drawPanel(c: Canvas) {
        if (!panelShown()) {
            panelW = 0f
            return
        }
        panelRow = ui.dp(25f)
        panelW = minOf(ui.dp(188f), play.width() * 0.52f)
        panelLeft = play.left + ui.dp(8f)
        panelTop = play.bottom - ui.dp(48f) - panelRow * ArenaWorld.STATS
        val pal = ui.pal
        ui.text(c, texts.format(R.string.arena_points, world.tPoints[0]), panelLeft, panelTop - ui.dp(11f), ui.sp(12f), if (pal.dark) 0xFFFFFFFF.toInt() else 0xFF20242C.toInt(), Paint.Align.LEFT, true)
        for (k in 0 until ArenaWorld.STATS) {
            val t = panelTop + k * panelRow
            val h = panelRow - ui.dp(4f)
            val lvl = world.stat(0, k)
            ui.round(c, panelLeft, t, panelLeft + panelW, t + h, h / 2f, BOARD_BG)
            // Seven segments fill with the stat colour.
            val segL = panelLeft + ui.dp(3f)
            val segW = (panelW - h - ui.dp(6f)) / ArenaWorld.MAX_STAT
            for (s in 0 until lvl) {
                ui.round(c, segL + s * segW, t + ui.dp(3f), segL + (s + 1) * segW - ui.dp(1.5f), t + h - ui.dp(3f), ui.dp(3f), STAT_COLORS[k])
            }
            ui.text(c, texts.get(STAT_NAMES[k]), segL + (panelW - h - ui.dp(6f)) / 2f, t + h / 2f, ui.sp(10f), 0xFFFFFFFF.toInt(), Paint.Align.CENTER, true, panelW - h - ui.dp(10f))
            // The plus at the end.
            val px = panelLeft + panelW - h / 2f - ui.dp(1f)
            val py = t + h / 2f
            val can = lvl < ArenaWorld.MAX_STAT
            ui.circle(c, px, py, h / 2f - ui.dp(2f), if (can) STAT_COLORS[k] else BOARD_BG)
            if (can) {
                ui.line(c, px - h * 0.2f, py, px + h * 0.2f, py, 0xFFFFFFFF.toInt(), ui.dp(2f))
                ui.line(c, px, py - h * 0.2f, px, py + h * 0.2f, 0xFFFFFFFF.toInt(), ui.dp(2f))
            }
        }
    }

    private companion object {
        const val GRID = 50f
        const val PLAYER = 0xFF1EB1E0.toInt()
        const val BARREL = 0xFFA3A3A8.toInt()
        const val BARREL_EDGE = 0xFF6E6E75.toInt()
        const val FLOOR_LIGHT = 0xFFD5D7DB.toInt()
        const val OUTSIDE_LIGHT = 0xFFBDC0C6.toInt()
        const val GRID_LIGHT = 0x16000000
        const val FLOOR_DARK = 0xFF1D222C.toInt()
        const val OUTSIDE_DARK = 0xFF141821.toInt()
        const val GRID_DARK = 0x12FFFFFF
        const val BAR_BG = 0xCC2A2E36.toInt()
        const val BAR_FILL = 0xFF8BE36C.toInt()
        const val XP_FILL = 0xFFF2C94C.toInt()
        const val BOARD_BG = 0xB3363B46.toInt()
        const val STICK_BASE = 0x30FFFFFF
        const val STICK_KNOB = 0x66FFFFFF
        const val STICK_FIRE = 0x66FF8A65
        const val MAP_BG = 0x99363B46.toInt()
        const val MAP_EDGE = 0x66FFFFFF
        const val MAP_NEST = 0x334D7CFF
        val SHAPE_COLORS = intArrayOf(0xFFFFDE5C.toInt(), 0xFFF87878.toInt(), 0xFF7A8CFA.toInt(), 0xFF7A8CFA.toInt())
        val BOT_COLORS = intArrayOf(
            0xFFEF5350.toInt(), 0xFFAB7BF0.toInt(), 0xFF34C77B.toInt(), 0xFFFF9F43.toInt(), 0xFFF06EB0.toInt(),
            0xFF8D9CB0.toInt(), 0xFFE0C341.toInt(), 0xFF2DBFAE.toInt(), 0xFFB5764F.toInt(),
        )
        val CARD_COLORS = intArrayOf(0xFF4FA8E8.toInt(), 0xFF6CC56C.toInt(), 0xFFE8A04F.toInt(), 0xFFD9667A.toInt())
        val STAT_COLORS = intArrayOf(
            0xFFE6A96B.toInt(), 0xFFE36BD6.toInt(), 0xFF9C6BE3.toInt(), 0xFF6B8BE3.toInt(),
            0xFFE3D26B.toInt(), 0xFFE36B6B.toInt(), 0xFF6BE38E.toInt(), 0xFF6BD6E3.toInt(),
        )
        val STAT_NAMES = intArrayOf(
            R.string.arena_stat_regen, R.string.arena_stat_health, R.string.arena_stat_body, R.string.arena_stat_bullet_speed,
            R.string.arena_stat_pen, R.string.arena_stat_damage, R.string.arena_stat_reload, R.string.arena_stat_speed,
        )
    }
}
