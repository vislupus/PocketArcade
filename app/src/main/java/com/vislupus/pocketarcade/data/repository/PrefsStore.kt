package com.vislupus.pocketarcade.data.repository

import android.content.SharedPreferences
import com.vislupus.pocketarcade.engine.PrefStore

/** Small primitive settings in the framework preferences file (asynchronous writes). */
class PrefsStore(private val prefs: SharedPreferences) : PrefStore {
    override fun getInt(key: String, def: Int): Int = try {
        prefs.getInt(key, def)
    } catch (e: ClassCastException) {
        def // A value of an unexpected type (older build, manual edit) falls back to the default.
    }

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }
}
