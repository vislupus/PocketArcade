package com.vislupus.pocketarcade.games.cells

import android.graphics.Canvas
import android.graphics.Paint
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
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Cell Wars: drag from your cell along a road to open a stream; tap the small cross on a stream
 * (or swipe across it) to stop it. Every map is generated fresh.
 */
class CellsScreen : GameScreen(Games.CELLS) {
    private val world = CellsWorld()
    private val rng = Random(System.nanoTime())
    private val ai = CellsAi(world, rng)
    private val thinkTimer = FloatArray(6)
    private var level = 1
    private var speed = 1
    private var scale = 1f
    private var ox = 0f
    private var oy = 0f
    private var pending = true

    private var dragFrom = -1
    private var fingerX = 0f
    private var fingerY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var hintFrom = -1
    private var hintTo = -1
    private var hintTime = 0f

    private val diffOpt = GameOption("difficulty", R.string.opt_difficulty, intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard), 1)
    override val options = listOf(diffOpt)
    override val realtime = true
    override val hasHint = true
    override val mode: String get() = "d" + opt(diffOpt)

    private val speedBtn = Button(icon = Icons.FAST_FORWARD) {
        speed = if (speed == 1) 2 else 1
        toast(texts.get(R.string.cells_speed) + " x" + speed)
    }
    override val extraButton: Button get() = speedBtn

    private fun levelKey(): String = "level_d" + opt(diffOpt)

    override fun newGame() {
        level = (store.getState(info.id, levelKey())?.toIntOrNull() ?: 1).coerceIn(1, 999)
        pending = true
        tryStart()
    }

    /** The map fills the screen, so it is generated once the layout is known. */
    private fun tryStart() {
        if (!pending || play.width() <= 0f) return
        pending = false
        world.generate(level, opt(diffOpt), rng, play.height() / play.width())
        for (i in thinkTimer.indices) thinkTimer[i] = AppConfig.Cells.THINK_SECONDS[opt(diffOpt)] * (0.6f + 0.25f * i)
        dragFrom = -1
        hintFrom = -1
        shownMine = -1
        layoutPlay()
        // The map appears cell by cell; later every change of owner gets a ring and a bump.
        if (shownOwner.size != world.n) {
            shownOwner = IntArray(world.n)
            bump = FloatArray(world.n)
        }
        for (i in 0 until world.n) {
            shownOwner[i] = world.owner[i]
            bump[i] = 0f
        }
        intro = if (motion) 1f else 0f
        refreshStats()
    }

    private var shownOwner = IntArray(0)
    private var bump = FloatArray(0)
    private var intro = 0f

    /** Only the level is saved; a resumed game gets a new map of that level. */
    override fun snapshot(): Kv = Kv().put("level", level).put("diff", opt(diffOpt))

    override fun restore(kv: Kv): Boolean {
        if (kv.int("diff", -1) != opt(diffOpt)) return false
        newGame()
        return true
    }

    private var shownMine = -1
    private var shownEnemy = -1
    private var shownLevel = -1

    /** Called every frame; rebuilds the stat texts only when a number actually changed. */
    private fun refreshStats() {
        val mine = world.count(0)
        val enemy = world.enemyCells()
        if (mine == shownMine && enemy == shownEnemy && level == shownLevel) return
        shownMine = mine
        shownEnemy = enemy
        shownLevel = level
        setStats(
            texts.get(R.string.label_level), level.toString(),
            texts.get(R.string.cells_yours), mine.toString(),
            texts.get(R.string.cells_enemy), enemy.toString() + "  (" + world.opponents + ")",
        )
    }

    override fun layoutPlay() {
        tryStart()
        scale = minOf(play.width(), play.height() / world.height)
        ox = play.left + (play.width() - scale) / 2f
        oy = play.top + (play.height() - scale * world.height) / 2f
    }

    private fun sx(i: Int): Float = ox + world.x[i] * scale
    private fun sy(i: Int): Float = oy + world.y[i] * scale

    override fun updatePlay(dt: Float) {
        if (pending) return
        if (over) {
            // The last drops keep flowing behind the pause before the result card.
            world.step(dt)
            return
        }
        val diff = opt(diffOpt)
        repeat(speed) {
            world.step(dt)
            for (o in 1..world.opponents) {
                thinkTimer[o] -= dt
                if (thinkTimer[o] <= 0f) {
                    thinkTimer[o] = AppConfig.Cells.THINK_SECONDS[diff] * (0.85f + rng.nextFloat() * 0.3f)
                    if (world.count(o) > 0) ai.think(o, diff)
                }
            }
        }
        if (hintTime > 0f) hintTime -= dt
        if (intro > 0f) intro = (intro - dt * 1.4f).coerceAtLeast(0f)
        for (i in 0 until minOf(world.n, shownOwner.size)) {
            if (bump[i] > 0f) bump[i] = (bump[i] - dt * 3f).coerceAtLeast(0f)
            if (shownOwner[i] != world.owner[i]) {
                shownOwner[i] = world.owner[i]
                bump[i] = 1f
                val color = colorOf(world.owner[i])
                val r = world.radius(i) * scale
                fx.ring(sx(i), sy(i), r, r * 2.4f, color, r * 0.22f, 0.5f)
                fx.burst(sx(i), sy(i), color, 10, r * 7f, r * 0.14f)
                if (world.owner[i] == 0) ui.haptic(Host.HAPTIC_CONFIRM)
            }
        }
        // A dragged-from cell may be captured mid-gesture.
        if (dragFrom >= 0 && world.owner[dragFrom] != 0) dragFrom = -1
        refreshStats()
        if (world.playerWon()) {
            val done = level
            headline(done.toLong())
            store.putState(info.id, levelKey(), (done + 1).toString())
            finish(texts.get(R.string.result_level_done), texts.get(R.string.label_level) + ": " + done, done.toLong(), texts.get(R.string.action_next_level)) {
                level = done + 1
                pending = true
                tryStart()
            }
        } else if (world.playerLost()) {
            finish(texts.get(R.string.result_defeat), texts.get(R.string.label_level) + ": " + level, -1, texts.get(R.string.action_retry), Icons.ROTATE_CCW) {
                pending = true
                tryStart()
            }
        }
    }

    private fun nodeAt(x: Float, y: Float): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 0 until world.n) {
            val dx = sx(i) - x
            val dy = sy(i) - y
            val d = sqrt(dx * dx + dy * dy)
            val r = world.radius(i) * scale + ui.dp(12f)
            if (d < r && d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    // Lane geometry: a stream runs on the right-hand side of its road, so two opposite streams
    // on one road lie side by side instead of on top of each other.
    private var lx1 = 0f
    private var ly1 = 0f
    private var lx2 = 0f
    private var ly2 = 0f

    private fun lane(a: Int, b: Int) {
        val dx = sx(b) - sx(a)
        val dy = sy(b) - sy(a)
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        val off = ui.dp(4.5f)
        val nx = -dy / len * off
        val ny = dx / len * off
        val ra = world.radius(a) * scale * 0.85f
        val rb = world.radius(b) * scale * 0.85f
        lx1 = sx(a) + nx + dx / len * ra
        ly1 = sy(a) + ny + dy / len * ra
        lx2 = sx(b) + nx - dx / len * rb
        ly2 = sy(b) + ny - dy / len * rb
    }

    /** The player's stream whose stop handle is under the finger, or -1. */
    private fun handleAt(x: Float, y: Float): Int {
        val reach = ui.dp(20f)
        for (l in 0 until world.linkCount) {
            if (world.owner[world.linkFrom[l]] != 0) continue
            lane(world.linkFrom[l], world.linkTo[l])
            val hx = lx1 + (lx2 - lx1) * HANDLE_AT
            val hy = ly1 + (ly2 - ly1) * HANDLE_AT
            if ((hx - x) * (hx - x) + (hy - y) * (hy - y) < reach * reach) return l
        }
        return -1
    }

    override fun playDown(x: Float, y: Float) {
        if (pending) return
        hintTime = 0f
        fingerX = x
        fingerY = y
        lastX = x
        lastY = y
        dragFrom = -1
        val i = nodeAt(x, y)
        if (i >= 0 && world.owner[i] == 0) {
            dragFrom = i
            return
        }
        val handle = handleAt(x, y)
        if (handle >= 0) {
            world.cutLink(handle)
            ui.haptic(Host.HAPTIC_CONFIRM)
        }
    }

    override fun playMove(x: Float, y: Float) {
        fingerX = x
        fingerY = y
        if (dragFrom < 0 && !pending) {
            // Swiping across one of the player's streams also stops it.
            var l = 0
            while (l < world.linkCount) {
                val a = world.linkFrom[l]
                val b = world.linkTo[l]
                if (world.owner[a] == 0 && crosses(lastX, lastY, x, y, sx(a), sy(a), sx(b), sy(b))) {
                    world.cutLink(l)
                    ui.haptic(Host.HAPTIC_CONFIRM)
                } else {
                    l++
                }
            }
        }
        lastX = x
        lastY = y
    }

    override fun playUp(x: Float, y: Float) {
        val a = dragFrom
        dragFrom = -1
        if (a < 0 || world.owner[a] != 0) return
        val b = nodeAt(x, y)
        if (b < 0 || b == a) return
        val existing = world.findLink(a, b)
        when {
            existing >= 0 -> world.cutLink(existing)
            !world.road(a, b) -> toast(texts.get(R.string.cells_no_road))
            world.linksFrom(a) >= world.maxLinks(a) -> toast(texts.get(R.string.cells_no_slot))
            world.addLink(a, b) -> ui.haptic(Host.HAPTIC_CONFIRM)
        }
    }

    private fun crosses(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Boolean {
        val d1 = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
        val d2 = (bx - ax) * (dy - ay) - (by - ay) * (dx - ax)
        val d3 = (dx - cx) * (ay - cy) - (dy - cy) * (ax - cx)
        val d4 = (dx - cx) * (by - cy) - (dy - cy) * (bx - cx)
        return d1 * d2 < 0f && d3 * d4 < 0f
    }

    override fun onHint() {
        if (pending) return
        if (ai.findBest(0)) {
            hintFrom = ai.bestFrom
            hintTo = ai.bestTo
            hintTime = AppConfig.Cells.HINT_SECONDS
        } else {
            toast(texts.get(R.string.hint_none))
        }
    }

    private fun colorOf(owner: Int): Int = if (owner < 0) GameColors.NEUTRAL else TEAM[owner % TEAM.size]

    override fun drawPlay(c: Canvas) {
        if (pending) return
        val pal = ui.pal
        // Roads first: a soft bed with a lighter center line.
        val bed = GameColors.withAlpha(pal.surfaceAlt, 255)
        val dragTarget = if (dragFrom >= 0) nodeAt(fingerX, fingerY) else -1
        for (k in 0 until world.roadCount) {
            val a = world.roadA[k]
            val b = world.roadB[k]
            val fromDrag = dragFrom >= 0 && (a == dragFrom || b == dragFrom)
            ui.line(c, sx(a), sy(a), sx(b), sy(b), if (fromDrag) GameColors.withAlpha(pal.accent, 150) else bed, ui.dp(15f))
            ui.line(c, sx(a), sy(a), sx(b), sy(b), GameColors.withAlpha(pal.outline, 170), ui.dp(1.2f))
        }
        // Streams on their lanes.
        for (l in 0 until world.linkCount) {
            val a = world.linkFrom[l]
            lane(a, world.linkTo[l])
            ui.line(c, lx1, ly1, lx2, ly2, GameColors.withAlpha(colorOf(world.owner[a]), 150), ui.dp(4f))
        }
        if (hintTime > 0f && hintFrom >= 0) {
            val pulse = 150 + (kotlin.math.sin(hintTime * 9f) * 100).toInt()
            lane(hintFrom, hintTo)
            ui.line(c, lx1, ly1, lx2, ly2, GameColors.withAlpha(pal.accent, pulse), ui.dp(6f))
            ui.ring(c, sx(hintTo), sy(hintTo), world.radius(hintTo) * scale + ui.dp(6f), GameColors.withAlpha(pal.accent, pulse), ui.dp(3f))
        }
        val dr = ui.dp(3.6f)
        for (d in 0 until world.dropCount) {
            lane(world.dropFrom[d], world.dropTo[d])
            val t = world.dropT[d]
            ui.circle(c, lx1 + (lx2 - lx1) * t, ly1 + (ly2 - ly1) * t, dr, GameColors.shade(colorOf(world.dropOwner[d]), 1.3f))
        }
        // Stop handles on the player's streams.
        for (l in 0 until world.linkCount) {
            if (world.owner[world.linkFrom[l]] != 0) continue
            lane(world.linkFrom[l], world.linkTo[l])
            val hx = lx1 + (lx2 - lx1) * HANDLE_AT
            val hy = ly1 + (ly2 - ly1) * HANDLE_AT
            ui.circle(c, hx, hy, ui.dp(9.5f), pal.bg)
            ui.ring(c, hx, hy, ui.dp(9.5f), TEAM[0], ui.dp(1.8f))
            ui.icon(c, Icons.X, hx, hy, ui.dp(12f), pal.text, 3f)
        }
        if (dragFrom >= 0) {
            val ok = dragTarget >= 0 && dragTarget != dragFrom && (world.canLink(dragFrom, dragTarget) || world.findLink(dragFrom, dragTarget) >= 0)
            ui.line(c, sx(dragFrom), sy(dragFrom), fingerX, fingerY, if (ok) pal.good else GameColors.withAlpha(pal.text, 130), ui.dp(4f))
        }
        for (i in 0 until world.n) {
            var r = world.radius(i) * scale
            if (i < bump.size && bump[i] > 0f) r *= 1f + 0.22f * sin(bump[i] * 3.1416f)
            if (intro > 0f) {
                // Level start: the cells pop up one after another.
                val t = ((1f - intro) * 1.7f - i * 0.7f / world.n).coerceIn(0f, 0.45f) / 0.45f
                if (t <= 0f) continue
                r *= Ease.outBack(t)
            }
            val col = colorOf(world.owner[i])
            val reachable = dragFrom >= 0 && i != dragFrom && world.road(dragFrom, i)
            if (reachable) ui.ring(c, sx(i), sy(i), r + ui.dp(5f), GameColors.withAlpha(pal.accent, 220), ui.dp(2.5f))
            ui.ball(c, sx(i), sy(i), r, col)
            if (i == dragFrom) ui.ring(c, sx(i), sy(i), r + ui.dp(4f), pal.text, ui.dp(2.5f))
            // Fill level as a thin arc-like ring: brighter the fuller the cell is.
            val full = (world.units[i] / world.cap(i)).coerceIn(0f, 1f)
            ui.ring(c, sx(i), sy(i), r * 0.86f, GameColors.withAlpha(WHITE, (40 + full * 90).toInt()), r * 0.07f)
            ui.text(c, world.units[i].toInt().toString(), sx(i), sy(i), r * 0.78f, WHITE, Paint.Align.CENTER, true)
            // Stream slots: filled pips are streams in use.
            if (world.owner[i] == 0) {
                val slots = world.maxLinks(i)
                val used = world.linksFrom(i)
                for (k in 0 until slots) {
                    val px = sx(i) + (k - (slots - 1) / 2f) * ui.dp(9f)
                    ui.circle(c, px, sy(i) - r - ui.dp(7f), ui.dp(3f), if (k < used) pal.text else GameColors.withAlpha(pal.text, 70))
                }
            }
        }
        speedBtn.color = if (speed == 2) pal.accent else 0
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val HANDLE_AT = 0.3f
        val TEAM = intArrayOf(GameColors.BLUE, GameColors.RED, GameColors.ORANGE, GameColors.PURPLE, GameColors.GREEN, GameColors.PINK)
    }
}
