package com.vislupus.pocketarcade.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.ui.theme.GameColors

/** A tappable control drawn on the canvas. Hit area is never smaller than 48 dp. */
class Button(
    var icon: String? = null,
    var label: String? = null,
    var style: Int = STYLE_SURFACE,
    val onClick: () -> Unit,
) {
    val r = RectF()
    var visible = true
    var enabled = true
    var pressed = false

    /** Explicit fill color; 0 means "derive from style and theme". */
    var color = 0

    /** Small counter shown in the corner (for example remaining hints); negative hides it. */
    var badge = -1

    /** Optional custom face drawn on top of the tile instead of icon and label: (canvas, centerY, foreground). */
    var content: ((Canvas, Float, Int) -> Unit)? = null

    fun hit(x: Float, y: Float, minSize: Float): Boolean {
        if (!visible || !enabled) return false
        val gx = ((minSize - r.width()) / 2f).coerceAtLeast(0f)
        val gy = ((minSize - r.height()) / 2f).coerceAtLeast(0f)
        return x >= r.left - gx && x <= r.right + gx && y >= r.top - gy && y <= r.bottom + gy
    }

    fun draw(ui: Ui, c: Canvas) {
        if (!visible) return
        val pal = ui.pal
        val radius = ui.dp(14f)
        val depth = ui.dp(4f)
        val base = when {
            color != 0 -> color
            style == STYLE_ACCENT -> pal.accent
            style == STYLE_DANGER -> pal.bad
            else -> pal.surfaceAlt
        }
        val fg = when {
            style == STYLE_ACCENT -> pal.onAccent
            style == STYLE_DANGER -> 0xFFFFFFFF.toInt()
            color != 0 -> 0xFFFFFFFF.toInt()
            else -> pal.text
        }
        val alpha = if (enabled) 255 else 90
        if (style == STYLE_GHOST) {
            if (pressed) ui.round(c, r.left, r.top, r.right, r.bottom, radius, pal.surfaceAlt)
        } else {
            ui.chunky(c, r.left, r.top, r.right, r.bottom, radius, GameColors.withAlpha(base, alpha), depth, pressed)
        }
        val off = if (style == STYLE_GHOST) 0f else (if (pressed) depth * 0.6f else 0f) - depth / 2f
        val cy = r.centerY() + off
        val ic = icon
        val lb = label
        val fgA = GameColors.withAlpha(if (style == STYLE_GHOST) pal.text else fg, alpha)
        val custom = content
        if (custom != null) {
            custom(c, cy, fgA)
        } else if (ic != null && lb == null) {
            ui.icon(c, ic, r.centerX(), cy, minOf(r.height() * 0.5f, ui.dp(24f)), fgA)
        } else if (lb != null) {
            // Short buttons (compact panels on small screens) get proportionally smaller text.
            val size = minOf(ui.sp(16f), r.height() * 0.44f)
            if (ic != null) {
                val isz = minOf(ui.dp(20f), r.height() * 0.5f)
                val gap = ui.dp(8f)
                val maxText = r.width() - isz - gap - ui.dp(24f)
                val tw = minOf(ui.measure(lb, size, true), maxText)
                val start = r.centerX() - (isz + gap + tw) / 2f
                ui.icon(c, ic, start + isz / 2f, cy, isz, fgA)
                ui.text(c, lb, start + isz + gap, cy, size, fgA, Paint.Align.LEFT, true, maxText)
            } else {
                ui.text(c, lb, r.centerX(), cy, size, fgA, Paint.Align.CENTER, true, r.width() - ui.dp(20f))
            }
        }
        if (badge >= 0) {
            val br = ui.dp(9f)
            ui.circle(c, r.right - br * 0.6f, r.top + br * 0.6f, br, pal.accent)
            ui.text(c, badge.toString(), r.right - br * 0.6f, r.top + br * 0.6f, ui.dp(11f), pal.onAccent, Paint.Align.CENTER, true)
        }
    }

    companion object {
        const val STYLE_SURFACE = 0
        const val STYLE_ACCENT = 1
        const val STYLE_DANGER = 2
        const val STYLE_GHOST = 3
    }
}

/**
 * Modal card with a title, wrapped body text and a vertical stack of buttons.
 * When the content does not fit (small screens, large fonts, long translations, many buttons)
 * everything below the title scrolls; nothing is cut off or unreachable.
 */
class Dialog(
    val title: String,
    val body: String,
    val actions: List<Button>,
    val dismissible: Boolean = true,
    val onDismiss: (() -> Unit)? = null,
) {
    private val card = RectF()
    private var lines: List<String> = emptyList()
    private var kinds = IntArray(0)
    private var pinned = false
    private var bodySize = 0f
    private var bodyH = 0f
    private var viewTop = 0f
    private var viewH = 0f
    private var scroll = 0f
    private var maxScroll = 0f
    private var btnH = 0f
    private var gap = 0f
    private var pad = 0f

    fun layout(ui: Ui, w: Float, h: Float, top: Float, bottom: Float) {
        val cw = minOf(w - ui.dp(32f), ui.dp(380f))
        pad = ui.dp(20f)
        btnH = ui.dp(52f)
        gap = ui.dp(10f)
        val titleH = ui.sp(24f) * 1.5f
        val avail = h - top - bottom - ui.dp(24f)
        bodySize = ui.sp(15f)
        buildLines(ui, cw - pad * 2)
        // One or two buttons under a text stay fixed below it, so a long text never hides them;
        // a list of many buttons (the pause menu) scrolls together with its text.
        pinned = actions.size <= 2 && bodyH > 0f
        val buttonsH = actions.size * (btnH + gap) - gap
        val footer = if (pinned) buttonsH + gap else 0f
        val contentH = if (pinned) bodyH else bodyH + buttonsH
        viewH = minOf(contentH, (avail - pad * 2 - titleH - footer).coerceAtLeast(btnH * 2f))
        maxScroll = (contentH - viewH).coerceAtLeast(0f)
        scroll = scroll.coerceIn(0f, maxScroll)
        val total = pad + titleH + viewH + footer + pad
        val cy = top + (h - top - bottom) / 2f
        card.set((w - cw) / 2f, cy - total / 2f, (w + cw) / 2f, cy + total / 2f)
        viewTop = card.top + pad + titleH
        placeButtons()
    }

    /**
     * Wraps the body. Light markup keeps long rule texts readable: a paragraph starting with
     * "# " is a heading and one starting with "- " is a list item with a hanging indent.
     */
    private fun buildLines(ui: Ui, width: Float) {
        if (body.isEmpty()) {
            lines = emptyList()
            kinds = IntArray(0)
            bodyH = 0f
            return
        }
        val out = ArrayList<String>()
        val kind = ArrayList<Int>()
        val indent = ui.dp(14f)
        for (para in body.split('\n')) {
            when {
                para.startsWith("# ") -> for (ln in ui.wrap(para.substring(2), bodySize, width, true)) {
                    out.add(ln)
                    kind.add(LINE_HEADING)
                }
                para.startsWith("- ") -> {
                    var first = true
                    for (ln in ui.wrap(para.substring(2), bodySize, width - indent)) {
                        out.add(ln)
                        kind.add(if (first) LINE_ITEM else LINE_ITEM_MORE)
                        first = false
                    }
                }
                para.isEmpty() -> {
                    out.add("")
                    kind.add(LINE_GAP)
                }
                else -> for (ln in ui.wrap(para, bodySize, width)) {
                    out.add(ln)
                    kind.add(LINE_TEXT)
                }
            }
        }
        lines = out
        kinds = kind.toIntArray()
        var hh = ui.dp(8f)
        for (k in kinds) hh += lineHeight(k)
        bodyH = hh
    }

    private fun lineHeight(kind: Int): Float = bodySize * (if (kind == LINE_GAP) 0.7f else 1.4f)

    private fun placeButtons() {
        var y = if (pinned) viewTop + viewH + gap else viewTop + bodyH - scroll
        for (b in actions) {
            b.r.set(card.left + pad, y, card.right - pad, y + btnH)
            y += btnH + gap
        }
    }

    /** [appear] runs 0..1 while the card pops in: the scrim fades and the card rises into place. */
    fun draw(ui: Ui, c: Canvas, w: Float, h: Float, appear: Float = 1f) {
        val pal = ui.pal
        ui.rect(c, 0f, 0f, w, h, GameColors.withAlpha(pal.scrim, ((pal.scrim ushr 24) * appear).toInt()))
        val moving = appear < 1f
        if (moving) {
            val e = Ease.outBack(appear)
            c.save()
            c.translate(0f, (1f - e) * ui.dp(26f))
            c.scale(0.9f + 0.1f * e, 0.9f + 0.1f * e, card.centerX(), card.centerY())
        }
        drawCard(ui, c)
        if (moving) c.restore()
    }

    private fun drawCard(ui: Ui, c: Canvas) {
        val pal = ui.pal
        val radius = ui.dp(22f)
        ui.round(c, card.left, card.top, card.right, card.bottom, radius, pal.surface)
        ui.roundStroke(c, card.left, card.top, card.right, card.bottom, radius, pal.outline, ui.dp(1.5f))
        ui.text(c, title, card.centerX(), (card.top + viewTop) / 2f + pad * 0.3f, ui.sp(22f), pal.text, Paint.Align.CENTER, true, card.width() - pad * 2)
        c.save()
        // A few extra pixels below so the lower edge of the last button is not clipped.
        c.clipRect(card.left, viewTop, card.right, viewTop + viewH + (if (maxScroll > 0f) 0f else pad * 0.5f))
        var y = viewTop + bodySize * 0.9f - scroll
        val indent = ui.dp(14f)
        for (i in lines.indices) {
            val kind = kinds[i]
            if (kind != LINE_GAP && y > viewTop - bodySize && y < viewTop + viewH + bodySize) {
                when (kind) {
                    LINE_HEADING -> ui.text(c, lines[i], card.left + pad, y, bodySize, pal.text, Paint.Align.LEFT, true)
                    LINE_ITEM, LINE_ITEM_MORE -> {
                        if (kind == LINE_ITEM) ui.circle(c, card.left + pad + ui.dp(4f), y, ui.dp(2.5f), pal.accent)
                        ui.text(c, lines[i], card.left + pad + indent, y, bodySize, pal.textDim)
                    }
                    else -> ui.text(c, lines[i], card.left + pad, y, bodySize, pal.textDim)
                }
            }
            y += lineHeight(kind)
        }
        if (!pinned) for (b in actions) if (b.r.bottom > viewTop && b.r.top < viewTop + viewH) b.draw(ui, c)
        c.restore()
        if (pinned) for (b in actions) b.draw(ui, c)
        if (maxScroll > 0f) {
            // Scroll position marker along the right edge.
            val track = viewH - ui.dp(8f)
            val thumb = track * viewH / (viewH + maxScroll)
            val ty = viewTop + ui.dp(4f) + (track - thumb) * (scroll / maxScroll)
            ui.round(c, card.right - ui.dp(9f), ty, card.right - ui.dp(5f), ty + thumb, ui.dp(2f), pal.outline)
        }
    }

    fun inside(x: Float, y: Float): Boolean = card.contains(x, y)

    private companion object {
        const val LINE_TEXT = 0
        const val LINE_HEADING = 1
        const val LINE_ITEM = 2
        const val LINE_ITEM_MORE = 3
        const val LINE_GAP = 4
    }

    /** The button under the finger, ignoring parts scrolled out of view. */
    fun buttonAt(x: Float, y: Float, minSize: Float): Button? {
        if (!pinned && maxScroll > 0f && (y < viewTop || y > viewTop + viewH)) return null
        for (i in actions.indices.reversed()) if (actions[i].hit(x, y, minSize)) return actions[i]
        return null
    }

    /** Dragging inside the card scrolls long content. Returns true when the position changed. */
    fun scrollBy(dy: Float): Boolean {
        val before = scroll
        scroll = (scroll + dy).coerceIn(0f, maxScroll)
        placeButtons()
        return scroll != before
    }
}

/**
 * One full-screen page. Subclasses lay out in [layout], advance time in [update], render in
 * [draw] and receive single-pointer touches that did not land on a [Button] or [Dialog].
 */
abstract class Screen {
    lateinit var app: ArcadeApp
    val ui: Ui get() = app.ui

    var w = 0f
        private set
    var h = 0f
        private set

    /** Safe-area insets (status bar, navigation bar, cutouts) in pixels. */
    var safeTop = 0f
        private set
    var safeBottom = 0f
        private set
    var safeLeft = 0f
        private set
    var safeRight = 0f
        private set

    val buttons = ArrayList<Button>()
    var dialog: Dialog? = null
        private set
    private var captured: Button? = null
    private var touchOwnedByScreen = false
    private var dialogDragY = Float.NaN
    private var dialogShownMs = -1L

    open fun onEnter() {}
    open fun onExit() {}

    /** The app is going to background or this screen is being left: persist state now. */
    open fun onPause() {}

    /** Called when this screen becomes the top screen again after a pop. */
    open fun onResume() {}

    open fun layout() {}
    open fun update(dt: Float) {}

    /** True while the screen needs continuous frames (animations or real-time play). */
    open fun wantsFrames(): Boolean = false

    abstract fun draw(c: Canvas)

    open fun onDown(x: Float, y: Float) {}
    open fun onMove(x: Float, y: Float) {}
    open fun onUp(x: Float, y: Float) {}
    open fun onCancel() {}

    /** Every finger separately (see [ArcadeApp.pointer]). Buttons and dialogs are not involved. */
    open fun onPointer(action: Int, id: Int, x: Float, y: Float) {}

    /** True when a visible button covers the point (with the usual minimum touch size). */
    fun buttonHit(x: Float, y: Float): Boolean {
        val min = ui.dp(48f)
        for (i in buttons.indices) if (buttons[i].hit(x, y, min)) return true
        return false
    }

    /** Return true when the back press was consumed. */
    open fun onBack(): Boolean = false

    fun relayout() {
        w = app.width.toFloat()
        h = app.height.toFloat()
        safeTop = app.insetTop.toFloat()
        safeBottom = app.insetBottom.toFloat()
        safeLeft = app.insetLeft.toFloat()
        safeRight = app.insetRight.toFloat()
        if (w <= 0f || h <= 0f) return
        layout()
        dialog?.layout(ui, w, h, safeTop, safeBottom)
    }

    fun show(d: Dialog) {
        dialog = d
        dialogShownMs = if (app.host.animationsEnabled) app.host.uptimeMs() else -1L
        captured?.pressed = false
        captured = null
        if (w > 0f) d.layout(ui, w, h, safeTop, safeBottom)
        app.host.invalidate()
    }

    fun dismissDialog() {
        dialog = null
        app.host.invalidate()
    }

    fun drawButtons(c: Canvas) {
        for (b in buttons) b.draw(ui, c)
    }

    fun drawDialog(c: Canvas) {
        val d = dialog ?: return
        var appear = 1f
        if (dialogShownMs >= 0) {
            appear = (app.host.uptimeMs() - dialogShownMs).toFloat() / AppConfig.DIALOG_POP_MS
            if (appear < 1f) app.host.invalidate() else dialogShownMs = -1L
        }
        d.draw(ui, c, w, h, appear.coerceIn(0f, 1f))
    }

    fun dispatchTouch(action: Int, x: Float, y: Float) {
        val min = ui.dp(48f)
        when (action) {
            TOUCH_DOWN -> {
                touchOwnedByScreen = false
                val d = dialog
                captured = null
                if (d != null) {
                    captured = d.buttonAt(x, y, min)
                } else {
                    for (i in buttons.indices.reversed()) {
                        if (buttons[i].hit(x, y, min)) {
                            captured = buttons[i]
                            break
                        }
                    }
                }
                captured?.pressed = true
                dialogDragY = if (d != null && d.inside(x, y)) y else Float.NaN
                if (captured == null) {
                    if (d != null) {
                        if (!d.inside(x, y) && d.dismissible) {
                            dismissDialog()
                            d.onDismiss?.invoke()
                        }
                    } else {
                        touchOwnedByScreen = true
                        onDown(x, y)
                    }
                }
            }
            TOUCH_MOVE -> {
                val b = captured
                if (!dialogDragY.isNaN() && dialog != null) {
                    // A drag that actually scrolls the dialog is not a button press.
                    if (dialog?.scrollBy(dialogDragY - y) == true && b != null) {
                        b.pressed = false
                        captured = null
                    } else if (b != null) {
                        b.pressed = b.hit(x, y, min)
                    }
                    dialogDragY = y
                } else if (b != null) {
                    b.pressed = b.hit(x, y, min)
                } else if (touchOwnedByScreen) {
                    onMove(x, y)
                }
            }
            TOUCH_UP -> {
                val b = captured
                captured = null
                if (b != null) {
                    val inside = b.pressed
                    b.pressed = false
                    if (inside) {
                        ui.haptic(Host.HAPTIC_TICK)
                        b.onClick()
                    }
                } else if (touchOwnedByScreen) {
                    onUp(x, y)
                }
                touchOwnedByScreen = false
            }
            else -> {
                captured?.pressed = false
                captured = null
                if (touchOwnedByScreen) onCancel()
                touchOwnedByScreen = false
            }
        }
        app.host.invalidate()
    }

    fun handleBack(): Boolean {
        val d = dialog
        if (d != null) {
            // For a modal (non-dismissible) dialog, onDismiss doubles as its back handler.
            if (d.dismissible) dismissDialog()
            d.onDismiss?.invoke()
            return true
        }
        return onBack()
    }

    companion object {
        const val TOUCH_DOWN = 0
        const val TOUCH_MOVE = 1
        const val TOUCH_UP = 2
        const val TOUCH_CANCEL = 3
    }
}
