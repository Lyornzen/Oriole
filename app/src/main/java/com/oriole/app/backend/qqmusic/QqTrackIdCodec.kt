package com.oriole.app.backend.qqmusic

/**
 * Encoded QQ Music track identifier carrying `songMid`, optional `mediaMid`, and numeric `songId`.
 */
data class QqTrackId(
    val songMid: String,
    val mediaMid: String = "",
    val songId: Long = 0L
)

/**
 * Pure-Kotlin codec for QQ Music track IDs, cover/avatar URLs, and HTML entity unescaping.
 */
object QqTrackIdCodec {

    private val MID_REGEX = Regex("""^[0-9A-Za-z]+$""")
    private val NUMERIC_ENTITY_REGEX = Regex("""&#(\d+);""")
    private val HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]+);""")

    fun encode(songMid: String, mediaMid: String = "", songId: Long = 0L): String {
        val cleanMid = songMid.trim()
        if (cleanMid.isEmpty()) return ""
        val cleanMedia = mediaMid.trim()
        val safeId = songId.coerceAtLeast(0L)
        return if (cleanMedia.isEmpty() && safeId <= 0L) {
            cleanMid
        } else {
            "$cleanMid:$cleanMedia:$safeId"
        }
    }

    fun decode(raw: String?): QqTrackId? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(':')
        val songMid = parts.getOrNull(0)?.trim().orEmpty()
        if (songMid.isEmpty()) return null
        val mediaMid = parts.getOrNull(1)?.trim().orEmpty()
        val songId = parts.getOrNull(2)?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        return QqTrackId(songMid = songMid, mediaMid = mediaMid, songId = songId)
    }

    /**
     * Builds the high-resolution QQ Music album cover URL (`T002R800x800M000{mid}.jpg`).
     */
    fun albumCoverUrl(albumMid: String?): String? {
        val mid = albumMid?.trim().orEmpty()
        if (mid.isEmpty() || !MID_REGEX.matches(mid)) return null
        return "https://y.gtimg.cn/music/photo_new/T002R800x800M000$mid.jpg?max_age=2592000"
    }

    /**
     * Builds the high-resolution QQ Music singer avatar URL (`T001R800x800M000{mid}.jpg`).
     */
    fun singerAvatarUrl(singerMid: String?): String? {
        val mid = singerMid?.trim().orEmpty()
        if (mid.isEmpty() || !MID_REGEX.matches(mid)) return null
        return "https://y.gtimg.cn/music/photo_new/T001R800x800M000$mid.jpg?max_age=2592000"
    }

    /**
     * Decodes common HTML entities returned inside QQ Music LRC lyrics (`&apos;`, `&#39;`, etc.).
     */
    fun unescapeHtmlEntities(text: String): String {
        if (!text.contains('&')) return text
        var result = text
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        result = NUMERIC_ENTITY_REGEX.replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else match.value
        }
        result = HEX_ENTITY_REGEX.replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else match.value
        }
        return result.replace("&amp;", "&")
    }
}
