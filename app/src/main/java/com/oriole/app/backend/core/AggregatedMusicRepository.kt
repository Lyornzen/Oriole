package com.oriole.app.backend.core

import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.ArtistRef
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SearchAggregateResult
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates registered [MusicSourceProvider] instances, merges/deduplicates search results,
 * and caches resolved lyrics and stream URLs without injecting placeholder mock tracks.
 */
class AggregatedMusicRepository(
    private val providers: List<MusicSourceProvider> = emptyList()
) {
    private data class TimedLyricsEntry(
        val lyrics: ParsedLyrics,
        val cachedAtMs: Long
    )

    private data class TimedStreamEntry(
        val stream: StreamSource,
        val cachedAtMs: Long
    )

    private val lyricsCache = ConcurrentHashMap<String, TimedLyricsEntry>()
    private val streamCache = ConcurrentHashMap<String, TimedStreamEntry>()
    private val artistAvatarCache = ConcurrentHashMap<String, String>()

    companion object {
        private const val STREAM_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val EMPTY_LYRICS_TTL_MS = 5 * 60 * 1000L
        private val BRACKET_TITLE_REGEXES = listOf(
            Regex("""《([^》]{1,80})》"""),
            Regex("""「([^」]{1,80})」"""),
            Regex("""[〈‹]([^〉›]{1,80})[〉›]"""),
            Regex("""『([^』]{1,80})』""")
        )
        private val BILI_TAG_REGEX = Regex("""【[^】]*】|\[[^\]]*\]|\([^)]*\)|（[^）]*）""")
        private val BILI_NOISE_REGEX = Regex(
            """(?i)\b(mv|pv|live|ver\.?|cover|4k|1080p|60fps|hi-?res|hires)\b|完整版|高清|原版|翻唱|初投稿|原创曲?|音乐视频"""
        )
        private val BILI_TAIL_SPLIT_REGEX = Regex("""\s*[|｜/—–-]\s*.*$""")
    }

    suspend fun search(query: String, sourceFilter: SourceType? = null): List<Song> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope emptyList()

        val targetProviders = providers.filter { provider ->
            provider.isConfigured && (sourceFilter == null || provider.sourceType == sourceFilter)
        }
        val remoteResults = targetProviders
            .map { provider -> async { runCatching { provider.search(trimmed) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }

        mergeAndDeduplicate(remoteResults)
    }

    suspend fun searchAll(query: String, sourceFilter: SourceType? = null): SearchAggregateResult = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope SearchAggregateResult()

        val targetProviders = providers.filter { provider ->
            provider.isConfigured && (sourceFilter == null || provider.sourceType == sourceFilter)
        }
        val bundles = targetProviders.map { provider ->
            async { runCatching { provider.searchAll(trimmed) }.getOrDefault(SearchAggregateResult()) }
        }.map { it.await() }

        SearchAggregateResult(
            songs = mergeAndDeduplicate(bundles.flatMap { it.songs }),
            artists = bundles.flatMap { it.artists }.distinctBy { it.id },
            albums = bundles.flatMap { it.albums }.distinctBy { it.id },
            playlists = bundles.flatMap { it.playlists }.distinctBy { it.id }
        )
    }

    suspend fun fetchHomeFeed(): SourceHomeFeed = coroutineScope {
        val activeProviders = providers.filter { it.isConfigured }
        if (activeProviders.isEmpty()) return@coroutineScope SourceHomeFeed()

        val feeds = activeProviders
            .map { provider -> async { runCatching { provider.fetchRecommendations() }.getOrDefault(SourceHomeFeed()) } }
            .map { it.await() }

        SourceHomeFeed(
            topCards = feeds.flatMap { it.topCards },
            recommendedSongs = feeds.flatMap { it.recommendedSongs }.distinctBy { it.id },
            dailySongs = feeds.flatMap { it.dailySongs }.distinctBy { it.id },
            fmSongs = feeds.flatMap { it.fmSongs }.distinctBy { it.id },
            radarPlaylists = feeds.flatMap { it.radarPlaylists },
            recommendedPlaylists = feeds.flatMap { it.recommendedPlaylists }
        )
    }

    suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup> = coroutineScope {
        val activeProviders = providers.filter { it.isConfigured }
        if (activeProviders.isEmpty() || userId <= 0L) return@coroutineScope emptyList()

        activeProviders
            .map { provider -> async { runCatching { provider.fetchUserPlaylists(userId) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
    }

    suspend fun fetchUserPlaylistsForSource(
        source: SourceType,
        userId: Long
    ): List<SourcePlaylistGroup> {
        if (userId <= 0L) return emptyList()
        val provider = providers.firstOrNull { it.isConfigured && it.sourceType == source }
            ?: return emptyList()
        return runCatching { provider.fetchUserPlaylists(userId) }.getOrDefault(emptyList())
    }

    suspend fun fetchPlaylistTracks(source: SourceType?, playlistId: String): List<Song> {
        val provider = providers.firstOrNull {
            it.isConfigured && (source == null || it.sourceType == source)
        } ?: return emptyList()
        return runCatching { provider.fetchPlaylistTracks(playlistId) }.getOrDefault(emptyList())
    }

    suspend fun fetchPlaylistTracksPage(
        source: SourceType?,
        playlistId: String,
        offset: Int = 0,
        limit: Int = 50
    ): PlaylistTrackPage {
        val provider = providers.firstOrNull {
            it.isConfigured && (source == null || it.sourceType == source)
        } ?: return PlaylistTrackPage(nextOffset = offset.coerceAtLeast(0))
        return runCatching { provider.fetchPlaylistTracksPage(playlistId, offset, limit) }
            .getOrDefault(PlaylistTrackPage(nextOffset = offset.coerceAtLeast(0)))
    }

    suspend fun fetchArtistSongs(
        source: SourceType?,
        artistId: String,
        artistName: String
    ): List<Song> = fetchArtistDetail(source, artistId, artistName).songs

    suspend fun fetchArtistDetail(
        source: SourceType?,
        artistId: String,
        artistName: String
    ): ArtistDetailResult {
        val provider = providers.firstOrNull {
            it.isConfigured && (source == null || it.sourceType == source)
        } ?: return ArtistDetailResult()
        val detail = runCatching { provider.fetchArtistDetail(artistId, artistName) }.getOrDefault(ArtistDetailResult())
        detail.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
            val key = "${provider.sourceType.name}:${ArtistRef(id = artistId, name = artistName).avatarLookupKey()}"
            artistAvatarCache[key] = url
        }
        return detail
    }

    /**
     * Resolves real artist avatar URLs for multi-artist disambiguation, deduplicating requests,
     * reading cached entries first, and fetching missing entries in parallel.
     */
    suspend fun resolveArtistAvatars(
        source: SourceType?,
        artists: List<ArtistRef>
    ): Map<String, String> = coroutineScope {
        if (artists.isEmpty()) return@coroutineScope emptyMap()
        val provider = providers.firstOrNull {
            it.isConfigured && (source == null || it.sourceType == source)
        }
        val sourceKey = (provider?.sourceType ?: source)?.name.orEmpty()
        val uniqueArtists = artists.distinctBy { it.avatarLookupKey() }
        val result = LinkedHashMap<String, String>()
        val missing = mutableListOf<ArtistRef>()

        for (artist in uniqueArtists) {
            val lookupKey = artist.avatarLookupKey()
            val cacheKey = "$sourceKey:$lookupKey"
            val direct = artist.avatarUrl?.takeIf { it.isNotBlank() }
            if (direct != null) {
                artistAvatarCache[cacheKey] = direct
                result[lookupKey] = direct
                continue
            }
            val cached = artistAvatarCache[cacheKey]?.takeIf { it.isNotBlank() }
            if (cached != null) {
                result[lookupKey] = cached
            } else if (provider != null) {
                missing.add(artist)
            }
        }

        if (provider != null && missing.isNotEmpty()) {
            val fetched = missing.map { artist ->
                async {
                    val url = runCatching { provider.fetchArtistAvatar(artist.id, artist.name) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                    artist to url
                }
            }
            for (deferred in fetched) {
                val (artist, url) = deferred.await()
                if (!url.isNullOrBlank()) {
                    val lookupKey = artist.avatarLookupKey()
                    artistAvatarCache["$sourceKey:$lookupKey"] = url
                    result[lookupKey] = url
                }
            }
        }
        result
    }

    suspend fun fetchAlbumTracks(
        source: SourceType?,
        albumId: String,
        albumTitle: String
    ): List<Song> = fetchAlbumDetail(source, albumId, albumTitle).songs

    suspend fun fetchAlbumDetail(
        source: SourceType?,
        albumId: String,
        albumTitle: String
    ): AlbumDetailResult {
        val provider = providers.firstOrNull {
            it.isConfigured && (source == null || it.sourceType == source)
        } ?: return AlbumDetailResult()
        return runCatching { provider.fetchAlbumDetail(albumId, albumTitle) }.getOrDefault(AlbumDetailResult())
    }

    suspend fun resolveStreamUrl(
        song: Song,
        quality: QualityPreference,
        excludedLevels: Set<String> = emptySet()
    ): StreamSource? {
        if (song.streamUrl != null) {
            return StreamSource(song.streamUrl, 320_000, song.quality, "STREAM", level = "direct")
        }
        val remoteId = song.remoteId ?: return null
        val excludedKey = excludedLevels.sorted().joinToString(",")
        val cacheKey = "${song.source.name}:$remoteId:${quality.name}:$excludedKey"
        val now = System.currentTimeMillis()
        streamCache[cacheKey]?.let { entry ->
            if (now - entry.cachedAtMs < STREAM_CACHE_TTL_MS) {
                return entry.stream
            }
            streamCache.remove(cacheKey, entry)
        }

        val provider = providers.firstOrNull { it.sourceType == song.source && it.isConfigured } ?: return null
        val resolved = runCatching { provider.resolveStreamUrl(song, quality, excludedLevels) }.getOrNull()
            ?: return null
        if (resolved.url.isNotBlank()) {
            streamCache[cacheKey] = TimedStreamEntry(resolved, now)
        }
        return resolved
    }

    suspend fun fetchLyrics(song: Song): ParsedLyrics {
        val remoteId = song.remoteId ?: return ParsedLyrics(emptyList(), isWordByWord = false)
        val cacheKey = "${song.source.name}:$remoteId"
        val now = System.currentTimeMillis()
        lyricsCache[cacheKey]?.let { entry ->
            if (entry.lyrics.lines.isNotEmpty() || now - entry.cachedAtMs < EMPTY_LYRICS_TTL_MS) {
                return entry.lyrics
            }
            lyricsCache.remove(cacheKey, entry)
        }
        val provider = providers.firstOrNull { it.sourceType == song.source && it.isConfigured }
        val parsed = provider?.let { runCatching { it.fetchLyrics(song) }.getOrNull() }
            ?: ParsedLyrics(emptyList(), isWordByWord = false)
        lyricsCache[cacheKey] = TimedLyricsEntry(parsed, now)
        return parsed
    }

    /**
     * Extracts a clean search query when crossing from a video/UGC source (e.g. Bilibili)
     * to standard music platforms by prioritizing bracketed titles such as 《歌名》 or 「歌名」.
     */
    fun extractAlternativeSearchQuery(song: Song): String {
        val rawTitle = song.title.trim()
        if (song.source == SourceType.BILIBILI) {
            for (regex in BRACKET_TITLE_REGEXES) {
                val match = regex.find(rawTitle)?.groupValues?.getOrNull(1)?.trim()
                if (!match.isNullOrBlank()) {
                    return match
                }
            }
            val cleaned = rawTitle
                .replace(BILI_TAG_REGEX, " ")
                .replace(BILI_NOISE_REGEX, " ")
                .replace(BILI_TAIL_SPLIT_REGEX, "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.isNotBlank()) {
                return cleaned
            }
        }
        return "${song.title} ${song.artist}".trim()
    }

    private fun extractSecondaryBiliQuery(song: Song, primaryQuery: String): String? {
        if (song.source != SourceType.BILIBILI) return null
        val artist = song.artist.trim()
        if (artist.isNotBlank() &&
            !artist.equals("Bilibili", ignoreCase = true) &&
            !artist.equals("未知", ignoreCase = true) &&
            !primaryQuery.contains(artist, ignoreCase = true)
        ) {
            return "$primaryQuery $artist".trim()
        }
        val fallback = "${song.title} $artist".trim()
        return fallback.takeIf { it.isNotBlank() && it != primaryQuery }
    }

    suspend fun findAlternativeSources(song: Song): List<Song> = coroutineScope {
        val query = extractAlternativeSearchQuery(song)
        if (query.isBlank()) return@coroutineScope listOf(song)
        val otherProviders = providers.filter { it.isConfigured && it.sourceType != song.source }
        val primaryResults = otherProviders
            .map { provider -> async { runCatching { provider.search(query, limit = 6) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
        val others = if (primaryResults.isNotEmpty()) {
            primaryResults
        } else {
            val secondary = extractSecondaryBiliQuery(song, query)
            if (!secondary.isNullOrBlank()) {
                otherProviders
                    .map { provider -> async { runCatching { provider.search(secondary, limit = 6) }.getOrDefault(emptyList()) } }
                    .flatMap { it.await() }
            } else {
                emptyList()
            }
        }
        listOf(song) + others.distinctBy { "${it.source.name}:${it.remoteId ?: it.id}" }.take(8)
    }

    fun invalidateStreamCache(song: Song) {
        val remoteId = song.remoteId ?: return
        val prefix = "${song.source.name}:$remoteId:"
        streamCache.keys.removeIf { it.startsWith(prefix) }
    }

    fun clearCaches() {
        lyricsCache.clear()
        streamCache.clear()
        artistAvatarCache.clear()
    }

    private fun mergeAndDeduplicate(songs: List<Song>): List<Song> {
        if (songs.isEmpty()) return emptyList()
        val bestByKey = LinkedHashMap<String, Song>()
        for (song in songs) {
            val key = "${song.title.trim().lowercase()}::${song.artist.trim().lowercase()}"
            val existing = bestByKey[key]
            if (existing == null || qualityRank(song.quality) > qualityRank(existing.quality)) {
                bestByKey[key] = song
            }
        }
        return bestByKey.values.toList()
    }

    private fun qualityRank(quality: AudioQuality): Int = when (quality) {
        AudioQuality.HI_RES -> 4
        AudioQuality.FLAC -> 3
        AudioQuality.SQ -> 2
        AudioQuality.HQ -> 1
    }
}
