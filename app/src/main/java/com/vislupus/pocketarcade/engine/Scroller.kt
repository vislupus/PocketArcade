package com.vislupus.pocketarcade.engine

import kotlin.math.abs

/** Vertical drag scrolling with a little inertia for canvas-drawn lists. */
class Scroller {
    var offset = 0f
        private set
    var max = 0f
    private var velocity = 0f
    private var lastY = 0f
    private var downY = 0f
    private var lastMs = 0L

    /** True once the finger moved farther than the tap slop; such a gesture is not a tap. */
    var dragging = false
        private set

    fun down(y: Float, nowMs: Long) {
        downY = y
        lastY = y
        lastMs = nowMs
        velocity = 0f
        dragging = false
    }

    fun move(y: Float, slop: Float, nowMs: Long) {
        if (!dragging && abs(y - downY) > slop) dragging = true
        if (dragging) {
            val dy = lastY - y
            offset = (offset + dy).coerceIn(0f, max.coerceAtLeast(0f))
            val dt = (nowMs - lastMs).coerceAtLeast(1)
            velocity = velocity * 0.4f + (dy / dt * 1000f) * 0.6f
        }
        lastY = y
        lastMs = nowMs
    }

    fun up(animate: Boolean) {
        if (!dragging || !animate) velocity = 0f
    }

    fun update(dt: Float) {
        if (velocity == 0f) return
        offset += velocity * dt
        velocity *= (1f - 4.5f * dt).coerceAtLeast(0f)
        if (offset < 0f || offset > max) {
            offset = offset.coerceIn(0f, max.coerceAtLeast(0f))
            velocity = 0f
        }
        if (abs(velocity) < 20f) velocity = 0f
    }

    fun clamp() {
        offset = offset.coerceIn(0f, max.coerceAtLeast(0f))
    }

    val moving: Boolean get() = velocity != 0f
}
