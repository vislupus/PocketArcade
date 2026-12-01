package com.vislupus.pocketarcade.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * App-private SQLite database: personal records and saved game states.
 *
 * Schema version 1:
 *  - score(id, game, mode, value, lower_is_better, created_utc_ms): one row per new personal
 *    best, so the table is also a small history of improvements.
 *  - game_state(game, key, value, updated_utc_ms): unfinished games and level progress.
 *
 * Migrations are forward-only and additive; there is deliberately no destructive fallback.
 * All access goes through bound arguments.
 */
class ArcadeDb(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE score (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "game TEXT NOT NULL, " +
                "mode TEXT NOT NULL, " +
                "value INTEGER NOT NULL, " +
                "lower_is_better INTEGER NOT NULL DEFAULT 0, " +
                "created_utc_ms INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX idx_score_game_mode ON score(game, mode)")
        db.execSQL(
            "CREATE TABLE game_state (" +
                "game TEXT NOT NULL, " +
                "key TEXT NOT NULL, " +
                "value TEXT NOT NULL, " +
                "updated_utc_ms INTEGER NOT NULL, " +
                "PRIMARY KEY (game, key))",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Apply each step in order, for example:
        // if (oldVersion < 2) db.execSQL("ALTER TABLE score ADD COLUMN ...")
        // Never drop user data here.
    }

    /** One best value per (game, mode). */
    class Best(val game: String, val mode: String, val value: Long)

    fun readBests(): List<Best> {
        val out = ArrayList<Best>()
        readableDatabase.rawQuery(
            "SELECT game, mode, MAX(lower_is_better), MIN(value), MAX(value) FROM score GROUP BY game, mode", null,
        ).use { c ->
            while (c.moveToNext()) {
                val lower = c.getInt(2) != 0
                out.add(Best(c.getString(0), c.getString(1), if (lower) c.getLong(3) else c.getLong(4)))
            }
        }
        return out
    }

    fun readStates(): Map<String, String> {
        val out = HashMap<String, String>()
        readableDatabase.rawQuery("SELECT game, key, value FROM game_state", null).use { c ->
            while (c.moveToNext()) out[c.getString(0) + "/" + c.getString(1)] = c.getString(2)
        }
        return out
    }

    fun insertScore(game: String, mode: String, value: Long, lowerIsBetter: Boolean, nowUtcMs: Long) {
        val v = ContentValues(5)
        v.put("game", game)
        v.put("mode", mode)
        v.put("value", value)
        v.put("lower_is_better", if (lowerIsBetter) 1 else 0)
        v.put("created_utc_ms", nowUtcMs)
        writableDatabase.insertOrThrow("score", null, v)
    }

    fun putState(game: String, key: String, value: String?, nowUtcMs: Long) {
        val db = writableDatabase
        if (value == null) {
            db.delete("game_state", "game = ? AND key = ?", arrayOf(game, key))
            return
        }
        val v = ContentValues(4)
        v.put("game", game)
        v.put("key", key)
        v.put("value", value)
        v.put("updated_utc_ms", nowUtcMs)
        db.insertWithOnConflict("game_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("score", null, null)
            db.delete("game_state", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        const val DB_NAME = "pocket_arcade.db"
        const val DB_VERSION = 1
    }
}
