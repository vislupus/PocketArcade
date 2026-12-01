package com.vislupus.pocketarcade.games.masyu

/**
 * Constraint solver for the pearl loop puzzle: local deduction rules to a fixpoint, a rule that
 * forbids closing a loop too early, and depth-first search on the remaining edges.
 * Used to guarantee that generated puzzles have exactly one solution.
 */
class MasyuSolver(private val g: MasyuGrid, private val pearls: IntArray) {
    private val st = ByteArray(g.edgeCount)
    private val trail = IntArray(g.edgeCount)
    private var tp = 0
    private var changed = false
    private val uf = IntArray(g.cellCount)
    private val lines = BooleanArray(g.edgeCount)

    var solutions = 0
        private set
    var aborted = false
        private set
    val firstSolution = BooleanArray(g.edgeCount)
    private var maxSolutions = 2
    /** Search nodes visited by the last [solve]; 1 means pure deduction was enough. */
    var nodes = 0
        private set
    private var budget = 0

    /** Counts solutions up to [max]. Check [aborted]: true means the node budget ran out. */
    fun solve(max: Int, nodeBudget: Int): Int {
        st.fill(UNK)
        tp = 0
        solutions = 0
        aborted = false
        nodes = 0
        budget = nodeBudget
        maxSolutions = max
        dfs()
        return solutions
    }

    private fun s(e: Int): Byte = if (e < 0) OFF else st[e]

    private fun set(e: Int, v: Byte): Boolean {
        if (e < 0) return v == OFF
        val cur = st[e]
        if (cur == v) return true
        if (cur != UNK) return false
        st[e] = v
        trail[tp++] = e
        changed = true
        return true
    }

    private fun undo(mark: Int) {
        while (tp > mark) st[trail[--tp]] = UNK
    }

    private fun applyCell(cell: Int): Boolean {
        val b = cell * 4
        val ce = g.cellEdge
        var on = 0
        var unk = 0
        for (d in 0 until 4) {
            val v = s(ce[b + d])
            if (v == ON) on++ else if (v == UNK) unk++
        }
        val p = pearls[cell]
        if (on > 2) return false
        if (on == 2) {
            for (d in 0 until 4) if (s(ce[b + d]) == UNK) set(ce[b + d], OFF)
        } else if (on == 1) {
            if (unk == 0) return false
            if (unk == 1) for (d in 0 until 4) if (s(ce[b + d]) == UNK) set(ce[b + d], ON)
        } else if (p != MasyuGrid.NONE) {
            if (unk < 2) return false
            if (unk == 2) for (d in 0 until 4) if (s(ce[b + d]) == UNK) set(ce[b + d], ON)
        } else if (unk == 1) {
            for (d in 0 until 4) if (s(ce[b + d]) == UNK) set(ce[b + d], OFF)
        }
        if (p == MasyuGrid.WHITE) {
            for (d in 0 until 4) {
                val e = ce[b + d]
                val o = ce[b + (d xor 2)]
                val v = s(e)
                if (v == ON) {
                    if (!set(o, ON) || !set(ce[b + ((d + 1) and 3)], OFF) || !set(ce[b + ((d + 3) and 3)], OFF)) return false
                } else if (v == OFF) {
                    if (!set(o, OFF)) return false
                }
            }
            for (d in 0 until 2) {
                val f1 = g.farEdge(cell, d)
                val f2 = g.farEdge(cell, d + 2)
                if (s(ce[b + d]) == ON && s(ce[b + d + 2]) == ON) {
                    val s1 = s(f1)
                    val s2 = s(f2)
                    if (s1 == ON && s2 == ON) return false
                    if (s1 == ON && !set(f2, OFF)) return false
                    if (s2 == ON && !set(f1, OFF)) return false
                } else if (s(f1) == ON && s(f2) == ON) {
                    // Both far edges already run straight on this axis: the pearl cannot use it.
                    if (!set(ce[b + d], OFF)) return false
                }
            }
        } else if (p == MasyuGrid.BLACK) {
            for (d in 0 until 4) {
                val e = ce[b + d]
                val o = ce[b + (d xor 2)]
                val f = g.farEdge(cell, d)
                if (s(f) == OFF && !set(e, OFF)) return false
                val v = s(e)
                if (v == ON) {
                    if (!set(o, OFF) || !set(f, ON)) return false
                } else if (v == OFF) {
                    if (!set(o, ON)) return false
                }
            }
        }
        return true
    }

    private fun find(x: Int): Int {
        var r = x
        while (uf[r] != r) r = uf[r]
        var c = x
        while (uf[c] != r) {
            val n = uf[c]
            uf[c] = r
            c = n
        }
        return r
    }

    /** -1 = contradiction, 1 = a complete valid loop exists, 0 = undecided. */
    private fun loopRule(): Int {
        for (i in uf.indices) uf[i] = i
        var onEdges = 0
        var closed = false
        for (e in 0 until g.edgeCount) {
            if (st[e] != ON) continue
            onEdges++
            val a = find(g.edgeA[e])
            val b = find(g.edgeB[e])
            if (a == b) closed = true else uf[a] = b
        }
        if (closed) {
            for (e in 0 until g.edgeCount) {
                if (st[e] == UNK) set(e, OFF)
                lines[e] = st[e] == ON
            }
            return if (g.isSolved(lines, pearls)) 1 else -1
        }
        if (onEdges == 0) return 0
        // An edge joining the two ends of one path would close a loop. That is only acceptable
        // when the loop would contain every drawn edge and every pearl.
        var allInOne = -2
        for (e in 0 until g.edgeCount) {
            if (st[e] != UNK) continue
            val a = find(g.edgeA[e])
            if (a != find(g.edgeB[e])) continue
            if (allInOne == -2) allInOne = singleComponent()
            if (allInOne != a) set(e, OFF)
        }
        return 0
    }

    /** Root of the component holding all drawn edges and all pearls, or -1 when they are spread out. */
    private fun singleComponent(): Int {
        var root = -1
        for (e in 0 until g.edgeCount) {
            if (st[e] != ON) continue
            val r = find(g.edgeA[e])
            if (root == -1) root = r else if (root != r) return -1
        }
        for (cell in 0 until g.cellCount) {
            if (pearls[cell] != MasyuGrid.NONE && find(cell) != root) return -1
        }
        return root
    }

    private fun propagate(): Int {
        do {
            changed = false
            for (cell in 0 until g.cellCount) if (!applyCell(cell)) return -1
            val r = loopRule()
            if (r != 0) return r
        } while (changed)
        return 0
    }

    private fun pickEdge(): Int {
        var best = -1
        var bestUnk = 9
        var fallback = -1
        for (cell in 0 until g.cellCount) {
            var on = 0
            var unk = 0
            var firstUnk = -1
            for (d in 0 until 4) {
                val e = g.cellEdge[cell * 4 + d]
                val v = s(e)
                if (v == ON) on++ else if (v == UNK) {
                    unk++
                    if (firstUnk < 0) firstUnk = e
                }
            }
            if (unk == 0) continue
            if (fallback < 0) fallback = firstUnk
            val constrained = on == 1 || pearls[cell] != MasyuGrid.NONE
            if (constrained && unk < bestUnk) {
                bestUnk = unk
                best = firstUnk
            }
        }
        return if (best >= 0) best else fallback
    }

    private fun dfs() {
        if (nodes++ > budget) {
            aborted = true
            return
        }
        val mark = tp
        val status = propagate()
        if (status == 1) {
            if (solutions == 0) for (e in 0 until g.edgeCount) firstSolution[e] = st[e] == ON
            solutions++
        } else if (status == 0) {
            val e = pickEdge()
            if (e >= 0) {
                val m2 = tp
                st[e] = ON
                trail[tp++] = e
                dfs()
                undo(m2)
                if (solutions < maxSolutions && !aborted) {
                    st[e] = OFF
                    trail[tp++] = e
                    dfs()
                    undo(m2)
                }
            }
        }
        undo(mark)
    }

    private companion object {
        const val UNK: Byte = 0
        const val ON: Byte = 1
        const val OFF: Byte = 2
    }
}
