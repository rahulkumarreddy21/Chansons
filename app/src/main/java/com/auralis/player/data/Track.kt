package com.auralis.player.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artwork: String? = null,
    val uri: String,
    val durationMs: Long = 0,
    val source: Source = Source.LOCAL,
    val downloadUrl: String? = null,
    val downloadAllowed: Boolean = false,
    val license: String? = null,
    val folder: String? = null,
    val addedAt: Long = 0L,
    val audioFormat: String? = null,
    val jamendoId: String? = null
)
enum class Source { LOCAL, JAMENDO, DOWNLOAD }

@Entity(tableName = "favorite_tracks")
data class FavoriteEntity(@PrimaryKey val trackId: String, val title: String, val artist: String, val uri: String, val artwork: String?)

@Entity(tableName = "playlists")
data class PlaylistEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackId"])
data class PlaylistTrackEntity(val playlistId: Long, val trackId: String, val title: String, val artist: String, val uri: String, val artwork: String?, val position: Int)

@Entity(tableName = "downloads")
data class DownloadEntity(@PrimaryKey val trackId: String, val title: String, val artist: String, val uri: String, val artwork: String?, val license: String?, val downloadId: Long = 0, val status: String = "queued", @ColumnInfo(defaultValue = "'mp32'") val audioFormat: String = "mp32")

@Entity(tableName = "playback_state")
data class PlaybackStateEntity(@PrimaryKey val key: Int = 1, val trackUri: String?, val trackId: String?, val title: String?, val artist: String?, val artwork: String?, val positionMs: Long, val queueJson: String, val shuffle: Boolean, val repeatMode: Int)

@Entity(tableName = "local_library")
data class LibraryTrackEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val artwork: String?,
    val uri: String,
    val durationMs: Long,
    val folder: String?,
    val addedAt: Long
) {
    fun asTrack() = Track(trackId, title, artist, album, artwork, uri, durationMs, folder = folder, addedAt = addedAt)
    companion object {
        fun from(track: Track) = LibraryTrackEntity(track.id, track.title, track.artist, track.album, track.artwork, track.uri, track.durationMs, track.folder, track.addedAt)
    }
}
