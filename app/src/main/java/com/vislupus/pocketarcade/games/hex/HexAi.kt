package com.vislupus.pocketarcade.games.hex

/** A suggested action: place hand piece [slot] (after [turns] taps) at (q, r), or merge. */
class HexMove(val merge: Boolean, val slot: Int, val turns: Int, val q: Int, val r: Int, val cell: Int)

/**
 * Advisor for Hex Link. Scores every legal action by immediate points plus board-shape terms:
 * keeping same colors together, not sealing off single empty cells, and freeing space with a
 * merge panel once the board becomes crowded.
 */
class HexAi(private val b: HexBoard) {
    fun best(): HexMove? {
        var bestScore = Float.NEGATIVE_INFINITY
        var best: HexMove? = null
        val empty = b.emptyCount()
        for (slot in b.hand.indices) {
            var p = b.hand[slot] ?: continue
            for (turn in 0 until p.size) {
                if (turn > 0) p = p.rotated()
                for (i in 0 until b.count) {
                    val q = b.cellQ[i]
                    val r = b.cellR[i]
                    if (!b.fits(p, q, r)) continue
                    val points = (b.evaluatePlacement(p, q, r) and 0xFFFFFFFFFFL).toFloat()
                    val s = points + shape(p, q, r, empty)
                    if (s > bestScore) {
                        bestScore = s
                        best = HexMove(false, slot, turn, q, r, i)
                    }
                }
            }
        }
        // A merge is worth more the fuller the board is.
        val pressure = if (empty <= 8) 6f else if (empty <= 16) 2.5f else 0.8f
        for (c in 0 until 3) {
            if (b.merges[c] <= 0) continue
            for (i in 0 until b.count) {
                val gain = b.mergeGain(c, i)
                if (gain < 2) continue
                val s = (gain - 1) * pressure + gain * 0.5f - 3f
                if (s > bestScore) {
                    bestScore = s
                    best = HexMove(true, c, 0, b.cellQ[i], b.cellR[i], i)
                }
            }
        }
        return best
    }

    private fun shape(p: HexPiece, q: Int, r: Int, empty: Int): Float {
        var s = 0f
        for (i in 0 until p.size) {
            val j = b.at(q + p.dq(i), r + p.dr(i))
            for (k in b.neighbors[j]) {
                if (b.color[k] == p.colors[i]) s += 0.7f + 0.15f * b.value[k].coerceAtMost(20)
                else if (b.color[k] >= 0) s -= 0.15f
            }
            // Edge cells have fewer neighbours: slightly worse places for growing groups.
            s -= (6 - b.neighbors[j].size) * 0.08f
        }
        // Penalize sealing an empty cell so that nothing bigger than a single fits there.
        for (i in 0 until p.size) {
            val j = b.at(q + p.dq(i), r + p.dr(i))
            for (k in b.neighbors[j]) {
                if (b.color[k] >= 0 || covered(p, q, r, k)) continue
                var free = 0
                for (m in b.neighbors[k]) if (b.color[m] < 0 && !covered(p, q, r, m)) free++
                if (free == 0) s -= 1.4f
            }
        }
        if (empty < 12) s -= p.size * 0.3f
        return s
    }

    private fun covered(p: HexPiece, q: Int, r: Int, cell: Int): Boolean {
        for (i in 0 until p.size) if (b.at(q + p.dq(i), r + p.dr(i)) == cell) return true
        return false
    }
}
