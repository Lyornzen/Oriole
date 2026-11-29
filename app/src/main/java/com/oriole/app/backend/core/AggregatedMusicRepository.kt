package com.oriole.app.backend.core

import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates registered [MusicSourceProvider] instances, merges/deduplicates search results,
 * caches resolved lyrics and stream URLs, and falls back cleanly to [MockCloudRepository]
 * whenever providers are unconfigured or offline.
 */
class AggregatedMusicRepository(
    private val providers: List<MusicSourceProvider> = emptyList()
) {
    private val lyricsCache = ConcurrentHashMap<String, ParsedLyrics>()
    private val streamCache = ConcurrentHashMap<String, StreamSource>()

    suspend fun search(query: String, sourceFilter: SourceType? = null): List<Song> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope MockCloudRepository.searchSongs

        val targetProviders = providers.filter { provider ->
            provider.isConfigured && (sourceFilter == null || provider.sourceType == sourceFilter)
        }
        val remoteResults = targetProviders
            .map { provider -> async { runCatching { provider.search(trimmed) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }

        val merged = mergeAndDeduplicate(remoteResults)
        if (merged.isNotEmpty()) {
            merged
        } else {
            val mockPool = (MockCloudRepository.searchSongs + MockCloudRepository.songs).distinctBy { it.id }
            mockPool.filter { song ->
                val matchesSource = sourceFilter == null || song.source == sourceFilter
                val matchesQuery = song.title.contains(trimmed, ignoreCase = true) ||
                    song.artist.contains(trimmed, ignoreCase = true) ||
                    song.album.contains(trimmed, ignoreCase = true)
                matchesSource && matchesQuery
            }
        }
    }

    suspend fun fetchHomeFeed(): SourceHomeFeed = coroutineScope {
        val activeProviders = providers.filter { it.isConfigured }
        val feeds = activeProviders
            .map { provider -> async { runCatching { provider.fetchRecommendations() }.getOrDefault(SourceHomeFeed()) } }
            .map { it.await() }

        val topCards = feeds.flatMap { it.topCards }.ifEmpty { MockCloudRepository.cloudTopCards }
        val recSongs = feeds.flatMap { it.recommendedSongs }
        val radars = feeds.flatMap { it.radarPlaylists }.ifEmpty { MockCloudRepository.radarPlaylists }
        val recPlaylists = feeds.flatMap { it.recommendedPlaylists }.ifEmpty { MockCloudRepository.recommendedPlaylists }

        SourceHomeFeed(
            topCards = topCards,
            recommendedSongs = recSongs,
            radarPlaylists = radars,
            recommendedPlaylists = recPlaylists
        )
    }

    suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup> = coroutineScope {
        val activeProviders = providers.filter { it.isConfigured }
        val liveGroups = activeProviders
            .map { provider -> async { runCatching { provider.fetchUserPlaylists(userId) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }

        if (liveGroups.isEmpty()) {
            MockCloudRepository.sourcePlaylistGroups
        } else {
            val replacedSources = liveGroups.map { it.source }.toSet()
            val mockRemaining = MockCloudRepository.sourcePlaylistGroups.filterNot { it.source in replacedSources }
            liveGroups + mockRemaining
        }
    }

    suspend fun fetchPlaylistTracks(source: SourceType?, playlistId: String): List<Song> {
        val provider = providers.firstOrNull { it.isConfigured && (source == null || it.sourceType == source) }
        if (provider != null && playlistId.startsWith("netease_")) {
            val remote = runCatching { provider.fetchPlaylistTracks(playlistId) }.getOrDefault(emptyList())
            if (remote.isNotEmpty()) return remote
        }
        return MockCloudRepository.songs
    }

    suspend fun resolveStreamUrl(song: Song, quality: QualityPreference): StreamSource? {
        if (song.streamUrl != null) {
            return StreamSource(song.streamUrl, 320_000, song.quality, "STREAM")
        }
        val remoteId = song.remoteId ?: return null
        val cacheKey = "${song.source.name}:$remoteId:${quality.name}"
        streamCache[cacheKey]?.let { return it }

        val provider = providers.firstOrNull { it.sourceType == song.source && it.isConfigured } ?: return null
        val resolved = runCatching { provider.resolveStreamUrl(song, quality) }.getOrNull() ?: return null
        streamCache[cacheKey] = resolved
        return resolved
    }

    suspend fun fetchLyrics(song: Song): ParsedLyrics {
        val remoteId = song.remoteId
        if (remoteId != null) {
            val cacheKey = "${song.source.name}:$remoteId"
            lyricsCache[cacheKey]?.let { return it }
            val provider = providers.firstOrNull { it.sourceType == song.source && it.isConfigured }
            val parsed = provider?.let { runCatching { it.fetchLyrics(song) }.getOrNull() }
            if (parsed != null && parsed.lines.isNotEmpty()) {
                lyricsCache[cacheKey] = parsed
                return parsed
            }
        }
        return ParsedLyrics(lines = MockCloudRepository.lyrics, isWordByWord = true)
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
