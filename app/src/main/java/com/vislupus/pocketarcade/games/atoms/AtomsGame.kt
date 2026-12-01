package com.vislupus.pocketarcade.games.atoms

import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.Kv
import kotlin.random.Random

/**
 * Atom-fusing ring puzzle. Atoms sit on a ring; each turn the piece in the middle is placed
 * into a gap. A plus placed between two equal atoms fuses them into the next element, and the
 * reaction continues outward as long as the atoms on both sides of the result match.
 * The game ends when the ring holds more than [AppConfig.Atoms.RING_LIMIT] atoms.
 *
 * Ring values: > 0 element number, [PLUS], [DARK] (dark plus: fuses any two neighbours).
 * The middle piece can also be [MINUS] (pick up an atom, or turn into a plus) and
 * [NEUTRINO] (copy an atom). An atom picked up with a minus can be sacrificed: tapping it in
 * the middle turns it into a plus.
 */
class AtomsGame(private val rng: Random) {
    val ring = IntArray(AppConfig.Atoms.RING_LIMIT + 2)

    /** Stable identity per ring slot, so the screen can animate atoms as they shift. */
    val ids = IntArray(AppConfig.Atoms.RING_LIMIT + 2)
    var count = 0
        private set
    private var nextId = 1

    var center = 1
        private set
    var centerId = 0
        private set

    /** True while the middle piece is an atom lifted by a minus: it must be placed next. */
    var lifted = false
        private set

    /** True while the middle piece was picked up with a minus and may be turned into a plus. */
    var convertible = false
        private set

    /** Whether the dark plus and the neutrino have been dealt at least once in this game. */
    private var darkSeen = false
    private var neutrinoSeen = false
    var score = 0L
        private set
    var moves = 0
        private set
    var highest = 1
        private set
    var over = false
        private set
    private var sincePlus = 0

    /** Results of the latest placement, for feedback. */
    var lastGain = 0L
        private set
    var lastChain = 0
        private set
    var lastFusedId = 0
        private set

    /**
     * Every single fusion of the latest placement in the order it happened, so the screen can
     * replay the reaction step by step. Per step: id of the plus (it becomes the new atom), ids of
     * the two atoms that fused into it, the new element, the points and the position in the chain.
     */
    val log = IntArray(LOG_STEPS * LOG_FIELDS)
    var logCount = 0
        private set

    fun start() {
        count = 0
        nextId = 1
        score = 0
        moves = 0
        highest = 1
        over = false
        sincePlus = 0
        lifted = false
        convertible = false
        darkSeen = false
        neutrinoSeen = false
        for (i in 0 until AppConfig.Atoms.START_ATOMS) {
            ring[count] = 1 + rng.nextInt(3)
            ids[count] = nextId++
            highest = maxOf(highest, ring[count])
            count++
        }
        center = 1 + rng.nextInt(3)
        centerId = nextId++
    }

    fun copyFrom(o: AtomsGame) {
        o.ring.copyInto(ring)
        o.ids.copyInto(ids)
        count = o.count
        nextId = o.nextId
        center = o.center
        centerId = o.centerId
        lifted = o.lifted
        convertible = o.convertible
        darkSeen = o.darkSeen
        neutrinoSeen = o.neutrinoSeen
        score = o.score
        moves = o.moves
        highest = o.highest
        over = o.over
        sincePlus = o.sincePlus
    }

    /** Places the middle piece so that it becomes ring slot [gap] (0..count). */
    fun insert(gap: Int): Boolean {
        if (over || center == MINUS || center == NEUTRINO) return false
        val g = gap.coerceIn(0, count)
        for (i in count downTo g + 1) {
            ring[i] = ring[i - 1]
            ids[i] = ids[i - 1]
        }
        ring[g] = center
        ids[g] = centerId
        count++
        val before = score
        lastChain = 0
        lastFusedId = 0
        logCount = 0
        react()
        lastGain = score - before
        lifted = false
        convertible = false
        moves++
        if (count > AppConfig.Atoms.RING_LIMIT) {
            over = true
            return true
        }
        deal()
        return true
    }

    /** With a minus: lifts atom [index] into the middle. With a neutrino: copies it there. */
    fun take(index: Int): Boolean {
        if (over || index !in 0 until count || ring[index] <= 0) return false
        if (center == MINUS) {
            center = ring[index]
            centerId = ids[index]
            for (i in index until count - 1) {
                ring[i] = ring[i + 1]
                ids[i] = ids[i + 1]
            }
            count--
            lifted = true
            convertible = true
            return true
        }
        if (center == NEUTRINO) {
            center = ring[index]
            centerId = nextId++
            lifted = true
            convertible = false
            return true
        }
        return false
    }

    /**
     * Turns the middle piece into a plus: a minus that is not needed, or an atom that was just
     * picked up with a minus (that atom is sacrificed).
     */
    fun convertMinus(): Boolean {
        if (over || !(center == MINUS || (convertible && center > 0))) return false
        center = PLUS
        convertible = false
        lifted = false
        return true
    }

    /** True when [convertMinus] would do something. */
    val canMakePlus: Boolean get() = !over && (center == MINUS || (convertible && center > 0))

    private fun at(i: Int): Int = ring[((i % count) + count) % count]

    private fun react() {
        var fired = true
        while (fired && count >= 3) {
            fired = false
            for (i in 0 until count) {
                val v = ring[i]
                if (v != PLUS && v != DARK) continue
                val l = at(i - 1)
                val r = at(i + 1)
                if (l <= 0 || r <= 0 || (v == PLUS && l != r)) continue
                fuse(i)
                fired = true
                break
            }
        }
    }

    /** Fuses around the plus at [start] and keeps going while the new atom's neighbours match. */
    private fun fuse(start: Int) {
        var i = start
        var value = 0
        var chain = 0
        while (count >= 3) {
            val li = ((i - 1) % count + count) % count
            val ri = (i + 1) % count
            val l = ring[li]
            val r = ring[ri]
            if (l <= 0 || r <= 0) break
            val scoreBefore = score
            if (chain == 0) {
                value = if (ring[i] == DARK) maxOf(l, r) + 3 else l + 1
                score += (1.5f * (l + 1)).toLong()
            } else {
                if (l != r) break
                val mult = 1f + 0.5f * chain
                score += (mult * (l + 1)).toLong()
                if (l >= value) {
                    score += (2f * mult * (l - value + 1)).toLong()
                    value = l + 2
                } else {
                    value++
                }
            }
            ring[i] = value
            // The plus slot becomes the new atom and keeps its identity.
            if (logCount < LOG_STEPS) {
                val o = logCount * LOG_FIELDS
                log[o] = ids[i]
                log[o + 1] = ids[li]
                log[o + 2] = ids[ri]
                log[o + 3] = value
                log[o + 4] = (score - scoreBefore).toInt()
                log[o + 5] = chain
                logCount++
            }
            // Remove the two neighbours (higher index first so the lower one stays valid).
            val hi = maxOf(li, ri)
            val lo = minOf(li, ri)
            removeAt(hi)
            removeAt(lo)
            i -= (if (lo < i) 1 else 0) + (if (hi < i) 1 else 0)
            chain++
        }
        if (chain > 0) {
            lastChain = maxOf(lastChain, chain)
            lastFusedId = ids[i]
            highest = maxOf(highest, value)
        }
    }

    private fun removeAt(index: Int) {
        for (k in index until count - 1) {
            ring[k] = ring[k + 1]
            ids[k] = ids[k + 1]
        }
        count--
    }

    private fun deal() {
        centerId = nextId++
        val roll = rng.nextInt(1000)
        val dark = score >= AppConfig.Atoms.DARK_FROM_SCORE
        val neutrino = score >= AppConfig.Atoms.NEUTRINO_FROM_SCORE
        val special = AppConfig.Atoms.SPECIAL_PER_MILLE
        center = when {
            moves % AppConfig.Atoms.MINUS_EVERY == 0 -> MINUS
            // The first dark plus and the first neutrino come as soon as they are unlocked, so
            // every player gets to know them; later they turn up by chance.
            dark && !darkSeen -> DARK
            neutrino && !neutrinoSeen -> NEUTRINO
            sincePlus >= AppConfig.Atoms.PLUS_AT_LATEST - 1 || roll < 200 -> PLUS
            dark && roll < 200 + special -> DARK
            neutrino && roll < 200 + special * 2 -> NEUTRINO
            else -> {
                val base = 1 + moves / AppConfig.Atoms.MOVES_PER_ELEMENT_STEP
                if (base > 1 && roll > 900) base - 1 else base + rng.nextInt(3)
            }
        }
        sincePlus = if (center == PLUS) 0 else sincePlus + 1
        if (center == DARK) darkSeen = true
        if (center == NEUTRINO) neutrinoSeen = true
    }

    /**
     * Advisor: tries every gap (and, with a minus or neutrino, every atom) on a copy of the game
     * and prefers what scores most, leaves the fewest atoms and sets up equal neighbours.
     * Returns gap + 1 for a placement, -(index + 1) for "tap this atom", or 0 for "tap the middle".
     */
    fun advise(): Int {
        val trial = AtomsGame(Random(0))
        if (center == MINUS || center == NEUTRINO) {
            var bestIndex = -1
            var best = Float.NEGATIVE_INFINITY
            for (i in 0 until count) {
                if (ring[i] <= 0) continue
                trial.copyFrom(this)
                trial.take(i)
                val v = trial.bestPlacementValue()
                if (v > best) {
                    best = v
                    bestIndex = i
                }
            }
            if (center == MINUS) {
                trial.copyFrom(this)
                trial.convertMinus()
                if (trial.bestPlacementValue() >= best) return 0
            }
            return if (bestIndex >= 0) -(bestIndex + 1) else 0
        }
        if (canMakePlus) {
            // A picked-up atom: compare placing it with sacrificing it for a plus.
            trial.copyFrom(this)
            trial.convertMinus()
            val asPlus = trial.bestPlacementValue()
            trial.copyFrom(this)
            if (asPlus > trial.bestPlacementValue() + 4f) return 0
        }
        var bestGap = 0
        var best = Float.NEGATIVE_INFINITY
        for (g in 0 until maxOf(count, 1)) {
            trial.copyFrom(this)
            val v = trial.placementValue(g)
            if (v > best) {
                best = v
                bestGap = g
            }
        }
        return bestGap + 1
    }

    private fun bestPlacementValue(): Float {
        val trial = AtomsGame(Random(0))
        var best = Float.NEGATIVE_INFINITY
        for (g in 0 until maxOf(count, 1)) {
            trial.copyFrom(this)
            best = maxOf(best, trial.placementValue(g))
        }
        return best
    }

    /** Value of placing the middle piece at [gap]; changes this object (call on a copy). */
    private fun placementValue(gap: Int): Float {
        val before = score
        val piece = center
        // Insert without dealing a new piece, so the judgement does not depend on luck.
        val g = gap.coerceIn(0, count)
        for (i in count downTo g + 1) ring[i] = ring[i - 1]
        ring[g] = piece
        count++
        react()
        var v = (score - before).toFloat() - count * 6f
        if (count > AppConfig.Atoms.RING_LIMIT) v -= 10_000f
        // Mirror symmetry around every waiting plus is what makes long chains possible.
        for (i in 0 until count) {
            if (ring[i] != PLUS) continue
            var k = 1
            while (k * 2 < count && at(i - k) > 0 && at(i - k) == at(i + k)) k++
            v += (k - 1) * 9f
        }
        for (i in 0 until count) if (ring[i] > 0 && ring[i] == at(i + 1)) v += 1.5f
        return v
    }

    fun save(kv: Kv) {
        kv.put("ring", ring.copyOf(count)).put("center", center).put("lifted", lifted).put("convertible", convertible)
            .put("score", score).put("moves", moves).put("since", sincePlus).put("highest", highest)
            .put("darkSeen", darkSeen).put("neutrinoSeen", neutrinoSeen)
    }

    fun load(kv: Kv): Boolean {
        val r = kv.ints("ring") ?: return false
        if (r.size > AppConfig.Atoms.RING_LIMIT || r.any { it == 0 || it < DARK || it > 200 }) return false
        val c = kv.int("center")
        if (c == 0 || c < NEUTRINO || c > 200) return false
        count = r.size
        nextId = 1
        for (i in r.indices) {
            ring[i] = r[i]
            ids[i] = nextId++
        }
        center = c
        centerId = nextId++
        lifted = kv.bool("lifted")
        convertible = kv.bool("convertible") && c > 0
        score = kv.long("score").coerceAtLeast(0)
        // Games saved before 1.3.0 do not know these: treat what the score unlocked as seen.
        darkSeen = if (kv.has("darkSeen")) kv.bool("darkSeen") else score >= AppConfig.Atoms.DARK_FROM_SCORE
        neutrinoSeen = if (kv.has("neutrinoSeen")) kv.bool("neutrinoSeen") else score >= AppConfig.Atoms.NEUTRINO_FROM_SCORE
        moves = kv.int("moves").coerceAtLeast(0)
        sincePlus = kv.int("since").coerceAtLeast(0)
        highest = kv.int("highest", 1).coerceAtLeast(1)
        over = false
        return true
    }

    companion object {
        const val PLUS = -1
        const val DARK = -2
        const val MINUS = -3
        const val NEUTRINO = -4
        const val LOG_STEPS = 24
        const val LOG_FIELDS = 6

        val SYMBOLS = arrayOf(
            "H", "He", "Li", "Be", "B", "C", "N", "O", "F", "Ne", "Na", "Mg", "Al", "Si", "P", "S", "Cl", "Ar", "K", "Ca",
            "Sc", "Ti", "V", "Cr", "Mn", "Fe", "Co", "Ni", "Cu", "Zn", "Ga", "Ge", "As", "Se", "Br", "Kr", "Rb", "Sr", "Y", "Zr",
            "Nb", "Mo", "Tc", "Ru", "Rh", "Pd", "Ag", "Cd", "In", "Sn", "Sb", "Te", "I", "Xe", "Cs", "Ba", "La", "Ce", "Pr", "Nd",
            "Pm", "Sm", "Eu", "Gd", "Tb", "Dy", "Ho", "Er", "Tm", "Yb", "Lu", "Hf", "Ta", "W", "Re", "Os", "Ir", "Pt", "Au", "Hg",
            "Tl", "Pb", "Bi", "Po", "At", "Rn", "Fr", "Ra", "Ac", "Th", "Pa", "U", "Np", "Pu", "Am", "Cm", "Bk", "Cf", "Es", "Fm",
            "Md", "No", "Lr", "Rf", "Db", "Sg", "Bh", "Hs", "Mt", "Ds", "Rg", "Cn", "Nh", "Fl", "Mc", "Lv", "Ts", "Og",
        )

        fun symbol(value: Int): String = if (value in 1..SYMBOLS.size) SYMBOLS[value - 1] else value.toString()
    }
}
