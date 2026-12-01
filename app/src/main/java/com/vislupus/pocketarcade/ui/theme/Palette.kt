package com.vislupus.pocketarcade.ui.theme

/**
 * All colors of the app in one place (ARGB). Edit here to restyle; see CONFIG.md.
 * Screens never hardcode colors, they read a [Palette] or the shared [GameColors].
 */
class Palette(
    val dark: Boolean,
    val bg: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val outline: Int,
    val text: Int,
    val textDim: Int,
    val accent: Int,
    val onAccent: Int,
    val good: Int,
    val bad: Int,
    val scrim: Int,
) {
    companion object {
        val DARK = Palette(
            dark = true,
            bg = 0xFF0F1828.toInt(),
            surface = 0xFF1A2740.toInt(),
            surfaceAlt = 0xFF24344F.toInt(),
            outline = 0xFF34486B.toInt(),
            text = 0xFFF2F5FA.toInt(),
            textDim = 0xFF9FB0CC.toInt(),
            accent = 0xFFFFC83D.toInt(),
            onAccent = 0xFF2A1F00.toInt(),
            good = 0xFF3DDC97.toInt(),
            bad = 0xFFFF5C6C.toInt(),
            scrim = 0xCC070C16.toInt(),
        )
        val LIGHT = Palette(
            dark = false,
            bg = 0xFFF1F4FA.toInt(),
            surface = 0xFFFFFFFF.toInt(),
            surfaceAlt = 0xFFE3E8F2.toInt(),
            outline = 0xFFC5CEDF.toInt(),
            text = 0xFF17223A.toInt(),
            textDim = 0xFF5A6985.toInt(),
            accent = 0xFFF5A300.toInt(),
            onAccent = 0xFF2A1F00.toInt(),
            good = 0xFF12A56B.toInt(),
            bad = 0xFFE23A4E.toInt(),
            scrim = 0xB3101A2C.toInt(),
        )
    }
}

/** Vivid piece/team colors shared by all games. Chosen to stay distinguishable in both themes. */
object GameColors {
    const val RED = 0xFFFF5C6C.toInt()
    const val ORANGE = 0xFFFF9645.toInt()
    const val YELLOW = 0xFFFFC83D.toInt()
    const val GREEN = 0xFF3DDC97.toInt()
    const val TEAL = 0xFF2CC7C9.toInt()
    const val BLUE = 0xFF4D9BFF.toInt()
    const val PURPLE = 0xFF9B7BFF.toInt()
    const val PINK = 0xFFFF7AC2.toInt()
    const val NEUTRAL = 0xFF8492AD.toInt()

    /** Sea and island colors used by Island Fleet. */
    const val SEA = 0xFF1E6FB8.toInt()
    const val SEA_DEEP = 0xFF185C9C.toInt()
    const val SEA_LIGHT = 0xFF3A8BD4.toInt()
    const val SAND = 0xFFF2D58A.toInt()
    const val GRASS = 0xFF58B368.toInt()
    const val WOOD = 0xFF8A5A3B.toInt()
    const val SAIL = 0xFFF7F1E3.toInt()

    val SET = intArrayOf(RED, BLUE, GREEN, YELLOW, PURPLE, ORANGE, TEAL, PINK)

    /** Multiplies RGB by [f] (f < 1 darkens, f > 1 lightens toward white). */
    fun shade(color: Int, f: Float): Int {
        val a = color ushr 24
        var r = (color shr 16) and 0xFF
        var g = (color shr 8) and 0xFF
        var b = color and 0xFF
        if (f <= 1f) {
            r = (r * f).toInt()
            g = (g * f).toInt()
            b = (b * f).toInt()
        } else {
            val t = f - 1f
            r = (r + (255 - r) * t).toInt().coerceAtMost(255)
            g = (g + (255 - g) * t).toInt().coerceAtMost(255)
            b = (b + (255 - b) * t).toInt().coerceAtMost(255)
        }
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** Linear blend between two colors, t in 0..1. */
    fun mix(a: Int, b: Int, t: Float): Int {
        val u = 1f - t
        val aa = ((a ushr 24) * u + (b ushr 24) * t).toInt()
        val r = (((a shr 16) and 0xFF) * u + ((b shr 16) and 0xFF) * t).toInt()
        val g = (((a shr 8) and 0xFF) * u + ((b shr 8) and 0xFF) * t).toInt()
        val bl = ((a and 0xFF) * u + (b and 0xFF) * t).toInt()
        return (aa shl 24) or (r shl 16) or (g shl 8) or bl
    }
}
