package com.vislupus.pocketarcade.data.repository

import android.util.Log
import com.vislupus.pocketarcade.data.local.ArcadeDb
import com.vislupus.pocketarcade.engine.DataStore
import java.util.concurrent.Executor

/**
 * Source of truth for records and saved states. Reads are served from an in-memory copy that is
 * loaded once at startup; every change updates that copy immediately and is written to SQLite
 * on a single background thread, in order. The main thread never touches the disk.
 */
class SqliteDataStore(private val db: ArcadeDb, private val io: Executor) : DataStore {
    private val bests = HashMap<String, Long>()
    private val states = HashMap<String, String>()

    /** Disk read; call on the IO thread, then hand the result to [adopt] on the main thread. */
    fun load(): Loaded {
        val b = HashMap<String, Long>()
        for (row in db.readBests()) b[row.game + "/" + row.mode] = row.value
        return Loaded(b, db.readStates())
    }

    class Loaded(val bests: Map<String, Long>, val states: Map<String, String>)

    fun adopt(loaded: Loaded) {
        bests.putAll(loaded.bests)
        states.putAll(loaded.states)
    }

    override fun best(game: String, mode: String): Long? = bests["$game/$mode"]

    override fun submitScore(game: String, mode: String, value: Long, lowerIsBetter: Boolean): Boolean {
        val key = "$game/$mode"
        val current = bests[key]
        val better = current == null || (if (lowerIsBetter) value < current else value > current)
        if (!better) return false
        bests[key] = value
        val now = System.currentTimeMillis()
        write { db.insertScore(game, mode, value, lowerIsBetter, now) }
        return true
    }

    override fun getState(game: String, key: String): String? = states["$game/$key"]

    override fun putState(game: String, key: String, value: String?) {
        val k = "$game/$key"
        if (value == null) {
            if (states.remove(k) == null) return
        } else {
            if (states[k] == value) return
            states[k] = value
        }
        val now = System.currentTimeMillis()
        write { db.putState(game, key, value, now) }
    }

    override fun clearAll() {
        bests.clear()
        states.clear()
        write { db.clearAll() }
    }

    private fun write(action: () -> Unit) {
        io.execute {
            try {
                action()
            } catch (e: android.database.SQLException) {
                // Keep playing from memory; the failure is logged without any user content.
                Log.e(TAG, "Database write failed: " + e.javaClass.simpleName)
            }
        }
    }

    private companion object {
        const val TAG = "PocketArcade"
    }
}
