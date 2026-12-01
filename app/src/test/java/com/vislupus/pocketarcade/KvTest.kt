package com.vislupus.pocketarcade

import com.vislupus.pocketarcade.engine.Kv
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KvTest {
    @Test
    fun roundTripKeepsAllTypes() {
        val text = Kv().put("s", "line1\nline2 \\ end=x").put("i", -42).put("l", 9_000_000_000L)
            .put("f", 1.5f).put("b", true).put("arr", intArrayOf(1, -2, 3)).put("empty", IntArray(0)).encode()
        val kv = Kv.decode(text)
        assertEquals("line1\nline2 \\ end=x", kv.str("s"))
        assertEquals(-42, kv.int("i"))
        assertEquals(9_000_000_000L, kv.long("l"))
        assertEquals(1.5f, kv.float("f"), 0f)
        assertTrue(kv.bool("b"))
        assertArrayEquals(intArrayOf(1, -2, 3), kv.ints("arr"))
        assertArrayEquals(IntArray(0), kv.ints("empty"))
    }

    @Test
    fun missingAndMalformedValuesFallBack() {
        val kv = Kv.decode("a=1\nbroken line\nn=x1\nlist=1,two,3\n")
        assertEquals(7, kv.int("missing", 7))
        assertEquals(5, kv.int("n", 5))
        assertNull(kv.ints("list"))
        assertNull(kv.ints("missing"))
        assertFalse(kv.has("broken line"))
        assertEquals(0, Kv.decode(null).int("x"))
    }
}
