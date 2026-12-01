package com.vislupus.pocketarcade.ui.home

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.Button
import com.vislupus.pocketarcade.engine.GameInfo
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Screen
import com.vislupus.pocketarcade.engine.Scroller
import com.vislupus.pocketarcade.games.Games
import com.vislupus.pocketarcade.ui.settings.SettingsScreen
import com.vislupus.pocketarcade.ui.theme.GameColors

/** Scrollable grid of game cards with each game's best result. */
class HomeScreen : Screen() {
    private val cards = Array(Games.ALL.size) { RectF() }
    private val scroller = Scroller()
    private var pressed = -1
    private var contentTop = 0f
    private val settingsBtn = Button(icon = Icons.SETTINGS, style = Button.STYLE_GHOST) { app.push(SettingsScreen()) }

    override fun onEnter() {
        buttons.clear()
        buttons.add(settingsBtn)
    }

    override fun layout() {
        val pad = ui.dp(16f)
        val gap = ui.dp(12f)
        settingsBtn.r.set(w - safeRight - ui.dp(56f), safeTop + ui.dp(8f), w - safeRight - ui.dp(8f), safeTop + ui.dp(56f))
        contentTop = safeTop + ui.dp(68f)
        val usable = w - safeLeft - safeRight - pad * 2
        // Two columns on phones; more on wide screens so cards keep a comfortable size.
        val cols = maxOf(2, ((usable + gap) / (ui.dp(190f) + gap)).toInt())
        val cw = (usable - gap * (cols - 1)) / cols
        val ch = ui.dp(128f) + ui.sp(16f) * 2.6f - ui.dp(41f)
        for (i in cards.indices) {
            val col = i % cols
            val row = i / cols
            val x = safeLeft + pad + col * (cw + gap)
            val y = row * (ch + gap)
            cards[i].set(x, y, x + cw, y + ch)
        }
        val rows = (cards.size + cols - 1) / cols
        val total = rows * (ch + gap) + ui.dp(12f)
        scroller.max = total - (h - contentTop - safeBottom)
        scroller.clamp()
    }

    override fun update(dt: Float) = scroller.update(dt)
    override fun wantsFrames(): Boolean = scroller.moving

    override fun draw(c: Canvas) {
        val pal = ui.pal
        val t = app.host.texts
        ui.text(c, t.get(R.string.app_name), safeLeft + ui.dp(18f), safeTop + ui.dp(32f), ui.sp(26f), pal.text, Paint.Align.LEFT, true, w - ui.dp(90f))
        c.save()
        c.clipRect(0f, contentTop, w, h)
        c.translate(0f, contentTop - scroller.offset)
        val depth = ui.dp(5f)
        for (i in cards.indices) {
            val r = cards[i]
            if (r.bottom - scroller.offset < 0f || r.top - scroller.offset > h) continue
            val g = Games.ALL[i]
            val isPressed = i == pressed
            ui.chunky(c, r.left, r.top, r.right, r.bottom, ui.dp(20f), g.color, depth, isPressed)
            val off = if (isPressed) depth * 0.6f else 0f
            val textBlock = ui.sp(16f) * 2.6f
            val artH = r.height() - depth - textBlock
            Thumbs.draw(ui, c, g.id, r.centerX(), r.top + off + ui.dp(8f) + artH / 2f, minOf(artH, r.width() * 0.6f) * 0.92f, g.color)
            val ty = r.bottom - depth + off - textBlock
            ui.text(c, t.get(g.titleId), r.left + ui.dp(14f), ty + ui.sp(16f) * 0.75f, ui.sp(16f), WHITE, Paint.Align.LEFT, true, r.width() - ui.dp(28f))
            val best = bestText(g)
            ui.text(c, best, r.left + ui.dp(14f), ty + ui.sp(16f) * 1.85f, ui.sp(12f), GameColors.withAlpha(WHITE, 215), Paint.Align.LEFT, false, r.width() - ui.dp(28f))
        }
        c.restore()
        drawButtons(c)
        drawDialog(c)
    }

    private fun bestText(g: GameInfo): String {
        val t = app.host.texts
        val v = app.host.data.best(g.id, GameScreen.MODE_TOP)
        return if (v == null) t.get(R.string.home_not_played) else t.get(g.bestLabelId) + ": " + v
    }

    private fun cardAt(x: Float, y: Float): Int {
        if (y < contentTop) return -1
        val ly = y - contentTop + scroller.offset
        for (i in cards.indices) if (cards[i].contains(x, ly)) return i
        return -1
    }

    override fun onDown(x: Float, y: Float) {
        scroller.down(y, app.host.uptimeMs())
        pressed = cardAt(x, y)
    }

    override fun onMove(x: Float, y: Float) {
        scroller.move(y, ui.dp(8f), app.host.uptimeMs())
        if (scroller.dragging) pressed = -1
    }

    override fun onUp(x: Float, y: Float) {
        scroller.up(app.host.animationsEnabled)
        val i = pressed
        pressed = -1
        if (i >= 0 && !scroller.dragging && cardAt(x, y) == i) {
            ui.haptic(Host.HAPTIC_TICK)
            app.push(Games.ALL[i].create())
        }
    }

    override fun onCancel() {
        pressed = -1
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
