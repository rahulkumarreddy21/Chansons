package com.auralis.player.online

import com.auralis.player.BuildConfig
import com.auralis.player.data.Source
import com.auralis.player.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

data class CatalogArtist(val id: String, val name: String, val artwork: String?)
data class CatalogAlbum(val id: String, val name: String, val artist: String, val artwork: String?, val releaseDate: String?)
data class TrackPage(val tracks: List<Track>, val nextOffset: Int?)

interface MusicProvider {
    suspend fun search(query: String, offset: Int = 0, limit: Int = 25, audioFormat: JamendoAudioFormat = JamendoAudioFormat.MP3_VBR): TrackPage
    suspend fun searchArtists(query: String, limit: Int = 10): List<CatalogArtist>
    suspend fun searchAlbums(query: String, limit: Int = 10): List<CatalogAlbum>
    suspend fun tracksForArtist(artistId: String, offset: Int = 0, limit: Int = 25, audioFormat: JamendoAudioFormat = JamendoAudioFormat.MP3_VBR): TrackPage
    suspend fun tracksForAlbum(albumId: String, offset: Int = 0, limit: Int = 25, audioFormat: JamendoAudioFormat = JamendoAudioFormat.MP3_VBR): TrackPage
}

/** Jamendo API v3 public read methods. The client ID is public app identification, not a secret. */
class JamendoProvider(private val clientId: String = BuildConfig.JAMENDO_CLIENT_ID) : MusicProvider {
    override suspend fun search(query: String, offset: Int, limit: Int, audioFormat: JamendoAudioFormat): TrackPage = tracks(
        mapOf("search" to query, "offset" to offset.toString(), "limit" to limit.coerceIn(1, 200).toString()), audioFormat
    )

    override suspend fun searchArtists(query: String, limit: Int): List<CatalogArtist> = withContext(Dispatchers.IO) {
        val root = request("artists", mapOf("namesearch" to query, "limit" to limit.coerceIn(1, 200).toString(), "hasimage" to "true"))
        root.results().mapNotNull { item ->
            val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
            CatalogArtist(id, item.optString("name", "Unknown artist"), item.optString("image").takeIf(String::isNotBlank))
        }
    }

    override suspend fun searchAlbums(query: String, limit: Int): List<CatalogAlbum> = withContext(Dispatchers.IO) {
        val root = request("albums", mapOf("namesearch" to query, "limit" to limit.coerceIn(1, 200).toString(), "imagesize" to "300"))
        root.results().mapNotNull { item ->
            val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
            CatalogAlbum(id, item.optString("name", "Untitled album"), item.optString("artist_name", "Unknown artist"), item.optString("image").takeIf(String::isNotBlank), item.optString("releasedate").takeIf(String::isNotBlank))
        }
    }

    override suspend fun tracksForArtist(artistId: String, offset: Int, limit: Int, audioFormat: JamendoAudioFormat): TrackPage = tracks(
        mapOf("artist_id" to artistId, "offset" to offset.toString(), "limit" to limit.coerceIn(1, 200).toString()), audioFormat
    )

    override suspend fun tracksForAlbum(albumId: String, offset: Int, limit: Int, audioFormat: JamendoAudioFormat): TrackPage = tracks(
        mapOf("album_id" to albumId, "offset" to offset.toString(), "limit" to limit.coerceIn(1, 200).toString()), audioFormat
    )

    private suspend fun tracks(filters: Map<String, String>, requestedFormat: JamendoAudioFormat): TrackPage = withContext(Dispatchers.IO) {
        val limit = filters["limit"]?.toIntOrNull() ?: 25
        val offset = filters["offset"]?.toIntOrNull() ?: 0
        val root = request("tracks", filters + mapOf(
            "type" to "single albumtrack",
            "audioformat" to requestedFormat.apiValue,
            "audiodlformat" to requestedFormat.apiValue,
            "imagesize" to "300",
            "include" to "licenses"
        ))
        val tracks = root.results().mapNotNull { item ->
            val jamendoId = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val allowed = item.optBoolean("audiodownload_allowed", false)
            val audioFormat = JamendoAudioFormat.fromApi(audioFormatFromUrl(item.optString("audio")) ?: requestedFormat.apiValue)
            val downloadFormat = JamendoAudioFormat.fromApi(audioFormatFromUrl(item.optString("audiodownload")) ?: requestedFormat.apiValue)
            val stream = fileUrl(jamendoId, audioFormat, "stream")
            val permittedDownload = if (allowed) fileUrl(jamendoId, downloadFormat, "download") else null
            val artwork = item.optString("album_image").takeIf(String::isNotBlank)
                ?: item.optString("image").takeIf(String::isNotBlank)
            Track(
                id = "jamendo:$jamendoId",
                title = item.optString("name").takeIf(String::isNotBlank) ?: "Untitled track",
                artist = item.optString("artist_name").takeIf(String::isNotBlank) ?: "Unknown artist",
                album = item.optString("album_name").takeIf(String::isNotBlank) ?: "Single",
                artwork = artwork,
                uri = stream,
                durationMs = item.optLong("duration") * 1000L,
                source = Source.JAMENDO,
                downloadUrl = permittedDownload,
                downloadAllowed = allowed,
                license = item.optString("license_ccurl").takeIf(String::isNotBlank),
                audioFormat = audioFormat.apiValue,
                jamendoId = jamendoId
            )
        }
        TrackPage(tracks, if (tracks.size >= limit) offset + limit else null)
    }

    private fun request(method: String, parameters: Map<String, String>): JSONObject {
        check(clientId.isNotBlank()) { "Jamendo online search is not configured. Add JAMENDO_CLIENT_ID to gradle.properties." }
        val query = (parameters + ("client_id" to clientId) + ("format" to "json"))
            .entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val connection = (URL("$BASE_URL/$method/?$query").openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ChansonsAndroid/1.2")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }
                throw IllegalStateException("Jamendo returned HTTP $code${detail?.takeIf(String::isNotBlank)?.let { ": $it" } ?: ""}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val headers = root.optJSONObject("headers")
            if (headers?.optString("status") != "success") {
                throw IllegalStateException(headers?.optString("error_message")?.takeIf(String::isNotBlank) ?: "Jamendo request failed")
            }
            return root
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.results(): List<JSONObject> {
        val array = optJSONArray("results") ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private fun fileUrl(trackId: String, format: JamendoAudioFormat, action: String): String {
        val query = mapOf("client_id" to clientId, "id" to trackId, "audioformat" to format.apiValue, "action" to action)
            .entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        return "$BASE_URL/tracks/file/?$query"
    }

    private fun audioFormatFromUrl(value: String): String? {
        if (value.isBlank()) return null
        val parsed = runCatching { URL(value) }.getOrNull() ?: return null
        val queryFormat = parsed.query?.split('&')?.firstOrNull { it.substringBefore('=') == "format" }?.substringAfter('=')
        val pathFormat = parsed.path.trimEnd('/').substringAfterLast('/').takeIf { format -> JamendoAudioFormat.entries.any { it.apiValue == format } }
        return queryFormat ?: pathFormat
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        const val BASE_URL = "https://api.jamendo.com/v3.0"
        val AUDIO_FORMATS = JamendoAudioFormat.entries.toList()
    }
}

enum class JamendoAudioFormat(val apiValue: String, val label: String, val extension: String, val mimeType: String) {
    MP3_96("mp31", "MP3 · 96 kbps", "mp3", "audio/mpeg"),
    MP3_VBR("mp32", "MP3 · VBR", "mp3", "audio/mpeg"),
    OGG("ogg", "OGG", "ogg", "audio/ogg"),
    FLAC("flac", "FLAC", "flac", "audio/flac");

    companion object {
        fun fromApi(value: String?): JamendoAudioFormat = entries.firstOrNull { it.apiValue == value } ?: MP3_VBR
    }
}
