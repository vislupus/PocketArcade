package com.vislupus.pocketarcade.games.pirates

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Steering and tactics for ships.
 *
 * Shared helpers ([sail], [engage], [advance]) move any ship with a limited turn rate, keep it
 * off the island and apart from its neighbours. [steer] is the enemy brain, one role per type:
 *  - Raiders slip past the defenders to a firing position near the shore and bombard the fort.
 *  - Corsairs hunt the player's ships: they pick the weakest reachable one (on Hard the whole
 *    pack agrees on a single victim), hold their distance at the edge of their range and circle.
 *  - Galleons anchor at long range, out-ranging the fort's reach, and shell it.
 *  - Fire ships run straight for the shore (weaving on Hard) and explode on arrival.
 * Shots lead moving targets on Normal and Hard.
 */
object PiratesAi {
    private const val TWO_PI = 6.2831855f

    /** Moves [s] by its heading and speed, then resolves the island and the map edge. */
    fun advance(w: PiratesWorld, s: Ship, dt: Float) {
        s.x += cos(s.heading) * s.speed * dt
        s.y += sin(s.heading) * s.speed * dt
        val dx = s.x - w.islandX
        val dy = s.y - w.islandY
        val d = sqrt(dx * dx + dy * dy)
        val min = PiratesWorld.ISLAND_R + s.radius * 0.8f
        if (d < min && d > 0.001f) {
            s.x = w.islandX + dx / d * min
            s.y = w.islandY + dy / d * min
        }
        if (!s.enemy) {
            s.x = s.x.coerceIn(2f, w.width - 2f)
            s.y = s.y.coerceIn(2f, w.height - 2f)
        }
    }

    /**
     * Sails toward the direction (dx, dy) at [throttle] of top speed.
     * Adds island avoidance (slide around it) and separation from nearby ships of the same side.
     */
    fun sail(w: PiratesWorld, s: Ship, dx: Float, dy: Float, throttle: Float, dt: Float, avoidIsland: Boolean) {
        var vx = dx
        var vy = dy
        val len = sqrt(vx * vx + vy * vy)
        if (len > 0.001f) {
            vx /= len
            vy /= len
        }
        if (avoidIsland) {
            val ix = s.x - w.islandX
            val iy = s.y - w.islandY
            val d = sqrt(ix * ix + iy * iy)
            val safe = PiratesWorld.ISLAND_R + s.radius + 6f
            if (d < safe && d > 0.001f) {
                val nx = ix / d
                val ny = iy / d
                val inward = -(vx * nx + vy * ny)
                if (inward > 0f) {
                    // Remove the inward part and slide along the shore on the side we already lean to.
                    val tx = -ny
                    val ty = nx
                    val side = if (vx * tx + vy * ty >= 0f) 1f else -1f
                    val k = (1f - (d - PiratesWorld.ISLAND_R) / (safe - PiratesWorld.ISLAND_R)).coerceIn(0f, 1f)
                    vx += nx * inward * (0.6f + k) + tx * side * (0.5f + k)
                    vy += ny * inward * (0.6f + k) + ty * side * (0.5f + k)
                }
            }
        }
        for (o in w.ships) {
            if (o === s || !o.alive || o.enemy != s.enemy) continue
            val ox = s.x - o.x
            val oy = s.y - o.y
            val d = sqrt(ox * ox + oy * oy)
            val near = (s.radius + o.radius) * 1.6f
            if (d < near && d > 0.001f) {
                val push = (near - d) / near * 1.5f
                vx += ox / d * push
                vy += oy / d * push
            }
        }
        turnToward(s, atan2(vy, vx), dt)
        // Slow down in hard turns so ships do not swing wide.
        val target = s.maxSpeed * throttle
        s.speed += (target - s.speed) * (2.5f * dt).coerceAtMost(1f)
        advance(w, s, dt)
    }

    private fun turnToward(s: Ship, want: Float, dt: Float) {
        var diff = want - s.heading
        while (diff > PI) diff -= TWO_PI
        while (diff < -PI) diff += TWO_PI
        val max = s.turnRate * dt
        s.heading += diff.coerceIn(-max, max)
        if (s.heading > PI) s.heading -= TWO_PI
        if (s.heading < -PI) s.heading += TWO_PI
    }

    /** Closes to [keep] distance from (tx, ty), then circles the target instead of sitting still. */
    fun engage(w: PiratesWorld, s: Ship, tx: Float, ty: Float, keep: Float, dt: Float) {
        val dx = tx - s.x
        val dy = ty - s.y
        val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        val nx = dx / d
        val ny = dy / d
        // Radial part pulls to the ring of radius [keep]; tangential part keeps the ship moving.
        val radial = ((d - keep) / keep).coerceIn(-1f, 1f)
        val tangential = (1f - kotlin.math.abs(radial)) * s.orbitSign
        sail(w, s, nx * radial - ny * tangential, ny * radial + nx * tangential, 0.55f + 0.45f * kotlin.math.abs(radial), dt, true)
    }

    fun steer(w: PiratesWorld, k: Int, dt: Float) {
        val s = w.ships[k]
        when (s.type) {
            PiratesWorld.TYPE_FIRESHIP -> {
                var dx = w.islandX - s.x
                var dy = w.islandY - s.y
                val d = sqrt(dx * dx + dy * dy)
                if (d < PiratesWorld.ISLAND_R + s.radius + 0.6f) {
                    w.ram(k)
                    return
                }
                if (w.difficulty >= 2 && d > PiratesWorld.ISLAND_R + 14f) {
                    // Weave to spoil the defenders' aim.
                    val wave = sin(w.time * 2.6f + s.phase) * 0.8f
                    val nx = -dy / d
                    val ny = dx / d
                    dx += nx * wave * d
                    dy += ny * wave * d
                }
                sail(w, s, dx, dy, 1f, dt, false)
            }
            PiratesWorld.TYPE_CORSAIR -> {
                var target = if (w.difficulty >= 2) w.focus() else -1
                if (target < 0 || !w.ships[target].alive) {
                    // Weakest reachable ship: distance matters, a damaged hull matters more.
                    var best = Float.MAX_VALUE
                    for (i in w.ships.indices) {
                        val o = w.ships[i]
                        if (!o.alive || o.enemy) continue
                        val dx = o.x - s.x
                        val dy = o.y - s.y
                        val v = sqrt(dx * dx + dy * dy) + o.hp * (if (w.difficulty >= 1) 0.5f else 0f)
                        if (v < best) {
                            best = v
                            target = i
                        }
                    }
                }
                if (target >= 0) {
                    s.targetShip = target
                    val t = w.ships[target]
                    // Out-range the victim when possible, otherwise fight at a comfortable distance.
                    val keep = if (s.range > t.range) s.range * 0.92f else s.range * 0.75f
                    engage(w, s, t.x, t.y, keep, dt)
                } else {
                    s.targetShip = -1
                    engage(w, s, w.islandX, w.islandY, PiratesWorld.ISLAND_R + s.range * 0.7f, dt)
                }
            }
            else -> {
                // Raiders and galleons: take a firing position around the island.
                val keep = PiratesWorld.ISLAND_R + s.range * (if (s.type == PiratesWorld.TYPE_GALLEON) 0.85f else 0.6f)
                var ex = 0f
                var ey = 0f
                if (w.difficulty >= 1 && s.type == PiratesWorld.TYPE_RAIDER) {
                    // Slip past defenders: lean away from player ships that are close.
                    for (o in w.ships) {
                        if (!o.alive || o.enemy) continue
                        val ox = s.x - o.x
                        val oy = s.y - o.y
                        val d = sqrt(ox * ox + oy * oy)
                        if (d < 16f && d > 0.001f) {
                            ex += ox / d * (16f - d) / 16f
                            ey += oy / d * (16f - d) / 16f
                        }
                    }
                }
                if (ex != 0f || ey != 0f) {
                    val dx = w.islandX - s.x
                    val dy = w.islandY - s.y
                    val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
                    val pull = if (d > keep) 1f else -0.4f
                    sail(w, s, dx / d * pull + ex * 1.6f, dy / d * pull + ey * 1.6f, 1f, dt, true)
                } else {
                    engage(w, s, w.islandX, w.islandY, keep, dt)
                }
            }
        }
    }
}
