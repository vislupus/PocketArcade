package com.vislupus.pocketarcade.engine

/**
 * Tiny versioned key/value text codec used for saved game states. Human-readable, tolerant of
 * missing keys (callers always pass a default) and free of reflection.
 */
class Kv {
    private val map = LinkedHashMap<String, String>()

    fun put(key: String, value: String): Kv {
        map[key] = value
        return this
    }

    fun put(key: String, value: Int): Kv = put(key, value.toString())
    fun put(key: String, value: Long): Kv = put(key, value.toString())
    fun put(key: String, value: Float): Kv = put(key, value.toString())
    fun put(key: String, value: Boolean): Kv = put(key, if (value) "1" else "0")

    fun put(key: String, value: IntArray): Kv {
        val sb = StringBuilder(value.size * 3)
        for (i in value.indices) {
            if (i > 0) sb.append(',')
            sb.append(value[i])
        }
        return put(key, sb.toString())
    }

    fun put(key: String, value: FloatArray): Kv {
        val sb = StringBuilder(value.size * 6)
        for (i in value.indices) {
            if (i > 0) sb.append(',')
            sb.append(value[i])
        }
        return put(key, sb.toString())
    }

    fun has(key: String): Boolean = map.containsKey(key)
    fun str(key: String, def: String = ""): String = map[key] ?: def
    fun int(key: String, def: Int = 0): Int = map[key]?.toIntOrNull() ?: def
    fun long(key: String, def: Long = 0L): Long = map[key]?.toLongOrNull() ?: def
    fun float(key: String, def: Float = 0f): Float = map[key]?.toFloatOrNull() ?: def
    fun bool(key: String, def: Boolean = false): Boolean = map[key]?.let { it == "1" } ?: def

    /** Returns the int list, or null when the key is missing or any element is malformed. */
    fun ints(key: String): IntArray? {
        val s = map[key] ?: return null
        if (s.isEmpty()) return IntArray(0)
        val parts = s.split(',')
        val out = IntArray(parts.size)
        for (i in parts.indices) out[i] = parts[i].toIntOrNull() ?: return null
        return out
    }

    fun floats(key: String): FloatArray? {
        val s = map[key] ?: return null
        if (s.isEmpty()) return FloatArray(0)
        val parts = s.split(',')
        val out = FloatArray(parts.size)
        for (i in parts.indices) out[i] = parts[i].toFloatOrNull() ?: return null
        return out
    }

    fun encode(): String {
        val sb = StringBuilder()
        for ((k, v) in map) {
            sb.append(k).append('=')
            for (ch in v) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    else -> sb.append(ch)
                }
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    companion object {
        fun decode(text: String?): Kv {
            val kv = Kv()
            if (text.isNullOrEmpty()) return kv
            for (line in text.split('\n')) {
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                val raw = line.substring(eq + 1)
                val sb = StringBuilder(raw.length)
                var i = 0
                while (i < raw.length) {
                    val ch = raw[i]
                    if (ch == '\\' && i + 1 < raw.length) {
                        sb.append(if (raw[i + 1] == 'n') '\n' else raw[i + 1])
                        i += 2
                    } else {
                        sb.append(ch)
                        i++
                    }
                }
                kv.map[line.substring(0, eq)] = sb.toString()
            }
            return kv
        }
    }
}
