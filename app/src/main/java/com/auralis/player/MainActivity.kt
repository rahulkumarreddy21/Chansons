@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.auralis.player

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.auralis.player.data.*
import com.auralis.player.online.CatalogAlbum
import com.auralis.player.online.CatalogArtist
import com.auralis.player.online.JamendoAudioFormat
import com.auralis.player.online.JamendoProvider
import com.auralis.player.playback.PlaybackService
import com.auralis.player.ui.AuralisTheme
import com.auralis.player.ui.PaletteChoices
import com.auralis.player.ui.AccentChoices
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction

private val Ink: Color @Composable get() = MaterialTheme.colorScheme.background
private val Mint: Color @Composable get() = MaterialTheme.colorScheme.primary
private val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val MainTabs = listOf("Home" to Icons.Default.Home, "Search" to Icons.Default.Search, "Library" to Icons.Default.LibraryMusic, "Playlists" to Icons.Default.QueueMusic)

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)

    @OptIn(UnstableApi::class)
    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, android.content.ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({ try { controller = future.get() } catch (_: Exception) { } }, mainExecutor)
        }
    }
    override fun onStop() { controllerFuture?.let(MediaController::releaseFuture); controllerFuture = null; controller = null; super.onStop() }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { AuralisRoot(controller) } }
}

@Composable private fun AuralisRoot(controller: MediaController?) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val app = context.applicationContext as AuralisApp
    val appearance by app.appearance.settings.collectAsState(initial = AppearanceSettings())
    val dao = remember { app.database.dao() }
    val library = remember { MediaStoreLibrary(context) }
    val provider = remember { JamendoProvider() }
    var selected by remember { mutableStateOf("Home") }
    var settingsPage by remember { mutableStateOf(false) }
    val tabHistory = remember { mutableStateListOf("Home") }
    var confirmExit by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf<List<Track>>(emptyList()) }
    var online by remember { mutableStateOf<List<Track>>(emptyList()) }
    var onlineArtists by remember { mutableStateOf<List<CatalogArtist>>(emptyList()) }
    var onlineAlbums by remember { mutableStateOf<List<CatalogAlbum>>(emptyList()) }
    var onlineNextOffset by remember { mutableStateOf<Int?>(null) }
    var catalogAlbum by remember { mutableStateOf<CatalogAlbum?>(null) }
    var catalogArtist by remember { mutableStateOf<CatalogArtist?>(null) }
    var catalogJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var catalogRequestVersion by remember { mutableIntStateOf(0) }
    var selectedAudioFormat by remember { mutableStateOf(JamendoAudioFormat.MP3_96) }
    var downloadProgress by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var query by remember { mutableStateOf("") }
    var recentSearches by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var nowPlaying by remember { mutableStateOf(false) }
    var hasEnteredNowPlaying by remember { mutableStateOf(false) }
    var pendingPlayback by remember { mutableStateOf<Pair<List<Track>, Int>?>(null) }
    var showBrandSplash by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("Nothing playing") }
    var artist by remember { mutableStateOf("Choose a song to begin") }
    var currentId by remember { mutableStateOf("") }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var favorites by remember { mutableStateOf<List<FavoriteEntity>>(emptyList()) }
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.trackId } }
    LaunchedEffect(appearance.streamQuality) { selectedAudioFormat = JamendoAudioFormat.fromApi(appearance.streamQuality) }
    var downloads by remember { mutableStateOf<List<DownloadEntity>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<PlaylistEntity>>(emptyList()) }
    var savedPlayback by remember { mutableStateOf<PlaybackStateEntity?>(null) }
    var scanMessage by remember { mutableStateOf("") }
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    suspend fun refreshLocalLibrary() {
        busy = true
        try {
            val tracks = library.scan()
            dao.replaceLocalLibrary(tracks.map(LibraryTrackEntity::from))
            local = tracks
            scanMessage = ""
        } catch (_: Exception) {
            scanMessage = "Could not read music on this device. Try scanning again."
        } finally {
            busy = false
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) uiScope.launch { refreshLocalLibrary() }
        else scanMessage = "Allow music access in Settings to scan your library."
    }
    fun requestOrRefreshLibrary() {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            uiScope.launch { refreshLocalLibrary() }
        } else {
            context.getSharedPreferences("library_access", Context.MODE_PRIVATE).edit().putBoolean("permission_requested", true).apply()
            permissionLauncher.launch(permission)
        }
    }
    // Show the saved library immediately, then silently refresh its metadata when access exists.
    // Ask for Android's music permission automatically once, instead of making users start each scan.
    LaunchedEffect(Unit) {
        local = dao.localLibrary().map(LibraryTrackEntity::asTrack)
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            refreshLocalLibrary()
        } else {
            val accessPrefs = context.getSharedPreferences("library_access", Context.MODE_PRIVATE)
            if (!accessPrefs.getBoolean("permission_requested", false)) {
                accessPrefs.edit().putBoolean("permission_requested", true).apply()
                permissionLauncher.launch(permission)
            }
        }
    }
    LaunchedEffect(Unit) {
        dao.favorites().collect { favorites = it }
    }
    LaunchedEffect(Unit) { savedPlayback = dao.playbackState() }
    LaunchedEffect(Unit) { dao.downloads().collect { downloads = it } }
    LaunchedEffect(Unit) { dao.playlists().collect { playlists = it } }
    LaunchedEffect(Unit) { delay(480); showBrandSplash = false }
    LaunchedEffect(downloads) {
        while (downloads.any { it.status == "queued" }) {
            val queued = downloads.filter { it.status == "queued" }
            val snapshot = withContext(Dispatchers.IO) {
                val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                queued.associate { item ->
                    val cursor = manager.query(DownloadManager.Query().setFilterById(item.downloadId))
                    var progress: Int? = null
                    var failed = false
                    cursor?.use {
                        if (it.moveToFirst()) {
                            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                            val soFar = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                            if (status == DownloadManager.STATUS_FAILED) failed = true
                            if (total > 0) progress = ((soFar * 100) / total).toInt().coerceIn(0, 100)
                        } else failed = true
                    }
                    item.trackId to Triple(item, progress, failed)
                }
            }
            downloadProgress = snapshot.mapNotNull { (trackId, values) -> values.second?.let { trackId to it } }.toMap()
            snapshot.values.filter { it.third }.forEach { (item) -> dao.saveDownload(item.copy(status = "failed")) }
            delay(700)
        }
        downloadProgress = emptyMap()
    }
    DisposableEffect(controller) {
        val c = controller
        if (c == null) return@DisposableEffect onDispose { }
        fun update() { isPlaying = c.isPlaying; c.currentMediaItem?.let { item -> title = item.mediaMetadata.title?.toString() ?: "Unknown track"; artist = item.mediaMetadata.artist?.toString() ?: "Unknown artist"; currentId = item.mediaId } }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { update() }
            override fun onPlayerError(error: PlaybackException) { playbackError = error.message ?: "Playback failed. Check your connection and try again." }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { playbackError = null }
        }
        c.addListener(listener); update()
        onDispose { c.removeListener(listener) }
    }
    LaunchedEffect(controller, pendingPlayback) {
        val activeController = controller ?: return@LaunchedEffect
        val pending = pendingPlayback ?: return@LaunchedEffect
        playTracks(activeController, pending.first, pending.second)
        pendingPlayback = null
    }
    fun navigate(tab: String) {
        if (selected != tab) {
            tabHistory.add(tab)
            if (tabHistory.size > 32) tabHistory.removeAt(0)
            selected = tab
        }
    }
    fun setSearchQuery(value: String) {
        if (query == value) return
        query = value
        catalogRequestVersion++
        catalogJob?.cancel()
        busy = false; error = null
        online = emptyList(); onlineArtists = emptyList(); onlineAlbums = emptyList(); onlineNextOffset = null
        catalogAlbum = null; catalogArtist = null
    }
    BackHandler {
        when {
            nowPlaying -> nowPlaying = false
            settingsPage -> settingsPage = false
            tabHistory.size > 1 -> { tabHistory.removeAt(tabHistory.lastIndex); selected = tabHistory.last() }
            else -> confirmExit = true
        }
    }
    fun playAndOpenNowPlaying(tracks: List<Track>, index: Int) {
        val safeIndex = index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        val selectedTrack = tracks.getOrNull(safeIndex) ?: return
        settingsPage = false
        if (!hasEnteredNowPlaying) {
            nowPlaying = true
            hasEnteredNowPlaying = true
        }
        title = selectedTrack.title
        artist = selectedTrack.artist
        pendingPlayback = tracks to safeIndex
        controller?.let { activeController ->
            playTracks(activeController, tracks, safeIndex)
            pendingPlayback = null
        }
    }
    AuralisTheme(appearance) {
        val colors = MaterialTheme.colorScheme
        val compactWidth = LocalConfiguration.current.screenWidthDp < 360
        val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        val headerLogoSize = if (compactWidth) 42.dp else 52.dp
        val darkAppearance = appearance.mode != "light" && (appearance.mode != "system" || androidx.compose.foundation.isSystemInDarkTheme())
        SideEffect {
            (context as? Activity)?.window?.let { window ->
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkAppearance
                    isAppearanceLightNavigationBars = !darkAppearance
                }
            }
        }
        val bg = Brush.verticalGradient(listOf(colors.primary.copy(alpha = .16f), colors.background, colors.background))
        Box(Modifier.fillMaxSize().background(bg)) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                    .then(if (selected == "Search" && imeVisible) Modifier.imePadding() else Modifier)
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(18.dp))
                val headerShape = RoundedCornerShape(24.dp)
                Box(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.matchParentSize().padding(horizontal = 10.dp, vertical = 3.dp)
                            .blur(12.dp)
                            .background(Brush.horizontalGradient(listOf(Mint.copy(alpha = .18f), Color.Transparent, colors.secondary.copy(alpha = .16f))), headerShape)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp)
                            .clip(headerShape)
                            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface.copy(alpha = .97f), MaterialTheme.colorScheme.surface.copy(alpha = .94f))))
                            .border(1.dp, Brush.horizontalGradient(listOf(Mint.copy(alpha = .38f), MaterialTheme.colorScheme.outline.copy(alpha = .24f), colors.secondary.copy(alpha = .36f))), headerShape)
                            .padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.chansons_logo),
                            contentDescription = "Chansons logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(headerLogoSize)
                        )
                        Spacer(Modifier.width(if (compactWidth) 8.dp else 12.dp))
                        Text("Chansons", Modifier.weight(1f), color = Mint, fontSize = if (compactWidth) 16.sp else 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .7.sp, maxLines = 1)
                        IconButton(onClick = { settingsPage = false; nowPlaying = !nowPlaying; if (nowPlaying) hasEnteredNowPlaying = true }) { Icon(Icons.Default.Album, "Now playing", tint = Mint) }
                        IconButton(onClick = { settingsPage = !settingsPage; nowPlaying = false }) { Icon(Icons.Default.Settings, "Settings", tint = Muted) }
                    }
                }
                AnimatedContent(
                    targetState = when { settingsPage -> "Settings"; nowPlaying -> "Now Playing"; else -> selected },
                    modifier = Modifier.weight(1f).clipToBounds(),
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "main-screen"
                ) { screen ->
                    when (screen) {
                        "Now Playing" -> NowPlaying(controller, title, artist, isPlaying, currentId, playbackError, currentId in favoriteIds, onFavorite = {
                            val item = controller?.currentMediaItem
                            if (item != null) (context as? ComponentActivity)?.lifecycleScope?.launch {
                                val track = Track(item.mediaId, item.mediaMetadata.title?.toString() ?: title, item.mediaMetadata.artist?.toString() ?: artist, item.mediaMetadata.albumTitle?.toString().orEmpty(), item.mediaMetadata.artworkUri?.toString(), item.localConfiguration?.uri?.toString().orEmpty())
                                setFavorite(dao, track, item.mediaId in favoriteIds)
                            }
                        }, onDownload = {
                            val item = controller?.currentMediaItem
                            val extra = item?.mediaMetadata?.extras
                            if (item != null && extra?.getBoolean("download_allowed", false) == true) {
                                val track = Track(item.mediaId, item.mediaMetadata.title?.toString() ?: title, item.mediaMetadata.artist?.toString() ?: artist, item.mediaMetadata.albumTitle?.toString().orEmpty(), item.mediaMetadata.artworkUri?.toString(), item.localConfiguration?.uri?.toString().orEmpty(), source = Source.JAMENDO, downloadUrl = extra.getString("download_url"), downloadAllowed = true, license = extra.getString("license"), audioFormat = extra.getString("audio_format"), jamendoId = extra.getString("jamendo_id"))
                                uiScope.launch { Toast.makeText(context, enqueueDownload(context, dao, track), Toast.LENGTH_SHORT).show() }
                            }
                        }, onBack = { nowPlaying = false })
                        "Settings" -> SettingsContent(
                            appearance = appearance,
                            trackCount = local.size,
                            downloadCount = downloads.size,
                            onMode = { value -> (context as? ComponentActivity)?.lifecycleScope?.launch { app.appearance.setMode(value) } },
                            onPalette = { value -> (context as? ComponentActivity)?.lifecycleScope?.launch { app.appearance.setPalette(value) } },
                            onAccent = { value -> (context as? ComponentActivity)?.lifecycleScope?.launch { app.appearance.setAccent(value) } },
                            onScan = ::requestOrRefreshLibrary
                        )
                        "Home" -> HomeContent(local, favorites, playlists, savedPlayback, busy, scanMessage, onResume = {
                            if (controller != null && savedPlayback != null) { resumePlayback(controller!!, savedPlayback!!); nowPlaying = true }
                        }, onScan = ::requestOrRefreshLibrary, onPlay = ::playAndOpenNowPlaying, onTab = { navigate(it) }, recent = title)
                        "Search" -> SearchContent(query, { setSearchQuery(it) }, online, onlineArtists, onlineAlbums, local, busy, error, recentSearches, catalogAlbum?.name ?: catalogArtist?.name, onlineNextOffset != null, downloadProgress, selectedAudioFormat, { format ->
                            selectedAudioFormat = format
                            uiScope.launch { app.appearance.setStreamQuality(format.apiValue) }
                        }, onSearch = { q, format ->
                            selectedAudioFormat = format
                            catalogJob?.cancel()
                            catalogRequestVersion++
                            val requestVersion = catalogRequestVersion
                            catalogAlbum = null; catalogArtist = null
                            recentSearches = (listOf(q) + recentSearches.filterNot { it.equals(q, true) }).take(6)
                            online = emptyList(); onlineArtists = emptyList(); onlineAlbums = emptyList(); onlineNextOffset = null
                            busy = true; error = null
                            catalogJob = (context as? ComponentActivity)?.lifecycleScope?.launch {
                                try {
                                    val (page, artists, albums) = coroutineScope {
                                        val tracksRequest = async { provider.search(q, 0, audioFormat = format) }
                                        val artistsRequest = async { provider.searchArtists(q) }
                                        val albumsRequest = async { provider.searchAlbums(q) }
                                        Triple(tracksRequest.await(), artistsRequest.await(), albumsRequest.await())
                                    }
                                    online = page.tracks; onlineNextOffset = page.nextOffset; onlineArtists = artists; onlineAlbums = albums
                                } catch (e: Exception) { if (e !is kotlinx.coroutines.CancellationException) error = e.message ?: "Jamendo search failed" }
                                finally { if (catalogRequestVersion == requestVersion) busy = false }
                            }
                        }, onLoadMore = {
                            val offset = onlineNextOffset ?: return@SearchContent
                            catalogJob?.cancel()
                            catalogRequestVersion++
                            val requestVersion = catalogRequestVersion
                            busy = true
                            catalogJob = (context as? ComponentActivity)?.lifecycleScope?.launch {
                                try {
                                    val page = when {
                                        catalogAlbum != null -> provider.tracksForAlbum(catalogAlbum!!.id, offset, audioFormat = selectedAudioFormat)
                                        catalogArtist != null -> provider.tracksForArtist(catalogArtist!!.id, offset, audioFormat = selectedAudioFormat)
                                        else -> provider.search(query, offset, audioFormat = selectedAudioFormat)
                                    }
                                    online = online + page.tracks; onlineNextOffset = page.nextOffset
                                } catch (e: Exception) { if (e !is kotlinx.coroutines.CancellationException) error = e.message ?: "Could not load more tracks" }
                                finally { if (catalogRequestVersion == requestVersion) busy = false }
                            }
                        }, onOpenAlbum = { album ->
                            catalogJob?.cancel()
                            catalogRequestVersion++
                            val requestVersion = catalogRequestVersion
                            catalogAlbum = album; catalogArtist = null; busy = true; online = emptyList(); error = null
                            catalogJob = (context as? ComponentActivity)?.lifecycleScope?.launch {
                                try { val page = provider.tracksForAlbum(album.id, audioFormat = selectedAudioFormat); online = page.tracks; onlineNextOffset = page.nextOffset }
                                catch (e: Exception) { error = e.message ?: "Could not load album" }
                                finally { if (catalogRequestVersion == requestVersion) busy = false }
                            }
                        }, onOpenArtist = { artist ->
                            catalogJob?.cancel()
                            catalogRequestVersion++
                            val requestVersion = catalogRequestVersion
                            catalogArtist = artist; catalogAlbum = null; busy = true; online = emptyList(); error = null
                            catalogJob = (context as? ComponentActivity)?.lifecycleScope?.launch {
                                try { val page = provider.tracksForArtist(artist.id, audioFormat = selectedAudioFormat); online = page.tracks; onlineNextOffset = page.nextOffset }
                                catch (e: Exception) { error = e.message ?: "Could not load artist" }
                                finally { if (catalogRequestVersion == requestVersion) busy = false }
                            }
                        }, onRecentSearch = { q -> setSearchQuery(q) }, onClearQuery = { setSearchQuery("") }, onPlayOnline = { playAndOpenNowPlaying(online, it) }, onPlayLocal = { playAndOpenNowPlaying(local, it) }, onDownload = { track -> uiScope.launch { Toast.makeText(context, enqueueDownload(context, dao, track), Toast.LENGTH_SHORT).show() } }, hasClientId = BuildConfig.JAMENDO_CLIENT_ID.isNotBlank())
                "Library", "Playlists" -> LibraryContent(local, favorites, downloads, playlists, dao, controller, downloadProgress, initialSection = if (screen == "Playlists") "Playlists" else "Songs", onPlay = ::playAndOpenNowPlaying, onCancelDownload = { item -> uiScope.launch { cancelDownload(context, dao, item) } }, onRefresh = ::requestOrRefreshLibrary)
                    }
                }
                if (controller?.currentMediaItem != null && !nowPlaying) MiniPlayer(controller, title, artist, isPlaying, { controller?.let { if (it.isPlaying) it.pause() else it.play() } }, { controller?.seekToPreviousMediaItem() }, { controller?.seekToNextMediaItem() }, { settingsPage = false; nowPlaying = true; hasEnteredNowPlaying = true })
                if (!(selected == "Search" && imeVisible)) Navigation(selected, { settingsPage = false; nowPlaying = false; navigate(it) })
                Spacer(Modifier.height(8.dp))
            }
            if (confirmExit) AlertDialog(
                onDismissRequest = { confirmExit = false },
                title = { Text("Exit Chansons?") },
                text = { Text("Playback can keep going in the background.") },
                confirmButton = { TextButton(onClick = { confirmExit = false; (context as? Activity)?.finish() }) { Text("Exit") } },
                dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Stay") } }
            )
            AnimatedVisibility(
                visible = showBrandSplash,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(260))
            ) { ChansonsSplash() }
        }
    }
}

@Composable private fun ChansonsSplash() {
    Column(
        Modifier.fillMaxSize().background(Color.Black),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.chansons_logo),
            contentDescription = "Chansons neon waveform logo",
            modifier = Modifier.size(244.dp),
            contentScale = ContentScale.Fit
        )
        Spacer(Modifier.height(16.dp))
        Text("Chansons", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
    }
}

private fun mediaItemForTrack(t: Track): MediaItem {
    val extras = Bundle().apply { putBoolean("download_allowed", t.downloadAllowed); putString("download_url", t.downloadUrl); putString("license", t.license); putString("audio_format", t.audioFormat); putString("jamendo_id", t.jamendoId) }
    return MediaItem.Builder().setMediaId(t.id).setUri(t.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album).setArtworkUri(t.artwork?.let(Uri::parse)).setExtras(extras).build()).build()
}

private fun playTracks(controller: MediaController?, tracks: List<Track>, index: Int) {
    val c = controller ?: return
    val items = tracks.map(::mediaItemForTrack)
    c.setMediaItems(items, index.coerceIn(0, (items.size - 1).coerceAtLeast(0)), 0L); c.prepare(); c.play()
}

private fun resumePlayback(controller: MediaController, saved: PlaybackStateEntity) {
    val restored = mutableListOf<MediaItem>()
    try {
        val array = JSONArray(saved.queueJson)
        for (i in 0 until array.length()) {
            val value = array.getJSONObject(i)
            val uri = value.optString("uri").takeIf(String::isNotBlank) ?: continue
            restored += MediaItem.Builder().setMediaId(value.optString("id")).setUri(uri).setMediaMetadata(MediaMetadata.Builder().setTitle(value.optString("title")).setArtist(value.optString("artist")).setAlbumTitle(value.optString("album")).setArtworkUri(value.optString("artwork").takeIf(String::isNotBlank)?.let(Uri::parse)).build()).build()
        }
    } catch (_: Exception) { }
    if (restored.isEmpty() && !saved.trackUri.isNullOrBlank()) restored += MediaItem.Builder().setMediaId(saved.trackId.orEmpty()).setUri(saved.trackUri!!).setMediaMetadata(MediaMetadata.Builder().setTitle(saved.title).setArtist(saved.artist).setArtworkUri(saved.artwork?.let(Uri::parse)).build()).build()
    if (restored.isEmpty()) return
    val index = restored.indexOfFirst { it.mediaId == saved.trackId }.takeIf { it >= 0 } ?: 0
    controller.setMediaItems(restored, index, saved.positionMs.coerceAtLeast(0))
    controller.shuffleModeEnabled = saved.shuffle
    controller.repeatMode = saved.repeatMode.coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
    controller.prepare() // Restores the position and queue without starting playback unexpectedly.
}

private suspend fun setFavorite(dao: PlayerDao, t: Track, was: Boolean) {
    if (was) dao.removeFavorite(t.id) else dao.addFavorite(FavoriteEntity(t.id, t.title, t.artist, t.uri, t.artwork))
}

@Composable private fun HomeContent(local: List<Track>, favorites: List<FavoriteEntity>, playlists: List<PlaylistEntity>, saved: PlaybackStateEntity?, busy: Boolean, message: String, onResume: () -> Unit, onScan: () -> Unit, onPlay: (List<Track>, Int) -> Unit, onTab: (String) -> Unit, recent: String) {
    val recentlyAdded = remember(local) { local.sortedByDescending { it.addedAt }.take(12) }
    val favoriteTracks = remember(favorites) { favorites.map { Track(it.trackId, it.title, it.artist, "", it.artwork, it.uri) } }
    val albumGroups = remember(local) { local.filter { it.album.isNotBlank() }.groupBy { it.album }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    val artistGroups = remember(local) { local.filter { it.artist.isNotBlank() }.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    val albums = remember(albumGroups) { albumGroups.values.map { it.first() }.take(12) }
    val artists = remember(artistGroups) { artistGroups.values.map { it.first() }.take(12) }
    val lastTrack = remember(saved) { saved?.trackUri?.let { Track(saved.trackId ?: "recent", saved.title ?: recent, saved.artist.orEmpty(), "", saved.artwork, it) } }
    // Keep this inset outside the scrolling content so it remains between the
    // fixed glass header and the list even after the list has been scrolled.
    LazyColumn(Modifier.fillMaxSize().padding(top = 12.dp), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { Text("Home", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground) }
        if (saved?.trackUri != null) item {
            GlassCard { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.GraphicEq, null, tint = Mint, modifier = Modifier.size(30.dp)); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text("Continue listening", color = Muted, fontSize = 12.sp); Text(saved.title ?: recent, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(saved.artist.orEmpty(), color = Muted, fontSize = 12.sp) }; FilledTonalButton(onClick = onResume, shape = RoundedCornerShape(18.dp)) { Icon(Icons.Default.PlayArrow, null); Text("Resume") } } }
        }
        if (lastTrack != null) item { TrackCarousel("Recently played", "Play", listOf(lastTrack), onTab = { onTab("Library") }, onPlay = { tracks, index -> onPlay(tracks, index) }) }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Mint) }
        if (message.isNotBlank()) item { Text(message, color = MaterialTheme.colorScheme.error) }
        if (local.isEmpty()) item { GlassCard { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(if (busy) "Checking your library…" else "No music found yet", fontSize = 19.sp, fontWeight = FontWeight.SemiBold); Text(if (message.isNotBlank()) "Allow music access to find songs on this device." else "Your saved library will appear here automatically.", color = Muted) }; if (!busy) FilledTonalButton(onClick = onScan) { Text(if (message.isNotBlank()) "Allow access" else "Refresh") } } } }
        if (favoriteTracks.isNotEmpty()) item { TrackCarousel("Made for you", "Favorites", favoriteTracks.take(12), onTab = { onTab("Library") }, onPlay = onPlay) }
        if (recentlyAdded.isNotEmpty()) item { TrackCarousel("Recently added", "See all", recentlyAdded, onTab = { onTab("Library") }, onPlay = onPlay) }
        if (albums.isNotEmpty()) item { TrackCarousel("Albums", "Browse", albums, onTab = { onTab("Library") }, onPlay = { _, index -> albumGroups[albums[index].album]?.let { onPlay(it, 0) } }) }
        if (artists.isNotEmpty()) item { TrackCarousel("Artists", "Browse", artists, onTab = { onTab("Library") }, onPlay = { _, index -> artistGroups[artists[index].artist]?.let { onPlay(it, 0) } }) }
        if (playlists.isNotEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { SectionHeading("Your playlists", "See all") { onTab("Playlists") }; LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(playlists, key = { it.id }) { playlist -> GlassCard { Column(Modifier.width(175.dp)) { Icon(Icons.Default.QueueMusic, null, tint = Mint, modifier = Modifier.size(28.dp)); Spacer(Modifier.height(12.dp)); Text(playlist.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("Playlist", color = Muted, fontSize = 12.sp) } } } } } }
        item { OutlinedButton(onClick = { onTab("Library") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) { Icon(Icons.Default.LibraryMusic, null); Spacer(Modifier.width(8.dp)); Text("Open your library") } }
    }
}

@Composable private fun TrackCarousel(title: String, action: String, tracks: List<Track>, onTab: () -> Unit, onPlay: (List<Track>, Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading(title, action, onTab)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { itemsIndexed(tracks, key = { _, track -> track.id }) { index, track -> TrackCard(track, onClick = { onPlay(tracks, index) }) } }
    }
}

@Composable private fun SectionHeading(title: String, action: String, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold); TextButton(onClick = onAction) { Text(action, color = Mint); Icon(Icons.Default.ChevronRight, null, tint = Mint) } }
}

@Composable private fun TrackCard(track: Track, onClick: () -> Unit) {
    Column(Modifier.width(148.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(148.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
            AsyncImage(model = track.artwork?.let(Uri::parse), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)))
            if (track.artwork == null) Icon(Icons.Default.Album, null, tint = Mint, modifier = Modifier.size(44.dp))
        }
        Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable private fun SearchContent(query: String, onQuery: (String) -> Unit, online: List<Track>, artists: List<CatalogArtist>, albums: List<CatalogAlbum>, local: List<Track>, busy: Boolean, error: String?, recents: List<String>, catalogTitle: String?, hasMore: Boolean, downloadProgress: Map<String, Int>, selectedAudioFormat: JamendoAudioFormat, onSelectAudioFormat: (JamendoAudioFormat) -> Unit, onSearch: (String, JamendoAudioFormat) -> Unit, onLoadMore: () -> Unit, onOpenAlbum: (CatalogAlbum) -> Unit, onOpenArtist: (CatalogArtist) -> Unit, onRecentSearch: (String) -> Unit, onClearQuery: () -> Unit, onPlayOnline: (Int) -> Unit, onPlayLocal: (Int) -> Unit, onDownload: (Track) -> Unit, hasClientId: Boolean) {
    val filtered = remember(local, query) { local.filter { it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true) } }
    val keyboardController = LocalSoftwareKeyboardController.current
    var debouncePending by remember { mutableStateOf(false) }
    var lastDispatchedSearchKey by remember { mutableStateOf("") }
    fun dispatchSearch(term: String, format: JamendoAudioFormat) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        lastDispatchedSearchKey = "${format.apiValue}:$normalized"
        onSearch(normalized, format)
    }
    LaunchedEffect(query, selectedAudioFormat) {
        val searchTerm = query.trim()
        if (searchTerm.isBlank()) { debouncePending = false; lastDispatchedSearchKey = ""; return@LaunchedEffect }
        val key = "${selectedAudioFormat.apiValue}:$searchTerm"
        debouncePending = true
        delay(420)
        debouncePending = false
        if (lastDispatchedSearchKey != key) dispatchSearch(searchTerm, selectedAudioFormat)
    }
    Column(Modifier.fillMaxSize().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val searchShape = RoundedCornerShape(20.dp)
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().clip(searchShape).background(MaterialTheme.colorScheme.surface.copy(alpha = .76f)).border(1.dp, Mint.copy(alpha = .24f), searchShape), placeholder = { Text("Songs, artists, albums") }, singleLine = true, shape = searchShape, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { dispatchSearch(query, selectedAudioFormat); keyboardController?.hide() }), colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedContainerColor = Color.Transparent), leadingIcon = { Icon(Icons.Default.Search, null, tint = Mint) }, trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (query.isNotEmpty()) IconButton(onClick = onClearQuery) { Icon(Icons.Default.Close, "Clear search", tint = Muted) }
                IconButton(onClick = { dispatchSearch(query, selectedAudioFormat); keyboardController?.hide() }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Search", tint = Mint) }
            }
        })
        Text(if (hasClientId) "Search local and Jamendo music" else "Online search requires a Jamendo client ID", color = Muted, fontSize = 13.sp)
        if (busy || debouncePending) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Mint)
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (query.isBlank() && recents.isNotEmpty()) {
                item { Text("Recent searches", fontWeight = FontWeight.SemiBold, fontSize = 18.sp) }
                items(recents, key = { it }) { term -> AssistChip(onClick = { onRecentSearch(term) }, label = { Text(term) }, leadingIcon = { Icon(Icons.Default.History, null) }) }
            }
            if (query.isBlank() && recents.isEmpty()) item { EmptyState(Icons.Default.Search, "Search your music", "Find local tracks or explore Jamendo’s catalog.") }
            if (query.isNotBlank()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("STREAM QUALITY", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(JamendoProvider.AUDIO_FORMATS) { format -> FilterChip(selectedAudioFormat == format, onClick = { onSelectAudioFormat(format) }, label = { Text(format.label, fontSize = 11.sp) }) }
                        }
                    }
                }
                if (catalogTitle != null) item { TextButton(onClick = { onSearch(query, selectedAudioFormat) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null); Text("Search results") } }
                if (catalogTitle == null && artists.isNotEmpty()) {
                    item { Text("ARTISTS", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(artists, key = { it.id }) { artist ->
                                Column(Modifier.width(112.dp).clickable { onOpenArtist(artist) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AsyncImage(model = artist.artwork?.let(Uri::parse), contentDescription = artist.name, contentScale = ContentScale.Crop, modifier = Modifier.size(90.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                                    Text(artist.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if (catalogTitle == null && albums.isNotEmpty()) {
                    item { Text("ALBUMS", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                    items(albums, key = { it.id }) { album ->
                        Row(Modifier.fillMaxWidth().clickable { onOpenAlbum(album) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = album.artwork?.let(Uri::parse), contentDescription = album.name, contentScale = ContentScale.Crop, modifier = Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(album.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${album.artist}${album.releaseDate?.let { " · $it" } ?: ""}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Muted)
                        }
                    }
                }
                if (online.isNotEmpty()) item { Text((catalogTitle?.let { "JAMENDO · $it" } ?: "SONGS · JAMENDO"), color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                itemsIndexed(online, key = { _, track -> track.id }) { i, track ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            TrackRow(track, onClick = { onPlayOnline(i) })
                            Text("${formatTime(track.durationMs)} · ${JamendoAudioFormat.fromApi(track.audioFormat).label} · ${if (track.downloadAllowed) "Download permitted" else "Stream only"}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 60.dp, top = 0.dp))
                            downloadProgress[track.id]?.let { Text("Downloading · $it%", color = Mint, fontSize = 11.sp, modifier = Modifier.padding(start = 60.dp)) }
                        }
                        if (track.downloadAllowed && !track.downloadUrl.isNullOrBlank()) IconButton(onClick = { onDownload(track) }) { Icon(Icons.Default.Download, "Download permitted track", tint = Mint) }
                    }
                }
                if (hasMore) item { OutlinedButton(onClick = onLoadMore, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Loading…" else "Load more") } }
                if (filtered.isNotEmpty()) item { Text("ON THIS DEVICE", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                itemsIndexed(filtered, key = { _, track -> track.id }) { i, track -> TrackRow(track) { onPlayLocal(local.indexOfFirst { it.id == track.id }.coerceAtLeast(0)) } }
                if (!busy && !debouncePending && online.isEmpty() && filtered.isEmpty() && artists.isEmpty() && albums.isEmpty()) item { EmptyState(Icons.Default.MusicOff, "No matches", "Try another title, artist, or album.") }
            }
        }
    }
}

@Composable private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = Mint, modifier = Modifier.size(36.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = Muted, fontSize = 13.sp)
    }
}

@Composable private fun SettingsContent(appearance: AppearanceSettings, trackCount: Int, downloadCount: Int, onMode: (String) -> Unit, onPalette: (String) -> Unit, onAccent: (String) -> Unit, onScan: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
        item {
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Palette, null, tint = Mint); Text("  Appearance", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
                    Text("Theme mode", color = Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to "System", "dark" to "Dark", "light" to "Light").forEach { (key, label) -> FilterChip(appearance.mode == key, onClick = { onMode(key) }, label = { Text(label) }, leadingIcon = { Icon(when (key) { "system" -> Icons.Default.BrightnessAuto; "light" -> Icons.Default.LightMode; else -> Icons.Default.DarkMode }, null, modifier = Modifier.size(17.dp)) }) }
                    }
                    Text("Color theme", color = Muted)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(PaletteChoices, key = { it.id }) { palette ->
                            Column(Modifier.width(142.dp).clip(RoundedCornerShape(18.dp)).background(if (appearance.palette == palette.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant).clickable { onPalette(palette.id) }.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(12.dp)).background(palette.darkBackground)) {
                                    Box(Modifier.align(Alignment.CenterStart).padding(start = 12.dp).size(34.dp).clip(RoundedCornerShape(10.dp)).background(palette.darkSurface))
                                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(18.dp).clip(RoundedCornerShape(9.dp)).background(palette.accent))
                                }
                                Text(palette.label, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text("Accent color", color = Muted)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(AccentChoices, key = { it.id }) { choice ->
                            val swatch = if (choice.id == "palette") PaletteChoices.firstOrNull { it.id == appearance.palette }?.accent ?: Mint else choice.color
                            FilterChip(appearance.accent == choice.id, onClick = { onAccent(choice.id) }, label = { Text(choice.label) }, leadingIcon = { Box(Modifier.size(14.dp).clip(RoundedCornerShape(7.dp)).background(swatch)) })
                        }
                    }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Live preview", fontWeight = FontWeight.SemiBold); Text("Your controls follow this appearance.", color = Muted, fontSize = 12.sp) }
                        Box(Modifier.size(width = 52.dp, height = 38.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) { Text("Aa", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        item {
            SettingsGroup(Icons.Default.GraphicEq, "Audio & playback") {
                Text("Audio focus is managed by Android. Playback pauses when audio becomes noisy, such as unplugging wired headphones.", color = Muted)
                Text("Bluetooth and lock-screen controls use the active MediaSession.", color = Muted)
            }
        }
        item {
            SettingsGroup(Icons.Default.LibraryMusic, "Music library") {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("$trackCount songs scanned", Modifier.weight(1f), color = Muted); TextButton(onClick = onScan) { Icon(Icons.Default.Refresh, null); Text("Rescan") } }
            }
        }
        item {
            SettingsGroup(Icons.Default.Download, "Downloads & storage") {
                Text("$downloadCount download records", color = Muted)
                Text("Only tracks explicitly marked downloadable by the provider can be saved. Android manages the destination files.", color = Muted)
            }
        }
        item {
            SettingsGroup(Icons.Default.Info, "About Chansons") {
                Text("Chansons · version 1.2.0", color = Muted)
                Text("Local-first playback with optional Jamendo discovery.", color = Muted)
            }
        }
    }
}

@Composable private fun SettingsGroup(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    GlassCard { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = Mint); Text("  $title", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }; content() } }
}

@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable private fun LibraryContent(local: List<Track>, favorites: List<FavoriteEntity>, downloads: List<DownloadEntity>, playlists: List<PlaylistEntity>, dao: PlayerDao, controller: MediaController?, downloadProgress: Map<String, Int>, initialSection: String = "Songs", onPlay: (List<Track>, Int) -> Unit, onCancelDownload: (DownloadEntity) -> Unit, onRefresh: () -> Unit) {
    if (initialSection == "Playlists") {
        PlaylistsContent(playlists, local, dao, onPlay)
        return
    }
    var section by remember(initialSection) { mutableStateOf(initialSection) }
    var playlistName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var libraryQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("Title") }
    var sortMenu by remember { mutableStateOf(false) }
    var activePlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var activeSongs by remember { mutableStateOf<List<PlaylistTrackEntity>>(emptyList()) }
    var renamedPlaylist by remember { mutableStateOf("") }
    var selectedTrack by remember { mutableStateOf<Track?>(null) }
    var selectedQueue by remember { mutableStateOf<List<Track>>(emptyList()) }
    var menuMode by remember { mutableStateOf("actions") }
    var detailsTrack by remember { mutableStateOf<Track?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visibleLocal = remember(local, libraryQuery, sortBy) {
        val filtered = local.filter { libraryQuery.isBlank() || it.title.contains(libraryQuery, true) || it.artist.contains(libraryQuery, true) || it.album.contains(libraryQuery, true) || it.folder.orEmpty().contains(libraryQuery, true) }
        when (sortBy) { "Artist" -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist }); "Recently added" -> filtered.sortedByDescending { it.addedAt }; else -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }) }
    }
    val favoriteTracks = remember(favorites) { favorites.map { Track(it.trackId, it.title, it.artist, "", it.artwork, it.uri) } }
    val completedDownloads = remember(downloads) { downloads.filter { it.status == "complete" && it.uri.isNotBlank() }.map { Track(it.trackId, it.title, it.artist, "", it.artwork, it.uri, source = Source.DOWNLOAD) } }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun openTrackMenu(track: Track, queue: List<Track>) {
        selectedTrack = track
        selectedQueue = queue
        menuMode = "actions"
    }
    val albumGroups = remember(visibleLocal) { visibleLocal.groupBy { it.album.ifBlank { "Unknown album" } }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    val artistGroups = remember(visibleLocal) { visibleLocal.groupBy { it.artist.ifBlank { "Unknown artist" } }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    val folderGroups = remember(visibleLocal) { visibleLocal.groupBy { it.folder ?: "Music" }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    BackHandler(enabled = section != initialSection) { section = initialSection }
    Column(Modifier.fillMaxSize()) {
        val librarySearchShape = RoundedCornerShape(18.dp)
        if (initialSection == "Songs") LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 6.dp, bottom = 10.dp)) { items(listOf("Songs", "Albums", "Artists", "Folders", "Playlists", "Favorites", "Downloads", "Statistics"), key = { it }) { label -> FilterChip(section == label, onClick = { section = label }, label = { Text(label) }, leadingIcon = { Icon(sectionIcon(label), null, modifier = Modifier.size(18.dp)) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = Mint)) } }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(libraryQuery, { libraryQuery = it }, Modifier.weight(1f).clip(librarySearchShape).background(MaterialTheme.colorScheme.surface.copy(alpha = .76f)).border(1.dp, Mint.copy(alpha = .22f), librarySearchShape), placeholder = { Text("Filter your library") }, singleLine = true, shape = librarySearchShape, colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedContainerColor = Color.Transparent), leadingIcon = { Icon(Icons.Default.Search, null, tint = Mint) }, trailingIcon = { if (libraryQuery.isNotEmpty()) IconButton(onClick = { libraryQuery = "" }) { Icon(Icons.Default.Close, "Clear filter", tint = Muted) } })
            Box {
                IconButton(onClick = { sortMenu = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Sort, "Sort by", tint = Mint) }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) { listOf("Title", "Artist", "Recently added").forEach { option -> DropdownMenuItem(text = { Text(option) }, leadingIcon = { if (sortBy == option) Icon(Icons.Default.Check, null) }, onClick = { sortBy = option; sortMenu = false }) } }
            }
        }
        if (section == "Playlists") Row(verticalAlignment = Alignment.CenterVertically) { Text("Your playlists", Modifier.weight(1f), fontSize = 18.sp); TextButton(onClick = { creating = true }) { Text("New +", color = Mint) } }
        if (creating) AlertDialog(onDismissRequest = { creating = false }, title = { Text("New playlist") }, text = { OutlinedTextField(playlistName, { playlistName = it }, label = { Text("Name") }) }, confirmButton = { TextButton(onClick = { if (playlistName.isNotBlank()) (context as? ComponentActivity)?.lifecycleScope?.launch { dao.createPlaylist(PlaylistEntity(name = playlistName.trim())); playlistName = ""; creating = false } }) { Text("Create") } })
        activePlaylist?.let { playlist ->
            AlertDialog(onDismissRequest = { activePlaylist = null }, title = { Text(playlist.name) }, text = {
                Column(Modifier.heightIn(max = 430.dp)) {
                    OutlinedTextField(renamedPlaylist, { renamedPlaylist = it }, label = { Text("Rename playlist") }, singleLine = true)
                    TextButton(onClick = { if (renamedPlaylist.isNotBlank()) (context as? ComponentActivity)?.lifecycleScope?.launch { dao.renamePlaylist(playlist.id, renamedPlaylist.trim()); renamedPlaylist = "" } }) { Text("Save name") }
                    Text("TRACKS  ·  USE ARROWS TO REORDER", color = Muted, fontSize = 10.sp)
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        itemsIndexed(activeSongs, key = { _, entry -> entry.trackId }) { index, entry -> Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(entry.artist, color = Muted, fontSize = 12.sp) }; IconButton(onClick = { if (index > 0) (context as? ComponentActivity)?.lifecycleScope?.launch { dao.movePlaylistTrack(playlist.id, entry.trackId, index - 1); dao.movePlaylistTrack(playlist.id, activeSongs[index - 1].trackId, index); activeSongs = dao.playlistTracks(playlist.id) } }) { Icon(Icons.Default.KeyboardArrowUp, "Move up") }; IconButton(onClick = { (context as? ComponentActivity)?.lifecycleScope?.launch { dao.removeFromPlaylist(playlist.id, entry.trackId); activeSongs = dao.playlistTracks(playlist.id) } }) { Icon(Icons.Default.RemoveCircleOutline, "Remove") }; IconButton(onClick = { if (index < activeSongs.lastIndex) (context as? ComponentActivity)?.lifecycleScope?.launch { dao.movePlaylistTrack(playlist.id, entry.trackId, index + 1); dao.movePlaylistTrack(playlist.id, activeSongs[index + 1].trackId, index); activeSongs = dao.playlistTracks(playlist.id) } }) { Icon(Icons.Default.KeyboardArrowDown, "Move down") } } }
                    }
                    Text("ADD FROM LIBRARY", color = Muted, fontSize = 10.sp)
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(visibleLocal.filter { t -> activeSongs.none { it.trackId == t.id } }.take(30), key = { it.id }) { track -> TextButton(onClick = { (context as? ComponentActivity)?.lifecycleScope?.launch { dao.addToPlaylist(PlaylistTrackEntity(playlist.id, track.id, track.title, track.artist, track.uri, track.artwork, activeSongs.size)); activeSongs = dao.playlistTracks(playlist.id) } }) { Text("+ ${track.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                    }
                }
            }, confirmButton = { TextButton(onClick = { activePlaylist = null }) { Text("Done") } })
        }
        selectedTrack?.let { track ->
            ModalBottomSheet(
                onDismissRequest = { selectedTrack = null; menuMode = "actions" },
                sheetState = sheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .98f),
                tonalElevation = 0.dp,
                dragHandle = { Box(Modifier.padding(vertical = 12.dp).size(width = 38.dp, height = 4.dp).clip(RoundedCornerShape(4.dp)).background(Muted.copy(alpha = .55f))) }
            ) {
                Column(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface.copy(alpha = .98f), MaterialTheme.colorScheme.background))).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 18.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (menuMode == "playlists") IconButton(onClick = { menuMode = "actions" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to song actions", tint = Muted) }
                        AsyncImage(model = track.artwork?.let(Uri::parse), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(54.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(if (menuMode == "playlists") "Add to playlist" else track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (menuMode == "playlists") "Choose a playlist" else track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .28f))
                    if (menuMode == "actions") {
                        LibraryActionRow(Icons.Default.PlayArrow, "Play Now") {
                            val queue = selectedQueue.ifEmpty { listOf(track) }
                            val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                            onPlay(queue, index)
                            selectedTrack = null
                        }
                        LibraryActionRow(Icons.Default.SkipNext, "Play Next") {
                            val player = controller
                            if (player != null) {
                                val item = mediaItemForTrack(track)
                                if (player.mediaItemCount == 0) { player.setMediaItem(item); player.prepare() }
                                else player.addMediaItem((player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount), item)
                                Toast.makeText(context, "Added to play next", Toast.LENGTH_SHORT).show()
                            }
                            selectedTrack = null
                        }
                        LibraryActionRow(Icons.Default.QueueMusic, "Add to Queue") {
                            val player = controller
                            if (player != null) {
                                if (player.mediaItemCount == 0) { player.setMediaItem(mediaItemForTrack(track)); player.prepare() }
                                else player.addMediaItem(mediaItemForTrack(track))
                                Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                            }
                            selectedTrack = null
                        }
                        LibraryActionRow(Icons.Default.PlaylistAdd, "Add to Playlist") { menuMode = "playlists" }
                        val isFavorite = favorites.any { it.trackId == track.id }
                        LibraryActionRow(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (isFavorite) "Remove from Favourites" else "Add to Favourites") {
                            scope.launch { setFavorite(dao, track, isFavorite); selectedTrack = null }
                        }
                        LibraryActionRow(Icons.Default.Info, "View Song Details") { detailsTrack = track; selectedTrack = null }
                        LibraryActionRow(Icons.Default.Share, "Share") {
                            try {
                                val uri = Uri.parse(track.uri)
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = if (uri.scheme == "content" || uri.scheme == "file") "audio/*" else "text/plain"
                                    if (type == "audio/*") { putExtra(Intent.EXTRA_STREAM, uri); clipData = android.content.ClipData.newUri(context.contentResolver, track.title, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                    else putExtra(Intent.EXTRA_TEXT, "${track.title} — ${track.artist}\n${track.uri}")
                                }
                                context.startActivity(Intent.createChooser(share, "Share ${track.title}"))
                            } catch (_: Exception) { Toast.makeText(context, "Could not share this track", Toast.LENGTH_SHORT).show() }
                            selectedTrack = null
                        }
                    } else {
                        if (playlists.isEmpty()) Text("No playlists yet. Create one from the Playlists tab first.", color = Muted, modifier = Modifier.padding(vertical = 18.dp))
                        else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(playlists, key = { it.id }) { playlist ->
                                TextButton(onClick = {
                                    scope.launch {
                                        val entries = dao.playlistTracks(playlist.id)
                                        if (entries.any { it.trackId == track.id }) Toast.makeText(context, "Already in ${playlist.name}", Toast.LENGTH_SHORT).show()
                                        else {
                                            dao.addToPlaylist(PlaylistTrackEntity(playlist.id, track.id, track.title, track.artist, track.uri, track.artwork, (entries.maxOfOrNull { it.position } ?: -1) + 1))
                                            Toast.makeText(context, "Added to ${playlist.name}", Toast.LENGTH_SHORT).show()
                                        }
                                        selectedTrack = null
                                        menuMode = "actions"
                                    }
                                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.QueueMusic, null, tint = Mint); Text(playlist.name, Modifier.weight(1f).padding(start = 14.dp), textAlign = TextAlign.Start); Icon(Icons.Default.Add, "Choose playlist", tint = Muted) }
                                }
                            }
                        }
                    }
                }
            }
        }
        detailsTrack?.let { track ->
            AlertDialog(
                onDismissRequest = { detailsTrack = null },
                title = { Text("Song details") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(track.title, fontWeight = FontWeight.SemiBold); Text(track.artist, color = Muted); if (track.album.isNotBlank()) Text("Album · ${track.album}", color = Muted); if (track.durationMs > 0L) Text("Duration · ${formatTime(track.durationMs)}", color = Muted); track.folder?.let { Text("Folder · $it", color = Muted) }; if (track.audioFormat != null) Text("Audio · ${JamendoAudioFormat.fromApi(track.audioFormat).label}", color = Muted) } },
                confirmButton = { TextButton(onClick = { detailsTrack = null }) { Text("Done") } }
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(top = 10.dp, bottom = 10.dp)) {
            when (section) {
                "Songs" -> { item { Row(verticalAlignment = Alignment.CenterVertically) { Text("${visibleLocal.size} songs", Modifier.weight(1f), color = Muted); TextButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, null); Text("Scan") } } }; itemsIndexed(visibleLocal, key = { _, track -> track.id }) { i, t -> TrackRow(t, onMore = { openTrackMenu(t, visibleLocal) }) { onPlay(visibleLocal, i) } } }
                "Albums" -> { item { Text("${albumGroups.size} albums", color = Muted) }; items(albumGroups.entries.toList(), key = { it.key }) { (album, tracks) -> TrackCard(tracks.first().copy(album = album), onClick = { onPlay(tracks, 0) }) } }
                "Artists" -> { item { Text("${artistGroups.size} artists", color = Muted) }; items(artistGroups.entries.toList(), key = { it.key }) { (artist, tracks) -> GlassCard { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Person, null, tint = Mint); Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(artist, fontWeight = FontWeight.Medium); Text("${tracks.size} tracks", color = Muted, fontSize = 12.sp) }; IconButton(onClick = { onPlay(tracks, 0) }) { Icon(Icons.Default.PlayArrow, "Play artist", tint = Mint) } } } } }
                "Folders" -> { item { Text("Music folders on this device", color = Muted) }; items(folderGroups.entries.toList(), key = { it.key }) { (folder, tracks) -> GlassCard { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Folder, null, tint = Mint); Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(folder, fontWeight = FontWeight.Medium); Text("${tracks.size} tracks", color = Muted, fontSize = 12.sp) }; IconButton(onClick = { onPlay(tracks, 0) }) { Icon(Icons.Default.PlayArrow, "Play folder", tint = Mint) } } } } }
                "Favorites" -> itemsIndexed(favoriteTracks, key = { _, track -> track.id }) { i, track -> TrackRow(track, onMore = { openTrackMenu(track, favoriteTracks) }) { onPlay(favoriteTracks, i) } }
                "Downloads" -> {
                    item { Text("Files saved for offline listening", color = Muted) }
                    itemsIndexed(downloads, key = { _, item -> item.trackId }) { _, f ->
                        val track = Track(f.trackId, f.title, f.artist, "", f.artwork, f.uri, source = Source.DOWNLOAD, audioFormat = f.audioFormat)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                TrackRow(track, onMore = if (f.status == "complete" && f.uri.isNotBlank()) ({ openTrackMenu(track, completedDownloads) }) else null) {
                                    val index = completedDownloads.indexOfFirst { it.id == f.trackId }
                                    if (index >= 0) onPlay(completedDownloads, index)
                                }
                                when (f.status) {
                                    "complete" -> Text("Ready offline · ${JamendoAudioFormat.fromApi(f.audioFormat).label}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 60.dp))
                                    "queued" -> { val progress = downloadProgress[f.trackId]; Text(progress?.let { "Downloading · $it%" } ?: "Starting download…", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 60.dp)); LinearProgressIndicator(progress = { (progress ?: 0) / 100f }, modifier = Modifier.fillMaxWidth().padding(start = 60.dp, end = 12.dp), color = Mint) }
                                    else -> Text("Download failed · retry from Search", color = MaterialTheme.colorScheme.error, fontSize = 11.sp, modifier = Modifier.padding(start = 60.dp))
                                }
                            }
                            IconButton(onClick = { onCancelDownload(f) }) { Icon(Icons.Default.Close, if (f.status == "queued") "Cancel download" else "Remove download", tint = Muted) }
                        }
                    }
                }
                "Playlists" -> { if (playlists.isEmpty()) item { Text("Create a playlist to start organizing your music.", color = Muted) }; items(playlists, key = { it.id }) { p -> GlassCard { Row(verticalAlignment = Alignment.CenterVertically) { Text(p.name, Modifier.weight(1f).clickable { (context as? ComponentActivity)?.lifecycleScope?.launch { activeSongs = dao.playlistTracks(p.id); renamedPlaylist = p.name; activePlaylist = p } }); IconButton(onClick = { (context as? ComponentActivity)?.lifecycleScope?.launch { val tracks = dao.playlistTracks(p.id).map { Track(it.trackId, it.title, it.artist, "", it.artwork, it.uri) }; if (tracks.isNotEmpty()) onPlay(tracks, 0) } }) { Icon(Icons.Default.PlayArrow, "Play playlist", tint = Mint) }; TextButton(onClick = { (context as? ComponentActivity)?.lifecycleScope?.launch { activeSongs = dao.playlistTracks(p.id); renamedPlaylist = p.name; activePlaylist = p } }) { Text("Edit", color = Mint) }; IconButton(onClick = { (context as? ComponentActivity)?.lifecycleScope?.launch { dao.deletePlaylist(p.id) } }) { Icon(Icons.Default.Delete, "Delete playlist", tint = Muted) } } } } }
                "Statistics" -> item { GlassCard { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Text("Your listening library", fontSize = 20.sp, fontWeight = FontWeight.SemiBold); StatLine("Songs", local.size.toString()); StatLine("Albums", albumGroups.size.toString()); StatLine("Artists", artistGroups.size.toString()); StatLine("Folders", folderGroups.size.toString()); StatLine("Total duration", formatTime(local.sumOf { it.durationMs })); StatLine("Favorites", favorites.size.toString()); StatLine("Downloads", downloads.count { it.status == "complete" }.toString()); StatLine("Playlists", playlists.size.toString()) } } }
            }
        }
    }
}

@Composable private fun PlaylistsContent(
    playlists: List<PlaylistEntity>,
    local: List<Track>,
    dao: PlayerDao,
    onPlay: (List<Track>, Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activePlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var activeSongs by remember { mutableStateOf<List<PlaylistTrackEntity>>(emptyList()) }
    var creating by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    var renamedPlaylist by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingSongs by remember { mutableStateOf(false) }
    var selectingSongs by remember { mutableStateOf(false) }
    val selectedIds = remember(activePlaylist?.id, addingSongs, selectingSongs) { mutableStateListOf<String>() }

    fun trackFrom(entry: PlaylistTrackEntity) = Track(entry.trackId, entry.title, entry.artist, "", entry.artwork, entry.uri)
    fun openPlaylist(playlist: PlaylistEntity) {
        scope.launch {
            activeSongs = dao.playlistTracks(playlist.id)
            activePlaylist = playlist
            addingSongs = false
            selectingSongs = false
            selectedIds.clear()
        }
    }
    fun refreshSongs(playlist: PlaylistEntity) {
        scope.launch { activeSongs = dao.playlistTracks(playlist.id) }
    }

    BackHandler(enabled = activePlaylist != null) {
        if (addingSongs || selectingSongs) {
            addingSongs = false
            selectingSongs = false
            selectedIds.clear()
        } else {
            activePlaylist = null
        }
    }

    if (creating) AlertDialog(
        onDismissRequest = { creating = false },
        title = { Text("New playlist") },
        text = { OutlinedTextField(playlistName, { playlistName = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            val name = playlistName.trim()
            if (name.isNotEmpty()) scope.launch { dao.createPlaylist(PlaylistEntity(name = name)); playlistName = ""; creating = false }
        }) { Text("Create") } },
        dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } }
    )
    activePlaylist?.let { playlist ->
        if (renaming) AlertDialog(
            onDismissRequest = { renaming = false }, title = { Text("Rename playlist") },
            text = { OutlinedTextField(renamedPlaylist, { renamedPlaylist = it }, label = { Text("Playlist name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = {
                val name = renamedPlaylist.trim()
                if (name.isNotEmpty()) scope.launch { dao.renamePlaylist(playlist.id, name); renamedPlaylist = ""; renaming = false }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } }
        )
        if (confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false }, title = { Text("Delete playlist?") },
            text = { Text("${playlist.name} and its playlist entries will be removed. Your music files will stay on the device.") },
            confirmButton = { TextButton(onClick = { scope.launch { dao.deletePlaylist(playlist.id); confirmDelete = false; activePlaylist = null } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    if (activePlaylist == null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Your playlists", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("${playlists.size} ${if (playlists.size == 1) "playlist" else "playlists"}", color = Muted, fontSize = 12.sp)
                }
                FilledTonalButton(onClick = { creating = true }, shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("New playlist")
                }
            }
            if (playlists.isEmpty()) {
                GlassCard {
                    Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.QueueMusic, null, tint = Mint, modifier = Modifier.size(42.dp))
                        Text("Your playlists start here", fontWeight = FontWeight.SemiBold)
                        Text("Collect the songs you love into a playlist.", color = Muted, textAlign = TextAlign.Center)
                        TextButton(onClick = { creating = true }) { Text("Create playlist", color = Mint) }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(playlists, key = { it.id }) { playlist ->
                        var artworkTracks by remember(playlist.id) { mutableStateOf<List<PlaylistTrackEntity>>(emptyList()) }
                        var playlistTrackCount by remember(playlist.id) { mutableIntStateOf(0) }
                        LaunchedEffect(playlist.id) { val tracks = dao.playlistTracks(playlist.id); artworkTracks = tracks.take(4); playlistTrackCount = tracks.size }
                        Column(Modifier.fillMaxWidth().clickable { openPlaylist(playlist) }) {
                            PlaylistArtwork(artworkTracks, Modifier.fillMaxWidth().aspectRatio(1f))
                            Spacer(Modifier.height(9.dp))
                            Text(playlist.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$playlistTrackCount ${if (playlistTrackCount == 1) "song" else "songs"}", color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    } else {
        val playlist = activePlaylist!!
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { activePlaylist = null; addingSongs = false; selectingSongs = false; selectedIds.clear() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to playlists", tint = Mint) }
                Text(playlist.name, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!addingSongs && !selectingSongs) {
                    IconButton(onClick = { renamedPlaylist = playlist.name; renaming = true }) { Icon(Icons.Default.Edit, "Rename playlist", tint = Muted) }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.DeleteOutline, "Delete playlist", tint = Muted) }
                }
            }
            if (addingSongs) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Add songs", fontWeight = FontWeight.SemiBold); Text("Choose songs not already in this playlist", color = Muted, fontSize = 12.sp) }
                    TextButton(onClick = { addingSongs = false; selectedIds.clear() }) { Text("Cancel") }
                }
                val available = local.filter { track -> activeSongs.none { it.trackId == track.id } }
                if (available.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("All library songs are already here.", color = Muted) }
                } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(bottom = 10.dp)) {
                    items(available, key = { it.id }) { track ->
                        PlaylistSelectionRow(track.title, track.artist, track.artwork, selectedIds.contains(track.id), { if (selectedIds.contains(track.id)) selectedIds.remove(track.id) else selectedIds.add(track.id) })
                    }
                }
                Button(onClick = {
                    val selected = local.filter { it.id in selectedIds && activeSongs.none { entry -> entry.trackId == it.id } }
                    if (selected.isNotEmpty()) scope.launch {
                        var position = (activeSongs.maxOfOrNull { it.position } ?: -1) + 1
                        selected.forEach { track -> dao.addToPlaylist(PlaylistTrackEntity(playlist.id, track.id, track.title, track.artist, track.uri, track.artwork, position++)) }
                        activeSongs = dao.playlistTracks(playlist.id)
                        addingSongs = false
                        selectedIds.clear()
                    }
                }, enabled = selectedIds.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("Add ${selectedIds.size} selected")
                }
            } else if (selectingSongs) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Select songs", fontWeight = FontWeight.SemiBold); Text("Remove selected entries from this playlist", color = Muted, fontSize = 12.sp) }
                    TextButton(onClick = { selectingSongs = false; selectedIds.clear() }) { Text("Cancel") }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(bottom = 10.dp)) {
                    items(activeSongs, key = { it.trackId }) { entry ->
                        PlaylistSelectionRow(entry.title, entry.artist, entry.artwork, selectedIds.contains(entry.trackId), { if (selectedIds.contains(entry.trackId)) selectedIds.remove(entry.trackId) else selectedIds.add(entry.trackId) })
                    }
                }
                Button(onClick = {
                    val removing = selectedIds.toList()
                    if (removing.isNotEmpty()) scope.launch {
                        removing.forEach { dao.removeFromPlaylist(playlist.id, it) }
                        activeSongs = dao.playlistTracks(playlist.id)
                        selectingSongs = false
                        selectedIds.clear()
                    }
                }, enabled = selectedIds.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("Remove ${selectedIds.size} selected")
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            PlaylistArtwork(activeSongs.take(4), Modifier.fillMaxWidth(.7f).aspectRatio(1f))
                            Spacer(Modifier.height(12.dp))
                            Text(playlist.name, Modifier.fillMaxWidth(), fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${activeSongs.size} songs", color = Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = { if (activeSongs.isNotEmpty()) onPlay(activeSongs.map(::trackFrom), 0) }, enabled = activeSongs.isNotEmpty(), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(5.dp)); Text("Play") }
                                OutlinedButton(onClick = { if (activeSongs.isNotEmpty()) onPlay(activeSongs.map(::trackFrom).shuffled(), 0) }, enabled = activeSongs.isNotEmpty(), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(5.dp)); Text("Shuffle") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                OutlinedButton(onClick = { addingSongs = true; selectedIds.clear() }, Modifier.weight(1f), shape = RoundedCornerShape(15.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Add songs") }
                                OutlinedButton(onClick = { selectingSongs = true; selectedIds.clear() }, Modifier.weight(1f), enabled = activeSongs.isNotEmpty(), shape = RoundedCornerShape(15.dp)) { Icon(Icons.Default.Checklist, null); Spacer(Modifier.width(4.dp)); Text("Select songs") }
                            }
                        }
                    }
                    if (activeSongs.isEmpty()) item { Text("Add songs from your library to get started.", Modifier.fillMaxWidth().padding(vertical = 24.dp), color = Muted, textAlign = TextAlign.Center) }
                    itemsIndexed(activeSongs, key = { _, entry -> entry.trackId }) { index, entry ->
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = .65f), RoundedCornerShape(17.dp)).clickable { onPlay(activeSongs.map(::trackFrom), index) }.padding(start = 10.dp, end = 3.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = entry.artwork?.let(Uri::parse), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium); Text(entry.artist, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp) }
                            IconButton(onClick = { if (index > 0) scope.launch { dao.movePlaylistTrack(playlist.id, entry.trackId, index - 1); dao.movePlaylistTrack(playlist.id, activeSongs[index - 1].trackId, index); refreshSongs(playlist) } }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, "Move up", tint = Muted) }
                            IconButton(onClick = { scope.launch { dao.removeFromPlaylist(playlist.id, entry.trackId); activeSongs = dao.playlistTracks(playlist.id) } }) { Icon(Icons.Default.RemoveCircleOutline, "Remove from playlist", tint = Muted) }
                            IconButton(onClick = { if (index < activeSongs.lastIndex) scope.launch { dao.movePlaylistTrack(playlist.id, entry.trackId, index + 1); dao.movePlaylistTrack(playlist.id, activeSongs[index + 1].trackId, index); refreshSongs(playlist) } }, enabled = index < activeSongs.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, "Move down", tint = Muted) }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun PlaylistArtwork(entries: List<PlaylistTrackEntity>, modifier: Modifier = Modifier) {
    val colors = listOf(Color(0xFF782BCE), Color(0xFF12AFC4), Color(0xFF3A4CC9), Color(0xFF24123B))
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Color(0xFF24103A), Color(0xFF06333C)))).border(1.dp, Color.White.copy(alpha = .13f), RoundedCornerShape(20.dp))) {
        repeat(2) { row ->
            Row(Modifier.weight(1f)) {
                repeat(2) { col ->
                    val entry = entries.getOrNull(row * 2 + col)
                    Box(Modifier.weight(1f).fillMaxHeight().background(colors[row * 2 + col].copy(alpha = .28f)), contentAlignment = Alignment.Center) {
                        if (entry?.artwork != null) AsyncImage(model = entry.artwork.let(Uri::parse), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Icon(Icons.Default.MusicNote, null, tint = Color.White.copy(alpha = .68f), modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

@Composable private fun PlaylistSelectionRow(title: String, artist: String, artwork: String?, selected: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = .66f), RoundedCornerShape(16.dp)).clickable(onClick = onToggle).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(model = artwork?.let(Uri::parse), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium); Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted, fontSize = 12.sp) }
        Checkbox(checked = selected, onCheckedChange = { onToggle() })
    }
}

@Composable private fun NowPlaying(controller: MediaController?, title: String, artist: String, playing: Boolean, id: String, playbackError: String?, favorite: Boolean, onFavorite: () -> Unit, onDownload: () -> Unit, onBack: () -> Unit) {
    val c = controller
    var position by remember(c) { mutableLongStateOf(c?.currentPosition ?: 0L) }
    var seekProgress by remember(c) { mutableStateOf<Float?>(null) }
    LaunchedEffect(c, playing) {
        val player = c ?: return@LaunchedEffect
        if (!playing) {
            position = player.currentPosition
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { }
            if (seekProgress == null) position = player.currentPosition
        }
    }
    val repeatMode = c?.repeatMode ?: Player.REPEAT_MODE_OFF
    val shuffle = c?.shuffleModeEnabled ?: false
    val downloadAvailable = c?.currentMediaItem?.mediaMetadata?.extras?.getBoolean("download_allowed", false) == true && !c.currentMediaItem?.mediaMetadata?.extras?.getString("download_url").isNullOrBlank()
    var showQueue by remember { mutableStateOf(false) }
    if (showQueue) AlertDialog(onDismissRequest = { showQueue = false }, title = { Text("Up Next") }, text = {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items((0 until (c?.mediaItemCount ?: 0)).toList(), key = { it }) { index ->
                val item = c?.getMediaItemAt(index)
                TextButton(onClick = { c?.seekTo(index, 0L); c?.play(); showQueue = false }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) { Text(item?.mediaMetadata?.title?.toString() ?: "Unknown track", maxLines = 1, overflow = TextOverflow.Ellipsis); Text(item?.mediaMetadata?.artist?.toString() ?: "Unknown artist", color = Muted, fontSize = 12.sp) }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { showQueue = false }) { Text("Done") } })
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        val artwork = c?.currentMediaItem?.mediaMetadata?.artworkUri
        val imageContext = LocalContext.current
        val imageRequest = remember(imageContext, artwork) { ImageRequest.Builder(imageContext).data(artwork).size(512).crossfade(false).build() }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val artworkSize = minOf(maxWidth, maxHeight, if (LocalConfiguration.current.screenWidthDp < 360) 244.dp else 280.dp)
            Box(Modifier.size(artworkSize).padding(horizontal = 6.dp, vertical = 4.dp).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Mint.copy(alpha = .30f), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.background))), contentAlignment = Alignment.Center) {
                AsyncImage(model = imageRequest, contentDescription = "Album artwork", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().padding(7.dp).clip(RoundedCornerShape(23.dp)))
                if (artwork == null) Icon(Icons.Default.Album, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f), modifier = Modifier.size(92.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) { Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(artist, color = Muted, fontSize = 15.sp); playbackError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
            IconButton(onClick = onFavorite, modifier = Modifier.size(52.dp)) { Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorite", tint = if (favorite) Mint else Muted, modifier = Modifier.size(25.dp)) }
            if (downloadAvailable) IconButton(onClick = onDownload, modifier = Modifier.size(52.dp)) { Icon(Icons.Default.Download, "Download permitted track", tint = Mint, modifier = Modifier.size(24.dp)) }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val playbackProgress = if (c != null && c.duration > 0) (position.toFloat() / c.duration).coerceIn(0f, 1f) else 0f
            Slider(
                value = seekProgress ?: playbackProgress,
                onValueChange = { seekProgress = it },
                onValueChangeFinished = {
                    val finalProgress = seekProgress
                    if (finalProgress != null && c != null && c.duration > 0) {
                        val targetPosition = (finalProgress * c.duration).toLong().coerceIn(0L, c.duration)
                        c.seekTo(targetPosition)
                        position = targetPosition
                    }
                    seekProgress = null
                },
                colors = SliderDefaults.colors(thumbColor = Mint, activeTrackColor = Mint, inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(formatTime(position), color = Muted, fontSize = 12.sp); Text("−${formatTime(((c?.duration ?: 0L) - position).coerceAtLeast(0))}", color = Muted, fontSize = 12.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { c?.seekToPreviousMediaItem() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, "Previous", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(34.dp)) }
            FilledIconButton(onClick = { if (c?.isPlaying == true) c.pause() else c?.play() }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Mint, contentColor = Ink), modifier = Modifier.size(72.dp)) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play pause", modifier = Modifier.size(38.dp)) }
            IconButton(onClick = { c?.seekToNextMediaItem() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Next", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(34.dp)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconToggleButton(checked = shuffle, onCheckedChange = { c?.shuffleModeEnabled = it }) { Icon(Icons.Default.Shuffle, "Shuffle", tint = if (shuffle) Mint else Muted) }
            TextButton(onClick = { c?.repeatMode = (repeatMode + 1) % 3 }) { Icon(if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, null, tint = if (repeatMode == Player.REPEAT_MODE_OFF) Muted else Mint); Spacer(Modifier.width(6.dp)); Text(when (repeatMode) { Player.REPEAT_MODE_ONE -> "One"; Player.REPEAT_MODE_ALL -> "All"; else -> "Repeat" }) }
            TextButton(onClick = { showQueue = true }) { Icon(Icons.Default.QueueMusic, null, tint = Muted); Spacer(Modifier.width(6.dp)); Text("Queue") }
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Collapse player", tint = Muted) }
        }
    }
}

@Composable private fun LibraryActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Mint, modifier = Modifier.size(22.dp))
            Text(label, Modifier.padding(start = 16.dp), textAlign = TextAlign.Start, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0) / 1000)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun sectionIcon(section: String): androidx.compose.ui.graphics.vector.ImageVector = when (section) {
    "Songs" -> Icons.Default.MusicNote
    "Albums" -> Icons.Default.Album
    "Artists" -> Icons.Default.Person
    "Folders" -> Icons.Default.Folder
    "Playlists" -> Icons.Default.QueueMusic
    "Favorites" -> Icons.Default.Favorite
    "Downloads" -> Icons.Default.Download
    else -> Icons.Default.BarChart
}

@Composable private fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted)
        Text(value, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
    }
}

@Composable private fun MiniPlayer(controller: MediaController?, title: String, artist: String, playing: Boolean, toggle: () -> Unit, previous: () -> Unit, next: () -> Unit, open: () -> Unit) {
    val c = controller
    var progress by remember(c) { mutableFloatStateOf(0f) }
    var scrubbing by remember(c) { mutableStateOf(false) }
    var seekPreview by remember(c) { mutableFloatStateOf(0f) }
    var progressWidth by remember(c) { mutableFloatStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(c) { while (c != null) { if (!scrubbing) progress = if (c.duration > 0) (c.currentPosition.toFloat() / c.duration).coerceIn(0f, 1f) else 0f; delay(250) } }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = .96f)).clickable(onClick = open).padding(horizontal = 12.dp, vertical = 8.dp)) {
        var horizontalDrag by remember(c) { mutableFloatStateOf(0f) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.pointerInput(c) {
            detectHorizontalDragGestures(
                onDragStart = { horizontalDrag = 0f },
                onHorizontalDrag = { change, amount -> change.consume(); horizontalDrag += amount },
                onDragEnd = { if (horizontalDrag < -48.dp.toPx()) next() else if (horizontalDrag > 48.dp.toPx()) previous(); horizontalDrag = 0f },
                onDragCancel = { horizontalDrag = 0f }
            )
        }) {
            val artwork = c?.currentMediaItem?.mediaMetadata?.artworkUri
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { AsyncImage(model = artwork, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()); if (artwork == null) Icon(Icons.Default.Album, null, tint = Mint) }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Text(artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            IconButton(onClick = toggle, modifier = Modifier.size(44.dp)) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play pause", tint = MaterialTheme.colorScheme.onSurface) }
            IconButton(onClick = next, modifier = Modifier.size(44.dp)) { Icon(Icons.Default.SkipNext, "Next", tint = MaterialTheme.colorScheme.onSurface) }
        }
        val shownProgress = if (scrubbing) seekPreview else progress
        Box(
            Modifier.fillMaxWidth().height(24.dp).onSizeChanged { progressWidth = it.width.toFloat() }
                .pointerInput(c, progressWidth) {
                    detectTapGestures { point ->
                        if (progressWidth > 0f && (c?.duration ?: 0L) > 0L) {
                            val target = (point.x / progressWidth).coerceIn(0f, 1f)
                            seekPreview = target
                            progress = target
                            c?.seekTo((target * (c?.duration ?: 0L)).toLong())
                        }
                    }
                }
                .pointerInput(c, progressWidth) {
                    detectDragGestures(
                        onDragStart = { point -> scrubbing = true; seekPreview = if (progressWidth > 0f) (point.x / progressWidth).coerceIn(0f, 1f) else progress },
                        onDrag = { change, _ ->
                            change.consume()
                            if (progressWidth > 0f) seekPreview = (change.position.x / progressWidth).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            if ((c?.duration ?: 0L) > 0L) {
                                progress = seekPreview
                                c?.seekTo((seekPreview * (c?.duration ?: 0L)).toLong())
                            }
                            scrubbing = false
                        },
                        onDragCancel = { scrubbing = false }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
            Box(Modifier.fillMaxWidth(shownProgress).height(2.dp).clip(RoundedCornerShape(2.dp)).background(Mint))
        }
    }
}

@Composable private fun Navigation(selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = .98f), RoundedCornerShape(25.dp)).padding(5.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        MainTabs.forEach { (name, icon) ->
            val active = selected == name
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onSelect(name) }.background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Icon(icon, null, tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Muted, modifier = Modifier.size(20.dp)); Text(name, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Muted, fontSize = 10.sp, maxLines = 1) }
        }
    }
}

@Composable private fun GlassCard(content: @Composable ColumnScope.() -> Unit) { Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = .92f), RoundedCornerShape(24.dp)).padding(17.dp), content = content) }

@Composable private fun TrackRow(track: Track, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { AsyncImage(model = track.artwork?.let(Uri::parse), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))); if (track.artwork == null) Icon(Icons.Default.MusicNote, null, tint = Mint) }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) { Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${track.artist}  ·  ${track.album}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (track.source == Source.JAMENDO) Text(if (track.downloadAllowed) "DOWNLOAD" else "STREAM", color = Muted, fontSize = 9.sp)
        else if (onMore != null) IconButton(onClick = onMore, modifier = Modifier.size(44.dp)) { Icon(Icons.Default.MoreHoriz, "More options for ${track.title}", tint = Muted) }
    }
}

private suspend fun enqueueDownload(context: Context, dao: PlayerDao, track: Track): String {
    if (track.source != Source.JAMENDO || !track.downloadAllowed) return "This track is not authorized for download."
    val url = track.downloadUrl?.takeIf(String::isNotBlank) ?: return "Jamendo did not provide a permitted download link."
    val format = JamendoAudioFormat.fromApi(track.audioFormat)
    val existing = dao.downloadByTrack(track.id)
    if (existing?.status == "queued") return "This track is already downloading."
    if (existing?.status == "complete") return "This track is already available offline."
    val request = DownloadManager.Request(Uri.parse(url)).setTitle(track.title).setDescription("Jamendo · ${format.label}").setMimeType(format.mimeType).setAllowedOverMetered(true).setAllowedOverRoaming(false).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MUSIC, "${track.jamendoId ?: track.id.substringAfter(':')}.${format.extension}")
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val requestId = manager.enqueue(request)
    dao.saveDownload(DownloadEntity(track.id, track.title, track.artist, "", track.artwork, track.license, requestId, "queued", format.apiValue))
    return "Download added. Progress is available in Library → Downloads."
}

private suspend fun cancelDownload(context: Context, dao: PlayerDao, item: DownloadEntity) {
    (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(item.downloadId)
    dao.removeDownload(item.trackId)
}
