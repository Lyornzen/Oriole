package com.oriole.app.backend.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {

    @Test
    fun `parses NetEase YRC word timestamps and merges translation and romaji`() {
        val yrc = """
            {"t":0,"c":[{"tx":"meta"}]}
            [1000,3000](1000,500,0)Mid(1500,500,0)night (2000,1000,0)drive
            [5000,2000](5000,1000,0)Home
        """.trimIndent()
        val tlyric = """
            [00:01.05]午夜驶过
            [00:05.00]回家
        """.trimIndent()
        val romalrc = """
            [00:01.10]wu ye shi guo
            [00:09.00]unrelated
        """.trimIndent()

        val parsed = LyricsParser.parse(yrc = yrc, tlyric = tlyric, romalrc = romalrc)
        assertTrue(parsed.isWordByWord)
        assertEquals(2, parsed.lines.size)

        val first = parsed.lines[0]
        assertEquals("Midnight drive", first.original)
        assertEquals("午夜驶过", first.translation)
        assertEquals("wu ye shi guo", first.romaji)
        assertEquals(1.0f, first.startSec, 0.001f)
        assertEquals(3.0f, first.durationSec, 0.001f)
        assertEquals(3, first.words.size)
        assertEquals("Mid", first.words[0].text)
        assertEquals(1.0f, first.words[0].startSec, 0.001f)
        assertEquals(0.5f, first.words[0].durationSec, 0.001f)
        assertEquals("drive", first.words[2].text)

        val second = parsed.lines[1]
        assertEquals("Home", second.original)
        assertEquals("回家", second.translation)
        assertNull(second.romaji)
    }

    @Test
    fun `parses standard and multi-timestamp LRC lines sorted chronologically`() {
        val lrc = """
            [ti:Test Song]
            [00:02.500][00:20.00]Chorus line
            [00:10.25]Verse line
        """.trimIndent()
        val tlyric = """
            [00:02.55]副歌
            [00:10.20]主歌
            [00:20.10]副歌重复
        """.trimIndent()

        val parsed = LyricsParser.parse(yrc = null, lrc = lrc, tlyric = tlyric)
        assertFalse(parsed.isWordByWord)
        assertEquals(3, parsed.lines.size)

        assertEquals(2.5f, parsed.lines[0].startSec, 0.01f)
        assertEquals("Chorus line", parsed.lines[0].original)
        assertEquals("副歌", parsed.lines[0].translation)
        assertEquals(7.75f, parsed.lines[0].durationSec, 0.01f)

        assertEquals(10.25f, parsed.lines[1].startSec, 0.01f)
        assertEquals("Verse line", parsed.lines[1].original)
        assertEquals("主歌", parsed.lines[1].translation)

        assertEquals(20.0f, parsed.lines[2].startSec, 0.01f)
        assertEquals("副歌重复", parsed.lines[2].translation)
    }

    @Test
    fun `returns empty ParsedLyrics when no valid lyrics provided`() {
        val empty = LyricsParser.parse(yrc = "", lrc = "   ")
        assertFalse(empty.isWordByWord)
        assertTrue(empty.lines.isEmpty())
    }

    @Test
    fun `parses plain unsynced lyrics skipping metadata tags and aligns translation`() {
        val rawPlain = """
            [ti:Pure Song]
            [ar:Singer]
            {"t":0,"c":[{"tx":"ignored"}]}
            First plain line
            Second plain line
        """.trimIndent()
        val rawTrans = """
            第一行翻译
            第二行翻译
        """.trimIndent()

        val parsed = LyricsParser.parse(yrc = null, lrc = rawPlain, tlyric = rawTrans)
        assertFalse(parsed.isWordByWord)
        assertFalse(parsed.isSynced)
        assertEquals(2, parsed.lines.size)
        assertEquals("First plain line", parsed.lines[0].original)
        assertEquals("第一行翻译", parsed.lines[0].translation)
        assertEquals("Second plain line", parsed.lines[1].original)
        assertEquals("第二行翻译", parsed.lines[1].translation)
    }
}
