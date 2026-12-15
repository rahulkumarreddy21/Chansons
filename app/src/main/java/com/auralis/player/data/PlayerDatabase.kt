package com.auralis.player.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao interface PlayerDao {
    @Query("SELECT * FROM favorite_tracks ORDER BY title") fun favorites(): Flow<List<FavoriteEntity>>
    @Query("SELECT EXISTS(SELECT 1 FROM favorite_tracks WHERE trackId = :id)") suspend fun isFavorite(id: String): Boolean
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addFavorite(item: FavoriteEntity)
    @Query("DELETE FROM favorite_tracks WHERE trackId = :id") suspend fun removeFavorite(id: String)
    @Query("SELECT * FROM playlists ORDER BY name") fun playlists(): Flow<List<PlaylistEntity>>
    @Insert suspend fun createPlaylist(item: PlaylistEntity): Long
    @Query("UPDATE playlists SET name = :name WHERE id = :id") suspend fun renamePlaylist(id: Long, name: String)
    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylist(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addToPlaylist(item: PlaylistTrackEntity)
    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId") suspend fun removeFromPlaylist(playlistId: Long, trackId: String)
    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position") suspend fun playlistTracks(playlistId: Long): List<PlaylistTrackEntity>
    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId") suspend fun movePlaylistTrack(playlistId: Long, trackId: String, position: Int)
    @Query("SELECT * FROM downloads ORDER BY title") fun downloads(): Flow<List<DownloadEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveDownload(item: DownloadEntity)
    @Query("DELETE FROM downloads WHERE trackId = :id") suspend fun removeDownload(id: String)
    @Query("SELECT * FROM downloads WHERE downloadId = :id LIMIT 1") suspend fun downloadById(id: Long): DownloadEntity?
    @Query("SELECT * FROM downloads WHERE trackId = :id LIMIT 1") suspend fun downloadByTrack(id: String): DownloadEntity?
    @Query("SELECT * FROM playback_state WHERE key = 1") suspend fun playbackState(): PlaybackStateEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun savePlayback(item: PlaybackStateEntity)
    @Query("SELECT * FROM local_library ORDER BY title COLLATE NOCASE") suspend fun localLibrary(): List<LibraryTrackEntity>
    @Query("DELETE FROM local_library") suspend fun clearLocalLibrary()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertLocalLibrary(items: List<LibraryTrackEntity>)
    @Transaction suspend fun replaceLocalLibrary(items: List<LibraryTrackEntity>) {
        clearLocalLibrary()
        if (items.isNotEmpty()) insertLocalLibrary(items)
    }
}

@Database(entities = [FavoriteEntity::class, PlaylistEntity::class, PlaylistTrackEntity::class, DownloadEntity::class, PlaybackStateEntity::class, LibraryTrackEntity::class], version = 4, exportSchema = false)
abstract class PlayerDatabase : RoomDatabase() { abstract fun dao(): PlayerDao }
