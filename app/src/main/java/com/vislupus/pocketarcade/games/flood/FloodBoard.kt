package com.vislupus.pocketarcade.games.flood

import kotlin.random.Random

/**
 * Flood-fill colour puzzle. The region that contains the top-left cell takes the chosen colour
 * and absorbs every neighbouring cell of that colour. The board is solved when the region covers
 * everything. Only the region changes colour, so a position is fully described by the starting
 * board, the region and its colour; the solver uses that to stay cheap.
 */
class FloodBoard {
    var size = 14
        private set
    var colors = 6
        private set

    /** The board as dealt. Cells outside the region keep these colours for the whole game. */
    val start = IntArray(MAX_SIZE * MAX_SIZE)
    val region = BooleanArray(MAX_SIZE * MAX_SIZE)
    var regionSize = 0
        private set
    var color = 0
        private set

    /** Colours chosen so far, in order (used for undo, saving and the move count). */
    val history = ArrayList<Int>()
    val moves: Int get() = history.size
    val cellCount: Int get() = size * size
    val solved: Boolean get() = regionSize == cellCount

    private val queue = IntArray(MAX_SIZE * MAX_SIZE)

    fun generate(n: Int, k: Int, rng: Random) {
        size = n.coerceIn(4, MAX_SIZE)
        colors = k.coerceIn(3, MAX_COLORS)
        for (i in 0 until cellCount) start[i] = rng.nextInt(colors)
        reset()
    }

    /** Back to the dealt board, no moves made. */
    fun reset() {
        region.fill(false)
        color = start[0]
        region[0] = true
        regionSize = 1
        history.clear()
        regionSize += grow(region, color)
    }

    /** Colour of cell [i] as it looks now. */
    fun colorAt(i: Int): Int = if (region[i]) color else start[i]

    /** Plays colour [c]. Returns the number of cells absorbed, or -1 if [c] is the current colour. */
    fun play(c: Int): Int {
        if (c == color || c !in 0 until colors || solved) return -1
        color = c
        history.add(c)
        val gained = grow(region, c)
        regionSize += gained
        return gained
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val keep = ArrayList(history)
        keep.removeAt(keep.size - 1)
        reset()
        for (c in keep) play(c)
        return true
    }

    /** Adds to [reg] every cell of colour [c] connected to it. Returns how many were added. */
    private fun grow(reg: BooleanArray, c: Int): Int {
        var head = 0
        var tail = 0
        for (i in 0 until cellCount) if (reg[i]) queue[tail++] = i
        var added = 0
        while (head < tail) {
            val i = queue[head++]
            val x = i % size
            if (x > 0) tail = take(reg, i - 1, c, tail).also { if (it > tail) added++ }
            if (x < size - 1) tail = take(reg, i + 1, c, tail).also { if (it > tail) added++ }
            if (i >= size) tail = take(reg, i - size, c, tail).also { if (it > tail) added++ }
            if (i < cellCount - size) tail = take(reg, i + size, c, tail).also { if (it > tail) added++ }
        }
        return added
    }

    private fun take(reg: BooleanArray, j: Int, c: Int, tail: Int): Int {
        if (reg[j] || start[j] != c) return tail
        reg[j] = true
        queue[tail] = j
        return tail + 1
    }

    /**
     * Beam search over colour choices from the current position. Each candidate is scored by the
     * size of its region plus a bonus for every colour it has wiped out completely. Returns the
     * moves of the best solution found (empty if the board is already solved).
     */
    fun solve(width: Int = BEAM): IntArray {
        if (solved) return IntArray(0)
        var beam = ArrayList<State>()
        beam.add(State(region.copyOf(cellCount), color, regionSize, IntArray(0)))
        val next = ArrayList<State>()
        repeat(MAX_SIZE * MAX_COLORS) {
            next.clear()
            for (s in beam) {
                for (c in 0 until colors) {
                    if (c == s.color) continue
                    val reg = s.region.copyOf()
                    val gained = grow(reg, c)
                    if (gained == 0) continue
                    val child = State(reg, c, s.size + gained, s.path + c)
                    if (child.size == cellCount) return child.path
                    child.score = child.size + COLOR_BONUS * gone(reg)
                    next.add(child)
                }
            }
            if (next.isEmpty()) return IntArray(0)
            next.sortByDescending { it.score }
            beam = ArrayList(next.subList(0, minOf(width, next.size)))
        }
        return beam[0].path
    }

    /** Number of colours that no longer appear outside the region. */
    private fun gone(reg: BooleanArray): Int {
        var seen = 0
        for (i in 0 until cellCount) if (!reg[i]) seen = seen or (1 shl start[i])
        return colors - Integer.bitCount(seen)
    }

    /** Best next colour according to [solve], or -1. */
    fun bestMove(): Int {
        val path = solve()
        return if (path.isEmpty()) -1 else path[0]
    }

    private class State(val region: BooleanArray, val color: Int, val size: Int, val path: IntArray) {
        var score = 0f
    }

    companion object {
        const val MAX_SIZE = 22
        const val MAX_COLORS = 8
        const val BEAM = 14
        const val COLOR_BONUS = 12f
    }
}
