package com.oriole.app.backend.core

import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType

/**
 * Aggregated discovery feed payload returned by a [MusicSourceProvider].
 */
data class SourceHomeFeed(
    val topCards: List<CloudTopCard> = emptyList(),
    val recommendedSongs: List<Song> = emptyList(),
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
    val format: String
)

/**
 * Extensible music source contract (NetEase initially; ready for Navidrome, Jellyfin, Emby, Local).
 */
interface MusicSourceProvider {
    val sourceType: SourceType
    val isConfigured: Boolean

    suspend fun search(query: String, limit: Int = 20): List<Song>
    suspend fun fetchRecommendations(): SourceHomeFeed
    suspend fun fetchUserPlaylists(userId: Long): List<SourcePlaylistGroup>
    suspend fun fetchPlaylistTracks(playlistId: String, limit: Int = 60): List<Song>
    suspend fun resolveStreamUrl(song: Song, quality: QualityPreference): StreamSource?
    suspend fun fetchLyrics(song: Song): ParsedLyrics?
}
