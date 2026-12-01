package com.vislupus.pocketarcade.games.blocks

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Ease
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Kv
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.theme.GameColors
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random

/** Blocks: swipe to move, tap to rotate, swipe down to drop, flick down to slam, tap Hold to swap. */
class BlocksScreen : GameScreen(Games.BLOCKS) {
    private val game = BlocksGame(Random(System.nanoTime()))
    private val ai = BlocksAi(game)
    private var coach = false
    private var aiSerial = -1

    private var cell = 0f
    private val boardR = RectF()
    private val holdR = RectF()
    private var sideX = 0f

    private var downX = 0f
    private var downY = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var downMs = 0L
    private var gestureSerial = -1
    private var axis = 0
    /** Row-clear animation: 1 -> 0. First the full rows flash and shrink, then the stack drops. */
    private var clearAnim = 0f
    private var flashRows: IntArray = IntArray(0)
    private val rowShift = IntArray(AppConfig.Blocks.ROWS)

    /** Piece that just landed: its cells glow for a moment. */
    private var lockGlow = 0f

    /** Streaks behind an instantly dropped piece: columns, top and bottom row, color. */
    private var trail = 0f
    private val trailCol = IntArray(4)
    private val trailTop = FloatArray(4)
    private val trailBottom = FloatArray(4)
    private var trailColor = 0
    private var bump = 0f
    private var shownLevel = 1

    /** After the last piece the stack turns grey from the bottom up. */
    private var overAnim = 0f

    override val realtime = true
    override val hasHint = true

    override fun newGame() {
        game.start()
        aiSerial = -1
        clearAnim = 0f
        lockGlow = 0f
        trail = 0f
        bump = 0f
        overAnim = 0f
        shownLevel = game.level
        refreshStats()
    }

    override fun snapshot(): Kv {
        val kv = Kv()
        game.save(kv)
        kv.put("coach", coach)
        return kv
    }

    override fun restore(kv: Kv): Boolean {
        if (!game.load(kv)) return false
        coach = kv.bool("coach")
        aiSerial = -1
        clearAnim = 0f
        overAnim = 0f
        shownLevel = game.level
        refreshStats()
        return true
    }

    private fun refreshStats() {
        setStats(
            texts.get(R.string.label_score), game.score.toString(),
            texts.get(R.string.label_level), game.level.toString(),
            texts.get(R.string.label_best), (best() ?: 0L).toString(),
        )
    }

    override fun layoutPlay() {
        val side = ui.dp(80f)
        val gap = ui.dp(10f)
        cell = floor(minOf((play.width() - side - gap) / game.cols, play.height() / game.rows))
        val bw = cell * game.cols
        val bh = cell * game.rows
        val left = play.left + (play.width() - (bw + gap + side)) / 2f
        val top = play.top + (play.height() - bh) / 2f
        boardR.set(left, top, left + bw, top + bh)
        sideX = boardR.right + gap
        // The side column shrinks with the board on short (landscape) screens.
        slotH = minOf(ui.dp(56f), bh * 0.15f)
        headH = minOf(ui.dp(34f), bh * 0.09f)
        val nextH = headH + AppConfig.Blocks.NEXT_COUNT * slotH
        val holdH = minOf(ui.dp(96f), bh * 0.26f)
        holdR.set(sideX, boardR.top + nextH + ui.dp(12f), sideX + side, boardR.top + nextH + ui.dp(12f) + holdH)
    }

    private var slotH = 0f
    private var headH = 0f

    override fun animating(): Boolean = clearAnim > 0f || lockGlow > 0f || trail > 0f || bump > 0f || (game.over && overAnim < 1f)

    override fun updatePlay(dt: Float) {
        if (clearAnim > 0f) clearAnim = (clearAnim - dt / AppConfig.Blocks.CLEAR_SECONDS).coerceAtLeast(0f)
        if (lockGlow > 0f) lockGlow = (lockGlow - dt * 5f).coerceAtLeast(0f)
        if (trail > 0f) trail = (trail - dt * 5.5f).coerceAtLeast(0f)
        if (bump > 0f) bump = (bump - dt * 8f).coerceAtLeast(0f)
        if (game.over) {
            if (overAnim < 1f) overAnim = (overAnim + dt * 1.3f).coerceAtMost(1f)
            endGame()
            return
        }
        val locked = game.tick(dt)
        if (locked) afterLock()
        if (game.over) endGame()
    }

    private fun afterLock() {
        gestureSerial = -1
        val cleared = game.lastCleared
        if (cleared.isNotEmpty()) {
            flashRows = cleared
            // How far each row of the new stack has to drop: the cleared rows that were below it.
            rowShift.fill(0)
            var n = game.rows - 1
            for (o in game.rows - 1 downTo 0) {
                if (cleared.contains(o)) continue
                rowShift[n] = n - o
                n--
            }
            clearAnim = if (motion) 1f else 0f
            lockGlow = 0f
            val color = COLORS[game.lastLockType]
            for (r in cleared) {
                val y = boardR.top + (r + 0.5f) * cell
                for (q in 0 until game.cols) fx.burst(boardR.left + (q + 0.5f) * cell, y, if (q % 2 == 0) WHITE else color, 2, cell * 5f, cell * 0.09f, cell * 14f)
            }
            val mid = boardR.top + (cleared[cleared.size / 2] + 0.5f) * cell
            val gain = AppConfig.Blocks.LINE_SCORES[cleared.size - 1].toLong() * shownLevel
            fx.text(boardR.centerX(), mid, "+$gain", if (cleared.size >= 4) ui.pal.accent else ui.pal.text, ui.sp(if (cleared.size >= 4) 32f else 24f), 1f)
            if (cleared.size >= 4) fx.ring(boardR.centerX(), mid, cell, boardR.width() * 0.7f, ui.pal.accent, cell * 0.25f, 0.6f)
            ui.haptic(if (cleared.size >= 4) Host.HAPTIC_STRONG else Host.HAPTIC_CONFIRM)
        } else {
            lockGlow = if (motion) 1f else 0f
            ui.haptic(Host.HAPTIC_TICK)
        }
        if (game.level != shownLevel) {
            shownLevel = game.level
            pulseStat(1)
            fx.text(boardR.centerX(), boardR.top + boardR.height() * 0.3f, texts.get(R.string.label_level) + " " + game.level, ui.pal.accent, ui.sp(30f), 1.4f)
            fx.ring(boardR.centerX(), boardR.top + boardR.height() * 0.3f, cell, boardR.width() * 0.6f, ui.pal.accent, cell * 0.2f, 0.7f)
        }
        refreshStats()
    }

    private fun endGame() {
        if (over) return
        refreshStats()
        finish(
            texts.get(R.string.result_game_over),
            texts.get(R.string.label_score) + ": " + game.score + "\n" + texts.get(R.string.label_lines) + ": " + game.lines,
            game.score,
        )
    }

    override fun onHint() {
        coach = !coach
        aiSerial = -1
        toast(texts.get(if (coach) R.string.blocks_coach_on else R.string.blocks_coach_off))
    }

    override fun playDown(x: Float, y: Float) {
        if (holdR.contains(x, y)) {
            if (game.holdPiece()) ui.haptic(Host.HAPTIC_TICK) else ui.haptic(Host.HAPTIC_REJECT)
            gestureSerial = -1
            return
        }
        downX = x
        downY = y
        anchorX = x
        anchorY = y
        downMs = app.host.uptimeMs()
        gestureSerial = game.pieceSerial
        axis = 0
    }

    /**
     * A gesture is locked to one axis as soon as the finger leaves the tap zone: either it
     * steers sideways or it drops. A downward flick can therefore never nudge the piece aside.
     */
    override fun playMove(x: Float, y: Float) {
        if (gestureSerial != game.pieceSerial) return
        if (axis == 0) {
            val dx = abs(x - downX)
            val dy = abs(y - downY)
            val slop = ui.dp(12f)
            if (dx < slop && dy < slop) return
            axis = if (dx > dy) AXIS_SIDE else AXIS_DOWN
            anchorX = downX
            anchorY = downY
        }
        val step = cell * 0.9f
        if (axis == AXIS_SIDE) {
            while (x - anchorX >= step) {
                anchorX += step
                if (game.move(1)) ui.haptic(Host.HAPTIC_TICK)
            }
            while (anchorX - x >= step) {
                anchorX -= step
                if (game.move(-1)) ui.haptic(Host.HAPTIC_TICK)
            }
        } else {
            while (y - anchorY >= step) {
                anchorY += step
                game.softDrop()
            }
            if (y < anchorY) anchorY = y
        }
        refreshStats()
    }

    override fun playUp(x: Float, y: Float) {
        if (gestureSerial != game.pieceSerial) return
        val ms = (app.host.uptimeMs() - downMs).coerceAtLeast(1)
        val dy = y - downY
        if (axis == 0) {
            if (ms < 350) {
                if (game.rotate(1)) ui.haptic(Host.HAPTIC_TICK) else ui.haptic(Host.HAPTIC_REJECT)
            }
        } else if (axis == AXIS_DOWN && dy > cell * 2f && (dy / cell) / (ms / 1000f) > AppConfig.Blocks.HARD_DROP_FLICK_CELLS_PER_SECOND) {
            // Remember where the piece was, for the streaks it leaves behind.
            val fromY = game.y
            val toY = game.ghostY()
            val t = game.type
            val rt = game.rot
            val px = game.x
            game.hardDrop()
            if (motion && toY > fromY) {
                for (i in 0 until 4) {
                    trailCol[i] = px + game.cellX(t, rt, i)
                    trailTop[i] = (fromY + game.cellY(t, rt, i)).toFloat()
                    trailBottom[i] = (toY + game.cellY(t, rt, i)).toFloat()
                }
                trailColor = COLORS[t]
                trail = 1f
                bump = 1f
                for (i in 0 until 4) {
                    fx.burst(boardR.left + (trailCol[i] + 0.5f) * cell, boardR.top + (trailBottom[i] + 1f) * cell, COLORS[t], 2, cell * 3f, cell * 0.07f, -cell * 4f, 0.35f)
                }
            }
            afterLock()
            if (game.over) endGame()
        }
        gestureSerial = -1
        refreshStats()
    }

    override fun drawPlay(c: Canvas) {
        val pal = ui.pal
        val rad = ui.dp(10f)
        ui.round(c, boardR.left - ui.dp(4f), boardR.top - ui.dp(4f), boardR.right + ui.dp(4f), boardR.bottom + ui.dp(4f), rad, pal.surface)
        // Faint lattice so columns are easy to judge.
        val dot = GameColors.withAlpha(pal.outline, 120)
        for (r in 1 until game.rows) for (q in 1 until game.cols) {
            ui.circle(c, boardR.left + q * cell, boardR.top + r * cell, ui.dp(1.1f), dot)
        }
        // Row clear, part two: the stack above the removed rows slides down into place.
        val split = AppConfig.Blocks.CLEAR_FLASH_SHARE
        val t = 1f - clearAnim
        val lift = if (clearAnim <= 0f) 0f else if (t < split) 1f else 1f - Ease.inCubic((t - split) / (1f - split))
        // A slammed piece makes the whole well dip for a moment.
        val dip = if (bump > 0f) kotlin.math.sin(bump * 3.1416f) * cell * 0.1f else 0f
        c.save()
        c.clipRect(boardR.left - ui.dp(4f), boardR.top - ui.dp(4f), boardR.right + ui.dp(4f), boardR.bottom + ui.dp(4f) + dip)
        c.translate(0f, dip)
        if (trail > 0f) {
            for (i in 0 until 4) {
                val x = boardR.left + trailCol[i] * cell
                val y0 = boardR.top + maxOf(0f, trailTop[i]) * cell
                val y1 = boardR.top + trailBottom[i] * cell
                if (y1 > y0) ui.rect(c, x + cell * 0.18f, y0 + (y1 - y0) * (1f - trail), x + cell * 0.82f, y1, GameColors.withAlpha(trailColor, (trail * 80).toInt()))
            }
        }
        val greyFrom = if (game.over) game.rows - (overAnim * (game.rows + 1)).toInt() else game.rows
        for (r in 0 until game.rows) {
            val y = boardR.top + (r - rowShift[r] * lift) * cell
            for (q in 0 until game.cols) {
                val v = game.board[r * game.cols + q]
                if (v != 0) drawCell(c, boardR.left + q * cell, y, cell, if (r >= greyFrom) GameColors.mix(COLORS[v - 1], pal.outline, 0.75f) else COLORS[v - 1])
            }
        }
        if (lockGlow > 0f && clearAnim <= 0f) {
            for (i in 0 until 4) {
                val at = game.lastLock[i]
                if (at < 0) continue
                val x = boardR.left + (at % game.cols) * cell
                val y = boardR.top + (at / game.cols) * cell
                val g = cell * 0.05f
                ui.round(c, x + g, y + g, x + cell - g, y + cell - g, cell * 0.2f, GameColors.withAlpha(WHITE, (lockGlow * 150).toInt()))
            }
        }
        if (!game.over) {
            val gy = game.ghostY()
            for (i in 0 until 4) {
                val x = boardR.left + (game.x + game.cellX(game.type, game.rot, i)) * cell
                val yy = game.cellY(game.type, game.rot, i)
                val g = cell * 0.08f
                val ty = boardR.top + (gy + yy) * cell
                if (gy + yy >= 0) ui.round(c, x + g, ty + g, x + cell - g, ty + cell - g, cell * 0.2f, GameColors.withAlpha(COLORS[game.type], 60))
            }
            if (coach) {
                if (aiSerial != game.pieceSerial) {
                    ai.compute()
                    aiSerial = game.pieceSerial
                }
                if (ai.found) {
                    for (i in 0 until 4) {
                        val x = boardR.left + (ai.bestX + game.cellX(game.type, ai.bestRot, i)) * cell
                        val y = boardR.top + (ai.bestY + game.cellY(game.type, ai.bestRot, i)) * cell
                        val g = cell * 0.12f
                        ui.roundStroke(c, x + g, y + g, x + cell - g, y + cell - g, cell * 0.2f, pal.accent, ui.dp(2.5f))
                    }
                }
            }
            for (i in 0 until 4) {
                val cy = game.y + game.cellY(game.type, game.rot, i)
                if (cy >= 0) drawCell(c, boardR.left + (game.x + game.cellX(game.type, game.rot, i)) * cell, boardR.top + cy * cell, cell, COLORS[game.type])
            }
        }
        // Row clear, part one: the full rows flash white and shrink toward the middle.
        if (clearAnim > 0f && t < split) {
            val f = t / split
            val half = boardR.width() / 2f * (1f - Ease.inCubic(f))
            val a = (255 - f * 90).toInt()
            for (r in flashRows) {
                val y = boardR.top + r * cell
                ui.round(c, boardR.centerX() - half, y + cell * 0.08f, boardR.centerX() + half, y + cell * 0.92f, cell * 0.2f, GameColors.withAlpha(WHITE, a))
            }
        }
        c.restore()
        // Side column: upcoming pieces and the hold slot.
        val side = holdR.width()
        val nextH = headH + AppConfig.Blocks.NEXT_COUNT * slotH
        ui.round(c, sideX, boardR.top - ui.dp(4f), sideX + side, boardR.top + nextH, rad, pal.surface)
        ui.text(c, texts.get(R.string.blocks_next), sideX + side / 2f, boardR.top + headH * 0.42f, minOf(ui.sp(12f), headH * 0.5f), pal.textDim, Paint.Align.CENTER, true, side - ui.dp(8f))
        val n = minOf(AppConfig.Blocks.NEXT_COUNT, game.queue.size)
        for (i in 0 until n) drawMini(c, game.queue[i], sideX + side / 2f, boardR.top + headH + slotH * (i + 0.46f), 255)
        ui.round(c, holdR.left, holdR.top, holdR.right, holdR.bottom, rad, pal.surface)
        ui.roundStroke(c, holdR.left, holdR.top, holdR.right, holdR.bottom, rad, if (game.holdUsed) pal.outline else pal.accent, ui.dp(1.5f))
        ui.text(c, texts.get(R.string.blocks_hold), holdR.centerX(), holdR.top + holdR.height() * 0.17f, minOf(ui.sp(12f), holdR.height() * 0.17f), pal.textDim, Paint.Align.CENTER, true, side - ui.dp(8f))
        if (game.hold >= 0) drawMini(c, game.hold, holdR.centerX(), holdR.top + holdR.height() * 0.6f, if (game.holdUsed) 110 else 255)
    }

    private fun drawCell(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        val g = s * 0.05f
        ui.chunky(c, x + g, y + g, x + s - g, y + s - g, s * 0.2f, color, s * 0.12f)
    }

    private fun drawMini(c: Canvas, type: Int, cx: Float, cy: Float, alpha: Int) {
        val s = minOf(ui.dp(15f), slotH * 0.3f)
        var minX = 4
        var maxX = 0
        var minY = 4
        var maxY = 0
        for (i in 0 until 4) {
            val px = game.cellX(type, 0, i)
            val py = game.cellY(type, 0, i)
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            if (py < minY) minY = py
            if (py > maxY) maxY = py
        }
        val ox = cx - (minX + maxX + 1) * s / 2f
        val oy = cy - (minY + maxY + 1) * s / 2f
        for (i in 0 until 4) {
            drawCell(c, ox + game.cellX(type, 0, i) * s, oy + game.cellY(type, 0, i) * s, s, GameColors.withAlpha(COLORS[type], alpha))
        }
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val AXIS_SIDE = 1
        const val AXIS_DOWN = 2
        val COLORS = intArrayOf(
            GameColors.TEAL, GameColors.BLUE, GameColors.ORANGE, GameColors.YELLOW,
            GameColors.GREEN, GameColors.PURPLE, GameColors.RED,
        )
    }
}
