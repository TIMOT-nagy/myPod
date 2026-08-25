package com.example.ogmp3player

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val contentUri: Uri
)

data class Playlist(
    val id: Long = System.currentTimeMillis(),
    val name: String,
    val songIds: List<Long> = emptyList()
)

enum class StickerType {
    EMOJI, CUSTOM_IMAGE
}

data class StickerData(
    val id: Long = System.currentTimeMillis(),
    val type: StickerType,
    val emojiText: String = "",
    val imageUri: Uri? = null,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1.0f,
    val rotation: Float = 0f
)

@Suppress("SpellCheckingInspection")
data class EqBandInfo(
    val bandIndex: Short,
    val centerHz: Int,
    val levelMilliBels: Short
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            IPodPlayerScreen()
        }
    }
}

@Composable
fun IPodHeaderBar(isPlaying: Boolean, titleText: String, isShuffle: Boolean) {
    var currentTimeStr by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            currentTimeStr = formatter.format(Date())
            delay(1000.milliseconds)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF2B2B2B))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(12.dp)
            )
            if (isShuffle) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Text(
            text = titleText,
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1
        )
        Text(
            text = currentTimeStr,
            color = Color.White,
            fontSize = 13.sp
        )
    }
}

@Composable
fun AlbumArtImage(contentUri: Uri?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(contentUri) {
        contentUri?.let { uri ->
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val artBytes = retriever.embeddedPicture
                if (artBytes != null) {
                    BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size)?.asImageBitmap()
                } else null
            } catch (_: Exception) {
                null
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Album Art",
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF333333)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = Color.Gray,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun IPodPlayerScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("iPodPrefs", Context.MODE_PRIVATE) }

    val defaultBgColor = Color(0xFF2B2B2B)
    val defaultWheelColor = Color(0xFF3D3D3D)
    val defaultAccentColor = Color(0xFFBB86FC)

    var allSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var playlists by remember { mutableStateOf(loadPlaylistsFromPrefs(prefs)) }
    var activePlaylistId by remember { mutableLongStateOf(prefs.getLong("activePlaylistId", -1L)) }

    val activeSongs by remember(allSongs, playlists, activePlaylistId) {
        derivedStateOf {
            if (activePlaylistId == -1L) {
                allSongs
            } else {
                val currentPl = playlists.find { it.id == activePlaylistId }
                if (currentPl != null) {
                    allSongs.filter { it.id in currentPl.songIds }
                } else {
                    allSongs
                }
            }
        }
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    var activePlayingIndex by remember { mutableIntStateOf(-1) }

    var isPlaying by remember { mutableStateOf(false) }
    var isShuffleMode by remember { mutableStateOf(false) }
    var isBigScreen by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(false) }

    var bgColor by remember { mutableStateOf(Color(prefs.getInt("bgColor", defaultBgColor.toArgb()))) }
    var wheelColor by remember { mutableStateOf(Color(prefs.getInt("wheelColor", defaultWheelColor.toArgb()))) }
    var accentColor by remember { mutableStateOf(Color(prefs.getInt("accentColor", defaultAccentColor.toArgb()))) }
    val selectedFont by remember { mutableStateOf(FontFamily.Default) }

    var stickers by remember { mutableStateOf(loadStickersFromPrefs(prefs)) }

    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val mediaPlayer = remember { MediaPlayer() }

    var isEqEnabled by remember { mutableStateOf(true) }
    var equalizer by remember { mutableStateOf<Equalizer?>(null) }
    var eqBands by remember { mutableStateOf<List<EqBandInfo>>(emptyList()) }
    var minBandLevel by remember { mutableIntStateOf(-1500) }
    var maxBandLevel by remember { mutableIntStateOf(1500) }

    val afChangeListener = remember {
        AudioManager.OnAudioFocusChangeListener { focusChange ->
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    if (mediaPlayer.isPlaying) {
                        mediaPlayer.pause()
                        isPlaying = false
                    }
                }
            }
        }
    }

    fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(afChangeListener)
                .build()
            audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                afChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun playSongAtIndex(index: Int) {
        if (activeSongs.isEmpty() || index !in activeSongs.indices) return
        if (!requestAudioFocus()) return

        currentIndex = index
        activePlayingIndex = index
        val song = activeSongs[index]
        mediaPlayer.reset()
        mediaPlayer.setDataSource(context, song.contentUri)
        mediaPlayer.prepare()

        try {
            equalizer?.release()
            val eq = Equalizer(0, mediaPlayer.audioSessionId).apply { enabled = isEqEnabled }
            equalizer = eq

            val range = eq.bandLevelRange
            if (range != null && range.size >= 2) {
                minBandLevel = range[0].toInt()
                maxBandLevel = range[1].toInt()
            }

            val bands = mutableListOf<EqBandInfo>()
            for (i in 0 until eq.numberOfBands) {
                val bandNum = i.toShort()
                val centerHz = eq.getCenterFreq(bandNum) / 1000
                val level = eq.getBandLevel(bandNum)
                bands.add(EqBandInfo(bandNum, centerHz, level))
            }
            eqBands = bands
        } catch (_: Exception) {}

        mediaPlayer.start()
        isPlaying = true
    }

    fun playNextSong() {
        if (activeSongs.isEmpty()) return
        val nextIndex = if (isShuffleMode) {
            Random.nextInt(activeSongs.size)
        } else {
            (currentIndex + 1) % activeSongs.size
        }
        playSongAtIndex(nextIndex)
    }

    fun playPreviousSong() {
        if (activeSongs.isEmpty()) return
        val prevIndex = if (isShuffleMode) {
            Random.nextInt(activeSongs.size)
        } else {
            if (currentIndex - 1 < 0) activeSongs.size - 1 else currentIndex - 1
        }
        playSongAtIndex(prevIndex)
    }

    LaunchedEffect(mediaPlayer) {
        mediaPlayer.setOnCompletionListener {
            playNextSong()
        }
    }

    LaunchedEffect(bgColor, wheelColor, accentColor, stickers, playlists, activePlaylistId) {
        prefs.edit {
            putInt("bgColor", bgColor.toArgb())
            putInt("wheelColor", wheelColor.toArgb())
            putInt("accentColor", accentColor.toArgb())
            putString("stickersJson", saveStickersToJson(stickers))
            putString("playlistsJson", savePlaylistsToJson(playlists))
            putLong("activePlaylistId", activePlaylistId)
        }
    }

    fun performAllReset() {
        bgColor = defaultBgColor
        wheelColor = defaultWheelColor
        accentColor = defaultAccentColor
        stickers = emptyList()
        playlists = emptyList()
        activePlaylistId = -1L
        isEditMode = false
        prefs.edit { clear() }
    }

    var mediaSession by remember { mutableStateOf<MediaSession?>(null) }

    LaunchedEffect(Unit) {
        val session = MediaSession(context, "iPodPlayerMediaSession")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                if (activeSongs.isNotEmpty() && !mediaPlayer.isPlaying) {
                    mediaPlayer.start()
                    isPlaying = true
                }
            }
            override fun onPause() {
                if (mediaPlayer.isPlaying) {
                    mediaPlayer.pause()
                    isPlaying = false
                }
            }
            override fun onSkipToNext() {
                playNextSong()
            }
            override fun onSkipToPrevious() {
                playPreviousSong()
            }
        })
        session.isActive = true
        mediaSession = session
    }

    fun updateMediaSessionState(song: Song?, playing: Boolean) {
        val session = mediaSession ?: return
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val playbackState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS
            )
            .setState(state, currentPosMs, 1.0f)
            .build()
        session.setPlaybackState(playbackState)

        if (song != null) {
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
                .build()
            session.setMetadata(metadata)
        }
    }

    LaunchedEffect(isPlaying, currentIndex, currentPosMs) {
        val currentSong = activeSongs.getOrNull(if (activePlayingIndex != -1) activePlayingIndex else currentIndex)
        updateMediaSessionState(currentSong, isPlaying)

        while (isPlaying) {
            try {
                currentPosMs = mediaPlayer.currentPosition.coerceAtLeast(0).toLong()
                durationMs = mediaPlayer.duration.coerceAtLeast(1).toLong()
            } catch (_: Exception) {}
            delay(500.milliseconds)
        }
    }

    var accumulatedAngle by remember { mutableFloatStateOf(0f) }
    var previousAngle by remember { mutableFloatStateOf(0f) }

    val permissionsToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_IMAGES
        )
    } else {
        arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        allSongs = fetchAudioFiles(context)
    }

    LaunchedEffect(Unit) {
        val hasPermissions = permissionsToRequest.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (hasPermissions) {
            allSongs = fetchAudioFiles(context)
        } else {
            launcher.launch(permissionsToRequest)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            equalizer?.release()
            mediaPlayer.release()
            mediaSession?.release()
        }
    }

    val currentSong = activeSongs.getOrNull(if (activePlayingIndex != -1) activePlayingIndex else currentIndex)
    val activePlaylistName = if (activePlaylistId == -1L) "Music" else playlists.find { it.id == activePlaylistId }?.name ?: "Music"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(bgColor)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = {
                            audioManager.adjustStreamVolume(
                                AudioManager.STREAM_MUSIC,
                                AudioManager.ADJUST_RAISE,
                                AudioManager.FLAG_SHOW_UI
                            )
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .background(wheelColor, CircleShape)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Volume Up", tint = Color.White)
                    }

                    IconButton(
                        onClick = {
                            audioManager.adjustStreamVolume(
                                AudioManager.STREAM_MUSIC,
                                AudioManager.ADJUST_LOWER,
                                AudioManager.FLAG_SHOW_UI
                            )
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .background(wheelColor, CircleShape)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Volume Down", tint = Color.White)
                    }

                    IconButton(
                        onClick = { isShuffleMode = !isShuffleMode },
                        modifier = Modifier
                            .size(46.dp)
                            .background(if (isShuffleMode) accentColor else wheelColor, CircleShape)
                    ) {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = "Shuffle Mode",
                            tint = if (isShuffleMode) Color.Black else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { showSettingsDialog = true },
                    modifier = Modifier
                        .size(46.dp)
                        .background(wheelColor, CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1E1E1E))
            ) {
                IPodHeaderBar(
                    isPlaying = isPlaying,
                    titleText = if (isBigScreen) "Now Playing" else activePlaylistName,
                    isShuffle = isShuffleMode
                )

                Box(modifier = Modifier.weight(1f)) {
                    if (isBigScreen) {
                        BigScreenContent(
                            song = currentSong,
                            currentPosMs = currentPosMs,
                            durationMs = durationMs,
                            accentColor = accentColor,
                            fontFamily = selectedFont,
                            onSeek = { newPos ->
                                currentPosMs = newPos
                                mediaPlayer.seekTo(newPos.toInt())
                            }
                        )
                    } else {
                        MusicListContent(
                            songs = activeSongs,
                            selectedIndex = currentIndex,
                            accentColor = accentColor,
                            fontFamily = selectedFont,
                            onSongSelected = { index -> playSongAtIndex(index) },
                            onMoveUp = { idx ->
                                if (idx > 0) {
                                    val mutable = activeSongs.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx - 1, item)
                                    allSongs = mutable
                                }
                            },
                            onMoveDown = { idx ->
                                if (idx < activeSongs.size - 1) {
                                    val mutable = activeSongs.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx + 1, item)
                                    allSongs = mutable
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .aspectRatio(1f)
                    .background(wheelColor, shape = CircleShape)
                    .pointerInput(activeSongs) {
                        detectTransformGestures { centroid, _, _, _ ->
                            if (activeSongs.isNotEmpty()) {
                                val centerX = size.width / 2f
                                val centerY = size.height / 2f
                                val currentAngle = atan2(
                                    centroid.y - centerY,
                                    centroid.x - centerX
                                ) * (180f / PI.toFloat())

                                var delta = currentAngle - previousAngle
                                if (delta > 180f) delta -= 360f
                                if (delta < -180f) delta += 360f

                                accumulatedAngle += delta
                                previousAngle = currentAngle

                                val threshold = 22f
                                if (accumulatedAngle >= threshold) {
                                    currentIndex = (currentIndex + 1) % activeSongs.size
                                    accumulatedAngle = 0f
                                } else if (accumulatedAngle <= -threshold) {
                                    currentIndex = if (currentIndex - 1 < 0) activeSongs.size - 1 else currentIndex - 1
                                    accumulatedAngle = 0f
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { playPreviousSong() },
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp))
                    }

                    IconButton(
                        onClick = { playNextSong() },
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.38f)
                        .aspectRatio(1f)
                        .background(bgColor, shape = CircleShape)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (activeSongs.isNotEmpty()) {
                                        if (activePlayingIndex != currentIndex) {
                                            playSongAtIndex(currentIndex)
                                        } else {
                                            if (isPlaying) {
                                                mediaPlayer.pause()
                                                isPlaying = false
                                            } else {
                                                if (requestAudioFocus()) {
                                                    mediaPlayer.start()
                                                    isPlaying = true
                                                }
                                            }
                                        }
                                    }
                                },
                                onDoubleTap = { isBigScreen = !isBigScreen }
                            )
                        }
                )
            }
        }

        stickers.forEach { sticker ->
            Box(
                modifier = Modifier
                    .offset { IntOffset(sticker.x.roundToInt(), sticker.y.roundToInt()) }
                    .graphicsLayer(
                        scaleX = sticker.scale,
                        scaleY = sticker.scale,
                        rotationZ = sticker.rotation
                    )
                    .then(
                        if (isEditMode) {
                            Modifier
                                .border(1.5.dp, Color.Yellow, RoundedCornerShape(4.dp))
                                .pointerInput(sticker.id) {
                                    detectTransformGestures { _, pan, zoom, rotationChange ->
                                        stickers = stickers.map {
                                            if (it.id == sticker.id) {
                                                it.copy(
                                                    x = it.x + pan.x,
                                                    y = it.y + pan.y,
                                                    scale = (it.scale * zoom).coerceIn(0.3f, 4.0f),
                                                    rotation = it.rotation + rotationChange
                                                )
                                            } else it
                                        }
                                    }
                                }
                                .pointerInput(sticker.id) {
                                    detectTapGestures(
                                        onLongPress = {
                                            stickers = stickers.filter { it.id != sticker.id }
                                        }
                                    )
                                }
                        } else {
                            Modifier
                        }
                    )
            ) {
                RenderSticker(sticker = sticker, context = context)
            }
        }
    }

    if (showSettingsDialog) {
        var newPlaylistName by remember { mutableStateOf("") }
        var expandedPlaylistId by remember { mutableLongStateOf(-1L) }

        val imagePickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            uri?.let {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        it,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}

                stickers = stickers + StickerData(
                    type = StickerType.CUSTOM_IMAGE,
                    imageUri = it,
                    x = 250f,
                    y = 350f
                )
                isEditMode = true
            }
        }

        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Text("Settings", fontFamily = selectedFont, style = MaterialTheme.typography.titleLarge)
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier.height(450.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Playlists", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newPlaylistName,
                                        onValueChange = { newPlaylistName = it },
                                        placeholder = { Text("Playlist name", fontSize = 12.sp) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                                    )
                                    Button(
                                        onClick = {
                                            if (newPlaylistName.isNotBlank()) {
                                                val newPl = Playlist(name = newPlaylistName.trim())
                                                playlists = playlists + newPl
                                                newPlaylistName = ""
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Add Playlist", tint = Color.Black)
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Text("Active Playlist:", fontSize = 12.sp, color = Color.Gray)

                                FilterChip(
                                    selected = activePlaylistId == -1L,
                                    onClick = {
                                        activePlaylistId = -1L
                                        currentIndex = 0
                                        activePlayingIndex = -1
                                    },
                                    label = { Text("All Songs (${allSongs.size})") },
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )

                                playlists.forEach { playlist ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF2C2C2C))
                                            .padding(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                RadioButton(
                                                    selected = activePlaylistId == playlist.id,
                                                    onClick = {
                                                        activePlaylistId = playlist.id
                                                        currentIndex = 0
                                                        activePlayingIndex = -1
                                                    }
                                                )
                                                Column {
                                                    Text(playlist.name, fontSize = 14.sp, fontFamily = selectedFont, color = Color.White)
                                                    Text("${playlist.songIds.size} songs", fontSize = 11.sp, color = Color.Gray)
                                                }
                                            }

                                            Row {
                                                IconButton(
                                                    onClick = {
                                                        expandedPlaylistId = if (expandedPlaylistId == playlist.id) -1L else playlist.id
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (expandedPlaylistId == playlist.id) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                        contentDescription = "Edit tracks",
                                                        tint = Color.White
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        playlists = playlists.filter { it.id != playlist.id }
                                                        if (activePlaylistId == playlist.id) {
                                                            activePlaylistId = -1L
                                                        }
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Delete Playlist", tint = Color.Red)
                                                }
                                            }
                                        }

                                        AnimatedVisibility(visible = expandedPlaylistId == playlist.id) {
                                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                                Text("Select songs for playlist:", fontSize = 11.sp, color = accentColor)
                                                Spacer(modifier = Modifier.height(4.dp))
                                                if (allSongs.isEmpty()) {
                                                    Text("No songs available on device", fontSize = 11.sp, color = Color.Gray)
                                                } else {
                                                    allSongs.forEach { song ->
                                                        val isChecked = song.id in playlist.songIds
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable {
                                                                    val updatedSongIds = if (isChecked) {
                                                                        playlist.songIds - song.id
                                                                    } else {
                                                                        playlist.songIds + song.id
                                                                    }
                                                                    playlists = playlists.map {
                                                                        if (it.id == playlist.id) it.copy(songIds = updatedSongIds) else it
                                                                    }
                                                                }
                                                                .padding(vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Checkbox(
                                                                checked = isChecked,
                                                                onCheckedChange = null
                                                            )
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text(
                                                                song.title,
                                                                fontSize = 12.sp,
                                                                color = Color.White,
                                                                maxLines = 1,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { allSongs = allSongs.shuffled() },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = Color.Black)
                                        Text("Shuffle Songs Order", color = Color.Black)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Sticker Controls & Reset", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Text("Edit Mode", fontSize = 14.sp, fontFamily = selectedFont)
                                        }
                                        Text("Move & resize stickers", fontSize = 11.sp, color = Color.Gray)
                                    }
                                    Switch(
                                        checked = isEditMode,
                                        onCheckedChange = { isEditMode = it }
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Button(
                                    onClick = {
                                        performAllReset()
                                        showSettingsDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White)
                                        Text("RESET ALL TO DEFAULTS", color = Color.White)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Add Sticker", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                Spacer(modifier = Modifier.height(8.dp))

                                Text("Select an emoji:", fontSize = 12.sp, color = Color.Gray)
                                val sampleEmojis = listOf("🎵", "🎧", "🎸", "❤️", "🔥", "⚡", "🌟", "🎨", "🐱", "🐻")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 6.dp)
                                ) {
                                    items(sampleEmojis) { emoji ->
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF2C2C2C),
                                            modifier = Modifier.clickable {
                                                stickers = stickers + StickerData(
                                                    type = StickerType.EMOJI,
                                                    emojiText = emoji,
                                                    x = 250f,
                                                    y = 350f
                                                )
                                                isEditMode = true
                                            }
                                        ) {
                                            Text(emoji, fontSize = 24.sp, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { imagePickerLauncher.launch("image/*") },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = Color.Black)
                                        Text("Open file as sticker", color = Color.Black)
                                    }
                                }
                            }
                        }
                    }

                    if (stickers.isNotEmpty()) {
                        item {
                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Active stickers (${stickers.size})", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                        TextButton(onClick = { stickers = emptyList() }) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red, modifier = Modifier.size(16.dp))
                                                Text("Clear all", color = Color.Red, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(stickers, key = { it.id }) { sticker ->
                                            Box(
                                                modifier = Modifier
                                                    .size(60.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF2C2C2C))
                                                    .border(1.dp, Color.Gray, RoundedCornerShape(8.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                                    RenderSticker(sticker = sticker, context = context)
                                                }
                                                IconButton(
                                                    onClick = { stickers = stickers.filter { it.id != sticker.id } },
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(20.dp)
                                                        .background(Color.Red, CircleShape)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(12.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Customize Colors", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                Spacer(modifier = Modifier.height(8.dp))

                                Text("Body & background color", fontSize = 12.sp, color = Color.Gray)
                                RgbColorPicker(currentColor = bgColor, onColorChanged = { bgColor = it })

                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Click wheel color", fontSize = 12.sp, color = Color.Gray)
                                RgbColorPicker(currentColor = wheelColor, onColorChanged = { wheelColor = it })

                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Accent color", fontSize = 12.sp, color = Color.Gray)
                                RgbColorPicker(currentColor = accentColor, onColorChanged = { accentColor = it })
                            }
                        }
                    }

                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Equalizer", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Equalizer enabled", style = MaterialTheme.typography.titleSmall, fontFamily = selectedFont)
                                    Switch(
                                        checked = isEqEnabled,
                                        onCheckedChange = { enabled ->
                                            isEqEnabled = enabled
                                            try { equalizer?.enabled = enabled } catch (_: Exception) {}
                                        }
                                    )
                                }

                                if (eqBands.isNotEmpty() && equalizer != null) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        eqBands.forEachIndexed { index, band ->
                                            val hzLabel = if (band.centerHz >= 1000) "${band.centerHz / 1000} kHz" else "${band.centerHz} Hz"
                                            val currentDb = band.levelMilliBels / 100

                                            Column {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(hzLabel, fontSize = 11.sp, fontFamily = selectedFont, color = if (isEqEnabled) accentColor else Color.Gray)
                                                    Text("${if (currentDb > 0) "+$currentDb" else "$currentDb"} dB", fontSize = 11.sp, color = Color.Gray)
                                                }
                                                Slider(
                                                    value = band.levelMilliBels.toFloat(),
                                                    onValueChange = { newVal ->
                                                        val newLevel = newVal.toInt().toShort()
                                                        try {
                                                            equalizer?.setBandLevel(band.bandIndex, newLevel)
                                                            eqBands = eqBands.toMutableList().also {
                                                                it[index] = band.copy(levelMilliBels = newLevel)
                                                            }
                                                        } catch (_: Exception) {}
                                                    },
                                                    enabled = isEqEnabled,
                                                    valueRange = minBandLevel.toFloat()..maxBandLevel.toFloat(),
                                                    colors = SliderDefaults.colors(
                                                        thumbColor = if (isEqEnabled) accentColor else Color.Gray,
                                                        activeTrackColor = if (isEqEnabled) accentColor else Color.Gray
                                                    )
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text("Play a song to unlock the equalizer!", fontSize = 12.sp, color = Color.Gray)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsDialog = false }) {
                    Text("Done", fontFamily = selectedFont)
                }
            }
        )
    }
}

fun loadPlaylistsFromPrefs(prefs: SharedPreferences): List<Playlist> {
    val jsonString = prefs.getString("playlistsJson", null) ?: return emptyList()
    val list = mutableListOf<Playlist>()
    try {
        val array = JSONArray(jsonString)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val id = obj.optLong("id", System.currentTimeMillis())
            val name = obj.optString("name", "Playlist")
            val songIdsArray = obj.optJSONArray("songIds")
            val songIds = mutableListOf<Long>()
            if (songIdsArray != null) {
                for (j in 0 until songIdsArray.length()) {
                    songIds.add(songIdsArray.getLong(j))
                }
            }
            list.add(Playlist(id, name, songIds))
        }
    } catch (_: Exception) {}
    return list
}

fun savePlaylistsToJson(playlists: List<Playlist>): String {
    val array = JSONArray()
    playlists.forEach { p ->
        val obj = JSONObject()
        obj.put("id", p.id)
        obj.put("name", p.name)
        val songIdsArray = JSONArray()
        p.songIds.forEach { songIdsArray.put(it) }
        obj.put("songIds", songIdsArray)
        array.put(obj)
    }
    return array.toString()
}

fun loadStickersFromPrefs(prefs: SharedPreferences): List<StickerData> {
    val jsonString = prefs.getString("stickersJson", null) ?: return emptyList()
    val list = mutableListOf<StickerData>()
    try {
        val array = JSONArray(jsonString)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val id = obj.optLong("id", System.currentTimeMillis())
            val typeStr = obj.optString("type", StickerType.EMOJI.name)
            val type = StickerType.valueOf(typeStr)
            val emojiText = obj.optString("emojiText", "")
            val imageUriStr = obj.optString("imageUri", "")
            val imageUri = if (imageUriStr.isNotEmpty()) imageUriStr.toUri() else null
            val x = obj.optDouble("x", 0.0).toFloat()
            val y = obj.optDouble("y", 0.0).toFloat()
            val scale = obj.optDouble("scale", 1.0).toFloat()
            val rotation = obj.optDouble("rotation", 0.0).toFloat()
            list.add(StickerData(id, type, emojiText, imageUri, x, y, scale, rotation))
        }
    } catch (_: Exception) {}
    return list
}

fun saveStickersToJson(stickers: List<StickerData>): String {
    val array = JSONArray()
    stickers.forEach { s ->
        val obj = JSONObject()
        obj.put("id", s.id)
        obj.put("type", s.type.name)
        obj.put("emojiText", s.emojiText)
        obj.put("imageUri", s.imageUri?.toString() ?: "")
        obj.put("x", s.x.toDouble())
        obj.put("y", s.y.toDouble())
        obj.put("scale", s.scale.toDouble())
        obj.put("rotation", s.rotation.toDouble())
        array.put(obj)
    }
    return array.toString()
}

fun fetchAudioFiles(context: Context): List<Song> {
    val songList = mutableListOf<Song>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST
    )
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        projection,
        selection,
        null,
        "${MediaStore.Audio.Media.TITLE} ASC"
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idColumn)
            val title = cursor.getString(titleColumn) ?: "Unknown track"
            val artist = cursor.getString(artistColumn) ?: "Unknown artist"

            val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

            songList.add(Song(id, title, artist, contentUri))
        }
    }
    return songList
}

@Composable
fun MusicListContent(
    songs: List<Song>,
    selectedIndex: Int,
    accentColor: Color,
    fontFamily: FontFamily,
    onSongSelected: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        if (songs.isNotEmpty() && selectedIndex in songs.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    if (songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No songs in this playlist", color = Color.Gray, fontFamily = fontFamily, fontSize = 16.sp)
        }
    } else {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(8.dp)) {
            itemsIndexed(songs) { index, song ->
                val isSelected = index == selectedIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) accentColor.copy(alpha = 0.35f) else Color.Transparent)
                        .clickable { onSongSelected(index) }
                        .padding(vertical = 8.dp, horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtImage(
                        contentUri = song.contentUri,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Text(
                        text = "${index + 1}. ${song.title}",
                        color = if (isSelected) accentColor else Color.White,
                        fontFamily = fontFamily,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )

                    Row {
                        IconButton(
                            onClick = { onMoveUp(index) },
                            enabled = index > 0,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowUp,
                                contentDescription = "Move Up",
                                tint = if (index > 0) Color.White else Color.DarkGray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onMoveDown(index) },
                            enabled = index < songs.size - 1,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "Move Down",
                                tint = if (index < songs.size - 1) Color.White else Color.DarkGray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BigScreenContent(
    song: Song?,
    currentPosMs: Long,
    durationMs: Long,
    accentColor: Color,
    fontFamily: FontFamily,
    onSeek: (Long) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AlbumArtImage(
            contentUri = song?.contentUri,
            modifier = Modifier
                .size(170.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = song?.title ?: "No song selected",
            color = Color.White,
            fontSize = 22.sp,
            fontFamily = fontFamily,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = song?.artist ?: "-",
            color = Color.Gray,
            fontSize = 16.sp,
            fontFamily = fontFamily,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(16.dp))
        Slider(
            value = currentPosMs.toFloat(),
            onValueChange = { onSeek(it.toLong()) },
            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatTime(currentPosMs), color = Color.Gray, fontSize = 14.sp)
            Text(formatTime(durationMs), color = Color.Gray, fontSize = 14.sp)
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.getDefault(), "%02d:%02d", min, sec)
}

@Composable
fun RenderSticker(sticker: StickerData, context: Context) {
    when (sticker.type) {
        StickerType.EMOJI -> {
            Text(text = sticker.emojiText, fontSize = 48.sp)
        }
        StickerType.CUSTOM_IMAGE -> {
            val bitmap = remember(sticker.imageUri) {
                sticker.imageUri?.let { uri ->
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)?.asImageBitmap()
                        }
                    } catch (_: Exception) { null }
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.size(85.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Icon(
                    Icons.Default.Image,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(48.dp)
                )
            }
        }
    }
}

@Composable
fun RgbColorPicker(currentColor: Color, onColorChanged: (Color) -> Unit) {
    val r = (currentColor.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (currentColor.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (currentColor.blue * 255f).roundToInt().coerceIn(0, 255)

    fun updateColor(newR: Int, newG: Int, newB: Int) {
        onColorChanged(
            Color(
                newR.coerceIn(0, 255),
                newG.coerceIn(0, 255),
                newB.coerceIn(0, 255)
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(currentColor)
                    .border(1.dp, Color.White, CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("RGB: ($r, $g, $b)", fontSize = 12.sp, color = Color.Gray)
        }

        RgbChannelRow(label = "R", value = r, color = Color.Red) { newR -> updateColor(newR, g, b) }
        RgbChannelRow(label = "G", value = g, color = Color.Green) { newG -> updateColor(r, newG, b) }
        RgbChannelRow(label = "B", value = b, color = Color.Blue) { newB -> updateColor(r, g, newB) }
    }
}

@Composable
fun RgbChannelRow(
    label: String,
    value: Int,
    color: Color,
    onValueChange: (Int) -> Unit
) {
    var textValue by remember(value) { mutableStateOf(value.toString()) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, color = color, fontSize = 13.sp, modifier = Modifier.width(14.dp))

        Slider(
            value = value.toFloat(),
            onValueChange = {
                val intVal = it.roundToInt()
                textValue = intVal.toString()
                onValueChange(intVal)
            },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            modifier = Modifier.weight(1f)
        )

        OutlinedTextField(
            value = textValue,
            onValueChange = { input ->
                textValue = input
                val parsed = input.toIntOrNull()
                if (parsed != null) {
                    onValueChange(parsed.coerceIn(0, 255))
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(68.dp),
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(fontSize = 11.sp)
        )
    }
}