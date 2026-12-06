package com.oriole.app.backend.bilibili

import com.oriole.app.backend.core.MusicSourceProvider
import com.oriole.app.backend.core.PlaylistTrackPage
import com.oriole.app.backend.core.SourceHomeFeed
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.SearchAggregateResult
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * [MusicSourceProvider] backed by [BiliApiClient] providing Bilibili music charts, WBI search,
 * uploader spaces, user favorite folders, DASH Hi-Res/audio streams, and CC subtitle lyrics.
 */
class BiliMusicProvider(
    private val apiClient: BiliApiClient
) : MusicSourceProvider {

    override val sourceType: SourceType = SourceType.BILIBILI
    override val isConfigured: Boolean = true

    override suspend fun search(query: String, limit: Int): List<Song> {
        if (query.isBlank()) return emptyList()
        return apiClient.searchVideos(keyword = query).take(limit)
    }

    override suspend fun searchAll(query: String): SearchAggregateResult = coroutineScope {
        if (query.isBlank()) return@coroutineScope SearchAggregateResult()
        val videosDef = async { apiClient.searchVideos(keyword = query) }
        val uploadersDef = async { apiClient.searchUploaders(keyword = query) }
        SearchAggregateResult(
            songs = videosDef.await(),
            artists = uploadersDef.await()
        )
    }

    override suspend fun searchArtists(query: String, limit: Int): List<SearchArtist> {
        if (query.isBlank()) return emptyList()
        return apiClient.searchUploaders(keyword = query).take(limit)
    }

    override suspend fun fetchRecommendations(): SourceHomeFeed = coroutineScope {
        val hotDef = async { apiClient.fetchMusicHotRank(limit = 30) }
        val origDef = async { apiClient.fetchCopyrightMusicRank(listType = 1, limit = 20) }

        val hotSongs = hotDef.await()
        val origSongs = origDef.await()

        val topCards = buildList {
            hotSongs.firstOrNull()?.let { first ->
                add(
                    CloudTopCard(
                        id = "bili_top_hot",
                        title = "Bilibili\nHot",
                        label = "Bilibili Music Hot",
                        subtitle = "${first.title} · ${first.artist}",
                        source = SourceType.BILIBILI,
                        coverIndex = first.coverIndex,
                        songIndex = 0,
                        coverUrl = first.coverUrl
                    )
                )
            }
        }

        val radarPlaylists = buildList {
            if (hotSongs.isNotEmpty()) {
                add(
                    RadarPlaylist(
                        id = RANK_HOT_ID,
                        label = "Bilibili\nHot",
                        playCountLabel = "Music",
                        caption = "Bilibili Music Hot Chart",
                        source = SourceType.BILIBILI,
                        coverIndex = hotSongs.first().coverIndex,
                        coverUrl = hotSongs.first().coverUrl
                    )
                )
            }
            if (origSongs.isNotEmpty()) {
                add(
                    RadarPlaylist(
                        id = RANK_ORIG_ID,
                        label = "Bilibili\nChart",
                        playCountLabel = "Original",
                        caption = "Bilibili Music Rank",
                        source = SourceType.BILIBILI,
                        coverIndex = origSongs.first().coverIndex,
                        coverUrl = origSongs.first().coverUrl
                    )
                )
            }
        }

        SourceHomeFeed(
            topCards = topCards,
            recommendedSongs = hotSongs.take(15),
            radarPlaylists = radarPlaylists
        )
    }

    override suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup> {
        if (userId <= 0L) return emptyList()
        val folders = apiClient.fetchUserFavFolders(userId)
        if (folders.isEmpty()) return emptyList()
        return listOf(
            SourcePlaylistGroup(
                source = SourceType.BILIBILI,
                meta = "Bilibili Favorites",
                items = folders
            )
        )
    }

    override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int): List<Song> {
        return when (playlistId) {
            RANK_HOT_ID, "bili_top_hot" -> apiClient.fetchMusicHotRank(limit)
            RANK_ORIG_ID -> apiClient.fetchCopyrightMusicRank(listType = 1, limit = limit)
            else -> apiClient.fetchFavFolderTracks(playlistId, limit)
        }
    }

    override suspend fun fetchPlaylistTracksPage(
        playlistId: String,
        offset: Int,
        limit: Int
    ): PlaylistTrackPage {
        return when (playlistId) {
            RANK_HOT_ID, "bili_top_hot" -> {
                if (offset > 0) return PlaylistTrackPage(nextOffset = offset)
                val tracks = apiClient.fetchMusicHotRank(maxOf(limit, 100))
                PlaylistTrackPage(
                    songs = tracks,
                    totalCount = tracks.size,
                    hasMore = false,
                    nextOffset = tracks.size
                )
            }
            RANK_ORIG_ID -> {
                if (offset > 0) return PlaylistTrackPage(nextOffset = offset)
                val tracks = apiClient.fetchCopyrightMusicRank(listType = 1, limit = maxOf(limit, 60))
                PlaylistTrackPage(
                    songs = tracks,
                    totalCount = tracks.size,
                    hasMore = false,
                    nextOffset = tracks.size
                )
            }
            else -> apiClient.fetchFavFolderTracksPage(playlistId, offset, limit)
        }
    }

    override suspend fun fetchArtistSongs(artistId: String, artistName: String): List<Song> =
        apiClient.fetchUploaderDetail(artistId, artistName).songs

    override suspend fun fetchArtistDetail(artistId: String, artistName: String): ArtistDetailResult =
        apiClient.fetchUploaderDetail(artistId, artistName)

    override suspend fun fetchArtistAvatar(artistId: String, artistName: String): String? =
        apiClient.fetchUploaderAvatar(artistId, artistName)

    override suspend fun fetchAlbumTracks(albumId: String, albumTitle: String): List<Song> =
        apiClient.fetchVideoDetail(albumId, albumTitle).songs

    override suspend fun fetchAlbumDetail(albumId: String, albumTitle: String): AlbumDetailResult =
        apiClient.fetchVideoDetail(albumId, albumTitle)

    override suspend fun resolveStreamUrl(
        song: Song,
        quality: QualityPreference,
        excludedLevels: Set<String>
    ): StreamSource? {
        val remoteId = song.remoteId ?: return null
        return apiClient.resolveAudioStream(remoteId, quality, excludedLevels)
    }

    override suspend fun fetchLyrics(song: Song): ParsedLyrics? {
        val remoteId = song.remoteId ?: return null
        return apiClient.fetchLyrics(remoteId)
    }

    companion object {
        const val RANK_HOT_ID = "bili_rank_hot"
        const val RANK_ORIG_ID = "bili_rank_orig"
    }
}
