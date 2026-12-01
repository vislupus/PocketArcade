package com.vislupus.pocketarcade.platform

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.vislupus.pocketarcade.engine.ArcadeApp
import com.vislupus.pocketarcade.engine.Screen

/**
 * The single view of the app. Everything is drawn on its hardware-accelerated canvas.
 * Frames are only scheduled while the current screen asks for them, so idle screens cost nothing.
 */
class GameView(context: Context) : View(context) {
    var app: ArcadeApp? = null
        set(value) {
            field = value
            applySize()
            invalidate()
        }

    private var lastFrameMs = 0L
    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0
    private var pointerId = -1

    init {
        isHapticFeedbackEnabled = true
        isFocusable = true
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            insetLeft = i.left
            insetTop = i.top
            insetRight = i.right
            insetBottom = i.bottom
        } else {
            @Suppress("DEPRECATION")
            run {
                insetLeft = insets.systemWindowInsetLeft
                insetTop = insets.systemWindowInsetTop
                insetRight = insets.systemWindowInsetRight
                insetBottom = insets.systemWindowInsetBottom
            }
        }
        applySize()
        return insets
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applySize()
    }

    private fun applySize() {
        if (width > 0 && height > 0) app?.resize(width, height, insetLeft, insetTop, insetRight, insetBottom)
    }

    /** Forget the previous frame time so the first frame after a pause does not jump. */
    fun resetClock() {
        lastFrameMs = 0L
    }

    override fun onDraw(canvas: Canvas) {
        val a = app ?: return
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs == 0L) 0f else (now - lastFrameMs) / 1000f
        val more = a.frame(canvas, dt)
        if (more) {
            lastFrameMs = now
            postInvalidateOnAnimation()
        } else {
            lastFrameMs = 0L
        }
        // Keep the display awake only while something is actually moving.
        if (keepScreenOn != more) keepScreenOn = more
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val a = app ?: return false
        forwardPointers(a, event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointerId = event.getPointerId(0)
                a.touch(Screen.TOUCH_DOWN, event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointerId)
                if (index >= 0) a.touch(Screen.TOUCH_MOVE, event.getX(index), event.getY(index))
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // The tracked finger lifted while another is still down: end the gesture there.
                if (event.getPointerId(event.actionIndex) == pointerId) {
                    a.touch(Screen.TOUCH_UP, event.getX(event.actionIndex), event.getY(event.actionIndex))
                    pointerId = -1
                }
            }
            MotionEvent.ACTION_UP -> {
                if (pointerId >= 0) a.touch(Screen.TOUCH_UP, event.x, event.y)
                pointerId = -1
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pointerId >= 0) a.touch(Screen.TOUCH_CANCEL, event.x, event.y)
                pointerId = -1
            }
        }
        return true
    }

    /** Passes every finger on separately, for games with two-handed controls. */
    private fun forwardPointers(a: ArcadeApp, event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                a.pointer(Screen.TOUCH_DOWN, event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) a.pointer(Screen.TOUCH_MOVE, event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                a.pointer(Screen.TOUCH_UP, event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until event.pointerCount) a.pointer(Screen.TOUCH_CANCEL, event.getPointerId(i), event.getX(i), event.getY(i))
            }
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
