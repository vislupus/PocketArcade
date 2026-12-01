package com.vislupus.pocketarcade.games.arena

import com.vislupus.pocketarcade.R

/**
 * Tank classes of the arena. Every class is a set of barrels; a tank picks a stronger class at
 * levels 15, 30 and 45 from the children of its current one.
 *
 * A barrel is [F] floats: angle (radians, 0 = forward), side offset, length and width (in tank
 * radii), delay (part of the reload before its first shot), and multipliers for reload, damage,
 * bullet speed, penetration and recoil, then random spread (radians) and how much wider the
 * muzzle is than the base (1 = straight).
 */
object ArenaClasses {
    const val F = 13
    const val ANGLE = 0
    const val SIDE = 1
    const val LENGTH = 2
    const val WIDTH = 3
    const val DELAY = 4
    const val RELOAD = 5
    const val DAMAGE = 6
    const val SPEED = 7
    const val PEN = 8
    const val RECOIL = 9
    const val SPREAD = 10
    const val FLARE = 11
    const val SIZE = 12

    class Kind(
        val nameId: Int,
        val tier: Int,
        val parents: IntArray,
        val barrels: FloatArray,
        /** View width factor. */
        val fov: Float = 1f,
        /** Movement speed factor. */
        val speed: Float = 1f,
        /** True for classes built to ram: bots put points into body damage and health. */
        val rammer: Boolean = false,
    ) {
        val barrelCount: Int get() = barrels.size / F
    }

    private fun b(
        angle: Float = 0f, side: Float = 0f, length: Float = 1.9f, width: Float = 0.84f, delay: Float = 0f,
        reload: Float = 1f, damage: Float = 1f, speed: Float = 1f, pen: Float = 1f, recoil: Float = 1f,
        spread: Float = 0f, flare: Float = 1f, size: Float = 1f,
    ): FloatArray = floatArrayOf(angle, side, length, width, delay, reload, damage, speed, pen, recoil, spread, flare, size)

    private fun join(vararg parts: FloatArray): FloatArray {
        var n = 0
        for (p in parts) n += p.size
        val out = FloatArray(n)
        var k = 0
        for (p in parts) {
            p.copyInto(out, k)
            k += p.size
        }
        return out
    }

    private const val PI = 3.1415927f

    /** Evenly spaced barrels all around, every other one half a reload later. */
    private fun ring(n: Int, damage: Float): FloatArray {
        val parts = Array(n) { k -> b(angle = 2f * PI * k / n, delay = if (k % 2 == 0) 0f else 0.5f, damage = damage) }
        return join(*parts)
    }

    const val TANK = 0
    const val TWIN = 1
    const val SNIPER = 2
    const val GATLING = 3
    const val FLANK = 4
    const val TRIPLE = 5
    const val QUAD = 6
    const val RANGER = 7
    const val HUNTER = 8
    const val CANNON = 9
    const val SPRAY = 10
    const val THRUSTER = 11
    const val PENTA = 12
    const val OCTO = 13
    const val DEADEYE = 14
    const val PREDATOR = 15
    const val TITAN = 16
    const val STORM = 17
    const val ROCKET = 18

    val ALL: Array<Kind> = arrayOf(
        Kind(R.string.arena_class_tank, 0, intArrayOf(), b()),
        Kind(R.string.arena_class_twin, 1, intArrayOf(TANK), join(b(side = -0.5f, width = 0.74f, damage = 0.7f), b(side = 0.5f, width = 0.74f, delay = 0.5f, damage = 0.7f))),
        Kind(R.string.arena_class_sniper, 1, intArrayOf(TANK), b(length = 2.4f, reload = 1.5f, damage = 1.5f, speed = 1.45f, pen = 1.2f), fov = 1.15f),
        Kind(R.string.arena_class_gatling, 1, intArrayOf(TANK), b(reload = 0.5f, damage = 0.7f, spread = 0.22f, flare = 1.55f, size = 0.8f)),
        Kind(R.string.arena_class_flank, 1, intArrayOf(TANK), join(b(), b(angle = PI, length = 1.6f))),
        Kind(
            R.string.arena_class_triple, 2, intArrayOf(TWIN),
            join(b(damage = 0.7f), b(angle = -0.785f, length = 1.65f, delay = 0.5f, damage = 0.7f), b(angle = 0.785f, length = 1.65f, delay = 0.5f, damage = 0.7f)),
        ),
        Kind(R.string.arena_class_quad, 2, intArrayOf(TWIN, FLANK), ring(4, 0.75f)),
        Kind(R.string.arena_class_ranger, 2, intArrayOf(SNIPER), b(length = 2.75f, reload = 1.9f, damage = 1.75f, speed = 1.65f, pen = 1.3f), fov = 1.35f),
        Kind(
            R.string.arena_class_hunter, 2, intArrayOf(SNIPER),
            join(b(length = 2.4f, width = 0.56f, reload = 1.6f, damage = 1.05f, speed = 1.4f), b(length = 2.05f, width = 0.9f, delay = 0.18f, reload = 1.6f, damage = 1.05f, speed = 1.4f)),
            fov = 1.2f,
        ),
        Kind(R.string.arena_class_cannon, 2, intArrayOf(GATLING), b(width = 1.22f, reload = 3.4f, damage = 3.6f, speed = 0.72f, pen = 2.2f, recoil = 5f)),
        Kind(
            R.string.arena_class_spray, 2, intArrayOf(GATLING),
            join(
                b(side = -0.45f, length = 1.55f, width = 0.38f, reload = 0.55f, damage = 0.5f, size = 0.9f),
                b(side = 0.45f, length = 1.55f, width = 0.38f, delay = 0.5f, reload = 0.55f, damage = 0.5f, size = 0.9f),
                b(side = -0.2f, length = 1.85f, width = 0.38f, delay = 0.25f, reload = 0.55f, damage = 0.5f, size = 0.9f),
                b(side = 0.2f, length = 1.85f, width = 0.38f, delay = 0.75f, reload = 0.55f, damage = 0.5f, size = 0.9f),
            ),
        ),
        Kind(
            R.string.arena_class_thruster, 2, intArrayOf(FLANK),
            join(b(damage = 1f), b(angle = 2.62f, length = 1.6f, damage = 0.3f, recoil = 3f, delay = 0.5f), b(angle = -2.62f, length = 1.6f, damage = 0.3f, recoil = 3f, delay = 0.5f)),
            speed = 1.08f, rammer = true,
        ),
        Kind(
            R.string.arena_class_penta, 3, intArrayOf(TRIPLE),
            join(
                b(damage = 0.62f),
                b(angle = -0.4f, length = 1.75f, delay = 0.33f, damage = 0.62f), b(angle = 0.4f, length = 1.75f, delay = 0.33f, damage = 0.62f),
                b(angle = -0.8f, length = 1.6f, delay = 0.66f, damage = 0.62f), b(angle = 0.8f, length = 1.6f, delay = 0.66f, damage = 0.62f),
            ),
        ),
        Kind(R.string.arena_class_octo, 3, intArrayOf(QUAD), ring(8, 0.62f)),
        Kind(R.string.arena_class_deadeye, 3, intArrayOf(RANGER), b(length = 3.0f, reload = 2.2f, damage = 2.2f, speed = 1.9f, pen = 1.5f), fov = 1.55f),
        Kind(
            R.string.arena_class_predator, 3, intArrayOf(HUNTER),
            join(
                b(length = 2.55f, width = 0.5f, reload = 1.7f, damage = 1f, speed = 1.45f),
                b(length = 2.25f, width = 0.76f, delay = 0.14f, reload = 1.7f, damage = 1f, speed = 1.45f),
                b(length = 1.95f, width = 1.02f, delay = 0.28f, reload = 1.7f, damage = 1f, speed = 1.45f),
            ),
            fov = 1.35f,
        ),
        Kind(R.string.arena_class_titan, 3, intArrayOf(CANNON), b(width = 1.5f, reload = 4.3f, damage = 5.6f, speed = 0.66f, pen = 2.8f, recoil = 8f)),
        Kind(
            R.string.arena_class_storm, 3, intArrayOf(SPRAY),
            join(
                b(side = -0.55f, length = 1.45f, width = 0.36f, reload = 0.5f, damage = 0.45f, size = 0.9f),
                b(side = 0.55f, length = 1.45f, width = 0.36f, delay = 0.5f, reload = 0.5f, damage = 0.45f, size = 0.9f),
                b(side = -0.28f, length = 1.75f, width = 0.36f, delay = 0.25f, reload = 0.5f, damage = 0.45f, size = 0.9f),
                b(side = 0.28f, length = 1.75f, width = 0.36f, delay = 0.75f, reload = 0.5f, damage = 0.45f, size = 0.9f),
                b(length = 2.05f, width = 0.36f, delay = 0.125f, reload = 0.5f, damage = 0.45f, size = 0.9f),
            ),
        ),
        Kind(
            R.string.arena_class_rocket, 3, intArrayOf(THRUSTER),
            join(
                b(damage = 1f),
                b(angle = 2.62f, length = 1.6f, damage = 0.3f, recoil = 3f, delay = 0.5f), b(angle = -2.62f, length = 1.6f, damage = 0.3f, recoil = 3f, delay = 0.5f),
                b(angle = 2.86f, length = 1.45f, damage = 0.3f, recoil = 3f), b(angle = -2.86f, length = 1.45f, damage = 0.3f, recoil = 3f),
            ),
            speed = 1.12f, rammer = true,
        ),
    )

    const val MAX_BARRELS = 8

    /** Classes a tank of class [k] can turn into (empty when there is no further tier). */
    fun children(k: Int): IntArray {
        var n = 0
        for (c in ALL.indices) if (k in ALL[c].parents) n++
        val out = IntArray(n)
        n = 0
        for (c in ALL.indices) if (k in ALL[c].parents) out[n++] = c
        return out
    }

    /** Highest tier a tank of [level] may have. */
    fun tierFor(level: Int): Int = when {
        level >= 45 -> 3
        level >= 30 -> 2
        level >= 15 -> 1
        else -> 0
    }
}
