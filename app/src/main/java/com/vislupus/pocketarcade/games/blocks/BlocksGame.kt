package com.vislupus.pocketarcade.games.blocks

import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Kv
import kotlin.math.pow
import kotlin.random.Random

/**
 * Falling-block puzzle rules: seven four-cell pieces, bag randomizer, wall kicks, hold,
 * lock delay and guideline-style scoring. Pure logic, no drawing, fully unit-testable.
 */
class BlocksGame(private val rng: Random) {
    val cols = AppConfig.Blocks.COLS
    val rows = AppConfig.Blocks.ROWS

    /** 0 = empty, 1..7 = piece type + 1. Row 0 is the top. */
    val board = IntArray(cols * rows)

    var type = 0
        private set
    var rot = 0
        private set
    var x = 0
        private set
    var y = 0
        private set
    var hold = -1
        private set
    var holdUsed = false
        private set
    val queue = ArrayList<Int>()

    var score = 0L
        private set
    var lines = 0
        private set
    var over = false
        private set

    /** Rows removed by the most recent lock, for the clear flash. Empty when none. */
    var lastCleared: IntArray = IntArray(0)
        private set

    /** Incremented whenever a new piece spawns; lets the UI recompute hints lazily. */
    var pieceSerial = 0
        private set

    private var gravityTimer = 0f
    private var lockTimer = 0f
    private var lockResets = 0

    val level: Int get() = 1 + lines / AppConfig.Blocks.LINES_PER_LEVEL

    fun start() {
        board.fill(0)
        queue.clear()
        hold = -1
        holdUsed = false
        score = 0
        lines = 0
        over = false
        lastCleared = IntArray(0)
        refill()
        spawn(queue.removeAt(0))
    }

    private fun refill() {
        while (queue.size < AppConfig.Blocks.NEXT_COUNT + 1) {
            val bag = intArrayOf(0, 1, 2, 3, 4, 5, 6)
            for (i in bag.size - 1 downTo 1) {
                val j = rng.nextInt(i + 1)
                val t = bag[i]
                bag[i] = bag[j]
                bag[j] = t
            }
            for (b in bag) queue.add(b)
        }
    }

    private fun spawn(t: Int) {
        type = t
        rot = 0
        x = (cols - 4) / 2
        y = 0
        gravityTimer = 0f
        lockTimer = 0f
        lockResets = 0
        pieceSerial++
        refill()
        if (collides(type, rot, x, y)) over = true
    }

    /** For animation: board indices (or -1) and type of the piece that locked last, before any rows were removed. */
    val lastLock = IntArray(4) { -1 }
    var lastLockType = 0
        private set

    fun cellX(t: Int, r: Int, i: Int): Int = SHAPES[t][r][i * 2]
    fun cellY(t: Int, r: Int, i: Int): Int = SHAPES[t][r][i * 2 + 1]

    fun collides(t: Int, r: Int, px: Int, py: Int): Boolean = collides(board, t, r, px, py)

    fun collides(b: IntArray, t: Int, r: Int, px: Int, py: Int): Boolean {
        val s = SHAPES[t][r]
        for (i in 0 until 4) {
            val cx = px + s[i * 2]
            val cy = py + s[i * 2 + 1]
            if (cx < 0 || cx >= cols || cy >= rows) return true
            if (cy >= 0 && b[cy * cols + cx] != 0) return true
        }
        return false
    }

    private fun touched() {
        if (lockTimer > 0f && lockResets < AppConfig.Blocks.MAX_LOCK_RESETS) {
            lockTimer = 0f
            lockResets++
        }
    }

    fun move(dx: Int): Boolean {
        if (over || collides(type, rot, x + dx, y)) return false
        x += dx
        touched()
        return true
    }

    /** dir = +1 clockwise, -1 counter-clockwise. Tries the five standard kick offsets. */
    fun rotate(dir: Int): Boolean {
        if (over || type == O) return false
        val to = (rot + dir + 4) % 4
        val table = if (type == I) KICKS_I else KICKS_JLSTZ
        val k = table[rot * 2 + (if (dir > 0) 0 else 1)]
        for (i in 0 until 5) {
            val nx = x + k[i * 2]
            val ny = y - k[i * 2 + 1]
            if (!collides(type, to, nx, ny)) {
                x = nx
                y = ny
                rot = to
                touched()
                return true
            }
        }
        return false
    }

    fun softDrop(): Boolean {
        if (over || collides(type, rot, x, y + 1)) return false
        y++
        score += AppConfig.Blocks.SOFT_DROP_POINTS
        gravityTimer = 0f
        return true
    }

    fun hardDrop() {
        if (over) return
        var n = 0
        while (!collides(type, rot, x, y + 1)) {
            y++
            n++
        }
        score += n.toLong() * AppConfig.Blocks.HARD_DROP_POINTS
        lock()
    }

    fun holdPiece(): Boolean {
        if (over || holdUsed) return false
        val cur = type
        if (hold < 0) {
            hold = cur
            spawn(queue.removeAt(0))
        } else {
            val h = hold
            hold = cur
            spawn(h)
        }
        holdUsed = true
        return true
    }

    fun ghostY(): Int {
        var gy = y
        while (!collides(type, rot, x, gy + 1)) gy++
        return gy
    }

    /** Seconds per row for the current level (guideline curve, floored for playability). */
    fun gravityInterval(): Float {
        val l = (level - 1).coerceAtMost(19)
        return (0.8f - l * 0.007f).pow(l).coerceAtLeast(AppConfig.Blocks.MIN_GRAVITY_SECONDS)
    }

    /** Advances gravity and lock delay. Returns true when a piece locked during this step. */
    fun tick(dt: Float): Boolean {
        if (over) return false
        if (collides(type, rot, x, y + 1)) {
            lockTimer += dt
            if (lockTimer >= AppConfig.Blocks.LOCK_DELAY_SECONDS) {
                lock()
                return true
            }
        } else {
            lockTimer = 0f
            gravityTimer += dt
            val step = gravityInterval()
            while (gravityTimer >= step && !collides(type, rot, x, y + 1)) {
                gravityTimer -= step
                y++
            }
        }
        return false
    }

    private fun lock() {
        val s = SHAPES[type][rot]
        for (i in 0 until 4) {
            val cx = x + s[i * 2]
            val cy = y + s[i * 2 + 1]
            if (cy >= 0) board[cy * cols + cx] = type + 1
            lastLock[i] = if (cy >= 0) cy * cols + cx else -1
        }
        lastLockType = type
        val cleared = ArrayList<Int>(4)
        for (r in 0 until rows) {
            var full = true
            for (c in 0 until cols) if (board[r * cols + c] == 0) {
                full = false
                break
            }
            if (full) cleared.add(r)
        }
        if (cleared.isNotEmpty()) {
            val lvl = level
            var write = rows - 1
            for (r in rows - 1 downTo 0) {
                if (cleared.contains(r)) continue
                if (write != r) for (c in 0 until cols) board[write * cols + c] = board[r * cols + c]
                write--
            }
            for (r in write downTo 0) for (c in 0 until cols) board[r * cols + c] = 0
            score += AppConfig.Blocks.LINE_SCORES[cleared.size - 1].toLong() * lvl
            lines += cleared.size
        }
        lastCleared = cleared.toIntArray()
        holdUsed = false
        spawn(queue.removeAt(0))
    }

    fun save(kv: Kv) {
        kv.put("board", board)
        kv.put("cur", intArrayOf(type, rot, x, y, hold, if (holdUsed) 1 else 0, lines))
        kv.put("queue", queue.toIntArray())
        kv.put("score", score)
    }

    fun load(kv: Kv): Boolean {
        val b = kv.ints("board") ?: return false
        val cur = kv.ints("cur") ?: return false
        val q = kv.ints("queue") ?: return false
        if (b.size != board.size || cur.size != 7 || q.isEmpty()) return false
        if (b.any { it !in 0..7 } || q.any { it !in 0..6 }) return false
        if (cur[0] !in 0..6 || cur[1] !in 0..3 || cur[4] !in -1..6) return false
        b.copyInto(board)
        type = cur[0]
        rot = cur[1]
        x = cur[2]
        y = cur[3]
        hold = cur[4]
        holdUsed = cur[5] == 1
        lines = cur[6].coerceAtLeast(0)
        queue.clear()
        for (v in q) queue.add(v)
        refill()
        score = kv.long("score").coerceAtLeast(0)
        over = false
        gravityTimer = 0f
        lockTimer = 0f
        lockResets = 0
        pieceSerial++
        if (collides(type, rot, x, y)) return false
        return true
    }

    companion object {
        const val I = 0
        const val O = 3

        /** Base cells (x, y pairs) and bounding-box size for I, J, L, O, S, T, Z. */
        private val BASE = arrayOf(
            intArrayOf(0, 1, 1, 1, 2, 1, 3, 1),
            intArrayOf(0, 0, 0, 1, 1, 1, 2, 1),
            intArrayOf(2, 0, 0, 1, 1, 1, 2, 1),
            intArrayOf(1, 0, 2, 0, 1, 1, 2, 1),
            intArrayOf(1, 0, 2, 0, 0, 1, 1, 1),
            intArrayOf(1, 0, 0, 1, 1, 1, 2, 1),
            intArrayOf(0, 0, 1, 0, 1, 1, 2, 1),
        )
        private val BOX = intArrayOf(4, 3, 3, 4, 3, 3, 3)

        /** SHAPES[type][rotation] = 4 (x, y) pairs; rotation is clockwise about the box center. */
        val SHAPES: Array<Array<IntArray>> = Array(7) { t ->
            val out = ArrayList<IntArray>(4)
            var cur = BASE[t]
            for (r in 0 until 4) {
                out.add(cur)
                if (t == O) continue
                val next = IntArray(8)
                for (i in 0 until 4) {
                    next[i * 2] = BOX[t] - 1 - cur[i * 2 + 1]
                    next[i * 2 + 1] = cur[i * 2]
                }
                cur = next
            }
            out.toTypedArray()
        }

        // Kick offsets (x, y with y up), indexed by from * 2 + (0 = clockwise, 1 = counter-clockwise).
        private val KICKS_JLSTZ = arrayOf(
            intArrayOf(0, 0, -1, 0, -1, 1, 0, -2, -1, -2),
            intArrayOf(0, 0, 1, 0, 1, 1, 0, -2, 1, -2),
            intArrayOf(0, 0, 1, 0, 1, -1, 0, 2, 1, 2),
            intArrayOf(0, 0, 1, 0, 1, -1, 0, 2, 1, 2),
            intArrayOf(0, 0, 1, 0, 1, 1, 0, -2, 1, -2),
            intArrayOf(0, 0, -1, 0, -1, 1, 0, -2, -1, -2),
            intArrayOf(0, 0, -1, 0, -1, -1, 0, 2, -1, 2),
            intArrayOf(0, 0, -1, 0, -1, -1, 0, 2, -1, 2),
        )
        private val KICKS_I = arrayOf(
            intArrayOf(0, 0, -2, 0, 1, 0, -2, -1, 1, 2),
            intArrayOf(0, 0, -1, 0, 2, 0, -1, 2, 2, -1),
            intArrayOf(0, 0, -1, 0, 2, 0, -1, 2, 2, -1),
            intArrayOf(0, 0, 2, 0, -1, 0, 2, 1, -1, -2),
            intArrayOf(0, 0, 2, 0, -1, 0, 2, 1, -1, -2),
            intArrayOf(0, 0, 1, 0, -2, 0, 1, -2, -2, 1),
            intArrayOf(0, 0, 1, 0, -2, 0, 1, -2, -2, 1),
            intArrayOf(0, 0, -2, 0, 1, 0, -2, -1, 1, 2),
        )
    }
}
