package com.oriole.app.backend.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniJsonTest {

    @Test
    fun `parses nested objects arrays primitives and unicode escapes`() {
        val raw = """
            {
              "code": 200,
              "ok": true,
              "empty": null,
              "ratio": -12.5e1,
              "title": "Line1\nLine2\t\"Q\" \\ \u5348\u591c",
              "items": [1, "two", {"nested": false}]
            }
        """.trimIndent()

        val root = MiniJson.parse(raw).asObj()!!
        assertEquals(200, root.int("code"))
        assertEquals(200L, root.long("code"))
        assertEquals(true, root.bool("ok"))
        assertTrue(root["empty"]!!.isNull)
        assertEquals(-125.0, root.double("ratio")!!, 0.001)
        assertEquals("Line1\nLine2\t\"Q\" \\ 午夜", root.str("title"))

        val arr = root.arr("items")!!
        assertEquals(3, arr.size)
        assertEquals(1, arr[0]?.asInt())
        assertEquals("two", arr.str(1))
        assertEquals(false, arr.obj(2)?.bool("nested"))
    }

    @Test
    fun `handles empty object and array cleanly`() {
        val obj = MiniJson.parse("  {  }  ").asObj()!!
        assertEquals(0, obj.map.size)

        val arr = MiniJson.parse(" [ ] ").asArr()!!
        assertEquals(0, arr.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parse throws on trailing garbage`() {
        MiniJson.parse("""{"a":1} extra""")
    }

    @Test
    fun `parseOrNull returns null on malformed json`() {
        assertNull(MiniJson.parseOrNull("""{"unterminated": [1, 2"""))
        assertNull(MiniJson.parseOrNull(""))
        assertNull(MiniJson.parseOrNull("""{"badEscape": "\u12ZZ"}"""))
    }
}
