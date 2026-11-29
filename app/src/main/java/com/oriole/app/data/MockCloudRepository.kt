package com.oriole.app.data

import com.oriole.app.backend.lyrics.ParsedLyrics

/**
 * Deterministic mock repository mirroring all copy, sources, tracks, lyrics, and stats from
 * prototype/index.html, plus external source playlist tracks for Liked Songs import.
 */
object MockCloudRepository {

    val songs: List<Song> = listOf(
        Song("song_0", "Midnight Drive", "Lumen Coast", "Neon Tides", 222, SourceType.LOCAL, AudioQuality.HI_RES, 0),
        Song("song_1", "Paper Planes", "Hollow Pines", "Northbound", 245, SourceType.NAVIDROME, AudioQuality.FLAC, 1),
        Song("song_2", "Glass Garden", "Mira Sol", "Glass Garden", 198, SourceType.NETEASE, AudioQuality.SQ, 2),
        Song("song_3", "Slow Bloom", "Kite & Ember", "Seasons", 261, SourceType.JELLYFIN, AudioQuality.FLAC, 3),
        Song("song_4", "Afterglow", "Ana Verde", "Low Light", 214, SourceType.NETEASE, AudioQuality.HQ, 4),
        Song("song_5", "Weightless", "The Quiet Hours", "Orbit", 236, SourceType.LOCAL, AudioQuality.FLAC, 5),
        Song("song_6", "City of Echoes", "Lumen Coast", "Neon Tides", 203, SourceType.NAVIDROME, AudioQuality.FLAC, 0),
        Song("song_7", "Low Tide", "Sora Lin", "Shoreline", 189, SourceType.NETEASE, AudioQuality.SQ, 6),
        Song("song_8", "Northern Lights", "Hollow Pines", "Northbound", 277, SourceType.JELLYFIN, AudioQuality.HI_RES, 1),
        Song("song_9", "Soft Static", "Mira Sol", "Signals", 208, SourceType.LOCAL, AudioQuality.FLAC, 7),
        Song("song_10", "Velvet Harbour", "Sora Lin", "Shoreline", 218, SourceType.NETEASE, AudioQuality.SQ, 6),
        Song("song_11", "Rain Over Neon", "Ana Verde", "Low Light", 231, SourceType.NETEASE, AudioQuality.HQ, 4),
        Song("song_12", "Cedar & Glass", "Hollow Pines", "Northbound", 254, SourceType.NAVIDROME, AudioQuality.HI_RES, 1),
        Song("song_13", "Static Horizon", "Lumen Coast", "Neon Tides", 195, SourceType.NAVIDROME, AudioQuality.FLAC, 0),
        Song("song_14", "Stillwater Drift", "The Quiet Hours", "Orbit", 268, SourceType.JELLYFIN, AudioQuality.FLAC, 5),
        Song("song_15", "Amber Porchlight", "Kite & Ember", "Seasons", 209, SourceType.EMBY, AudioQuality.FLAC, 3)
    )

    val searchSongs: List<Song> = listOf(
        Song("search_0", "Midnight Drive (Acoustic)", "Lumen Coast", "Neon Tides — Sessions", 240, SourceType.NETEASE, AudioQuality.SQ, 0),
        Song("search_1", "Midnight City Lights", "Sora Lin", "Shoreline", 213, SourceType.NAVIDROME, AudioQuality.FLAC, 6),
        Song("search_2", "After Midnight", "Ana Verde", "Low Light", 197, SourceType.JELLYFIN, AudioQuality.FLAC, 4),
        Song("search_3", "Midnight Drive — Live", "Lumen Coast", "Live at Ruby Hall", 266, SourceType.NETEASE, AudioQuality.HQ, 2)
    )

    val duplicateOptions: List<SearchDuplicateOption> = listOf(
        SearchDuplicateOption(SourceType.LOCAL, AudioQuality.HI_RES, "24/96 · 112 MB", isBest = true),
        SearchDuplicateOption(SourceType.NAVIDROME, AudioQuality.FLAC, "16/44.1 · 31 MB", isBest = false),
        SearchDuplicateOption(SourceType.NETEASE, AudioQuality.SQ, "Lossless · VIP", isBest = false)
    )

    val albums: List<Album> = listOf(
        Album("alb_0", "Neon Tides", "Lumen Coast", 0, SourceType.LOCAL),
        Album("alb_1", "Glass Garden", "Mira Sol", 2, SourceType.NETEASE),
        Album("alb_2", "Northbound", "Hollow Pines", 1, SourceType.NAVIDROME),
        Album("alb_3", "Seasons", "Kite & Ember", 3, SourceType.JELLYFIN),
        Album("alb_4", "Orbit", "The Quiet Hours", 5, SourceType.LOCAL),
        Album("alb_5", "Shoreline", "Sora Lin", 6, SourceType.NETEASE)
    )

    val playlists: List<Playlist> = listOf(
        Playlist(
            id = "pl_0",
            title = "Late Night Focus",
            songCount = 30,
            coverIndex = 5,
            description = "Quiet electronic and ambient for deep work after dark. Tracks are matched across your sources, preferring lossless copies."
        ),
        Playlist("pl_1", "Sunday Morning", 24, 4),
        Playlist("pl_2", "Running 170 BPM", 56, 3),
        Playlist("pl_3", "Lo-fi Archive", 140, 7)
    )

    val sourcePlaylistGroups: List<SourcePlaylistGroup> = listOf(
        SourcePlaylistGroup(
            source = SourceType.NETEASE,
            meta = "Synced 2 min ago",
            items = listOf(
                SourcePlaylistItem(
                    id = "sp_0",
                    title = "Daily Discovery",
                    songCount = 30,
                    coverIndex = 2,
                    detail = "Updated today",
                    songIds = listOf("song_2", "song_7", "song_10", "song_11")
                ),
                SourcePlaylistItem(
                    id = "sp_1",
                    title = "Chinese Indie",
                    songCount = 88,
                    coverIndex = 6,
                    detail = "Subscribed",
                    songIds = listOf("song_4", "song_7", "song_11")
                )
            )
        ),
        SourcePlaylistGroup(
            source = SourceType.NAVIDROME,
            meta = "music.home.lan",
            items = listOf(
                SourcePlaylistItem(
                    id = "sp_2",
                    title = "Hi-Res Studio Masters",
                    songCount = 64,
                    coverIndex = 0,
                    detail = "24-bit FLAC",
                    songIds = listOf("song_0", "song_1", "song_6", "song_12")
                ),
                SourcePlaylistItem(
                    id = "sp_3",
                    title = "Soundtracks Archive",
                    songCount = 115,
                    coverIndex = 1,
                    detail = "Smart playlist",
                    songIds = listOf("song_1", "song_6", "song_8", "song_13")
                )
            )
        ),
        SourcePlaylistGroup(
            source = SourceType.JELLYFIN,
            meta = "jf.lyorn.net",
            items = listOf(
                SourcePlaylistItem(
                    id = "sp_4",
                    title = "Late Night Ambient",
                    songCount = 42,
                    coverIndex = 5,
                    detail = "Server playlist",
                    songIds = listOf("song_3", "song_5", "song_9", "song_14")
                ),
                SourcePlaylistItem(
                    id = "sp_5",
                    title = "Seasons Collection",
                    songCount = 36,
                    coverIndex = 3,
                    detail = "Lossless",
                    songIds = listOf("song_3", "song_8", "song_14")
                )
            )
        ),
        SourcePlaylistGroup(
            source = SourceType.EMBY,
            meta = "emby.home.lan",
            items = listOf(
                SourcePlaylistItem(
                    id = "sp_6",
                    title = "Weekend Acoustic",
                    songCount = 29,
                    coverIndex = 4,
                    detail = "Server playlist",
                    songIds = listOf("song_4", "song_9", "song_15")
                )
            )
        )
    )

    val artists: List<ArtistSummary> = listOf(
        ArtistSummary("Lumen Coast", 0, 48, listOf(SourceType.LOCAL, SourceType.NAVIDROME)),
        ArtistSummary("Hollow Pines", 1, 31, listOf(SourceType.NAVIDROME, SourceType.JELLYFIN)),
        ArtistSummary("Mira Sol", 2, 26, listOf(SourceType.NETEASE, SourceType.LOCAL)),
        ArtistSummary("Kite & Ember", 3, 19, listOf(SourceType.JELLYFIN)),
        ArtistSummary("Ana Verde", 4, 22, listOf(SourceType.NETEASE)),
        ArtistSummary("The Quiet Hours", 5, 14, listOf(SourceType.LOCAL)),
        ArtistSummary("Sora Lin", 6, 40, listOf(SourceType.NETEASE))
    )

    val cloudTopCards: List<CloudTopCard> = listOf(
        CloudTopCard("top_0", "Daily\n30", "Daily 30", "Midnight Drive · Lumen Coast", SourceType.NETEASE, 0, 0),
        CloudTopCard("top_1", "High\nLights", "Quick Listen", "Glass Garden · Mira Sol", SourceType.NAVIDROME, 2, 2),
        CloudTopCard("top_2", "Heart\nBeat", "Liked Mix", "Weightless · Quiet Hours", SourceType.JELLYFIN, 5, 5),
        CloudTopCard("top_3", "Cloud\nFM", "Private FM", "Slow Bloom · Kite & Ember", SourceType.NETEASE, 3, 3)
    )

    val likedRecommendations: List<LikedRecommendation> = listOf(
        LikedRecommendation(0, "From your likes", isAccentTag = true),
        LikedRecommendation(2, "10k+ plays today", isAccentTag = true),
        LikedRecommendation(1, "Hi-Res", isAccentTag = false),
        LikedRecommendation(3, "Similar rhythm", isAccentTag = false),
        LikedRecommendation(4, "Trending in cloud", isAccentTag = true),
        LikedRecommendation(5, "Hi-Res", isAccentTag = false),
        LikedRecommendation(6, "From your likes", isAccentTag = false),
        LikedRecommendation(7, "Calm evening", isAccentTag = false),
        LikedRecommendation(8, "Hi-Res", isAccentTag = false)
    )

    val radarPlaylists: List<RadarPlaylist> = listOf(
        RadarPlaylist("rad_0", "Private\nRadar", "25.5M", "Start today with Midnight Drive & similar picks", SourceType.NETEASE, 0),
        RadarPlaylist("rad_1", "Indie\nRadar", "2.7M", "Dream pop & quiet indie curated from your plays", SourceType.NETEASE, 6),
        RadarPlaylist("rad_2", "Classic\nRadar", "220K", "Rediscover favourite lossless albums on NAS", SourceType.NAVIDROME, 1),
        RadarPlaylist("rad_3", "Night\nRadar", "680K", "Ambient & electronic tuned for late-night focus", SourceType.JELLYFIN, 5)
    )

    val recommendedPlaylists: List<RecommendedPlaylist> = listOf(
        RecommendedPlaylist("rec_0", "Based on plays", "Neon City OST & Midnight Synthwave", SourceType.NETEASE, 2),
        RecommendedPlaylist("rec_1", "You may like", "Late Night Focus Radio · Ambient Mix", SourceType.JELLYFIN, 5),
        RecommendedPlaylist("rec_2", "Cloud pick", "Northbound Acoustic & Unplugged", SourceType.NAVIDROME, 1),
        RecommendedPlaylist("rec_3", "Based on plays", "Shoreline Indie · Rainy Afternoon", SourceType.NETEASE, 6)
    )

    val connectedSources: List<ConnectedSource> = listOf(
        ConnectedSource(SourceType.NETEASE, "NetEase Cloud Music", "Streaming", "Account · lyorn · VIP", 5212, true, "Synced 2 min ago", 1f),
        ConnectedSource(SourceType.NAVIDROME, "Navidrome", "Subsonic", "music.home.lan", 4096, true, "Synced 1 h ago", 1f),
        ConnectedSource(SourceType.LOCAL, "This device", "Local", "/Music · /Download", 1384, true, "Watching for changes", 1f),
        ConnectedSource(SourceType.JELLYFIN, "Jellyfin", "Server", "jf.lyorn.net · Music", 1788, false, "Syncing", 0.64f)
    )

    private const val LYRIC_LINE_DURATION_SEC = 6.0f

    private val lyricPairs: List<Pair<String, String>> = listOf(
        "Streetlights fold into a silver line" to "路灯折叠成一条银色的线",
        "Your voice still humming on the radio" to "你的声音仍在电台里低吟",
        "We drive until the city falls asleep" to "我们一路开到城市入眠",
        "Counting every exit like a heartbeat" to "把每个出口数成一次心跳",
        "Hold on, the night is ours to keep" to "别放手，今夜由我们保管",
        "Windows down and the cold air sings" to "摇下车窗，冷风在歌唱",
        "Nothing left but the road ahead" to "只剩前方漫长的路",
        "Midnight drive, midnight drive" to "午夜驶过，午夜驶过",
        "Every signal turning green for us" to "每个信号灯都为我们变绿",
        "We never asked where it would end" to "我们从未问过终点在哪",
        "Midnight drive, take me home" to "午夜驶过，带我回家"
    )

    val lyrics: List<LyricLine> = lyricPairs.mapIndexed { index, (orig, trans) ->
        LyricLine(
            index = index,
            original = orig,
            translation = trans,
            startSec = index * LYRIC_LINE_DURATION_SEC,
            durationSec = LYRIC_LINE_DURATION_SEC
        )
    }

    val defaultParsedLyrics: ParsedLyrics = ParsedLyrics(lines = lyrics, isWordByWord = true)

    private val stats7D = ListeningStats(
        range = StatsRange.SEVEN_DAYS,
        totalDuration = "18h 42m",
        deltaLabel = "+14% vs last week",
        peakTime = "22:00 – 00:00",
        losslessRatio = "74%",
        bars = listOf(
            ListeningBar("Mon", 42, "2h 10m", 31),
            ListeningBar("Tue", 30, "1h 32m", 22),
            ListeningBar("Wed", 58, "2h 54m", 41),
            ListeningBar("Thu", 46, "2h 20m", 33),
            ListeningBar("Fri", 76, "3h 18m", 46),
            ListeningBar("Sat", 96, "3h 48m", 54),
            ListeningBar("Sun", 62, "2h 40m", 38)
        )
    )

    private val stats30D = ListeningStats(
        range = StatsRange.THIRTY_DAYS,
        totalDuration = "74h 15m",
        deltaLabel = "+9% vs last month",
        peakTime = "21:30 – 23:30",
        losslessRatio = "71%",
        bars = listOf(
            ListeningBar("W1", 64, "16h 20m", 230),
            ListeningBar("W2", 78, "19h 45m", 278),
            ListeningBar("W3", 68, "17h 18m", 242),
            ListeningBar("W4", 94, "20h 52m", 294)
        )
    )

    fun listeningStats(range: StatsRange): ListeningStats = when (range) {
        StatsRange.SEVEN_DAYS -> stats7D
        StatsRange.THIRTY_DAYS -> stats30D
    }

    fun formatDuration(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        val mins = clamped / 60
        val secs = clamped % 60
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    fun formatRemaining(totalSec: Int, positionSec: Float): String {
        val remaining = (totalSec - positionSec.toInt()).coerceAtLeast(0)
        return "-${formatDuration(remaining)}"
    }

    /** Pure helper returning clamped 0..1 progress fraction for [positionSec] against [song]. */
    fun progressFractionFor(positionSec: Float, song: Song): Float {
        val dur = song.durationSec.coerceAtLeast(1).toFloat()
        return (positionSec / dur).coerceIn(0f, 1f)
    }

    /** Total duration of one lyric cycle in seconds. */
    fun lyricCycleDurationSec(lines: List<LyricLine> = lyrics): Float =
        lines.fold(0f) { acc, line -> acc + line.durationSec }.coerceAtLeast(1f)

    /**
     * Returns the active [LyricLine] index for [positionSec].
     * Cycles cleanly for demo [lyrics] and matches exact timestamps for parsed cloud lyrics.
     */
    fun activeLyricIndex(positionSec: Float, lines: List<LyricLine> = lyrics): Int {
        if (lines.isEmpty()) return 0
        if (lines === lyrics) {
            val cycle = lyricCycleDurationSec(lines)
            val normalized = ((positionSec % cycle) + cycle) % cycle
            val found = lines.indexOfLast { normalized >= it.startSec }
            return found.coerceIn(0, lines.lastIndex)
        }
        val found = lines.indexOfLast { positionSec >= it.startSec }
        return found.coerceIn(0, lines.lastIndex)
    }

    /** Returns normalized 0..1 fill progress inside [line] for line-level or fallback word fill. */
    fun lyricLineProgress(positionSec: Float, line: LyricLine, lines: List<LyricLine> = lyrics): Float {
        if (lines === lyrics) {
            val cycle = lyricCycleDurationSec(lines)
            val normalized = ((positionSec % cycle) + cycle) % cycle
            val raw = (normalized - line.startSec) / line.durationSec.coerceAtLeast(0.1f)
            return (raw * 1.25f).coerceIn(0f, 1f)
        }
        return ((positionSec - line.startSec) / line.durationSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
    }

    /** Returns normalized 0..1 fill progress for a timed YRC [LyricWord]. */
    fun lyricWordProgress(positionSec: Float, word: LyricWord): Float =
        ((positionSec - word.startSec) / word.durationSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
}
