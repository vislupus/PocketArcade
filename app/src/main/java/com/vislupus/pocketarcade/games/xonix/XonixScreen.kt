package com.vislupus.pocketarcade.games.xonix

import android.graphics.Canvas
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Xonix: swipe to steer, cut off pieces of the sea, avoid balls on your trail and hunters on land.
 * The field is as tall as the screen allows. Newly claimed land spreads out from the point where
 * the trail closed instead of appearing at once.
 */
class XonixScreen : GameScreen(Games.XONIX) {
    private val field = XonixField(Random(System.nanoTime()))
    private var cell = 0f
    private var left = 0f
    private var top = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var swiped = false
    private var flash = 0f
    private var pending = true
    private var saved: Kv? = null
    private var time = 0f

    // Claim animation: cells that just became land wait [delay] seconds (shown as sea), then
    // flash for a moment. Only the cells in [anim] are looked at.
    private val prev = ByteArray(AppConfig.Xonix.COLS * AppConfig.Xonix.MAX_ROWS)
    private val delay = FloatArray(AppConfig.Xonix.COLS * AppConfig.Xonix.MAX_ROWS)
    private val glow = FloatArray(AppConfig.Xonix.COLS * AppConfig.Xonix.MAX_ROWS)
    private val anim = IntArray(AppConfig.Xonix.COLS * AppConfig.Xonix.MAX_ROWS)
    private var animCount = 0

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val mode: String get() = "d" + opt(diffOpt)

    override fun newGame() {
        saved = null
        pending = true
        tryStart()
    }

    /** The number of rows follows the screen, so a game starts once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        field.setRows(floor(field.cols * play.height() / play.width()).toInt())
        val kv = saved
        saved = null
        if (kv != null) {
            field.resume(opt(diffOpt), kv.int("level", 1), kv.long("score").coerceAtLeast(0), kv.int("lives"))
        } else {
            field.newGame(opt(diffOpt))
        }
        animCount = 0
        flash = 0f
        layoutField()
        refreshStats()
    }

    /** Mid-level state is not saved: a resumed game restarts the current level with score and lives kept. */
    override fun snapshot(): Kv? {
        if (pending) return null
        return Kv().put("level", field.level).put("score", field.score).put("lives", field.lives).put("diff", field.difficulty)
    }

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt) || kv.int("lives") <= 0) return false
        saved = kv
        pending = true
        tryStart()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_score), field.score.toString(),
            texts.get(R.string.label_claimed), field.percent.toString() + " / " + AppConfig.Xonix.TARGET_PERCENT + "%",
            texts.get(R.string.label_lives), field.lives.toString(),
        )
    }

    override fun layoutPlay() {
        if (pending) tryStart() else layoutField()
    }

    private fun layoutField() {
        cell = floor(minOf(play.width() / field.cols, play.height() / field.rows))
        // Whole pixels, so neighbouring rows of land meet without hairline seams.
        left = floor(play.left + (play.width() - cell * field.cols) / 2f)
        top = floor(play.top + (play.height() - cell * field.rows) / 2f)
    }

    private fun playerX(): Float = left + (field.px + field.dx * field.moveT + 0.5f) * cell
    private fun playerY(): Float = top + (field.py + field.dy * field.moveT + 0.5f) * cell

    override fun animating(): Boolean = animCount > 0 || flash > 0f

    override fun updatePlay(dt: Float) {
        if (pending) return
        time += dt
        if (flash > 0f) flash -= dt
        updateClaimAnim(dt)
        if (over) return
        val n = field.cols * field.rows
        System.arraycopy(field.cells, 0, prev, 0, n)
        val sx = playerX()
        val sy = playerY()
        val scoreBefore = field.score
        val ev = field.step(dt)
        if (ev == 0) return
        if (ev and XonixField.EV_CLAIMED != 0) {
            ui.haptic(Host.HAPTIC_CONFIRM)
            startClaimAnim(n)
            val gained = field.score - scoreBefore
            // The points rise from the middle of the new land.
            if (gained > 0 && claimedCount > 0) fx.text(left + (claimedX / claimedCount + 0.5f) * cell, top + (claimedY / claimedCount + 0.5f) * cell, "+$gained", ui.pal.accent, ui.sp(22f))
        }
        if (ev and XonixField.EV_DIED != 0) {
            flash = 0.35f
            ui.haptic(Host.HAPTIC_STRONG)
            fx.burst(sx, sy, WHITE, 16, cell * 14f, cell * 0.35f)
            fx.ring(sx, sy, cell, cell * 6f, GameColors.RED, cell * 0.5f, 0.45f)
        }
        refreshStats()
        if (ev and XonixField.EV_OVER != 0) {
            finish(
                texts.get(R.string.result_game_over),
                texts.get(R.string.label_score) + ": " + field.score + "\n" + texts.get(R.string.label_level) + ": " + field.level,
                field.score,
            )
        } else if (ev and XonixField.EV_LEVEL != 0) {
            val next = field.level + 1
            // The whole field flashes in the accent color before the next level starts.
            fx.text(left + cell * field.cols / 2f, top + cell * field.rows * 0.4f, texts.get(R.string.label_level) + " " + next, ui.pal.accent, ui.sp(32f), 1.4f)
            for (k in 0 until 6) {
                fx.burst(left + cell * field.cols * (0.15f + 0.14f * k), top + cell * field.rows * (0.3f + 0.12f * (k % 3)), if (k % 2 == 0) LAND_COLOR else WHITE, 12, cell * 18f, cell * 0.35f, cell * 20f, 0.9f)
            }
            ui.haptic(Host.HAPTIC_STRONG)
            field.startLevel(next)
            animCount = 0
            pulseStat(0)
            refreshStats()
        }
    }

    /** Every cell that just turned into land waits a little longer the farther it is from the player. */
    private var claimedX = 0f
    private var claimedY = 0f
    private var claimedCount = 0

    private fun startClaimAnim(n: Int) {
        val pc = field.px
        val pr = field.py
        claimedX = 0f
        claimedY = 0f
        claimedCount = 0
        for (i in 0 until n) {
            if (prev[i] == XonixField.LAND || field.cells[i] != XonixField.LAND) continue
            claimedX += i % field.cols
            claimedY += i / field.cols
            claimedCount++
            if (!motion) continue
            val dc = (i % field.cols - pc).toFloat()
            val dr = (i / field.cols - pr).toFloat()
            // The old trail turns first, then the cut-off sea fills from the player outward.
            val d = if (prev[i] == XonixField.TRAIL) 0f else sqrt(dc * dc + dr * dr)
            delay[i] = (d * 0.012f).coerceAtMost(0.5f)
            glow[i] = 1f
            if (animCount < anim.size) anim[animCount++] = i
        }
    }

    private fun updateClaimAnim(dt: Float) {
        var k = 0
        while (k < animCount) {
            val i = anim[k]
            if (delay[i] > 0f) {
                delay[i] -= dt
            } else {
                glow[i] -= dt * 3.2f
            }
            if (glow[i] <= 0f || field.cells[i] != XonixField.LAND) {
                delay[i] = 0f
                glow[i] = 0f
                anim[k] = anim[--animCount]
            } else {
                k++
            }
        }
    }

    override fun playDown(x: Float, y: Float) {
        anchorX = x
        anchorY = y
        swiped = false
    }

    override fun playMove(x: Float, y: Float) {
        if (pending) return
        val dx = x - anchorX
        val dy = y - anchorY
        val need = ui.dp(14f)
        if (abs(dx) < need && abs(dy) < need) return
        if (abs(dx) > abs(dy)) field.steer(if (dx > 0) 1 else -1, 0) else field.steer(0, if (dy > 0) 1 else -1)
        // Re-anchor so the finger can keep steering without lifting.
        anchorX = x
        anchorY = y
        swiped = true
    }

    override fun playUp(x: Float, y: Float) {
        if (!swiped && !pending) field.steer(0, 0)
    }

    /** What a cell shows: newly claimed land stays sea until its turn in the spreading fill. */
    private fun shown(i: Int): Byte {
        val v = field.cells[i]
        return if (v == XonixField.LAND && delay[i] > 0f) XonixField.SEA else v
    }

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val w = cell * field.cols
        val h = cell * field.rows
        ui.round(c, left - ui.dp(3f), top - ui.dp(3f), left + w + ui.dp(3f), top + h + ui.dp(3f), ui.dp(8f), LAND_EDGE)
        ui.rect(c, left, top, left + w, top + h, GameColors.SEA)
        // A few slow light bands make the water feel alive without costing much.
        for (k in 0 until 4) {
            val y = top + ((time * 6f + k * field.rows / 4f) % field.rows) * cell
            ui.rect(c, left, y, left + w, y + cell * 0.5f, GameColors.withAlpha(WHITE, 12))
        }
        // Land and trail as horizontal runs: a handful of rectangles per row instead of one per cell.
        for (r in 0 until field.rows) {
            var q = 0
            val y0 = top + r * cell
            while (q < field.cols) {
                val v = shown(r * field.cols + q)
                if (v == XonixField.SEA) {
                    q++
                    continue
                }
                var e = q + 1
                while (e < field.cols && shown(r * field.cols + e) == v) e++
                ui.rect(c, left + q * cell, y0, left + e * cell, y0 + cell, if (v == XonixField.LAND) LAND_COLOR else TRAIL_COLOR)
                q = e
            }
        }
        // Freshly claimed cells flash white as the fill reaches them.
        for (k in 0 until animCount) {
            val i = anim[k]
            if (delay[i] > 0f) continue
            val x = left + (i % field.cols) * cell
            val y = top + (i / field.cols) * cell
            ui.rect(c, x, y, x + cell, y + cell, GameColors.withAlpha(WHITE, (glow[i].coerceIn(0f, 1f) * 200).toInt()))
        }
        for (b in 0 until field.ballCount) {
            ui.ball(c, left + field.bx[b] * cell, top + field.by[b] * cell, cell * 0.66f, GameColors.RED)
        }
        val pxs = playerX()
        val pys = playerY()
        for (k in 0 until field.hunterCount) {
            val fx = field.hx[k] + (field.hnx[k] - field.hx[k]) * field.ht[k]
            val fy = field.hy[k] + (field.hny[k] - field.hy[k]) * field.ht[k]
            val x = left + (fx + 0.5f) * cell
            val y = top + (fy + 0.5f) * cell
            val s = cell * 0.85f
            ui.round(c, x - s, y - s + cell * 0.15f, x + s, y + s + cell * 0.15f, cell * 0.35f, GameColors.shade(HUNTER_COLOR, 0.6f))
            ui.round(c, x - s, y - s, x + s, y + s, cell * 0.35f, HUNTER_COLOR)
            // The eyes follow the player.
            val a = atan2(pys - y, pxs - x)
            for (side in -1..1 step 2) {
                val ex = x + side * s * 0.38f
                val ey = y - s * 0.1f
                ui.circle(c, ex, ey, s * 0.22f, WHITE)
                ui.circle(c, ex + cos(a) * s * 0.08f, ey + sin(a) * s * 0.08f, s * 0.1f, DARK)
            }
        }
        val s = cell * 0.8f
        val blink = field.safeTime > 0f && ((field.safeTime * 8f).toInt() % 2 == 0)
        ui.round(c, pxs - s, pys - s, pxs + s, pys + s, cell * 0.35f, if (blink) GameColors.withAlpha(WHITE, 120) else WHITE)
        ui.roundStroke(c, pxs - s, pys - s, pxs + s, pys + s, cell * 0.35f, ui.pal.accent, cell * 0.3f)
        if (flash > 0f) ui.rect(c, left, top, left + w, top + h, GameColors.withAlpha(GameColors.RED, (flash / 0.35f * 110).toInt()))
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val DARK = 0xFF1B1530.toInt()
        const val LAND_COLOR = 0xFFF2D58A.toInt()
        const val LAND_EDGE = 0xFFD9B865.toInt()
        const val TRAIL_COLOR = 0xFFFFFFFF.toInt()
        const val HUNTER_COLOR = 0xFF5B3FA8.toInt()
    }
}
