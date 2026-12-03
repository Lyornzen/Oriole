package com.oriole.app.backend.core

import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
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
    private val lyricsCache = ConcurrentHashMap<String, ParsedLyrics>()
    private val streamCache = ConcurrentHashMap<String, StreamSource>()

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
        return runCatching { provider.fetchArtistDetail(artistId, artistName) }.getOrDefault(ArtistDetailResult())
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
        streamCache[cacheKey]?.let { return it }

        val provider = providers.firstOrNull { it.sourceType == song.source && it.isConfigured } ?: return null
        val resolved = runCatching { provider.resolveStreamUrl(song, quality, excludedLevels) }.getOrNull()
            ?: return null
        streamCache[cacheKey] = resolved
        return resolved
    }

    suspend fun fetchLyrics(song: Song): ParsedLyrics {
        val remoteId = song.remoteId ?: return ParsedLyrics(emptyList(), isWordByWord = false)
        val cacheKey = "${song.source.name}:$remoteId"
        lyricsCache[cacheKey]?.let { return it }
        val provider = providers.firstOrNull { it.sourceType == song.source && it.isConfigured }
        val parsed = provider?.let { runCatching { it.fetchLyrics(song) }.getOrNull() }
        if (parsed != null && parsed.lines.isNotEmpty()) {
            lyricsCache[cacheKey] = parsed
            return parsed
        }
        return ParsedLyrics(emptyList(), isWordByWord = false)
    }

    suspend fun findAlternativeSources(song: Song): List<Song> = coroutineScope {
        val query = "${song.title} ${song.artist}".trim()
        if (query.isBlank()) return@coroutineScope listOf(song)
        val otherProviders = providers.filter { it.isConfigured && it.sourceType != song.source }
        val others = otherProviders
            .map { provider -> async { runCatching { provider.search(query, limit = 6) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
        listOf(song) + others.take(8)
    }

    fun invalidateStreamCache(song: Song) {
        val remoteId = song.remoteId ?: return
        val prefix = "${song.source.name}:$remoteId:"
        streamCache.keys.removeIf { it.startsWith(prefix) }
    }

    fun clearCaches() {
        lyricsCache.clear()
        streamCache.clear()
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
