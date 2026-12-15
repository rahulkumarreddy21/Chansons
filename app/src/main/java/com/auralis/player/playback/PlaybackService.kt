package com.auralis.player.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.AudioAttributes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.auralis.player.AuralisApp
import com.auralis.player.MainActivity
import com.auralis.player.data.PlaybackStateEntity
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.*

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { saveState() }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build().apply {
            addListener(listener)
            setHandleAudioBecomingNoisy(true)
            setAudioAttributes(AudioAttributes.DEFAULT, true)
        }
        val activityIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(activityIntent).build()
        scope.launch {
            while (isActive) { delay(5_000); saveState() }
        }
    }

    fun play(tracks: List<com.auralis.player.data.Track>, startIndex: Int = 0) {
        val items = tracks.map { track -> MediaItem.Builder().setMediaId(track.id).setUri(track.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).setArtworkUri(track.artwork?.let(android.net.Uri::parse)).build()).build() }
        player.setMediaItems(items, startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), 0L)
        player.prepare(); player.play()
    }

    private fun saveState() {
        if (!::player.isInitialized) return
        val item = player.currentMediaItem ?: return
        val meta = item.mediaMetadata
        val queue = JSONArray()
        for (index in 0 until player.mediaItemCount) {
            val queued = player.getMediaItemAt(index)
            val queuedMeta = queued.mediaMetadata
            queue.put(JSONObject().put("id", queued.mediaId).put("uri", queued.localConfiguration?.uri?.toString()).put("title", queuedMeta.title?.toString()).put("artist", queuedMeta.artist?.toString()).put("album", queuedMeta.albumTitle?.toString()).put("artwork", queuedMeta.artworkUri?.toString()))
        }
        val snapshot = PlaybackStateEntity(
                trackUri = item.localConfiguration?.uri?.toString(), trackId = item.mediaId,
                title = meta.title?.toString(), artist = meta.artist?.toString(), artwork = meta.artworkUri?.toString(),
                positionMs = player.currentPosition.coerceAtLeast(0), queueJson = queue.toString(),
                shuffle = player.shuffleModeEnabled, repeatMode = player.repeatMode
            )
        scope.launch(Dispatchers.IO) { (application as AuralisApp).database.dao().savePlayback(snapshot) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onTaskRemoved(rootIntent: Intent?) { if (player.isPlaying) return; stopSelf() }
    override fun onDestroy() { saveState(); session?.run { player.release(); release() }; session = null; scope.cancel(); super.onDestroy() }
}
