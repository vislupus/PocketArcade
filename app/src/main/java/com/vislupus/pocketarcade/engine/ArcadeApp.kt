package com.vislupus.pocketarcade.engine

import android.graphics.Canvas
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.config.Settings
import com.vislupus.pocketarcade.ui.home.HomeScreen
import com.vislupus.pocketarcade.ui.theme.GameColors

/**
 * Platform-independent application core: owns the screen stack and forwards frames, touches,
 * back presses and lifecycle to the top screen. The Android view is only a thin adapter.
 */
class ArcadeApp(val host: Host) {
    val settings = Settings(host.prefs)
    val ui = Ui(host, settings)

    private val stack = ArrayList<Screen>()
    var width = 0
        private set
    var height = 0
        private set
    var insetLeft = 0
        private set
    var insetTop = 0
        private set
    var insetRight = 0
        private set
    var insetBottom = 0
        private set

    /** 1 right after a navigation, fading to 0: a cheap cross-fade from the background color. */
    private var fade = 0f

    val top: Screen? get() = stack.lastOrNull()
    val depth: Int get() = stack.size

    fun start() {
        ui.refresh()
        if (stack.isEmpty()) push(HomeScreen())
    }

    fun push(screen: Screen) {
        top?.onPause()
        screen.app = this
        stack.add(screen)
        screen.onEnter()
        screen.relayout()
        fade = if (host.animationsEnabled) 1f else 0f
        host.invalidate()
    }

    fun pop() {
        if (stack.size <= 1) return
        val s = stack.removeAt(stack.size - 1)
        s.onPause()
        s.onExit()
        val t = stack[stack.size - 1]
        t.relayout()
        t.onResume()
        fade = if (host.animationsEnabled) 1f else 0f
        host.invalidate()
    }

    fun resize(w: Int, h: Int, left: Int, top: Int, right: Int, bottom: Int) {
        width = w
        height = h
        insetLeft = left
        insetTop = top
        insetRight = right
        insetBottom = bottom
        ui.refresh()
        for (s in stack) s.relayout()
        host.invalidate()
    }

    /** Theme, text size or language changed. */
    fun appearanceChanged() {
        ui.refresh()
        for (s in stack) s.relayout()
        host.invalidate()
    }

    /**
     * Advances and renders one frame. Returns true when another frame should be scheduled;
     * idle puzzle screens return false so the device does no work between touches.
     */
    fun frame(c: Canvas, dtSeconds: Float): Boolean {
        val s = top ?: return false
        val dt = dtSeconds.coerceIn(0f, AppConfig.MAX_FRAME_DT)
        s.update(dt)
        c.drawColor(ui.pal.bg)
        s.draw(c)
        if (fade > 0f) {
            ui.rect(c, 0f, 0f, width.toFloat(), height.toFloat(), GameColors.withAlpha(ui.pal.bg, (fade * 255).toInt()))
            fade = (fade - dt / AppConfig.SCREEN_FADE_SECONDS).coerceAtLeast(0f)
            return true
        }
        return s.wantsFrames()
    }

    fun touch(action: Int, x: Float, y: Float) {
        top?.dispatchTouch(action, x, y)
    }

    /**
     * Every finger on its own, identified by [id], in addition to [touch] (which follows only the
     * first finger and drives buttons and dialogs). Games with two-handed controls use this.
     */
    fun pointer(action: Int, id: Int, x: Float, y: Float) {
        top?.onPointer(action, id, x, y)
    }

    /** Returns false when the platform should perform its default back action (leave the app). */
    fun back(): Boolean {
        val s = top ?: return false
        if (s.handleBack()) {
            host.invalidate()
            return true
        }
        if (stack.size > 1) {
            pop()
            return true
        }
        return false
    }

    fun pause() {
        for (s in stack) s.onPause()
    }
}
