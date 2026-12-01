package com.vislupus.pocketarcade.engine

/** Localized text lookup. Backed by Android string resources in the app. */
interface Texts {
    fun get(id: Int): String
    fun format(id: Int, vararg args: Any): String
}

/** Primitive preference storage. Backed by the framework preferences in the app. */
interface PrefStore {
    fun getInt(key: String, def: Int): Int
    fun putInt(key: String, value: Int)
    fun clear()
}

/** Durable records: scores and saved game states. Backed by SQLite in the app. */
interface DataStore {
    /** Best recorded value for a game/mode, or null when nothing was recorded yet. */
    fun best(game: String, mode: String): Long?

    /** Records a finished game. Returns true when [value] is a new best. */
    fun submitScore(game: String, mode: String, value: Long, lowerIsBetter: Boolean): Boolean

    fun getState(game: String, key: String): String?

    /** Stores a state value; null deletes it. */
    fun putState(game: String, key: String, value: String?)

    /** Deletes every score and saved state (explicit user action from Settings). */
    fun clearAll()
}

/** A cancellable background job handle. */
interface Job {
    fun cancel()
}

/** Everything the platform-independent screens need from the platform. */
interface Host {
    val texts: Texts
    val prefs: PrefStore
    val data: DataStore

    /** Pixels per dp. */
    val density: Float

    /** System font scale (accessibility); multiplied by the in-app text size setting. */
    val fontScale: Float
    val systemDark: Boolean

    /** False when the system animator scale is 0 (reduced motion). */
    val animationsEnabled: Boolean
    val versionName: String

    fun haptic(kind: Int)

    /** Asks for a redraw; safe to call at any time from the main thread. */
    fun invalidate()

    /** Asks for a single redraw after [ms] milliseconds (clock displays, transient messages). */
    fun invalidateAfter(ms: Long)

    /** Monotonic milliseconds since boot, not counting deep sleep. */
    fun uptimeMs(): Long

    /** Runs [work] off the main thread and delivers its result to [done] on the main thread. */
    fun <T> runAsync(work: () -> T, done: (T) -> Unit): Job

    /** Called after the language preference changed so the platform can reload resources. */
    fun languageChanged()

    companion object {
        const val HAPTIC_TICK = 0
        const val HAPTIC_CONFIRM = 1
        const val HAPTIC_REJECT = 2

        /** A clearly noticeable pulse for big moments (a whole color cleared, a level won). */
        const val HAPTIC_STRONG = 3
    }
}
