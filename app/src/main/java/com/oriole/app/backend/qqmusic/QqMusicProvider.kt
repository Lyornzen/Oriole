package com.oriole.app.backend.qqmusic

import com.oriole.app.backend.core.MusicSourceProvider
import com.oriole.app.backend.core.PlaylistTrackPage
import com.oriole.app.backend.core.SourceHomeFeed
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.Album
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.QqMusicConnectionMode
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.SearchAggregateResult
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * [MusicSourceProvider] backed by [QqMusicApiClient] (Direct QQ Music protocol or
 * self-hosted `yakult-green-tea/qq-music-api` server).
 */
class QqMusicProvider(
    private val apiClient: QqMusicApiClient
) : MusicSourceProvider {

    override val sourceType: SourceType = SourceType.QQMUSIC

    override val isConfigured: Boolean
        get() = apiClient.connectionMode == QqMusicConnectionMode.DIRECT ||
            apiClient.baseUrl.isNotBlank()

    override suspend fun search(query: String, limit: Int): List<Song> {
        if (!isConfigured || query.isBlank()) return emptyList()
        return apiClient.searchSongs(query = query, limit = limit)
    }

    override suspend fun searchAll(query: String): SearchAggregateResult = coroutineScope {
        if (!isConfigured || query.isBlank()) return@coroutineScope SearchAggregateResult()
        val songsDef = async { apiClient.searchSongs(query, limit = 20) }
        val artistsDef = async { apiClient.searchArtists(query, limit = 8) }
        val albumsDef = async { apiClient.searchAlbums(query, limit = 8) }
        val playlistsDef = async { apiClient.searchPlaylists(query, limit = 8) }
        SearchAggregateResult(
            songs = songsDef.await(),
            artists = artistsDef.await(),
            albums = albumsDef.await(),
            playlists = playlistsDef.await()
        )
    }

    override suspend fun searchArtists(query: String, limit: Int): List<SearchArtist> {
        if (!isConfigured || query.isBlank()) return emptyList()
        return apiClient.searchArtists(query, limit)
    }

    override suspend fun searchAlbums(query: String, limit: Int): List<Album> {
        if (!isConfigured || query.isBlank()) return emptyList()
        return apiClient.searchAlbums(query, limit)
    }

    override suspend fun searchPlaylists(query: String, limit: Int): List<RecommendedPlaylist> {
        if (!isConfigured || query.isBlank()) return emptyList()
        return apiClient.searchPlaylists(query, limit)
    }

    override suspend fun fetchRecommendations(): SourceHomeFeed = coroutineScope {
        if (!isConfigured) return@coroutineScope SourceHomeFeed()
        val dailyDef = async { runCatching { apiClient.fetchDailySongs() }.getOrDefault(emptyList()) }
        val radarDef = async { runCatching { apiClient.fetchRadarSongs(page = 1) }.getOrDefault(emptyList()) }
        val playlistsDef = async { runCatching { apiClient.fetchRecommendPlaylists(limit = 20) }.getOrDefault(emptyList()) }
        val toplistsDef = async { runCatching { apiClient.fetchTopLists() }.getOrDefault(emptyList()) }
        val newSongsDef = async { runCatching { apiClient.fetchNewSongs() }.getOrDefault(emptyList()) }

        val dailySongs = dailyDef.await()
        val radarSongs = radarDef.await()
        val recPlaylists = playlistsDef.await()
        val topLists = toplistsDef.await()
        val newSongs = newSongsDef.await()

        val combinedSongs = (dailySongs + radarSongs + newSongs).distinctBy { it.id }
        val topCards = buildList {
            dailySongs.firstOrNull()?.let { first ->
                add(
                    CloudTopCard(
                        id = "qq_top_daily",
                        title = "QQ\nDaily",
                        label = "QQ Daily 30",
                        subtitle = "${first.title} · ${first.artist}",
                        source = SourceType.QQMUSIC,
                        coverIndex = first.coverIndex,
                        songIndex = 0,
                        coverUrl = first.coverUrl
                    )
                )
            }
            radarSongs.firstOrNull()?.let { radar ->
                add(
                    CloudTopCard(
                        id = "qq_top_radar",
                        title = "QQ\nRadar",
                        label = "QQ Radar",
                        subtitle = "${radar.title} · ${radar.artist}",
                        source = SourceType.QQMUSIC,
                        coverIndex = radar.coverIndex,
                        songIndex = dailySongs.size.coerceAtMost((combinedSongs.size - 1).coerceAtLeast(0)),
                        coverUrl = radar.coverUrl
                    )
                )
            }
            topLists.firstOrNull()?.let { chart ->
                add(
                    CloudTopCard(
                        id = chart.id,
                        title = "QQ\nChart",
                        label = chart.label.replace('\n', ' '),
                        subtitle = chart.caption,
                        source = SourceType.QQMUSIC,
                        coverIndex = chart.coverIndex,
                        songIndex = 0,
                        coverUrl = chart.coverUrl
                    )
                )
            }
        }

        SourceHomeFeed(
            topCards = topCards,
            recommendedSongs = combinedSongs,
            dailySongs = dailySongs,
            fmSongs = radarSongs,
            radarPlaylists = topLists,
            recommendedPlaylists = recPlaylists
        )
    }

    override suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup> {
        if (!isConfigured || userId <= 0L) return emptyList()
        val items = apiClient.fetchUserPlaylists()
        if (items.isEmpty()) return emptyList()
        return listOf(
            SourcePlaylistGroup(
                source = SourceType.QQMUSIC,
                meta = "Synced just now",
                items = items
            )
        )
    }

    override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int): List<Song> {
        if (!isConfigured) return emptyList()
        return apiClient.fetchPlaylistTracksPage(playlistId, offset = 0, limit = limit).songs
    }

    override suspend fun fetchPlaylistTracksPage(
        playlistId: String,
        offset: Int,
        limit: Int
    ): PlaylistTrackPage {
        if (!isConfigured) return PlaylistTrackPage(nextOffset = offset.coerceAtLeast(0))
        return apiClient.fetchPlaylistTracksPage(playlistId, offset, limit)
    }

    override suspend fun fetchArtistSongs(artistId: String, artistName: String): List<Song> {
        if (!isConfigured) return emptyList()
        return apiClient.fetchArtistDetail(artistId, artistName).songs
    }

    override suspend fun fetchArtistDetail(artistId: String, artistName: String): ArtistDetailResult {
        if (!isConfigured) return ArtistDetailResult()
        return apiClient.fetchArtistDetail(artistId, artistName)
    }

    override suspend fun fetchArtistAvatar(artistId: String, artistName: String): String? {
        if (!isConfigured) return null
        return apiClient.fetchArtistAvatar(artistId, artistName)
    }

    override suspend fun fetchAlbumTracks(albumId: String, albumTitle: String): List<Song> {
        if (!isConfigured) return emptyList()
        return apiClient.fetchAlbumDetail(albumId, albumTitle).songs
    }

    override suspend fun fetchAlbumDetail(albumId: String, albumTitle: String): AlbumDetailResult {
        if (!isConfigured) return AlbumDetailResult()
        return apiClient.fetchAlbumDetail(albumId, albumTitle)
    }

    override suspend fun resolveStreamUrl(
        song: Song,
        quality: QualityPreference,
        excludedLevels: Set<String>
    ): StreamSource? {
        if (!isConfigured) return null
        val remoteId = song.remoteId ?: return null
        return apiClient.fetchSongUrl(remoteId, quality, excludedLevels)
    }

    override suspend fun fetchLyrics(song: Song): ParsedLyrics? {
        if (!isConfigured) return null
        val remoteId = song.remoteId ?: return null
        return apiClient.fetchLyrics(remoteId)
    }
}
