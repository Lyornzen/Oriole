package com.oriole.app.backend.lyrics

import androidx.compose.runtime.Immutable
import com.oriole.app.data.LyricLine
import com.oriole.app.data.LyricWord
import kotlin.math.abs

/**
 * Parsed lyrics container supporting both word-level YRC karaoke lines and standard LRC lines.
 */
@Immutable
data class ParsedLyrics(
    val lines: List<LyricLine>,
    val isWordByWord: Boolean,
    val isSynced: Boolean = true
)

/**
 * Pure-Kotlin parser for NetEase YRC word-by-word lyrics, standard LRC (including multi-timestamps),
 * `tlyric` translations, and `romalrc` phonetic/romaji tracks.
 */
object LyricsParser {

    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)\](.*)$""")
    private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+),\d+\)""")
    private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")
    private val LRC_META_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*\]$""")

    /**
     * Parses [yrc] (preferred if valid) or [lrc], then merges [tlyric] translations and [romalrc]
     * phonetic lines by nearest timestamp within ±0.15 s.
     */
    fun parse(
        yrc: String? = null,
        lrc: String? = null,
        tlyric: String? = null,
        romalrc: String? = null
    ): ParsedLyrics {
        val yrcLines = if (!yrc.isNullOrBlank()) parseYrc(yrc) else emptyList()
        val isWordByWord = yrcLines.isNotEmpty()
        val baseLines = if (isWordByWord) {
            yrcLines
        } else if (!lrc.isNullOrBlank()) {
            parseLrc(lrc)
        } else {
            emptyList()
        }
        if (baseLines.isEmpty()) {
            val plainLines = if (!lrc.isNullOrBlank()) parsePlainLyrics(lrc, tlyric) else emptyList()
            return if (plainLines.isNotEmpty()) {
                ParsedLyrics(lines = plainLines, isWordByWord = false, isSynced = false)
            } else {
                ParsedLyrics(lines = emptyList(), isWordByWord = false, isSynced = true)
            }
        }

        val translations = if (!tlyric.isNullOrBlank()) parseTimestampTextMap(tlyric) else emptyList()
        val romajis = if (!romalrc.isNullOrBlank()) parseTimestampTextMap(romalrc) else emptyList()

        val merged = baseLines.mapIndexed { idx, line ->
            val trans = findNearestText(translations, line.startSec) ?: line.translation
            val roma = findNearestText(romajis, line.startSec) ?: line.romaji
            line.copy(
                index = idx,
                translation = trans,
                romaji = roma
            )
        }
        return ParsedLyrics(lines = merged, isWordByWord = isWordByWord, isSynced = true)
    }

    private fun parsePlainLyrics(raw: String, rawTranslation: String?): List<LyricLine> {
        val origLines = extractPlainLines(raw)
        if (origLines.isEmpty()) return emptyList()
        val transLines = if (!rawTranslation.isNullOrBlank()) extractPlainLines(rawTranslation) else emptyList()
        val alignTrans = transLines.isNotEmpty() && transLines.size == origLines.size
        return origLines.mapIndexed { idx, text ->
            LyricLine(
                index = idx,
                original = text,
                translation = if (alignTrans) transLines[idx] else "",
                startSec = idx.toFloat(),
                durationSec = 1f
            )
        }
    }

    private fun extractPlainLines(raw: String): List<String> {
        val result = ArrayList<String>()
        raw.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) return@forEach
            if (LRC_META_TAG_REGEX.matches(trimmed)) return@forEach
            val withoutTags = LRC_TAG_REGEX.replace(trimmed, "").trim()
            if (withoutTags.isNotEmpty()) {
                result.add(withoutTags)
            }
        }
        return result
    }

    /**
     * Parses NetEase YRC lines formatted as `[startMs,durMs](wordStartMs,wordDurMs,0)word...`.
     */
    fun parseYrc(raw: String): List<LyricLine> {
        val result = ArrayList<LyricLine>()
        raw.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) return@forEach
            val match = YRC_LINE_REGEX.matchEntire(trimmed) ?: return@forEach
            val lineStartMs = match.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDurMs = match.groupValues[2].toLongOrNull() ?: 0L
            val body = match.groupValues[3]

            val wordMatches = YRC_WORD_REGEX.findAll(body).toList()
            val words = ArrayList<LyricWord>(wordMatches.size)
            val fullText = StringBuilder()

            for (i in wordMatches.indices) {
                val wm = wordMatches[i]
                val wStartMs = wm.groupValues[1].toLongOrNull() ?: continue
                val wDurMs = wm.groupValues[2].toLongOrNull() ?: 0L
                val textStart = wm.range.last + 1
                val textEnd = if (i + 1 < wordMatches.size) {
                    wordMatches[i + 1].range.first
                } else {
                    body.length
                }
                val text = if (textStart <= textEnd) body.substring(textStart, textEnd) else ""
                if (text.isNotEmpty()) {
                    fullText.append(text)
                    words.add(
                        LyricWord(
                            text = text,
                            startSec = wStartMs / 1000f,
                            durationSec = (wDurMs / 1000f).coerceAtLeast(0.05f)
                        )
                    )
                }
            }

            val lineText = fullText.toString().trim()
            if (lineText.isNotEmpty()) {
                val startSec = lineStartMs / 1000f
                val durationSec = if (lineDurMs > 0L) {
                    lineDurMs / 1000f
                } else {
                    val lastWordEnd = words.lastOrNull()?.let { it.startSec + it.durationSec } ?: (startSec + 4f)
                    (lastWordEnd - startSec).coerceAtLeast(0.5f)
                }
                result.add(
                    LyricLine(
                        index = result.size,
                        original = lineText,
                        translation = "",
                        startSec = startSec,
                        durationSec = durationSec,
                        words = words
                    )
                )
            }
        }
        return result.sortedBy { it.startSec }
            .mapIndexed { idx, line -> line.copy(index = idx) }
    }

    /**
     * Parses standard LRC lines (`[mm:ss.xx]` / `[mm:ss.xxx]`), expanding multi-timestamps per line.
     */
    fun parseLrc(raw: String): List<LyricLine> {
        val entries = parseTimestampTextMap(raw)
        if (entries.isEmpty()) return emptyList()
        return entries.mapIndexed { idx, (startSec, text) ->
            val nextStart = entries.getOrNull(idx + 1)?.first
            val duration = if (nextStart != null) {
                (nextStart - startSec).coerceAtLeast(0.5f)
            } else {
                5.0f
            }
            LyricLine(
                index = idx,
                original = text,
                translation = "",
                startSec = startSec,
                durationSec = duration
            )
        }
    }

    private fun parseTimestampTextMap(raw: String): List<Pair<Float, String>> {
        val pairs = ArrayList<Pair<Float, String>>()
        raw.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) return@forEach
            val tags = LRC_TAG_REGEX.findAll(trimmed).toList()
            if (tags.isEmpty()) return@forEach
            val textStart = tags.last().range.last + 1
            val text = if (textStart < trimmed.length) trimmed.substring(textStart).trim() else ""
            if (text.isEmpty()) return@forEach

            tags.forEach { tag ->
                val minutes = tag.groupValues[1].toIntOrNull() ?: return@forEach
                val seconds = tag.groupValues[2].toIntOrNull() ?: return@forEach
                val fracRaw = tag.groupValues[3]
                val fracSec = when (fracRaw.length) {
                    0 -> 0f
                    1 -> (fracRaw.toIntOrNull() ?: 0) / 10f
                    2 -> (fracRaw.toIntOrNull() ?: 0) / 100f
                    else -> (fracRaw.take(3).toIntOrNull() ?: 0) / 1000f
                }
                val startSec = minutes * 60f + seconds + fracSec
                pairs.add(startSec to text)
            }
        }
        return pairs.sortedBy { it.first }
    }

    private fun findNearestText(
        entries: List<Pair<Float, String>>,
        targetSec: Float,
        toleranceSec: Float = 0.15f
    ): String? {
        if (entries.isEmpty()) return null
        var bestText: String? = null
        var bestDist = Float.MAX_VALUE
        for ((ts, text) in entries) {
            val dist = abs(ts - targetSec)
            if (dist <= toleranceSec && dist < bestDist) {
                bestDist = dist
                bestText = text
            }
        }
        return bestText
    }
}
