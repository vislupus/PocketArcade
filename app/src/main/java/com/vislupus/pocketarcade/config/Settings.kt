package com.vislupus.pocketarcade.config

import com.vislupus.pocketarcade.engine.PrefStore

/**
 * Typed user preferences. Runtime precedence: validated stored value -> project default.
 * Every value is range-checked on read so a corrupted or older preference file cannot break the UI.
 */
class Settings(private val store: PrefStore) {

    /** 0 = follow system, 1 = light, 2 = dark. */
    var themeMode: Int
        get() = store.getInt(KEY_THEME, AppConfig.DEFAULT_THEME_MODE).coerceIn(0, 2)
        set(v) = store.putInt(KEY_THEME, v.coerceIn(0, 2))

    /** 0 = follow system, 1 = English, 2 = Bulgarian. */
    var language: Int
        get() = store.getInt(KEY_LANGUAGE, AppConfig.DEFAULT_LANGUAGE).coerceIn(0, 2)
        set(v) = store.putInt(KEY_LANGUAGE, v.coerceIn(0, 2))

    /** Index into [AppConfig.TEXT_SCALES]. */
    var textSize: Int
        get() = store.getInt(KEY_TEXT, AppConfig.DEFAULT_TEXT_SIZE).coerceIn(0, AppConfig.TEXT_SCALES.size - 1)
        set(v) = store.putInt(KEY_TEXT, v.coerceIn(0, AppConfig.TEXT_SCALES.size - 1))

    var haptics: Boolean
        get() = store.getInt(KEY_HAPTICS, if (AppConfig.DEFAULT_HAPTICS) 1 else 0) != 0
        set(v) = store.putInt(KEY_HAPTICS, if (v) 1 else 0)

    /** Highlight rule violations in logic puzzles while playing. */
    var showMistakes: Boolean
        get() = store.getInt(KEY_MISTAKES, if (AppConfig.DEFAULT_SHOW_MISTAKES) 1 else 0) != 0
        set(v) = store.putInt(KEY_MISTAKES, if (v) 1 else 0)

    /** Per-game option (difficulty, board size, ...), clamped to 0 until [count] - 1. */
    fun option(game: String, key: String, def: Int, count: Int): Int =
        store.getInt("opt.$game.$key", def).coerceIn(0, (count - 1).coerceAtLeast(0))

    fun setOption(game: String, key: String, value: Int) = store.putInt("opt.$game.$key", value)

    /** True once the how-to-play card of a game was shown. */
    fun helpSeen(game: String): Boolean = store.getInt("help.$game", 0) != 0
    fun markHelpSeen(game: String) = store.putInt("help.$game", 1)

    fun resetToDefaults() = store.clear()

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_LANGUAGE = "language"
        const val KEY_TEXT = "text_size"
        const val KEY_HAPTICS = "haptics"
        const val KEY_MISTAKES = "show_mistakes"
    }
}
