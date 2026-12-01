package com.vislupus.pocketarcade.games.chomp

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Chomper: swipe to steer through a generated maze, eat every pellet, and keep away from the four
 * chasers until a power pellet turns them pale. Every maze is new; the maze is as tall as the
 * screen allows.
 */
class ChompScreen : GameScreen(Games.CHOMP) {
    private val world = ChompWorld(Random(System.nanoTime()))
    private val path = Path()
    private var pending = true
    private var saved: Kv? = null
    private var cell = 0f
    private var left = 0f
    private var top = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var time = 0f
    private var mouth = 0f

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val mode: String get() = "d" + opt(diffOpt)

    override fun newGame() {
        saved = null
        pending = true
        tryStart()
    }

    /** The maze is as tall as the screen allows, so the game starts once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        world.setRows(floor(world.cols * play.height() / play.width()).toInt())
        val kv = saved
        saved = null
        if (kv != null) {
            world.resume(opt(diffOpt), kv.int("level", 1), kv.long("score"), kv.int("lives", AppConfig.Chomp.LIVES))
        } else {
            world.newGame(opt(diffOpt))
        }
        layoutMaze()
        shown = -1L
        refreshStats()
    }

    /** Only level, score and lives are kept: a resumed game starts the level on a fresh maze. */
    override fun snapshot(): Kv? {
        if (pending || world.over) return null
        return Kv().put("level", world.level).put("score", world.score).put("lives", world.lives).put("diff", world.difficulty)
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
        val key = world.score * 1000 + world.level * 10 + world.lives
        if (key == shown) return
        shown = key
        setStats(
            texts.get(R.string.label_score), world.score.toString(),
            texts.get(R.string.label_level), world.level.toString(),
            texts.get(R.string.label_lives), world.lives.toString(),
        )
    }

    override fun layoutPlay() {
        if (pending) tryStart() else layoutMaze()
    }

    private fun layoutMaze() {
        cell = floor(minOf(play.width() / world.cols, play.height() / world.rows))
        left = floor(play.left + (play.width() - cell * world.cols) / 2f)
        top = floor(play.top + (play.height() - cell * world.rows) / 2f)
    }

    private fun sx(x: Float): Float = left + (x + 0.5f) * cell
    private fun sy(y: Float): Float = top + (y + 0.5f) * cell

    override fun updatePlay(dt: Float) {
        if (pending) return
        time += dt
        if (over) return
        val ev = world.step(dt)
        if (world.pdir != 0 && world.ready <= 0f && world.dying <= 0f) mouth += dt * 9f
        if (ev == 0) return
        if (ev and ChompWorld.EV_POWER != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.ring(sx(world.lastX), sy(world.lastY), cell * 0.4f, cell * 4f, POWER, cell * 0.3f, 0.5f)
        }
        if (ev and ChompWorld.EV_ATE_CHASER != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.burst(sx(world.lastX), sy(world.lastY), PALE, 12, cell * 9f, cell * 0.18f)
            fx.text(sx(world.lastX), sy(world.lastY), "+" + world.lastPoints, ui.pal.accent, ui.sp(20f))
        }
        if (ev and ChompWorld.EV_BONUS != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            fx.burst(sx(world.lastX), sy(world.lastY), GEM, 14, cell * 9f, cell * 0.16f)
            fx.text(sx(world.lastX), sy(world.lastY) - cell, "+" + world.lastPoints, GEM, ui.sp(20f))
        }
        if (ev and ChompWorld.EV_CAUGHT != 0) {
            ui.haptic(Host.HAPTIC_STRONG)
            fx.burst(sx(world.lastX), sy(world.lastY), BODY, 18, cell * 8f, cell * 0.2f)
        }
        if (ev and ChompWorld.EV_EXTRA != 0) {
            toast(texts.get(R.string.chomp_extra_life))
            refreshStats()
            pulseStat(2)
        }
        if (ev and ChompWorld.EV_CLEARED != 0) {
            ui.haptic(Host.HAPTIC_STRONG)
            fx.text(left + cell * world.cols / 2f, top + cell * world.rows * 0.42f, texts.get(R.string.chomp_cleared), ui.pal.accent, ui.sp(30f), 1.4f)
        }
        if (ev and ChompWorld.EV_LEVEL_START != 0) {
            refreshStats()
            pulseStat(1)
        }
        refreshStats()
        if (ev and ChompWorld.EV_OVER != 0) {
            finish(
                texts.get(R.string.result_game_over),
                texts.get(R.string.label_score) + ": " + world.score + "\n" + texts.get(R.string.label_level) + ": " + world.level,
                world.score,
            )
        }
    }

    override fun playDown(x: Float, y: Float) {
        anchorX = x
        anchorY = y
    }

    override fun playMove(x: Float, y: Float) {
        if (pending) return
        val dx = x - anchorX
        val dy = y - anchorY
        val need = ui.dp(12f)
        if (abs(dx) < need && abs(dy) < need) return
        world.steer(if (abs(dx) > abs(dy)) (if (dx > 0) 1 else 3) else (if (dy > 0) 2 else 4))
        anchorX = x
        anchorY = y
    }

    // ---- Drawing ---------------------------------------------------------------------------

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val pal = ui.pal
        val w = cell * world.cols
        val h = cell * world.rows
        ui.round(c, left - ui.dp(4f), top - ui.dp(4f), left + w + ui.dp(4f), top + h + ui.dp(4f), ui.dp(10f), FLOOR)
        c.save()
        c.clipRect(left, top, left + w, top + h)
        drawWalls(c)
        drawPellets(c)
        drawNest(c)
        for (i in 0 until ChompWorld.CHASERS) drawChaser(c, i)
        drawPlayer(c)
        c.restore()
        if (world.ready > 0f && !over) {
            ui.text(c, texts.get(R.string.chomp_ready), left + w / 2f, sy(world.nestY + 1.5f), ui.sp(20f), pal.accent, Paint.Align.CENTER, true)
        }
    }

    private fun isWall(x: Int, y: Int): Boolean = x in 0 until world.cols && y in 0 until world.rows && world.wall[y * world.cols + x]

    /**
     * Wall tiles merge into rounded blocks: each tile is a rounded square set in from the
     * corridors, and neighbouring wall tiles are joined centre to centre, so only the outer
     * corners of a block stay round.
     */
    private fun drawWalls(c: Canvas) {
        // While a cleared maze is celebrated, the walls blink.
        val blink = world.clearing > 0f && ((world.clearing * 6f).toInt() % 2 == 0)
        val color = if (blink) WHITE else WALL
        val g = cell * 0.18f
        val r = cell * 0.32f
        val half = cell / 2f
        for (y in 0 until world.rows) for (x in 0 until world.cols) {
            if (!world.wall[y * world.cols + x]) continue
            val x0 = left + x * cell
            val y0 = top + y * cell
            ui.round(c, x0 + g, y0 + g, x0 + cell - g, y0 + cell - g, r, color)
            val right = isWall(x + 1, y)
            val down = isWall(x, y + 1)
            if (right) ui.rect(c, x0 + half, y0 + g, x0 + cell + half, y0 + cell - g, color)
            if (down) ui.rect(c, x0 + g, y0 + half, x0 + cell - g, y0 + cell + half, color)
            if (right && down && isWall(x + 1, y + 1)) ui.rect(c, x0 + half, y0 + half, x0 + cell + half, y0 + cell + half, color)
        }
    }

    private fun drawPellets(c: Canvas) {
        val dot = cell * 0.11f
        val pulse = 0.78f + 0.22f * sin(time * 7f)
        for (y in 0 until world.rows) for (x in 0 until world.cols) {
            when (world.pellet[y * world.cols + x].toInt()) {
                1 -> ui.circle(c, sx(x.toFloat()), sy(y.toFloat()), dot, PELLET)
                2 -> {
                    ui.circle(c, sx(x.toFloat()), sy(y.toFloat()), cell * 0.42f * pulse, GameColors.withAlpha(POWER, 60))
                    ui.ball(c, sx(x.toFloat()), sy(y.toFloat()), cell * 0.3f * pulse, POWER)
                }
            }
        }
    }

    /** The nest glows; chasers waiting in it circle around its middle. */
    private fun drawNest(c: Canvas) {
        val x = sx(world.nestX.toFloat())
        val y = sy(world.nestY.toFloat())
        ui.circle(c, x, y, cell * 0.95f, GameColors.withAlpha(NEST, 50))
        ui.ring(c, x, y, cell * 0.95f, GameColors.withAlpha(NEST, 150), cell * 0.08f)
        if (world.bonus > 0f && (world.bonus > 2f || (time * 8f).toInt() % 2 == 0)) {
            // The bonus gem: a turning diamond.
            val s = cell * (0.48f + 0.05f * sin(time * 6f))
            poly(c, GameColors.shade(GEM, 0.6f), x, y - s + cell * 0.08f, x + s * 0.8f, y + cell * 0.08f, x, y + s + cell * 0.08f, x - s * 0.8f, y + cell * 0.08f)
            poly(c, GEM, x, y - s, x + s * 0.8f, y, x, y + s, x - s * 0.8f, y)
            poly(c, GameColors.withAlpha(WHITE, 140), x, y - s, x + s * 0.4f, y - s * 0.3f, x, y, x - s * 0.4f, y - s * 0.3f)
        }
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

    private fun ngon(c: Canvas, n: Int, x: Float, y: Float, r: Float, turn: Float, color: Int) {
        path.rewind()
        for (k in 0 until n) {
            val a = turn + 6.2832f * k / n
            if (k == 0) path.moveTo(x + cos(a) * r, y + sin(a) * r) else path.lineTo(x + cos(a) * r, y + sin(a) * r)
        }
        path.close()
        ui.fill.color = color
        c.drawPath(path, ui.fill)
    }

    /** Each chaser has its own shape: diamond, triangle, hexagon and rounded square. */
    private fun body(c: Canvas, i: Int, x: Float, y: Float, r: Float, color: Int) {
        val wobble = sin(time * 10f + i) * 0.08f
        when (i) {
            0 -> ngon(c, 4, x, y, r * 1.12f, 0f + wobble, color)
            1 -> ngon(c, 3, x, y + r * 0.12f, r * 1.12f, -1.5708f + wobble, color)
            2 -> ngon(c, 6, x, y, r * 1.02f, wobble, color)
            else -> ui.round(c, x - r * 0.88f, y - r * 0.88f, x + r * 0.88f, y + r * 0.88f, r * 0.35f, color)
        }
    }

    private fun drawChaser(c: Canvas, i: Int) {
        val state = world.cstate[i]
        val r = cell * 0.62f
        var x: Float
        var y: Float
        if (state == ChompWorld.STATE_NEST) {
            // Waiting: small, circling the middle of the nest.
            val a = time * 1.6f + i * 1.5708f
            x = sx(world.nestX.toFloat()) + cos(a) * cell * 0.55f
            y = sy(world.nestY.toFloat()) + sin(a) * cell * 0.55f
            body(c, i, x, y, r * 0.42f, GameColors.withAlpha(COLORS[i], 200))
            return
        }
        x = sx(world.chaserX(i))
        y = sy(world.chaserY(i))
        val dir = world.cdir[i]
        val lookX = ChompWorld.DX[dir] * r * 0.16f
        val lookY = ChompWorld.DY[dir] * r * 0.16f
        if (state != ChompWorld.STATE_EYES) {
            var color = COLORS[i]
            if (state == ChompWorld.STATE_PALE) {
                // Pale chasers flicker white when their time is nearly up.
                val ending = world.fright < 2f && (time * 8f).toInt() % 2 == 0
                color = if (ending) WHITE else PALE
            }
            body(c, i, x, y + r * 0.14f, r, GameColors.shade(color, 0.55f))
            body(c, i, x, y, r, color)
            if (state == ChompWorld.STATE_PALE) {
                // A wobbly frightened mouth instead of eyes that look around.
                for (k in 0 until 4) ui.line(c, x - r * 0.45f + k * r * 0.3f, y + r * 0.3f + (if (k % 2 == 0) 0f else r * 0.12f), x - r * 0.3f + k * r * 0.3f, y + r * 0.3f + (if (k % 2 == 0) r * 0.12f else 0f), DARK, r * 0.08f)
                ui.circle(c, x - r * 0.3f, y - r * 0.12f, r * 0.12f, DARK)
                ui.circle(c, x + r * 0.3f, y - r * 0.12f, r * 0.12f, DARK)
                return
            }
        }
        // Eyes (all that is left of an eaten chaser on its way back to the nest).
        for (side in -1..1 step 2) {
            val ex = x + side * r * 0.32f
            val ey = y - r * 0.12f
            ui.circle(c, ex, ey, r * 0.26f, WHITE)
            ui.circle(c, ex + lookX, ey + lookY, r * 0.13f, DARK)
        }
        if (i == 0 && state != ChompWorld.STATE_EYES) {
            // The hunter frowns.
            ui.line(c, x - r * 0.55f, y - r * 0.5f, x - r * 0.12f, y - r * 0.34f, DARK, r * 0.1f)
            ui.line(c, x + r * 0.55f, y - r * 0.5f, x + r * 0.12f, y - r * 0.34f, DARK, r * 0.1f)
        }
    }

    /** The player: a round mint creature with a round mouth that opens and closes as it eats. */
    private fun drawPlayer(c: Canvas) {
        val x = sx(world.playerX)
        val y = sy(world.playerY)
        var r = cell * 0.66f
        val dir = world.pdir
        if (world.dying > 0f) {
            // Caught: it spins and shrinks away.
            val t = 1f - world.dying / AppConfig.Chomp.DEATH_SECONDS
            r *= (1f - t).coerceAtLeast(0f)
            if (r < 1f) return
            c.save()
            c.rotate(t * 720f, x, y)
            ui.ball(c, x, y, r, BODY)
            c.restore()
            return
        }
        val fx = ChompWorld.DX[dir].toFloat()
        val fy = ChompWorld.DY[dir].toFloat()
        // A little squash in the direction of travel.
        val squash = if (dir != 0) 0.06f * sin(mouth * 2f) else 0f
        ui.circle(c, x, y + r * 0.12f, r, GameColors.shade(BODY, 0.6f))
        ui.ball(c, x, y, r * (1f + squash), BODY)
        val open = (0.5f + 0.5f * sin(mouth)) * (if (dir == 0) 0.3f else 1f)
        val mx = x + fx * r * 0.52f
        val my = y + fy * r * 0.52f + (if (dir == 0 || fy == 0f) r * 0.2f else 0f)
        ui.circle(c, mx, my, r * (0.14f + 0.2f * open), MOUTH)
        // Eyes sit away from the mouth and look where it goes.
        val ex = if (dir == 0) 0f else -fx * r * 0.08f
        val ey = if (dir == 0) 0f else -fy * r * 0.08f
        for (side in -1..1 step 2) {
            val px = x + ex + (if (fy != 0f) side * r * 0.36f else side * r * 0.3f) - (if (fx != 0f) fx * r * 0.05f else 0f)
            val py = y + ey - r * 0.25f + (if (fy != 0f) 0f else 0f)
            ui.circle(c, px, py, r * 0.2f, WHITE)
            ui.circle(c, px + fx * r * 0.07f, py + fy * r * 0.07f, r * 0.1f, DARK)
        }
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val DARK = 0xFF141826.toInt()
        const val FLOOR = 0xFF0C1020.toInt()
        const val WALL = 0xFF3550C8.toInt()
        const val PELLET = 0xFFF3E2C0.toInt()
        const val POWER = 0xFFFFD166.toInt()
        const val NEST = 0xFFB98CFF.toInt()
        const val GEM = 0xFF39E0C3.toInt()
        const val BODY = 0xFF62E0A8.toInt()
        const val MOUTH = 0xFF173A2C.toInt()
        const val PALE = 0xFF8FB3FF.toInt()
        val COLORS = intArrayOf(GameColors.RED, GameColors.PURPLE, GameColors.BLUE, GameColors.ORANGE)
    }
}
