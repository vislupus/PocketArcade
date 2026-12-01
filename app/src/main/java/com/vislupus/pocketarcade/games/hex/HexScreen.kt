package com.vislupus.pocketarcade.games.hex

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.Button
import com.vislupus.pocketarcade.engine.Dialog
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Hex Link: drag panels onto the board, tap a panel to reorder its elements, drag merge panels from the gauges. */
class HexScreen : GameScreen(Games.HEX) {
    private val board = HexBoard(Random(System.nanoTime()))
    private val ai = HexAi(board)
    private val hexPath = Path()

    private var s = 0f
    private var bx = 0f
    private var by = 0f
    private val slots = Array(3) { RectF() }
    private val gauges = Array(3) { RectF() }

    // Drag state: kind 0 = none, 1 = hand piece, 2 = merge panel.
    private var dragKind = 0
    private var dragIndex = 0
    private var dragX = 0f
    private var dragY = 0f
    private var downX = 0f
    private var downY = 0f
    private var movedFar = false
    private var snapCell = -1
    private var hint: HexMove? = null

    override val hasHint = true
    private var captionH = 0f

    // ---- Animation state -----------------------------------------------------------------
    /** Per cell: 1 -> 0 while a freshly placed panel pops in. */
    private val popIn = FloatArray(board.count)

    /** Per cell: 1 -> 0 while a linked panel pulses, after waiting [pulseDelay] seconds. */
    private val pulse = FloatArray(board.count)
    private val pulseDelay = FloatArray(board.count)
    private val depth = IntArray(board.count)
    private val queue = IntArray(board.count)

    /** Panels flying into a merge: start positions and values; [fly] runs 0 -> 1. */
    private val flyX = FloatArray(board.count)
    private val flyY = FloatArray(board.count)
    private val flyValue = IntArray(board.count)
    private var flyCount = 0
    private var fly = 1f
    private var flyTarget = -1
    private var flyColor = 0
    private var flyGain = 0

    /** Points travelling from the board to a gauge: start, element, wait and progress. */
    private val moteX = FloatArray(MOTES)
    private val moteY = FloatArray(MOTES)
    private val moteTo = IntArray(MOTES)
    private val moteWait = FloatArray(MOTES)
    private val moteT = FloatArray(MOTES)
    private var motes = 0

    /** What the gauges show: they fill smoothly and hand out the merge panel when full. */
    private val shownGauge = FloatArray(3)
    private val shownLevel = IntArray(3)
    private val tokenPop = FloatArray(3)
    private var busy = false

    private fun syncGauges() {
        for (i in 0 until 3) {
            shownLevel[i] = board.level[i]
            shownGauge[i] = (board.gauge[i].toFloat() / board.gaugeNeed(i)).coerceIn(0f, 1f)
            tokenPop[i] = 0f
        }
        popIn.fill(0f)
        pulse.fill(0f)
        motes = 0
        fly = 1f
        flyTarget = -1
        busy = false
    }

    override fun newGame() {
        board.start()
        dragKind = 0
        hint = null
        syncGauges()
        refreshStats()
    }

    override fun animating(): Boolean = busy

    override fun updatePlay(dt: Float) {
        if (!busy) return
        var any = false
        for (i in 0 until board.count) {
            if (popIn[i] > 0f) {
                popIn[i] = (popIn[i] - dt * 5f).coerceAtLeast(0f)
                any = true
            }
            if (pulse[i] > 0f) {
                if (pulseDelay[i] > 0f) pulseDelay[i] -= dt else pulse[i] = (pulse[i] - dt * 3.4f).coerceAtLeast(0f)
                any = true
            }
        }
        if (fly < 1f) {
            fly = (fly + dt / FLY_SECONDS).coerceAtMost(1f)
            any = true
            if (fly >= 1f && flyTarget >= 0) {
                // The panels have arrived: the merged panel pops up in their place.
                val x = px(board.cellQ[flyTarget], board.cellR[flyTarget])
                val y = py(board.cellR[flyTarget])
                popIn[flyTarget] = 1f
                fx.ring(x, y, s * 0.6f, s * 2.4f, COLORS[flyColor], s * 0.22f, 0.5f)
                fx.burst(x, y, COLORS[flyColor], 14, s * 5f, s * 0.1f)
                fx.text(x, y - s, "+$flyGain", ui.pal.text, ui.sp(26f), 1f)
                ui.haptic(Host.HAPTIC_CONFIRM)
                flyTarget = -1
            }
        }
        var k = 0
        while (k < motes) {
            if (moteWait[k] > 0f) moteWait[k] -= dt else moteT[k] += dt / MOTE_SECONDS
            if (moteT[k] >= 1f) {
                val last = --motes
                moteX[k] = moteX[last]; moteY[k] = moteY[last]; moteTo[k] = moteTo[last]; moteWait[k] = moteWait[last]; moteT[k] = moteT[last]
            } else {
                k++
            }
        }
        if (motes > 0) any = true
        for (i in 0 until 3) {
            if (tokenPop[i] > 0f) {
                tokenPop[i] = (tokenPop[i] - dt * 3f).coerceAtLeast(0f)
                any = true
            }
            // The gauge waits for the first points to arrive, then fills; a full gauge empties
            // again and hands out its merge panel with a ring.
            if (motes > 0 && moteT[0] < 0.6f && shownLevel[i] == board.level[i]) continue
            if (shownLevel[i] < board.level[i]) {
                shownGauge[i] += dt * 2.6f
                if (shownGauge[i] >= 1f) {
                    shownGauge[i] = 0f
                    shownLevel[i]++
                    tokenPop[i] = 1f
                    val g = gauges[i]
                    val hs = g.height() * 0.34f
                    fx.ring(g.right - hs * 1.35f, g.centerY(), hs * 0.5f, hs * 2.6f, COLORS[i], ui.dp(4f), 0.6f)
                    fx.burst(g.right - hs * 1.35f, g.centerY(), COLORS[i], 12, ui.dp(150f), ui.dp(3f))
                    ui.haptic(Host.HAPTIC_STRONG)
                }
                any = true
            } else {
                val target = (board.gauge[i].toFloat() / board.gaugeNeed(i)).coerceIn(0f, 1f)
                val d = target - shownGauge[i]
                if (abs(d) > 0.004f) {
                    shownGauge[i] += d * minOf(1f, dt * 7f)
                    any = true
                } else {
                    shownGauge[i] = target
                }
            }
        }
        busy = any
    }

    /**
     * After a placement: every panel of a scoring group pulses in a wave that starts at the new
     * panels, and points fly from the group to the gauge of its element.
     */
    private fun animatePlacement(placed: IntArray, n: Int, gained: IntArray) {
        if (!motion) {
            syncGauges()
            return
        }
        busy = true
        for (k in 0 until n) popIn[placed[k]] = 1f
        depth.fill(-1)
        for (k in 0 until n) {
            val start = placed[k]
            if (depth[start] >= 0) continue
            // Breadth-first over the same-colored group, remembering how far each panel is.
            var head = 0
            var tail = 0
            var sum = 0
            queue[tail++] = start
            depth[start] = 0
            while (head < tail) {
                val i = queue[head++]
                sum += board.value[i]
                for (j in board.neighbors[i]) if (depth[j] < 0 && board.color[j] == board.color[start]) {
                    depth[j] = depth[i] + 1
                    queue[tail++] = j
                }
            }
            if (sum < com.vislupus.pocketarcade.config.AppConfig.Hex.LINK_MIN_VALUE) continue
            val element = board.color[start]
            for (m in 0 until tail) {
                val i = queue[m]
                pulse[i] = 1f
                pulseDelay[i] = 0.16f + depth[i] * 0.06f
                if (gained[element] > 0 && motes < MOTES && m < 10) {
                    val k2 = motes++
                    moteX[k2] = px(board.cellQ[i], board.cellR[i])
                    moteY[k2] = py(board.cellR[i])
                    moteTo[k2] = element
                    moteWait[k2] = 0.3f + m * 0.035f
                    moteT[k2] = 0f
                }
            }
        }
    }

    override fun snapshot(): Kv {
        val kv = Kv()
        board.save(kv)
        return kv
    }

    override fun restore(kv: Kv): Boolean {
        if (!board.load(kv)) return false
        syncGauges()
        refreshStats()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_score), board.score.toString(),
            texts.get(R.string.label_best), maxOf(best() ?: 0L, board.score).toString(),
        )
    }

    override fun layoutPlay() {
        val span = board.radius * 2 + 1
        val gap = ui.dp(10f)
        val gaugeH = ui.dp(58f)
        val trayH = minOf(ui.dp(118f), play.height() * 0.2f)
        captionH = ui.sp(12f) * 1.6f
        val boardH = play.height() - gaugeH - trayH - gap * 2 - captionH * 2
        s = minOf(play.width() / (span * SQRT3), boardH / (span * 1.5f + 0.5f))
        bx = play.centerX()
        by = play.top + boardH / 2f
        val gy = play.top + boardH + gap + captionH
        val cw = (play.width() - gap * 2) / 3f
        for (i in 0 until 3) {
            gauges[i].set(play.left + i * (cw + gap), gy, play.left + i * (cw + gap) + cw, gy + gaugeH)
            slots[i].set(play.left + i * (cw + gap), gy + gaugeH + gap + captionH, play.left + i * (cw + gap) + cw, play.bottom)
        }
    }

    private fun px(q: Int, r: Int): Float = bx + s * SQRT3 * (q + r / 2f)
    private fun py(r: Int): Float = by + s * 1.5f * r

    private fun nearestCell(x: Float, y: Float): Int {
        var best = -1
        var bestD = s * s
        for (i in 0 until board.count) {
            val dx = px(board.cellQ[i], board.cellR[i]) - x
            val dy = py(board.cellR[i]) - y
            val d = dx * dx + dy * dy
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    /** Pixel offset of a piece's origin cell from its visual center. */
    private fun originDx(p: HexPiece, size: Float): Float {
        var sum = 0f
        for (i in 0 until p.size) sum += SQRT3 * (p.dq(i) + p.dr(i) / 2f)
        return -sum / p.size * size
    }

    private fun originDy(p: HexPiece, size: Float): Float {
        var sum = 0f
        for (i in 0 until p.size) sum += 1.5f * p.dr(i)
        return -sum / p.size * size
    }

    override fun playDown(x: Float, y: Float) {
        hint = null
        dragKind = 0
        downX = x
        downY = y
        movedFar = false
        snapCell = -1
        for (i in 0 until 3) {
            if (slots[i].contains(x, y) && board.hand[i] != null) {
                dragKind = 1
                dragIndex = i
            } else if (gauges[i].contains(x, y)) {
                if (board.merges[i] > 0) {
                    dragKind = 2
                    dragIndex = i
                } else {
                    toast(texts.get(R.string.hex_no_merge))
                }
            }
        }
        dragX = x
        dragY = y
    }

    private fun liftY(y: Float): Float = y - s * 2.1f

    override fun playMove(x: Float, y: Float) {
        if (dragKind == 0) return
        dragX = x
        dragY = y
        if (abs(x - downX) > ui.dp(10f) || abs(y - downY) > ui.dp(10f)) movedFar = true
        snapCell = -1
        if (!movedFar) return
        if (dragKind == 1) {
            val p = board.hand[dragIndex] ?: return
            val cell = nearestCell(x + originDx(p, s), liftY(y) + originDy(p, s))
            if (cell >= 0 && board.fits(p, board.cellQ[cell], board.cellR[cell])) snapCell = cell
        } else {
            val cell = nearestCell(x, liftY(y))
            if (cell >= 0 && board.mergeGain(dragIndex, cell) > 0) snapCell = cell
        }
    }

    override fun playUp(x: Float, y: Float) {
        val kind = dragKind
        dragKind = 0
        if (kind == 1) {
            val p = board.hand[dragIndex] ?: return
            if (!movedFar) {
                if (p.size > 1) {
                    board.hand[dragIndex] = p.rotated()
                    ui.haptic(Host.HAPTIC_TICK)
                }
                return
            }
            if (snapCell < 0) {
                ui.haptic(Host.HAPTIC_REJECT)
                return
            }
            val piece = p
            val q0 = board.cellQ[snapCell]
            val r0 = board.cellR[snapCell]
            val before = IntArray(3) { board.gauge[it] + board.level[it] * 100000 }
            val res = board.place(dragIndex, q0, r0) ?: return
            val placed = IntArray(piece.size) { board.at(q0 + piece.dq(it), r0 + piece.dr(it)) }
            val gained = IntArray(3) { board.gauge[it] + board.level[it] * 100000 - before[it] }
            animatePlacement(placed, piece.size, gained)
            if (res.points > 0) {
                fx.text(
                    px(q0, r0), py(r0) - s, "+" + res.points + (if (res.multiplier > 1) "  x" + res.multiplier else ""),
                    if (res.multiplier > 1) ui.pal.accent else ui.pal.text, ui.sp(if (res.multiplier > 1) 28f else 22f), 1f,
                )
            }
            ui.haptic(if (res.points > 0) Host.HAPTIC_CONFIRM else Host.HAPTIC_TICK)
            if (res.leveled > 0) {
                toast(texts.get(R.string.hex_merge_earned))
                // The first merge panel comes with a one-time explanation of where it is and what it does.
                if (app.settings.option(info.id, "merge_tip", 0, 2) == 0) {
                    app.settings.setOption(info.id, "merge_tip", 1)
                    val ok = Button(label = texts.get(R.string.action_got_it), style = Button.STYLE_ACCENT) { dismissDialog() }
                    show(Dialog(texts.get(R.string.hex_tip_title), texts.get(R.string.hex_tip_body), listOf(ok), true))
                }
            }
            afterMove()
        } else if (kind == 2) {
            if (!movedFar) {
                toast(texts.get(R.string.hex_merge_drag))
                return
            }
            if (snapCell < 0) {
                ui.haptic(Host.HAPTIC_REJECT)
                return
            }
            // Remember the panels that are about to be absorbed: they fly into the merge cell.
            board.mergeGain(dragIndex, snapCell)
            flyCount = 0
            for (k in 0 until board.count) if (board.marked(k)) {
                flyX[flyCount] = px(board.cellQ[k], board.cellR[k])
                flyY[flyCount] = py(board.cellR[k])
                flyValue[flyCount] = board.value[k]
                flyCount++
            }
            val target = snapCell
            val v = board.merge(dragIndex, snapCell)
            if (v > 0) {
                if (motion) {
                    fly = 0f
                    flyTarget = target
                    flyColor = dragIndex
                    flyGain = v
                    busy = true
                    ui.haptic(Host.HAPTIC_TICK)
                } else {
                    ui.haptic(Host.HAPTIC_CONFIRM)
                    toast("+$v")
                }
                afterMove()
            }
        }
        snapCell = -1
    }

    private fun afterMove() {
        snapCell = -1
        refreshStats()
        if (board.isOver()) {
            finish(texts.get(R.string.result_game_over), texts.get(R.string.label_score) + ": " + board.score, board.score)
        }
    }

    override fun onHint() {
        val m = ai.best()
        if (m == null) {
            toast(texts.get(R.string.hint_none))
            return
        }
        if (!m.merge) {
            // Apply the suggested element order so the outline matches what the player holds.
            repeat(m.turns) { board.hand[m.slot] = board.hand[m.slot]?.rotated() }
        }
        hint = m
    }

    private fun hex(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, stroke: Boolean = false, width: Float = 0f) {
        hexPath.reset()
        for (i in 0 until 6) {
            val ang = (Math.PI / 3.0 * i + Math.PI / 6.0).toFloat()
            val x = cx + cos(ang) * r
            val y = cy + sin(ang) * r
            if (i == 0) hexPath.moveTo(x, y) else hexPath.lineTo(x, y)
        }
        hexPath.close()
        if (stroke) {
            ui.stroke.color = color
            ui.stroke.strokeWidth = width
            c.drawPath(hexPath, ui.stroke)
        } else {
            ui.fill.color = color
            c.drawPath(hexPath, ui.fill)
        }
    }

    private fun panel(c: Canvas, cx: Float, cy: Float, size: Float, element: Int, value: Int, alpha: Int = 255) {
        val color = GameColors.withAlpha(COLORS[element], alpha)
        hex(c, cx, cy + size * 0.1f, size * 0.9f, GameColors.withAlpha(GameColors.shade(COLORS[element], 0.68f), alpha))
        hex(c, cx, cy - size * 0.02f, size * 0.9f, color)
        if (value > 1) {
            ui.text(c, value.toString(), cx, cy - size * 0.03f, size * (if (value > 99) 0.62f else 0.8f), GameColors.withAlpha(WHITE, alpha), Paint.Align.CENTER, true)
        } else {
            ui.circle(c, cx, cy - size * 0.02f, size * 0.26f, GameColors.withAlpha(WHITE, alpha * 150 / 255))
        }
    }

    private fun drawPiece(c: Canvas, p: HexPiece, cx: Float, cy: Float, size: Float, alpha: Int = 255) {
        val ox = cx + originDx(p, size)
        val oy = cy + originDy(p, size)
        for (i in 0 until p.size) {
            panel(c, ox + size * SQRT3 * (p.dq(i) + p.dr(i) / 2f), oy + size * 1.5f * p.dr(i), size, p.colors[i], 1, alpha)
        }
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        for (i in 0 until board.count) {
            val cx = px(board.cellQ[i], board.cellR[i])
            val cy = py(board.cellR[i])
            if (board.color[i] < 0 || i == flyTarget) {
                hex(c, cx, cy, s * 0.9f, pal.surface)
                continue
            }
            var k = 1f
            var glow = 0f
            if (popIn[i] > 0f) k = 0.45f + 0.55f * Ease.outBack(1f - popIn[i])
            if (pulse[i] > 0f && pulseDelay[i] <= 0f) {
                val wave = sin((1f - pulse[i]) * 3.1416f)
                k *= 1f + 0.16f * wave
                glow = wave
            }
            if (k < 1f) hex(c, cx, cy, s * 0.9f, pal.surface)
            panel(c, cx, cy, s * k, board.color[i], board.value[i])
            if (glow > 0f) hex(c, cx, cy - s * k * 0.02f, s * k * 0.9f, GameColors.withAlpha(WHITE, (glow * 120).toInt()))
        }
        // Panels on their way into a merge shrink as they close in on the target cell.
        if (fly < 1f && flyTarget >= 0) {
            val tx = px(board.cellQ[flyTarget], board.cellR[flyTarget])
            val ty = py(board.cellR[flyTarget])
            val e = Ease.inCubic(fly)
            for (k in 0 until flyCount) {
                panel(c, flyX[k] + (tx - flyX[k]) * e, flyY[k] + (ty - flyY[k]) * e, s * (1f - 0.35f * e), flyColor, flyValue[k])
            }
        }
        val h = hint
        if (h != null) {
            if (h.merge) {
                hex(c, px(h.q, h.r), py(h.r), s * 0.9f, pal.text, true, ui.dp(3f))
            } else {
                val p = board.hand[h.slot]
                if (p != null) for (i in 0 until p.size) hex(c, px(h.q + p.dq(i), h.r + p.dr(i)), py(h.r + p.dr(i)), s * 0.9f, pal.text, true, ui.dp(3f))
            }
        }
        // Captions tell what the two rows are for; the merge row is the part people miss.
        ui.text(c, texts.get(R.string.hex_caption_merge), play.left + ui.dp(4f), gauges[0].top - captionH / 2f, ui.sp(12f), pal.textDim, Paint.Align.LEFT, true, play.width() - ui.dp(8f))
        ui.text(c, texts.get(R.string.hex_caption_tray), play.left + ui.dp(4f), slots[0].top - captionH / 2f, ui.sp(12f), pal.textDim, Paint.Align.LEFT, true, play.width() - ui.dp(8f))
        // Gauges: element progress and level on the left, the merge panels in stock on the right.
        for (i in 0 until 3) {
            val g = gauges[i]
            // A panel that the filling gauge has not handed out yet is not shown as in stock.
            val stock = (board.merges[i] - (board.level[i] - shownLevel[i])).coerceAtLeast(0)
            val has = stock > 0
            ui.round(c, g.left, g.top, g.right, g.bottom, ui.dp(14f), pal.surface)
            if (has) ui.roundStroke(c, g.left, g.top, g.right, g.bottom, ui.dp(14f), COLORS[i], ui.dp(2f))
            if (h != null && h.merge && h.slot == i) ui.roundStroke(c, g.left, g.top, g.right, g.bottom, ui.dp(14f), pal.text, ui.dp(3f))
            val hx = g.right - g.height() * 0.34f * 1.35f
            val hs = g.height() * 0.34f * (if (tokenPop[i] > 0f) 0.5f + 0.5f * Ease.outBack(1f - tokenPop[i]) else 1f)
            if (dragKind == 2 && dragIndex == i && movedFar && stock <= 1) {
                hex(c, hx, g.centerY(), hs * 0.9f, pal.outline, true, ui.dp(1.5f))
            } else if (has) {
                hex(c, hx, g.centerY() + hs * 0.1f, hs * 0.9f, GameColors.shade(COLORS[i], 0.68f))
                hex(c, hx, g.centerY() - hs * 0.02f, hs * 0.9f, COLORS[i])
                ui.icon(c, Icons.LAYERS, hx, g.centerY() - hs * 0.02f, hs * 1.05f, WHITE, 2.2f)
                if (stock > 1) {
                    ui.circle(c, hx + hs * 0.8f, g.centerY() - hs * 0.8f, ui.dp(8f), pal.accent)
                    ui.text(c, stock.toString(), hx + hs * 0.8f, g.centerY() - hs * 0.8f, ui.dp(11f), pal.onAccent, Paint.Align.CENTER, true)
                }
            } else {
                hex(c, hx, g.centerY(), hs * 0.9f, pal.outline, true, ui.dp(1.5f))
                ui.icon(c, Icons.LAYERS, hx, g.centerY(), hs * 0.9f, pal.outline, 2f)
            }
            val barL = g.left + ui.dp(10f)
            val barR = hx - g.height() * 0.34f * 1.3f
            val barY = g.centerY() + ui.dp(10f)
            ui.circle(c, barL + ui.dp(5f), g.centerY() - ui.dp(9f), ui.dp(5f), COLORS[i])
            ui.text(c, texts.get(R.string.label_level) + " " + (shownLevel[i] + 1), barL + ui.dp(14f), g.centerY() - ui.dp(9f), ui.sp(11f), pal.textDim, Paint.Align.LEFT, false, barR - barL - ui.dp(14f))
            ui.round(c, barL, barY - ui.dp(4f), barR, barY + ui.dp(4f), ui.dp(4f), pal.surfaceAlt)
            val f = shownGauge[i]
            if (f > 0f) ui.round(c, barL, barY - ui.dp(4f), barL + maxOf((barR - barL) * f, ui.dp(8f)), barY + ui.dp(4f), ui.dp(4f), COLORS[i])
        }
        for (i in 0 until 3) {
            val r = slots[i]
            ui.round(c, r.left, r.top, r.right, r.bottom, ui.dp(16f), pal.surface)
            if (h != null && !h.merge && h.slot == i) ui.roundStroke(c, r.left, r.top, r.right, r.bottom, ui.dp(16f), pal.text, ui.dp(2.5f))
            val p = board.hand[i] ?: continue
            if (dragKind == 1 && dragIndex == i && movedFar) continue
            drawPiece(c, p, r.centerX(), r.centerY(), minOf(s * 0.62f, r.height() * 0.2f, r.width() * 0.17f))
        }
        // Points on their way to a gauge: they curve down from the board with a short tail.
        for (k in 0 until motes) {
            if (moteWait[k] > 0f) continue
            val g = gauges[moteTo[k]]
            val tx = g.left + g.width() * 0.4f
            val ty = g.centerY() + ui.dp(10f)
            for (tail in 0 until 3) {
                val t = Ease.inOut((moteT[k] - tail * 0.05f).coerceAtLeast(0f))
                val x = moteX[k] + (tx - moteX[k]) * t
                val y = moteY[k] + (ty - moteY[k]) * t * t
                ui.circle(c, x, y, s * (0.16f - tail * 0.04f), GameColors.withAlpha(COLORS[moteTo[k]], 255 - tail * 80))
            }
        }
        if (dragKind == 1 && movedFar) {
            val p = board.hand[dragIndex]
            if (p != null) {
                if (snapCell >= 0) {
                    val q = board.cellQ[snapCell]
                    val r = board.cellR[snapCell]
                    for (i in 0 until p.size) panel(c, px(q + p.dq(i), r + p.dr(i)), py(r + p.dr(i)), s, p.colors[i], 1, 120)
                }
                drawPiece(c, p, dragX, liftY(dragY), s, 235)
            }
        } else if (dragKind == 2 && movedFar) {
            if (snapCell >= 0) {
                board.mergeGain(dragIndex, snapCell)
                for (k in 0 until board.count) {
                    if (board.marked(k)) hex(c, px(board.cellQ[k], board.cellR[k]), py(board.cellR[k]), s * 0.9f, WHITE, true, ui.dp(2.5f))
                }
                hex(c, px(board.cellQ[snapCell], board.cellR[snapCell]), py(board.cellR[snapCell]), s * 0.9f, GameColors.withAlpha(COLORS[dragIndex], 140))
            }
            hex(c, dragX, liftY(dragY), s * 0.9f, COLORS[dragIndex])
            ui.icon(c, Icons.LAYERS, dragX, liftY(dragY), s * 0.9f, WHITE)
        }
    }

    private companion object {
        const val SQRT3 = 1.7320508f
        const val MOTES = 24
        const val MOTE_SECONDS = 0.45f
        const val FLY_SECONDS = 0.3f
        const val WHITE = 0xFFFFFFFF.toInt()
        val COLORS = intArrayOf(GameColors.RED, GameColors.BLUE, GameColors.GREEN)
    }
}
