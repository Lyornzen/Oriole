package com.oriole.app.backend.core

import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.Album
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.SearchAggregateResult
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType
import com.oriole.app.data.StreamFailureReason

/**
 * Aggregated discovery feed payload returned by a [MusicSourceProvider].
 */
data class SourceHomeFeed(
    val topCards: List<CloudTopCard> = emptyList(),
    val recommendedSongs: List<Song> = emptyList(),
    val dailySongs: List<Song> = emptyList(),
    val fmSongs: List<Song> = emptyList(),
    val radarPlaylists: List<RadarPlaylist> = emptyList(),
    val recommendedPlaylists: List<RecommendedPlaylist> = emptyList()
)

/**
 * Resolved playable audio stream metadata returned by a [MusicSourceProvider].
 */
data class StreamSource(
    val url: String,
    val bitrate: Int,
    val quality: AudioQuality,
    val format: String,
    val level: String = "",
    val headers: Map<String, String> = emptyMap(),
    val isPreviewOnly: Boolean = false,
    val failureReason: StreamFailureReason = StreamFailureReason.NONE
)

/**
 * Paginated slice of playlist tracks returned by [MusicSourceProvider.fetchPlaylistTracksPage].
 */
data class PlaylistTrackPage(
    val songs: List<Song> = emptyList(),
    val totalCount: Int? = null,
    val hasMore: Boolean = false,
    val nextOffset: Int = songs.size
)

/**
 * Extensible music source contract (NetEase initially; ready for Navidrome, Jellyfin, Emby, Local).
 */
interface MusicSourceProvider {
    val sourceType: SourceType
    val isConfigured: Boolean

    suspend fun search(query: String, limit: Int = 20): List<Song>
    suspend fun searchAll(query: String): SearchAggregateResult =
        SearchAggregateResult(songs = search(query))
    suspend fun searchArtists(query: String, limit: Int = 8): List<SearchArtist> = emptyList()
    suspend fun searchAlbums(query: String, limit: Int = 8): List<Album> = emptyList()
    suspend fun searchPlaylists(query: String, limit: Int = 8): List<RecommendedPlaylist> = emptyList()
    suspend fun fetchRecommendations(): SourceHomeFeed
    suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup>
    suspend fun fetchPlaylistTracks(playlistId: String, limit: Int = 60): List<Song>
    suspend fun fetchPlaylistTracksPage(
        playlistId: String,
        offset: Int = 0,
        limit: Int = 50
    ): PlaylistTrackPage {
        if (offset > 0) return PlaylistTrackPage(nextOffset = offset)
        val tracks = fetchPlaylistTracks(playlistId, limit)
        return PlaylistTrackPage(
            songs = tracks,
            totalCount = tracks.size,
            hasMore = false,
            nextOffset = tracks.size
        )
    }
    suspend fun fetchArtistSongs(artistId: String, artistName: String): List<Song> = emptyList()
    suspend fun fetchArtistDetail(artistId: String, artistName: String): ArtistDetailResult =
        ArtistDetailResult(songs = fetchArtistSongs(artistId, artistName))
    suspend fun fetchArtistAvatar(artistId: String, artistName: String): String? =
        fetchArtistDetail(artistId, artistName).avatarUrl
    suspend fun fetchAlbumTracks(albumId: String, albumTitle: String): List<Song> = emptyList()
    suspend fun fetchAlbumDetail(albumId: String, albumTitle: String): AlbumDetailResult =
        AlbumDetailResult(songs = fetchAlbumTracks(albumId, albumTitle))
    suspend fun resolveStreamUrl(
        song: Song,
        quality: QualityPreference,
        excludedLevels: Set<String> = emptySet()
    ): StreamSource?
    suspend fun fetchLyrics(song: Song): ParsedLyrics?
}
