package com.vislupus.pocketarcade.games.atoms

import android.graphics.Canvas
import android.graphics.Paint
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Ease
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
 * Atoms: tap a gap in the ring to place the middle piece; a plus between equal atoms fuses them.
 *
 * The rules resolve a placement at once, but the screen replays it as a little story: the piece
 * flies to the ring, the two neighbours of the plus are pulled into it, the new element bursts
 * out, the ring closes up, and a chain continues the same way, a bit faster each time. Only then
 * the next piece appears in the middle. For that the screen keeps its own "shown" ring, which
 * follows the fusion log of [AtomsGame] step by step.
 */
class AtomsScreen : GameScreen(Games.ATOMS) {
    private val game = AtomsGame(Random(System.nanoTime()))
    private var cx = 0f
    private var cy = 0f
    private var ringR = 0f
    private var atomR = 0f

    // The ring as it is drawn; equal to the game's ring whenever nothing is playing.
    private val shown = IntArray(AppConfig.Atoms.RING_LIMIT + 2)
    private val shownId = IntArray(AppConfig.Atoms.RING_LIMIT + 2)
    private var shownCount = 0
    private var shownScore = 0L

    /** Animated place of each atom by id: [0] angle, [1] distance from the middle (share of the ring radius), [2] pop 1 -> 0. */
    private val pose = HashMap<Int, FloatArray>()
    private var moving = false

    // Replay of the fusion log: [step] is the entry being played, [phase] 0 = atoms closing in,
    // 1 = short rest while the ring closes up.
    private var step = -1
    private var phase = 0
    private var phaseT = 0f

    /** 1 -> 0 while the next middle piece pops in; it stays hidden while a reaction plays. */
    private var centerPop = 0f

    /** A piece lifted (minus) or copied (neutrino) flies from its place on the ring into the middle. */
    private var liftT = 0f
    private var liftX = 0f
    private var liftY = 0f
    private var shake = 0f

    private var aiming = false
    private val arc = android.graphics.Path()
    private var hint = Int.MIN_VALUE
    private var endPending = false

    override val hasHint = true

    private fun reacting(): Boolean = step >= 0

    /** Copies the real ring into the shown ring (used when nothing has to be replayed). */
    private fun showGame() {
        shownCount = game.count
        for (i in 0 until game.count) {
            shown[i] = game.ring[i]
            shownId[i] = game.ids[i]
        }
        shownScore = game.score
    }

    override fun newGame() {
        game.start()
        pose.clear()
        hint = Int.MIN_VALUE
        step = -1
        endPending = false
        liftT = 0f
        showGame()
        syncPoses(!motion)
        // A new game deals the atoms out of the middle.
        centerPop = if (motion) 1f else 0f
        refreshStats()
    }

    override fun snapshot(): Kv {
        val kv = Kv()
        game.save(kv)
        return kv
    }

    override fun restore(kv: Kv): Boolean {
        if (!game.load(kv)) return false
        pose.clear()
        step = -1
        endPending = false
        liftT = 0f
        centerPop = 0f
        showGame()
        syncPoses(true)
        refreshStats()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_score), shownScore.toString(),
            texts.get(R.string.atoms_count), shownCount.toString() + " / " + AppConfig.Atoms.RING_LIMIT,
            texts.get(R.string.label_best), maxOf(best() ?: 0L, shownScore).toString(),
        )
    }

    override fun layoutPlay() {
        cx = play.centerX()
        cy = play.centerY()
        ringR = minOf(play.width(), play.height()) * 0.5f - ui.dp(6f)
        atomR = ringR * 0.15f
        ringR -= atomR
    }

    private fun targetAngle(i: Int): Float = BASE + TWO_PI * i / maxOf(1, shownCount)

    /** Makes sure every shown atom has a pose; new ones fly out from the middle. */
    private fun syncPoses(snap: Boolean) {
        val keep = HashSet<Int>()
        for (i in 0 until shownCount) {
            val id = shownId[i]
            keep.add(id)
            if (pose[id] == null) pose[id] = floatArrayOf(targetAngle(i), if (snap) 1f else 0f, 0f)
        }
        val it = pose.keys.iterator()
        while (it.hasNext()) if (it.next() !in keep) it.remove()
        moving = !snap && motion
        if (!moving) for (i in 0 until shownCount) {
            val p = pose[shownId[i]] ?: continue
            p[0] = targetAngle(i)
            p[1] = 1f
        }
    }

    private fun indexOfId(id: Int): Int {
        for (i in 0 until shownCount) if (shownId[i] == id) return i
        return -1
    }

    private fun removeShown(index: Int) {
        for (k in index until shownCount - 1) {
            shown[k] = shown[k + 1]
            shownId[k] = shownId[k + 1]
        }
        shownCount--
    }

    private fun turn(from: Float, to: Float): Float {
        var d = to - from
        while (d > PI) d -= TWO_PI
        while (d < -PI) d += TWO_PI
        return d
    }

    override fun animating(): Boolean = moving || reacting() || centerPop > 0f || liftT > 0f || shake > 0f

    private fun closeSeconds(chain: Int): Float = AppConfig.Atoms.FUSE_SECONDS * maxOf(0.55f, 1f - 0.12f * chain)

    override fun updatePlay(dt: Float) {
        if (centerPop > 0f && !reacting()) centerPop = (centerPop - dt * 4.5f).coerceAtLeast(0f)
        if (liftT > 0f) liftT = (liftT - dt * 5f).coerceAtLeast(0f)
        if (shake > 0f) shake = (shake - dt * 3f).coerceAtLeast(0f)
        if (reacting()) playStep(dt)
        var any = false
        val k = (dt * 11f).coerceAtMost(1f)
        for (i in 0 until shownCount) {
            val p = pose[shownId[i]] ?: continue
            val d = turn(p[0], targetAngle(i))
            p[0] += d * k
            p[1] += (1f - p[1]) * k
            if (p[2] > 0f) p[2] = (p[2] - dt * 2.5f).coerceAtLeast(0f)
            if (abs(d) > 0.004f || abs(1f - p[1]) > 0.01f || p[2] > 0f) any = true
        }
        moving = any
        if (endPending && !reacting() && !moving) {
            endPending = false
            finish(
                texts.get(R.string.result_game_over),
                texts.get(R.string.label_score) + ": " + game.score + "\n" + texts.get(R.string.atoms_highest) + ": " +
                    AtomsGame.symbol(game.highest) + " (" + game.highest + ")",
                game.score,
            )
        }
    }

    /** Advances the replay of the current fusion step. */
    private fun playStep(dt: Float) {
        val o = step * AtomsGame.LOG_FIELDS
        val chain = game.log[o + 5]
        phaseT += dt
        if (phase == 0) {
            // Wait until the placed piece has reached the ring before the pull starts.
            if (phaseT < closeSeconds(chain)) return
            fuseNow(o, chain)
            phase = 1
            phaseT = 0f
        } else if (phaseT >= AppConfig.Atoms.FUSE_REST_SECONDS) {
            step++
            phase = 0
            phaseT = 0f
            if (step >= game.logCount) endReaction()
        }
    }

    /** The two neighbours have reached the plus: they vanish and the new element bursts out. */
    private fun fuseNow(o: Int, chain: Int) {
        val at = indexOfId(game.log[o])
        val li = indexOfId(game.log[o + 1])
        val ri = indexOfId(game.log[o + 2])
        if (at < 0 || li < 0 || ri < 0) {
            // The shown ring lost track (should not happen): fall back to the real ring.
            endReaction()
            return
        }
        val value = game.log[o + 3]
        val gain = game.log[o + 4]
        val p = pose[shownId[at]]
        val a = p?.get(0) ?: targetAngle(at)
        val x = cx + cos(a) * ringR
        val y = cy + sin(a) * ringR
        // The new element has been growing underneath; now the melted atoms are gone and it stays
        // where the fusion happened. Only a soft ring marks the moment.
        shown[at] = value
        // A short glow travels with the new atom while the ring closes up.
        p?.set(2, 1f)
        removeShown(maxOf(li, ri))
        removeShown(minOf(li, ri))
        shownScore += gain
        val color = colorOf(value)
        if (chain >= 1) fx.burst(x, y, color, 6 + 2 * minOf(chain, 4), atomR * 2.5f, atomR * 0.1f, 0f, 0.35f)
        // The points appear on the inside of the ring, where no atom covers them.
        val tx = cx + cos(a) * ringR * 0.62f
        val ty = cy + sin(a) * ringR * 0.62f
        fx.text(tx, ty, "+$gain" + (if (chain >= 1) "  x" + (chain + 1) else ""), if (chain >= 1) ui.pal.accent else ui.pal.text, ui.sp(if (chain >= 1) 26f else 20f), 1f)
        if (chain >= 2) pulseStat(0)
        shake = if (chain >= 1) 1f else 0.5f
        ui.haptic(if (chain >= 1) Host.HAPTIC_STRONG else Host.HAPTIC_CONFIRM)
        syncPoses(false)
        refreshStats()
    }

    private fun endReaction() {
        step = -1
        showGame()
        syncPoses(false)
        centerPop = 1f
        refreshStats()
        afterPlacement()
    }

    private fun afterPlacement() {
        if (game.over) {
            endPending = true
        } else if (game.center == AtomsGame.MINUS) {
            toast(texts.get(R.string.atoms_tip_minus))
        } else if (game.center == AtomsGame.NEUTRINO) {
            toast(texts.get(R.string.atoms_tip_neutrino))
        }
    }

    private fun gapAt(x: Float, y: Float): Int {
        if (game.count == 0) return 0
        var a = atan2(y - cy, x - cx) - BASE
        while (a < 0f) a += TWO_PI
        val slot = floor(a / (TWO_PI / game.count)).toInt().coerceIn(0, game.count - 1)
        return slot + 1
    }

    private fun atomAt(x: Float, y: Float): Int {
        var best = -1
        var bestD = atomR * 1.7f
        for (i in 0 until game.count) {
            val a = targetAngle(i)
            val dx = cx + cos(a) * ringR - x
            val dy = cy + sin(a) * ringR - y
            val d = sqrt(dx * dx + dy * dy)
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    private fun special(): Boolean = game.center == AtomsGame.MINUS || game.center == AtomsGame.NEUTRINO

    override fun playDown(x: Float, y: Float) {
        if (reacting() || endPending) return
        hint = Int.MIN_VALUE
        aiming = true
    }

    override fun playUp(x: Float, y: Float) {
        if (!aiming) return
        aiming = false
        if (reacting() || endPending) return
        val inMiddle = (x - cx) * (x - cx) + (y - cy) * (y - cy) < atomR * atomR * 4f
        if (special()) {
            if (inMiddle && game.center == AtomsGame.MINUS) {
                game.convertMinus()
                centerPop = if (motion) 1f else 0f
                fx.ring(cx, cy, atomR, atomR * 2.4f, GameColors.RED, atomR * 0.2f, 0.4f)
                ui.haptic(Host.HAPTIC_CONFIRM)
            } else {
                val i = atomAt(x, y)
                if (i >= 0) {
                    val a = targetAngle(i)
                    liftX = cx + cos(a) * ringR
                    liftY = cy + sin(a) * ringR
                }
                val byMinus = game.center == AtomsGame.MINUS
                if (i >= 0 && game.take(i)) {
                    ui.haptic(Host.HAPTIC_TICK)
                    if (byMinus) toast(texts.get(R.string.atoms_tip_sacrifice))
                    liftT = if (motion) 1f else 0f
                    fx.ring(liftX, liftY, atomR * 0.6f, atomR * 1.8f, colorOf(game.center), atomR * 0.16f, 0.35f)
                    showGame()
                    syncPoses(false)
                } else {
                    toast(texts.get(if (game.center == AtomsGame.MINUS) R.string.atoms_tip_minus else R.string.atoms_tip_neutrino))
                }
            }
            refreshStats()
            return
        }
        if (inMiddle) {
            // A picked-up atom tapped in the middle is sacrificed for a plus.
            if (game.canMakePlus) {
                val was = game.center
                game.convertMinus()
                fx.pop(cx, cy, atomR * 1.3f, colorOf(was), seconds = 0.25f)
                fx.burst(cx, cy, colorOf(was), 10, atomR * 4f, atomR * 0.12f)
                fx.ring(cx, cy, atomR, atomR * 2.2f, GameColors.RED, atomR * 0.18f, 0.35f)
                centerPop = if (motion) 1f else 0f
                ui.haptic(Host.HAPTIC_CONFIRM)
            }
            return
        }
        // Build the ring as it looks right after the piece lands, before anything fuses.
        val gap = gapAt(x, y).coerceIn(0, game.count)
        val n = game.count
        for (i in 0 until n) {
            val at = if (i < gap) i else i + 1
            shown[at] = game.ring[i]
            shownId[at] = game.ids[i]
        }
        shown[gap] = game.center
        shownId[gap] = game.centerId
        val scoreBefore = game.score
        if (!game.insert(gap)) {
            showGame()
            return
        }
        shownCount = n + 1
        shownScore = scoreBefore
        liftT = 0f
        if (game.logCount > 0 && motion) {
            syncPoses(false)
            step = 0
            phase = 0
            // The first pull waits a moment longer, until the piece has arrived on the ring.
            phaseT = -AppConfig.Atoms.PLACE_SECONDS
            ui.haptic(Host.HAPTIC_TICK)
        } else {
            if (game.logCount > 0) {
                ui.haptic(if (game.lastChain >= 2) Host.HAPTIC_STRONG else Host.HAPTIC_CONFIRM)
                toast("+" + game.lastGain + (if (game.lastChain >= 2) "  (x" + game.lastChain + ")" else ""))
            } else {
                ui.haptic(Host.HAPTIC_TICK)
            }
            showGame()
            syncPoses(false)
            centerPop = if (motion) 1f else 0f
            afterPlacement()
        }
        refreshStats()
    }

    override fun onHint() {
        if (!reacting()) hint = game.advise()
    }

    private fun colorOf(v: Int): Int = when (v) {
        AtomsGame.PLUS -> GameColors.RED
        AtomsGame.DARK -> 0xFF30263F.toInt()
        AtomsGame.MINUS -> GameColors.BLUE
        AtomsGame.NEUTRINO -> 0xFFE9EDF5.toInt()
        else -> ELEMENT_COLORS[(v - 1) % ELEMENT_COLORS.size]
    }

    /** One atom: shadow below, light along the upper rim, and nothing shiny behind the letters. */
    private fun drawPiece(c: Canvas, x: Float, y: Float, r: Float, v: Int) {
        ui.ball(c, x, y, r, colorOf(v), spot = false)
        val label = when (v) {
            AtomsGame.PLUS, AtomsGame.DARK -> "+"
            AtomsGame.MINUS -> "−"
            AtomsGame.NEUTRINO -> "ν"
            else -> AtomsGame.symbol(v)
        }
        val fg = if (v == AtomsGame.NEUTRINO) 0xFF1B2230.toInt() else WHITE
        val size = if (v <= 0) r * 1.25f else if (label.length > 1) r * 0.82f else r * 1.0f
        ui.text(c, label, x, y - (if (v > 0) r * 0.12f else 0f), size, fg, Paint.Align.CENTER, true)
        if (v > 0) ui.text(c, v.toString(), x, y + r * 0.52f, r * 0.42f, GameColors.withAlpha(fg, 200), Paint.Align.CENTER, false)
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        // A fusion gives the whole ring a small jolt.
        val jolt = if (shake > 0f) sin(shake * 28f) * shake * atomR * 0.1f else 0f
        c.save()
        c.translate(jolt, -jolt * 0.6f)
        // The ring track; it turns red as the ring fills up.
        val danger = ((shownCount - 12) / 6f).coerceIn(0f, 1f)
        ui.ring(c, cx, cy, ringR, GameColors.mix(pal.surface, pal.bad, danger * 0.7f), atomR * 2.3f)
        ui.ring(c, cx, cy, ringR, GameColors.withAlpha(pal.outline, 120), ui.dp(1.2f))
        if (!reacting()) drawGroups(c)
        // While a fusion closes in: which atoms are being pulled, toward which angle, how far.
        var pullA = 0
        var pullB = 0
        var pullTo = 0f
        var pull = 0f
        var plusId = 0
        if (reacting() && phase == 0 && phaseT > 0f) {
            val o = step * AtomsGame.LOG_FIELDS
            plusId = game.log[o]
            pullA = game.log[o + 1]
            pullB = game.log[o + 2]
            pullTo = pose[plusId]?.get(0) ?: 0f
            pull = Ease.inOut(phaseT / closeSeconds(game.log[o + 5]))
            // The new element forms underneath, in the place of the plus.
            val pp = pose[plusId]
            if (pp != null) {
                val x = cx + cos(pp[0]) * ringR * pp[1]
                val y = cy + sin(pp[0]) * ringR * pp[1]
                drawPiece(c, x, y, atomR * (0.55f + 0.45f * pull), game.log[o + 3])
            }
        }
        for (pass in 0..1) {
            for (i in 0 until shownCount) {
                val id = shownId[i]
                val pulled = pull > 0f && (id == pullA || id == pullB)
                // Pulled atoms are drawn first so they slide under the plus.
                if (pulled != (pass == 0)) continue
                val p = pose[id] ?: continue
                var a = p[0]
                var r = atomR
                if (pulled) {
                    // The two neighbours slide onto the plus and melt into the new element.
                    a += turn(a, pullTo) * pull
                    r *= 1f - 0.85f * pull
                } else if (id == plusId && pull > 0f) {
                    // The plus shrinks away and uncovers the new element below it.
                    r *= 1f - pull
                }
                if (r < atomR * 0.06f) continue
                val x = cx + cos(a) * ringR * p[1]
                val y = cy + sin(a) * ringR * p[1]
                if (p[2] > 0f && !pulled) ui.circle(c, x, y, r * 1.4f, GameColors.withAlpha(colorOf(shown[i]), (p[2] * 110).toInt()))
                drawPiece(c, x, y, r, shown[i])
                if (!reacting() && hint < 0 && hint != Int.MIN_VALUE && -hint - 1 == i) ui.ring(c, x, y, atomR * 1.15f, pal.accent, ui.dp(3f))
            }
        }
        if (hint > 0 && game.count > 0 && !reacting()) {
            val a = BASE + TWO_PI * (hint - 1 - 0.5f) / game.count
            ui.circle(c, cx + cos(a) * ringR, cy + sin(a) * ringR, atomR * 0.5f, pal.accent)
            ui.ring(c, cx + cos(a) * ringR, cy + sin(a) * ringR, atomR * 0.85f, pal.accent, ui.dp(2.5f))
        }
        if (!game.over && !reacting()) {
            if (hint == 0) ui.ring(c, cx, cy, atomR * 1.6f, pal.accent, ui.dp(3f))
            // The middle piece pops in; a lifted or copied atom flies in from its place on the ring.
            val k = if (centerPop > 0f) Ease.outBack(1f - centerPop) else 1f
            val f = Ease.inOut(liftT)
            val mx = cx + (liftX - cx) * f
            val my = cy + (liftY - cy) * f
            val mr = atomR * (1.3f - 0.3f * f) * k
            if (k > 0.05f) drawPiece(c, mx, my, mr, game.center)
            // An atom picked up with a minus can be sacrificed: a red ring and badge say so.
            if (game.canMakePlus && game.center > 0 && liftT <= 0f) {
                ui.ring(c, cx, cy, mr * 1.22f, GameColors.withAlpha(GameColors.RED, 200), ui.dp(2.5f))
                val bx = cx + mr * 0.8f
                val by = cy - mr * 0.8f
                ui.circle(c, bx, by, mr * 0.34f, GameColors.RED)
                ui.text(c, "+", bx, by, mr * 0.5f, WHITE, Paint.Align.CENTER, true)
            }
        }
        c.restore()
    }

    /**
     * Arcs behind every group that a plus would fuse: for each gap whose two neighbours are equal,
     * one arc per matching pair, from the inner pair outward. Arcs of different groups overlap, and
     * the inner part of a long group is covered several times, so the best gaps glow the most.
     */
    private fun drawGroups(c: Canvas) {
        val n = shownCount
        if (n < 2) return
        val paint = ui.stroke
        val oldWidth = paint.strokeWidth
        paint.strokeWidth = atomR * 2.45f
        for (g in 0 until n) {
            var l = g
            var r = (g + 1) % n
            var depth = 0
            while ((depth + 1) * 2 <= n && shown[l] > 0 && shown[l] == shown[r]) {
                val pl = pose[shownId[l]]
                val pr = pose[shownId[r]]
                if (pl == null || pr == null) break
                var sweep = pr[0] - pl[0]
                while (sweep <= 0f) sweep += TWO_PI
                while (sweep > TWO_PI) sweep -= TWO_PI
                arc.rewind()
                val steps = maxOf(4, (sweep / 0.06f).toInt())
                for (k in 0..steps) {
                    val a = pl[0] + sweep * k / steps
                    val x = cx + cos(a) * ringR
                    val y = cy + sin(a) * ringR
                    if (k == 0) arc.moveTo(x, y) else arc.lineTo(x, y)
                }
                paint.color = GameColors.withAlpha(colorOf(shown[l]), ARC_ALPHA)
                c.drawPath(arc, paint)
                depth++
                l = (l - 1 + n) % n
                r = (r + 1) % n
            }
        }
        paint.strokeWidth = oldWidth
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val ARC_ALPHA = 70
        const val PI = 3.1415927f
        const val TWO_PI = 6.2831855f
        const val BASE = -1.5707964f
        val ELEMENT_COLORS = intArrayOf(
            0xFF4D9BFF.toInt(), 0xFFFF7AC2.toInt(), 0xFF3DDC97.toInt(), 0xFFFF9645.toInt(), 0xFF9B7BFF.toInt(),
            0xFF2CC7C9.toInt(), 0xFFE5B93C.toInt(), 0xFFEF6F6C.toInt(), 0xFF6FBF4A.toInt(), 0xFF7E8CE0.toInt(),
            0xFFD9719A.toInt(), 0xFF3FA7D6.toInt(),
        )
    }
}
