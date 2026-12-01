package com.vislupus.pocketarcade.games.slice

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.random.Random

/** Slice: drag across the arena to aim a cut, release to swing. Pieces without creatures fall away. */
class SliceScreen : GameScreen(Games.SLICE) {
    private val world = SliceWorld(Random(System.nanoTime()))
    private val path = Path()
    private var scale = 1f
    private var ox = 0f
    private var oy = 0f
    private var pending = true
    private var resumeLevel = 0
    private var resumeScore = 0L
    private var resumeLives = 0

    private var aiming = false
    private var ax = 0f
    private var ay = 0f
    private var bx = 0f
    private var by = 0f
    private val ends = FloatArray(4)
    private val previewPieces = ArrayList<FloatArray>()

    private class Falling(val poly: FloatArray, var dy: Float, var vy: Float, var alpha: Float, var dx: Float = 0f, val vx: Float = 0f)

    /** 1 -> 0 while a new arena grows into place. */
    private var grow = 0f
    private var total = 1f
    private val falling = ArrayList<Falling>()
    private var flash = 0f
    private var shownPct = -1
    private var shownCuts = -1
    private var shownLevel = -1

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val mode: String get() = "d" + opt(diffOpt)

    override fun newGame() {
        resumeLevel = 0
        pending = true
        tryStart()
    }

    /** The arena is sized to the screen, so a level can only be built once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        world.setSize(100f, (100f * play.height() / play.width()).coerceIn(60f, 220f))
        if (resumeLevel > 0) world.resume(opt(diffOpt), resumeLevel, resumeScore, resumeLives) else world.newGame(opt(diffOpt))
        falling.clear()
        aiming = false
        layoutPlay()
        announce()
    }

    private fun announce() {
        shownPct = -1
        grow = if (motion) 1f else 0f
        total = 0f
        for (p in world.polys) total += world.area(p)
        toast(texts.get(R.string.label_level) + " " + world.level + ": " + texts.get(SHAPE_NAMES[world.shapeName.coerceIn(0, SHAPE_NAMES.size - 1)]))
    }

    /** Only progress is saved; a resumed game restarts the current arena. */
    override fun snapshot(): Kv? = if (pending) null else
        Kv().put("level", world.level).put("score", world.score).put("lives", world.lives).put("diff", world.difficulty)

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt) || kv.int("lives") <= 0) return false
        resumeLevel = kv.int("level", 1).coerceAtLeast(1)
        resumeScore = kv.long("score").coerceAtLeast(0)
        resumeLives = kv.int("lives")
        pending = true
        tryStart()
        return true
    }

    private fun refreshStats() {
        val pct = world.percent().toInt()
        if (pct == shownPct && world.cuts == shownCuts && world.level == shownLevel) return
        shownPct = pct
        shownCuts = world.cuts
        shownLevel = world.level
        setStats(
            texts.get(R.string.slice_area), pct.toString() + "% > " + world.goal + "%",
            texts.get(R.string.slice_cuts), world.cuts.toString(),
            texts.get(R.string.label_score), world.score.toString(),
        )
    }

    override fun layoutPlay() {
        tryStart()
        scale = minOf(play.width() / world.width, play.height() / world.height)
        ox = play.left + (play.width() - world.width * scale) / 2f
        oy = play.top + (play.height() - world.height * scale) / 2f
    }

    private fun wx(x: Float): Float = (x - ox) / scale
    private fun wy(y: Float): Float = (y - oy) / scale

    override fun updatePlay(dt: Float) {
        if (pending) return
        if (flash > 0f) flash -= dt
        if (grow > 0f) grow = (grow - dt * 2.6f).coerceAtLeast(0f)
        var i = falling.size - 1
        while (i >= 0) {
            val f = falling[i]
            f.vy += 260f * dt
            f.dy += f.vy * dt
            f.dx += f.vx * dt
            f.alpha -= dt * 1.2f
            if (f.alpha <= 0f) falling.removeAt(i)
            i--
        }
        val ev = world.step(dt)
        if (ev and SliceWorld.EV_CUT != 0) {
            // Sparks fly along the finished cut.
            val b = world.blade
            for (k in 0..6) {
                val t = k / 6f
                fx.burst(ox + (b[0] + (b[2] - b[0]) * t) * scale, oy + (b[1] + (b[3] - b[1]) * t) * scale, WHITE, 3, ui.dp(120f), ui.dp(2.2f), ui.dp(300f), 0.4f)
            }
            val midX = (b[0] + b[2]) / 2f
            for (p in world.fallen) {
                // Each piece drifts away from the cut as it falls, and says how much it was worth.
                var sx = 0f
                var sy = 0f
                var n = 0
                var k = 0
                while (k < p.size) {
                    sx += p[k]
                    sy += p[k + 1]
                    n++
                    k += 2
                }
                sx /= n
                sy /= n
                falling.add(Falling(p, 0f, 10f, 1f, 0f, if (sx < midX) -14f else 14f))
                if (total > 0f) {
                    val pct = (world.area(p) / total * 100f).toInt()
                    if (pct >= 1) fx.text(ox + sx * scale, oy + sy * scale, "-$pct%", ui.pal.accent, ui.sp(if (pct >= 15) 28f else 20f), 1f)
                }
            }
            ui.haptic(if (world.fallen.isNotEmpty()) Host.HAPTIC_CONFIRM else Host.HAPTIC_TICK)
            world.fallen.clear()
        }
        if (ev and SliceWorld.EV_HIT != 0) {
            flash = 0.4f
            ui.haptic(Host.HAPTIC_REJECT)
            toast(texts.get(R.string.slice_hit))
            // The blade breaks where it was when the creature touched it.
            val b = world.blade
            val t = world.bladeT.coerceIn(0f, 1f)
            fx.burst(ox + (b[0] + (b[2] - b[0]) * t) * scale, oy + (b[1] + (b[3] - b[1]) * t) * scale, GameColors.RED, 16, ui.dp(200f), ui.dp(3f))
        }
        if (ev and SliceWorld.EV_SPLIT != 0) toast(texts.get(R.string.slice_split))
        refreshStats()
        if (ev and SliceWorld.EV_OVER != 0) {
            finish(
                texts.get(R.string.result_game_over),
                texts.get(R.string.label_score) + ": " + world.score + "\n" + texts.get(R.string.label_level) + ": " + world.level,
                world.score,
            )
        } else if (ev and SliceWorld.EV_LEVEL != 0) {
            ui.haptic(Host.HAPTIC_STRONG)
            // Goal reached: what is left of the arena bursts into confetti.
            for (p in world.polys) {
                var k = 0
                while (k < p.size) {
                    fx.burst(ox + p[k] * scale, oy + p[k + 1] * scale, if (k % 4 == 0) info.color else ui.pal.accent, 5, ui.dp(190f), ui.dp(3f), ui.dp(240f), 0.8f)
                    k += 2
                }
            }
            world.startLevel(world.level + 1)
            pulseStat(2)
            falling.clear()
            announce()
        } else if (ev and SliceWorld.EV_FAIL != 0) {
            flash = 0.4f
            world.startLevel(world.level)
            falling.clear()
            toast(texts.get(R.string.slice_out_of_cuts))
            shownPct = -1
        }
    }

    override fun playDown(x: Float, y: Float) {
        if (pending || world.bladeActive) return
        aiming = true
        ax = x
        ay = y
        bx = x
        by = y
        previewPieces.clear()
    }

    override fun playMove(x: Float, y: Float) {
        if (!aiming) return
        bx = x
        by = y
        if (abs(bx - ax) + abs(by - ay) > ui.dp(16f)) world.preview(wx(ax), wy(ay), wx(bx), wy(by), previewPieces) else previewPieces.clear()
    }

    override fun playUp(x: Float, y: Float) {
        if (!aiming) return
        aiming = false
        previewPieces.clear()
        if (abs(x - ax) + abs(y - ay) < ui.dp(16f)) return
        if (world.startCut(wx(ax), wy(ay), wx(x), wy(y))) ui.haptic(Host.HAPTIC_TICK)
    }

    private fun trace(p: FloatArray, dx: Float, dy: Float) {
        path.reset()
        var i = 0
        while (i < p.size) {
            val x = ox + p[i] * scale + dx
            val y = oy + p[i + 1] * scale + dy
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            i += 2
        }
        path.close()
    }

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val pal = ui.pal
        val body = GameColors.mix(pal.surface, info.color, 0.5f)
        val depth = ui.dp(5f)
        // A new arena grows out of its middle.
        val growing = grow > 0f
        if (growing) {
            val k = 0.6f + 0.4f * Ease.outBack(1f - grow)
            c.save()
            c.scale(k, k, ox + world.width * scale / 2f, oy + world.height * scale / 2f)
        }
        for (p in world.polys) {
            trace(p, 0f, depth)
            ui.fill.color = GameColors.shade(body, 0.6f)
            c.drawPath(path, ui.fill)
        }
        for (p in world.polys) {
            trace(p, 0f, 0f)
            ui.fill.color = body
            c.drawPath(path, ui.fill)
            ui.stroke.color = GameColors.shade(info.color, 1.25f)
            ui.stroke.strokeWidth = ui.dp(2.5f)
            c.drawPath(path, ui.stroke)
        }
        if (growing) c.restore()
        for (p in previewPieces) {
            trace(p, 0f, 0f)
            ui.fill.color = GameColors.withAlpha(pal.bad, 110)
            c.drawPath(path, ui.fill)
        }
        for (f in falling) {
            trace(f.poly, f.dx * scale, f.dy * scale)
            ui.fill.color = GameColors.withAlpha(GameColors.shade(body, 0.8f), (f.alpha * 255).toInt().coerceIn(0, 255))
            c.drawPath(path, ui.fill)
        }
        val r = world.radius * scale
        for (i in 0 until world.count) {
            val x = ox + world.mx[i] * scale
            val y = oy + world.my[i] * scale
            ui.ball(c, x, y, r, GameColors.PINK)
            ui.circle(c, x - r * 0.3f, y - r * 0.05f, r * 0.2f, WHITE)
            ui.circle(c, x + r * 0.3f, y - r * 0.05f, r * 0.2f, WHITE)
            ui.circle(c, x - r * 0.3f, y - r * 0.02f, r * 0.09f, DARK)
            ui.circle(c, x + r * 0.3f, y - r * 0.02f, r * 0.09f, DARK)
        }
        if (aiming && world.bladeEnds(wx(ax), wy(ay), wx(bx), wy(by), ends)) {
            ui.line(c, ox + ends[0] * scale, oy + ends[1] * scale, ox + ends[2] * scale, oy + ends[3] * scale, GameColors.withAlpha(pal.accent, 220), ui.dp(2f))
            ui.circle(c, ax, ay, ui.dp(5f), pal.accent)
        }
        if (world.bladeActive) {
            val t = world.bladeT.coerceAtMost(1f)
            val b = world.blade
            val tx = b[0] + (b[2] - b[0]) * t
            val ty = b[1] + (b[3] - b[1]) * t
            ui.line(c, ox + b[0] * scale, oy + b[1] * scale, ox + tx * scale, oy + ty * scale, GameColors.withAlpha(WHITE, 90), ui.dp(9f))
            ui.line(c, ox + b[0] * scale, oy + b[1] * scale, ox + tx * scale, oy + ty * scale, WHITE, ui.dp(3.5f))
        }
        // Lives sit in the corner of the field.
        for (i in 0 until world.lives) {
            ui.icon(c, Icons.HEART, play.left + ui.dp(14f) + i * ui.dp(24f), play.top + ui.dp(14f), ui.dp(20f), GameColors.RED, 2.6f)
        }
        ui.text(c, texts.get(R.string.label_level) + " " + world.level, play.right - ui.dp(6f), play.top + ui.dp(14f), ui.sp(14f), pal.textDim, Paint.Align.RIGHT, true)
        if (flash > 0f) ui.rect(c, play.left, play.top, play.right, play.bottom, GameColors.withAlpha(GameColors.RED, (flash / 0.4f * 90).toInt()))
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val DARK = 0xFF20152B.toInt()
        val SHAPE_NAMES = intArrayOf(
            R.string.slice_shape_0, R.string.slice_shape_1, R.string.slice_shape_2, R.string.slice_shape_3, R.string.slice_shape_4,
            R.string.slice_shape_5, R.string.slice_shape_6, R.string.slice_shape_7, R.string.slice_shape_8, R.string.slice_shape_9,
        )
    }
}
