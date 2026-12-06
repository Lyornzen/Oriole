package com.oriole.app.backend.netease

import com.oriole.app.backend.core.MusicSourceProvider
import com.oriole.app.backend.core.PlaylistTrackPage
import com.oriole.app.backend.core.SourceHomeFeed
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.Album
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.SearchAggregateResult
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourcePlaylistItem
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * [MusicSourceProvider] backed by [NetEaseApiClient] (PC `eapi` Direct or `api-enhanced` Server).
 */
class NetEaseMusicProvider(
    private val apiClient: NetEaseApiClient
) : MusicSourceProvider {

    override val sourceType: SourceType = SourceType.NETEASE

    override val isConfigured: Boolean
        get() = apiClient.connectionMode == NetEaseConnectionMode.DIRECT ||
            apiClient.baseUrl.isNotBlank()

    override suspend fun search(query: String, limit: Int): List<Song> {
        if (!isConfigured || query.isBlank()) return emptyList()
        return apiClient.cloudSearch(keywords = query, limit = limit)
    }

    override suspend fun searchAll(query: String): SearchAggregateResult = coroutineScope {
        if (!isConfigured || query.isBlank()) return@coroutineScope SearchAggregateResult()
        val songsDef = async { apiClient.cloudSearch(query, limit = 25) }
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
        val songsDeferred = async { apiClient.fetchRecommendSongs() }
        val playlistsDeferred = async { apiClient.fetchRecommendPlaylists() }
        val fmDeferred = async { apiClient.fetchPersonalFm() }
        val toplistsDeferred = async { apiClient.fetchTopLists() }

        val recSongs = songsDeferred.await()
        val recPlaylists = playlistsDeferred.await()
        val fmSongs = fmDeferred.await()
        val rawTopLists = toplistsDeferred.await()

        // Replace generic chart banners with each chart's 1st song cover artwork (#11).
        val topLists = rawTopLists.map { chart ->
            async {
                val firstCover = runCatching {
                    apiClient.fetchPlaylistTracks(chart.id, limit = 1).firstOrNull()?.coverUrl
                }.getOrNull()
                if (!firstCover.isNullOrBlank()) chart.copy(coverUrl = firstCover) else chart
            }
        }.awaitAll()

        val combinedSongs = (recSongs + fmSongs).distinctBy { it.id }
        val topCards = buildList {
            recSongs.firstOrNull()?.let { first ->
                add(
                    CloudTopCard(
                        id = "ne_top_daily",
                        title = "Daily\n30",
                        label = "Daily 30",
                        subtitle = "${first.title} · ${first.artist}",
                        source = SourceType.NETEASE,
                        coverIndex = first.coverIndex,
                        songIndex = 0,
                        coverUrl = first.coverUrl
                    )
                )
            }
            fmSongs.firstOrNull()?.let { fm ->
                add(
                    CloudTopCard(
                        id = "ne_top_fm",
                        title = "Cloud\nFM",
                        label = "Private FM",
                        subtitle = "${fm.title} · ${fm.artist}",
                        source = SourceType.NETEASE,
                        coverIndex = fm.coverIndex,
                        songIndex = recSongs.size.coerceAtMost((combinedSongs.size - 1).coerceAtLeast(0)),
                        coverUrl = fm.coverUrl
                    )
                )
            }
            topLists.take(2).forEachIndexed { idx, chart ->
                add(
                    CloudTopCard(
                        id = chart.id,
                        title = if (idx == 0) "Top\nHits" else "Hot\nChart",
                        label = chart.label.replace('\n', ' '),
                        subtitle = chart.caption,
                        source = SourceType.NETEASE,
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
            dailySongs = recSongs,
            fmSongs = fmSongs,
            radarPlaylists = topLists,
            recommendedPlaylists = recPlaylists
        )
    }

    override suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup> {
        if (!isConfigured || userId <= 0L) return emptyList()
        val playlists = apiClient.fetchUserPlaylists(userId)
        if (playlists.isEmpty()) return emptyList()
        val items = playlists.mapIndexed { idx, pl ->
            SourcePlaylistItem(
                id = "netease_${pl.id}",
                title = pl.title,
                songCount = pl.trackCount,
                coverIndex = idx % 8,
                detail = pl.description?.takeIf { it.isNotBlank() }?.take(36) ?: "NetEase playlist",
                coverUrl = pl.coverUrl
            )
        }
        return listOf(
            SourcePlaylistGroup(
                source = SourceType.NETEASE,
                meta = "Synced just now",
                items = items
            )
        )
    }

    override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int): List<Song> {
        if (!isConfigured) return emptyList()
        return apiClient.fetchPlaylistTracks(playlistId, limit)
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
