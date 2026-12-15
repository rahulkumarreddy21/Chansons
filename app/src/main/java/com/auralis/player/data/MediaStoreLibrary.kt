package com.auralis.player.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreLibrary(private val context: Context) {
    suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val pathColumn = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID, pathColumn, MediaStore.Audio.Media.DATE_ADDED)
        val result = mutableListOf<Track>()
        context.contentResolver.query(collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val pathCol = c.getColumnIndex(pathColumn)
            val addedCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                val art = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, c.getLong(albumIdCol)).toString()
                val rawPath = if (pathCol >= 0) c.getString(pathCol).orEmpty() else ""
                val folder = (if (Build.VERSION.SDK_INT >= 29) rawPath.trimEnd('/').substringAfterLast('/', rawPath) else rawPath.substringBeforeLast('/').substringAfterLast('/')).ifBlank { "Music" }
                result += Track("local:$id", c.getString(titleCol)?.takeIf(String::isNotBlank) ?: "Unknown track", c.getString(artistCol)?.takeIf(String::isNotBlank) ?: "Unknown artist", c.getString(albumCol)?.takeIf(String::isNotBlank) ?: "Unknown album", art, uri.toString(), c.getLong(durationCol), folder = folder, addedAt = if (addedCol >= 0) c.getLong(addedCol) else 0L)
            }
        }
        result
    }
}
