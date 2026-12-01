package com.vislupus.pocketarcade.ui.settings

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.Button
import com.vislupus.pocketarcade.engine.Dialog
import com.vislupus.pocketarcade.engine.Icons
import com.vislupus.pocketarcade.engine.Screen
import com.vislupus.pocketarcade.engine.Scroller

/** Theme, language, text size, haptics, mistake highlighting, resets and credits. */
class SettingsScreen : Screen() {
    private class Row(val icon: String, val labelId: Int, val value: () -> String, val onTap: () -> Unit) {
        val r = RectF()
    }

    private val rows = ArrayList<Row>()
    private val scroller = Scroller()
    private val back = Button(icon = Icons.ARROW_LEFT, style = Button.STYLE_GHOST) { app.back() }
    private var pressed: Row? = null
    private var contentTop = 0f
    private var aboutLines: List<String> = emptyList()

    override fun onEnter() {
        val t = app.host.texts
        val s = app.settings
        buttons.clear()
        buttons.add(back)
        rows.clear()
        rows.add(Row(Icons.SUN_MOON, R.string.settings_theme, {
            t.get(when (s.themeMode) {
                1 -> R.string.theme_light
                2 -> R.string.theme_dark
                else -> R.string.value_system
            })
        }) {
            s.themeMode = (s.themeMode + 1) % 3
            app.appearanceChanged()
        })
        rows.add(Row(Icons.LANGUAGES, R.string.settings_language, {
            when (s.language) {
                1 -> "English"
                2 -> "Български"
                else -> t.get(R.string.value_system)
            }
        }) {
            s.language = (s.language + 1) % 3
            app.host.languageChanged()
            app.appearanceChanged()
        })
        rows.add(Row(Icons.A_LARGE_SMALL, R.string.settings_text_size, {
            t.get(when (s.textSize) {
                0 -> R.string.size_small
                2 -> R.string.size_large
                else -> R.string.size_normal
            })
        }) {
            s.textSize = (s.textSize + 1) % 3
            app.appearanceChanged()
        })
        rows.add(Row(Icons.VIBRATE, R.string.settings_haptics, { onOff(s.haptics) }) { s.haptics = !s.haptics })
        rows.add(Row(Icons.CHECK, R.string.settings_mistakes, { onOff(s.showMistakes) }) { s.showMistakes = !s.showMistakes })
        rows.add(Row(Icons.ROTATE_CCW, R.string.settings_reset, { "" }) {
            confirm(R.string.settings_reset, R.string.confirm_reset_settings) {
                s.resetToDefaults()
                app.host.languageChanged()
                app.appearanceChanged()
            }
        })
        rows.add(Row(Icons.TRASH_2, R.string.settings_clear_data, { "" }) {
            confirm(R.string.settings_clear_data, R.string.confirm_clear_data) { app.host.data.clearAll() }
        })
    }

    private fun onOff(v: Boolean): String = app.host.texts.get(if (v) R.string.value_on else R.string.value_off)

    private fun confirm(titleId: Int, bodyId: Int, action: () -> Unit) {
        val t = app.host.texts
        val yes = Button(label = t.get(R.string.action_confirm), style = Button.STYLE_DANGER) {
            dismissDialog()
            action()
        }
        val no = Button(label = t.get(R.string.action_cancel)) { dismissDialog() }
        show(Dialog(t.get(titleId), t.get(bodyId), listOf(yes, no)))
    }

    override fun layout() {
        back.r.set(safeLeft + ui.dp(4f), safeTop + ui.dp(4f), safeLeft + ui.dp(52f), safeTop + ui.dp(52f))
        contentTop = safeTop + ui.dp(60f)
        val pad = ui.dp(16f)
        val rowH = ui.dp(60f) * ui.textScale.coerceAtLeast(1f)
        var y = 0f
        val maxW = minOf(w - safeLeft - safeRight - pad * 2, ui.dp(520f))
        val left = (w - maxW) / 2f
        for (row in rows) {
            row.r.set(left, y, left + maxW, y + rowH)
            y += rowH + ui.dp(10f)
        }
        val about = app.host.texts.format(R.string.about_text, app.host.versionName)
        aboutLines = ui.wrap(about, ui.sp(13f), maxW)
        y += ui.dp(8f) + aboutLines.size * ui.sp(13f) * 1.45f + ui.dp(16f)
        scroller.max = y - (h - contentTop - safeBottom)
        scroller.clamp()
    }

    override fun update(dt: Float) = scroller.update(dt)
    override fun wantsFrames(): Boolean = scroller.moving

    override fun draw(c: Canvas) {
        val pal = ui.pal
        ui.text(c, app.host.texts.get(R.string.settings_title), safeLeft + ui.dp(60f), safeTop + ui.dp(28f), ui.sp(20f), pal.text, Paint.Align.LEFT, true, w - ui.dp(80f))
        c.save()
        c.clipRect(0f, contentTop, w, h)
        c.translate(0f, contentTop - scroller.offset)
        val t = app.host.texts
        for (row in rows) {
            val r = row.r
            ui.chunky(c, r.left, r.top, r.right, r.bottom, ui.dp(16f), pal.surface, ui.dp(4f), row === pressed)
            val cy = r.centerY() - ui.dp(2f) + (if (row === pressed) ui.dp(2.4f) else 0f)
            ui.icon(c, row.icon, r.left + ui.dp(28f), cy, ui.dp(22f), pal.accent)
            val value = row.value()
            val valueW = if (value.isEmpty()) 0f else ui.measure(value, ui.sp(15f), true) + ui.dp(12f)
            ui.text(c, t.get(row.labelId), r.left + ui.dp(52f), cy, ui.sp(16f), pal.text, Paint.Align.LEFT, false, r.width() - ui.dp(68f) - valueW)
            if (value.isNotEmpty()) ui.text(c, value, r.right - ui.dp(16f), cy, ui.sp(15f), pal.accent, Paint.Align.RIGHT, true)
        }
        var y = (rows.lastOrNull()?.r?.bottom ?: 0f) + ui.dp(26f)
        val left = rows.firstOrNull()?.r?.left ?: ui.dp(16f)
        for (ln in aboutLines) {
            ui.text(c, ln, left + ui.dp(4f), y, ui.sp(13f), pal.textDim)
            y += ui.sp(13f) * 1.45f
        }
        c.restore()
        drawButtons(c)
        drawDialog(c)
    }

    private fun rowAt(x: Float, y: Float): Row? {
        if (y < contentTop) return null
        val ly = y - contentTop + scroller.offset
        for (row in rows) if (row.r.contains(x, ly)) return row
        return null
    }

    override fun onDown(x: Float, y: Float) {
        scroller.down(y, app.host.uptimeMs())
        pressed = rowAt(x, y)
    }

    override fun onMove(x: Float, y: Float) {
        scroller.move(y, ui.dp(8f), app.host.uptimeMs())
        if (scroller.dragging) pressed = null
    }

    override fun onUp(x: Float, y: Float) {
        scroller.up(app.host.animationsEnabled)
        val row = pressed
        pressed = null
        if (row != null && !scroller.dragging && rowAt(x, y) === row) {
            ui.haptic(com.vislupus.pocketarcade.engine.Host.HAPTIC_TICK)
            row.onTap()
        }
    }

    override fun onCancel() {
        pressed = null
    }
}
