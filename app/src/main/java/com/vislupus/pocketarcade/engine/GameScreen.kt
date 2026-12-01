package com.vislupus.pocketarcade.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.ui.theme.GameColors

/** Static description of a game for the home screen and score storage. */
class GameInfo(
    val id: String,
    val titleId: Int,
    val helpId: Int,
    val color: Int,
    /** Label of the headline record shown on the home card (score, level, wave...). */
    val bestLabelId: Int,
    val create: () -> GameScreen,
)

/** A per-game choice (difficulty, board size...) cycled from the pause menu. */
class GameOption(val key: String, val labelId: Int, val valueIds: IntArray, val def: Int)

/**
 * Common shell for every game: top bar, stat chips, hint/undo buttons, pause menu,
 * how-to-play card, result dialog, play clock and save/restore of the running game.
 */
abstract class GameScreen(val info: GameInfo) : Screen() {
    protected val play = RectF()
    protected val texts: Texts get() = app.host.texts
    protected val store: DataStore get() = app.host.data

    protected var over = false
    protected open val realtime: Boolean = false
    protected open val hasHint: Boolean = false
    protected open val hasUndo: Boolean = false
    protected open val options: List<GameOption> = emptyList()

    /** Optional game-specific button shown next to hint/undo (for example a speed toggle). */
    protected open val extraButton: Button? = null

    /** Score bucket; games with difficulty levels keep a separate best per level. */
    protected open val mode: String get() = "default"
    protected open val lowerIsBetter: Boolean = false

    /** Play time in milliseconds; only advances while [clockRunning] and no dialog is open. */
    protected var clockMs = 0L
    protected var clockRunning = false
    private var lastTick = -1L

    private val statLabel = arrayOfNulls<String>(3)
    private val statValue = arrayOfNulls<String>(3)
    private val statPulse = FloatArray(3)
    private var statCount = 0

    /** Shared sparks, rings, pops and floating texts, drawn above the playfield. */
    protected val fx = Fx()

    /** False when the system asks for reduced motion; games then skip their tweens. */
    protected val motion: Boolean get() = app.host.animationsEnabled

    /** The result card waits a moment so the last move can be seen playing out. */
    private var pendingResult: Dialog? = null
    private var resultTimer = 0f

    private var toast: String? = null
    private var toastUntil = 0L
    private var optionsChanged = false

    private val backBtn = Button(icon = Icons.ARROW_LEFT, style = Button.STYLE_GHOST) { app.back() }
    private val menuBtn = Button(icon = Icons.PAUSE, style = Button.STYLE_GHOST) { openMenu() }
    private val hintBtn = Button(icon = Icons.LIGHTBULB) { if (!over) onHint() }
    private val undoBtn = Button(icon = Icons.UNDO_2) { if (!over) onUndo() }

    /** The result card of a finished game; kept so the player can study the board and come back. */
    private var resultDialog: Dialog? = null
    private val resultBtn = Button(icon = Icons.ARROW_RIGHT, label = "", style = Button.STYLE_ACCENT) {
        resultDialog?.let { show(it) }
    }

    abstract fun newGame()
    protected abstract fun drawPlay(c: Canvas)
    protected open fun layoutPlay() {}
    protected open fun updatePlay(dt: Float) {}
    protected open fun animating(): Boolean = false
    protected open fun snapshot(): Kv? = null
    protected open fun restore(kv: Kv): Boolean = false
    protected open fun onHint() {}
    protected open fun onUndo() {}
    protected open fun canUndo(): Boolean = true

    protected fun opt(o: GameOption): Int = app.settings.option(info.id, o.key, o.def, o.valueIds.size)
    protected fun best(): Long? = store.best(info.id, mode)
    protected val paused: Boolean get() = dialog != null

    protected fun setStats(vararg pairs: String) {
        statCount = pairs.size / 2
        for (i in 0 until statCount) {
            statLabel[i] = pairs[i * 2]
            statValue[i] = pairs[i * 2 + 1]
        }
    }

    /**
     * Lets one stat chip pulse once. Games call this only for events worth noticing (a new level,
     * a cleared wave, a boss down), never for values that change all the time such as a clock,
     * a score or coins.
     */
    protected fun pulseStat(i: Int) {
        if (i in 0 until statCount && fx.enabled) statPulse[i] = 1f
    }

    /** Screen position of a stat chip, for effects that fly to or from it. */
    protected fun statX(i: Int): Float {
        val pad = ui.dp(12f)
        val gap = ui.dp(8f)
        val total = hudRight - (safeLeft + pad)
        val cw = (total - gap * (statCount - 1)) / statCount.coerceAtLeast(1)
        return safeLeft + pad + (cw + gap) * i + cw / 2f
    }

    protected fun statY(): Float = safeTop + ui.dp(56f + 34f)

    protected fun toast(message: String) {
        toast = message
        toastUntil = app.host.uptimeMs() + AppConfig.TOAST_MS
        app.host.invalidate()
    }

    protected fun formatTime(ms: Long): String {
        val s = ms / 1000
        val m = s / 60
        val sec = s % 60
        return if (sec < 10) "$m:0$sec" else "$m:$sec"
    }

    override fun onEnter() {
        buttons.clear()
        buttons.add(backBtn)
        buttons.add(menuBtn)
        if (hasHint) buttons.add(hintBtn)
        if (hasUndo) buttons.add(undoBtn)
        extraButton?.let { buttons.add(it) }
        buttons.add(resultBtn)
        resultBtn.label = texts.get(R.string.action_show_result)
        resultBtn.visible = false
        fx.enabled = app.host.animationsEnabled
        fx.clear()
        pendingResult = null
        for (i in statPulse.indices) statPulse[i] = 0f
        val saved = store.getState(info.id, KEY_STATE)
        var resumed = false
        if (saved != null) {
            val kv = Kv.decode(saved)
            resumed = kv.int("v") == AppConfig.SAVE_VERSION && try {
                restore(kv)
            } catch (e: RuntimeException) {
                false // A damaged save must never crash the game; start fresh instead.
            }
        }
        if (!resumed) {
            over = false
            clockMs = 0
            newGame()
        } else {
            over = false
            clockMs = kv(saved).long("clock")
        }
        if (!app.settings.helpSeen(info.id)) {
            app.settings.markHelpSeen(info.id)
            openHelp()
        } else if (resumed && realtime) {
            openMenu()
        }
    }

    private fun kv(s: String?): Kv = Kv.decode(s)

    override fun onPause() {
        lastTick = -1
        if (over) {
            store.putState(info.id, KEY_STATE, null)
            return
        }
        val snap = snapshot() ?: return
        snap.put("v", AppConfig.SAVE_VERSION)
        snap.put("clock", clockMs)
        store.putState(info.id, KEY_STATE, snap.encode())
        if (realtime && dialog == null) openMenu()
    }

    final override fun layout() {
        val bar = ui.dp(56f)
        val pad = ui.dp(12f)
        val top = safeTop
        backBtn.r.set(safeLeft + ui.dp(4f), top + ui.dp(4f), safeLeft + ui.dp(52f), top + ui.dp(52f))
        menuBtn.r.set(w - safeRight - ui.dp(52f), top + ui.dp(4f), w - safeRight - ui.dp(4f), top + ui.dp(52f))
        val hudTop = top + bar
        val hudH = ui.dp(52f)
        var right = w - safeRight - pad
        val bs = ui.dp(48f)
        if (hasHint) {
            hintBtn.r.set(right - bs, hudTop + ui.dp(2f), right, hudTop + ui.dp(2f) + bs)
            right -= bs + ui.dp(8f)
        }
        if (hasUndo) {
            undoBtn.r.set(right - bs, hudTop + ui.dp(2f), right, hudTop + ui.dp(2f) + bs)
            right -= bs + ui.dp(8f)
        }
        val extra = extraButton
        if (extra != null) {
            extra.r.set(right - bs, hudTop + ui.dp(2f), right, hudTop + ui.dp(2f) + bs)
            right -= bs + ui.dp(8f)
        }
        hudRight = right
        val rw = minOf(ui.dp(220f), w - safeLeft - safeRight - ui.dp(32f))
        resultBtn.r.set(w / 2f - rw / 2f, h - safeBottom - ui.dp(66f), w / 2f + rw / 2f, h - safeBottom - ui.dp(14f))
        play.set(safeLeft + pad, hudTop + hudH + pad, w - safeRight - pad, h - safeBottom - pad)
        layoutPlay()
    }

    private var hudRight = 0f

    final override fun update(dt: Float) {
        val now = app.host.uptimeMs()
        if (clockRunning && !over && dialog == null) {
            if (lastTick >= 0) clockMs += (now - lastTick).coerceIn(0, 1000)
            lastTick = now
        } else {
            lastTick = -1
        }
        if (dialog == null) {
            updatePlay(dt)
            fx.update(dt)
            for (i in 0 until statCount) if (statPulse[i] > 0f) statPulse[i] = (statPulse[i] - dt * 3.2f).coerceAtLeast(0f)
            val pending = pendingResult
            if (pending != null) {
                resultTimer -= dt
                if (resultTimer <= 0f) {
                    pendingResult = null
                    ui.haptic(Host.HAPTIC_STRONG)
                    show(pending)
                }
            }
        }
    }

    private fun pulsing(): Boolean {
        for (i in 0 until statCount) if (statPulse[i] > 0f) return true
        return false
    }

    override fun wantsFrames(): Boolean =
        dialog == null && ((realtime && !over) || animating() || fx.active || pendingResult != null || pulsing())

    final override fun draw(c: Canvas) {
        val pal = ui.pal
        val top = safeTop
        val bar = ui.dp(56f)
        ui.text(
            c, texts.get(info.titleId), safeLeft + ui.dp(60f), top + bar / 2f, ui.sp(20f), pal.text,
            Paint.Align.LEFT, true, w - safeLeft - safeRight - ui.dp(124f),
        )
        // Stat chips share the space left of the hint/undo buttons.
        val pad = ui.dp(12f)
        val hudTop = top + bar
        if (statCount > 0) {
            val gap = ui.dp(8f)
            val total = hudRight - (safeLeft + pad)
            val cw = (total - gap * (statCount - 1)) / statCount
            var x = safeLeft + pad
            for (i in 0 until statCount) {
                val pulse = statPulse[i]
                ui.round(c, x, hudTop + ui.dp(2f), x + cw, hudTop + ui.dp(50f), ui.dp(12f), pal.surface)
                if (pulse > 0f) ui.round(c, x, hudTop + ui.dp(2f), x + cw, hudTop + ui.dp(50f), ui.dp(12f), GameColors.withAlpha(pal.accent, (pulse * 70).toInt()))
                ui.text(c, statLabel[i] ?: "", x + cw / 2f, hudTop + ui.dp(15f), ui.sp(11f), pal.textDim, Paint.Align.CENTER, false, cw - ui.dp(10f))
                ui.text(c, statValue[i] ?: "", x + cw / 2f, hudTop + ui.dp(34f), ui.sp(17f) * (1f + 0.22f * pulse), pal.text, Paint.Align.CENTER, true, cw - ui.dp(10f))
                x += cw + gap
            }
        }
        undoBtn.enabled = !over && canUndo()
        hintBtn.enabled = !over
        resultBtn.visible = over && resultDialog != null && dialog == null && pendingResult == null
        drawPlay(c)
        fx.draw(ui, c)
        drawButtons(c)
        val msg = toast
        if (msg != null) {
            val now = app.host.uptimeMs()
            if (now < toastUntil) {
                // Transient message as a pill over the title bar, so it never covers the playfield.
                val size = ui.sp(14f)
                val tw = minOf(ui.measure(msg, size, true) + ui.dp(28f), w - safeLeft - safeRight - ui.dp(120f))
                val cy = top + bar / 2f
                ui.round(c, w / 2f - tw / 2f, cy - ui.dp(18f), w / 2f + tw / 2f, cy + ui.dp(18f), ui.dp(18f), pal.accent)
                ui.text(c, msg, w / 2f, cy, size, pal.onAccent, Paint.Align.CENTER, true, tw - ui.dp(20f))
                app.host.invalidateAfter(toastUntil - now + 16)
            } else {
                toast = null
            }
        }
        if (clockRunning && !over && dialog == null && !wantsFrames()) {
            app.host.invalidateAfter(1000 - clockMs % 1000 + 10)
        }
        drawDialog(c)
    }

    final override fun onDown(x: Float, y: Float) {
        if (!over) playDown(x, y)
    }

    final override fun onMove(x: Float, y: Float) {
        if (!over) playMove(x, y)
    }

    final override fun onUp(x: Float, y: Float) {
        if (!over) playUp(x, y)
    }

    protected open fun playDown(x: Float, y: Float) {}
    protected open fun playMove(x: Float, y: Float) {}
    protected open fun playUp(x: Float, y: Float) {}

    /** Games with two-handed controls set this and receive every finger in [playPointer]. */
    protected open val multiTouch: Boolean = false
    private val pointerIgnored = BooleanArray(MAX_POINTERS)

    final override fun onPointer(action: Int, id: Int, x: Float, y: Float) {
        if (!multiTouch || id !in 0 until MAX_POINTERS) return
        val release = action == TOUCH_UP || action == TOUCH_CANCEL
        if (action == TOUCH_DOWN) {
            // A finger that starts on a button, on a dialog or after the end belongs to the menu.
            pointerIgnored[id] = over || dialog != null || buttonHit(x, y)
        }
        if (pointerIgnored[id]) {
            if (release) pointerIgnored[id] = false
            // A release is still passed on, so no control stays held when the game resumes.
            if (!release) return
        }
        playPointer(action, id, x, y)
    }

    /** One finger: [action] is TOUCH_DOWN, TOUCH_MOVE, TOUCH_UP or TOUCH_CANCEL. */
    protected open fun playPointer(action: Int, id: Int, x: Float, y: Float) {}

    override fun onBack(): Boolean {
        // While the finished board is being studied, back returns to the result card.
        val result = resultDialog
        if (over && result != null) {
            pendingResult = null
            show(result)
            return true
        }
        // In real-time games the first back press pauses instead of leaving mid-action.
        if (realtime && !over) {
            openMenu()
            return true
        }
        return false
    }

    protected fun restart() {
        resultDialog = null
        pendingResult = null
        fx.clear()
        over = false
        clockMs = 0
        lastTick = -1
        store.putState(info.id, KEY_STATE, null)
        newGame()
        app.host.invalidate()
    }

    private fun openMenu() {
        optionsChanged = false
        val list = ArrayList<Button>()
        list.add(Button(icon = Icons.PLAY, label = texts.get(R.string.action_resume), style = Button.STYLE_ACCENT) { closeMenu() })
        list.add(Button(icon = Icons.ROTATE_CCW, label = texts.get(R.string.action_new_game)) {
            dismissDialog()
            restart()
        })
        for (o in options) {
            lateinit var b: Button
            b = Button(icon = Icons.SLIDERS_HORIZONTAL, label = optionLabel(o)) {
                val next = (opt(o) + 1) % o.valueIds.size
                app.settings.setOption(info.id, o.key, next)
                optionsChanged = true
                b.label = optionLabel(o)
            }
            list.add(b)
        }
        list.add(Button(icon = Icons.CIRCLE_HELP, label = texts.get(R.string.action_how_to_play)) { openHelp() })
        list.add(Button(icon = Icons.ARROW_LEFT, label = texts.get(R.string.action_exit)) {
            dismissDialog()
            app.pop()
        })
        val body = if (options.isEmpty()) "" else texts.get(R.string.menu_option_note)
        show(Dialog(texts.get(R.string.menu_paused), body, list, true) {
            if (optionsChanged) {
                optionsChanged = false
                restart()
            }
        })
    }

    private fun closeMenu() {
        dismissDialog()
        if (optionsChanged) {
            optionsChanged = false
            restart()
        }
    }

    private fun optionLabel(o: GameOption): String =
        texts.get(o.labelId) + ": " + texts.get(o.valueIds[opt(o)])

    private fun openHelp() {
        val done = {
            if (optionsChanged) {
                optionsChanged = false
                restart()
            }
        }
        val ok = Button(label = texts.get(R.string.action_got_it), style = Button.STYLE_ACCENT) {
            dismissDialog()
            done()
        }
        show(Dialog(texts.get(info.titleId), texts.get(info.helpId), listOf(ok), true, done))
    }

    /**
     * Ends the game: records [score] for the current [mode] and shows the result card.
     * [detail] is the already formatted result line (for example "Score: 1200").
     * The card always offers "Look at the board": it hides the card so the final position can be
     * studied, and a button at the bottom brings the card back.
     * The card appears after [delay] seconds so the final move can be watched first.
     */
    protected fun finish(
        title: String, detail: String, score: Long,
        primaryLabel: String? = null, primaryIcon: String? = null,
        delay: Float = AppConfig.RESULT_DELAY_SECONDS, onPrimary: (() -> Unit)? = null,
    ) {
        // A game that checks its end condition every frame calls this again and again while the
        // result waits; only the first call counts, otherwise the wait would start over forever.
        if (over && resultDialog != null) return
        over = true
        store.putState(info.id, KEY_STATE, null)
        // Nothing scored is never a record in games where more is better.
        val counts = if (lowerIsBetter) score >= 0 else score > 0
        val isBest = counts && store.submitScore(info.id, mode, score, lowerIsBetter)
        if (score >= 0 && !lowerIsBetter) headline(score)
        val body = if (isBest) detail + "\n" + texts.get(R.string.result_new_best) else detail
        val icon = primaryIcon ?: if (onPrimary != null) Icons.ARROW_RIGHT else Icons.ROTATE_CCW
        val primary = Button(icon = icon, label = primaryLabel ?: texts.get(R.string.action_play_again), style = Button.STYLE_ACCENT) {
            dismissDialog()
            resultDialog = null
            fx.clear()
            if (onPrimary != null) {
                over = false
                clockMs = 0
                onPrimary()
                app.host.invalidate()
            } else {
                restart()
            }
        }
        val look = Button(icon = Icons.EYE, label = texts.get(R.string.action_view_board)) { dismissDialog() }
        val home = Button(icon = Icons.ARROW_LEFT, label = texts.get(R.string.action_exit)) {
            dismissDialog()
            app.pop()
        }
        // Back on the card leaves the game; back while studying the board returns to the card.
        val d = Dialog(title, body, listOf(primary, look, home), false) {
            dismissDialog()
            app.pop()
        }
        resultDialog = d
        if (motion && delay > 0f) {
            pendingResult = d
            resultTimer = delay
            app.host.invalidate()
        } else {
            ui.haptic(Host.HAPTIC_STRONG)
            show(d)
        }
    }

    /** Updates the record shown on the home card (always "higher is better"). */
    protected fun headline(value: Long) {
        store.submitScore(info.id, MODE_TOP, value, false)
    }

    companion object {
        const val MAX_POINTERS = 10
        const val KEY_STATE = "state"
        const val MODE_TOP = "top"
    }
}
