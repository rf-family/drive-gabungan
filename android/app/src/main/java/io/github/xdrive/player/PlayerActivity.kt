package io.github.xdrive.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.xdrive.XDriveApp
import io.github.xdrive.data.*
import io.github.xdrive.ui.theme.XDriveColors
import io.github.xdrive.ui.theme.XDriveTheme
import kotlinx.coroutines.*
import okhttp3.Request
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private val app by lazy { XDriveApp.instance }
    private val bridge by lazy { app.playbackBridge }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    private val currentIndex = mutableIntStateOf(0)
    private val isPlaying = mutableStateOf(false)
    private val positionMs = mutableLongStateOf(0L)
    private val durationMs = mutableLongStateOf(0L)
    private val bufferedMs = mutableLongStateOf(0L)
    private val statusMsg = mutableStateOf("")
    private val showControls = mutableStateOf(true)
    private val showMenu = mutableStateOf(false)
    private val showStats = mutableStateOf(false)
    private val isInPip = mutableStateOf(false)
    private val isFullscreen = mutableStateOf(false)

    private val speed = mutableFloatStateOf(1f)
    private val loopOn = mutableStateOf(false)
    private val autoNext = mutableStateOf(false)
    private val resumeOn = mutableStateOf(true)
    private val sleepAtMs = mutableLongStateOf(0L)
    private val resumeBannerMs = mutableLongStateOf(0L)

    private val videoWidth = mutableIntStateOf(0)
    private val videoHeight = mutableIntStateOf(0)
    private val sourceLabel = mutableStateOf("Stream")
    private val droppedFrames = mutableIntStateOf(0)

    private val imageBitmap = mutableStateOf<Bitmap?>(null)
    private val isFav = mutableStateOf(false)
    private val isPinned = mutableStateOf(false)

    // Subtitles
    private val subTracks = mutableStateListOf<SubtitleTrack>()
    private val activeSubIndex = mutableIntStateOf(-1)
    private val subOffsetMs = mutableLongStateOf(0L)
    private val subScale = mutableFloatStateOf(1f)
    private val currentSubText = mutableStateOf("")

    // Gesture feedback pill
    private val indicatorText = mutableStateOf("")
    private var indicatorJob: Job? = null
    private var hideCtlJob: Job? = null
    private var loadMediaJob: Job? = null
    private var lastSavedPosMs = 0L
    private var lastSaveTimeMs = 0L

    private val subPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadLocalSubtitle(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val b = bridge
        if (b == null || b.playlist.isEmpty()) {
            finish()
            return
        }

        if (app.prefs.flagSecure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        speed.floatValue = app.prefs.playbackSpeed
        autoNext.value = app.prefs.autoNext
        resumeOn.value = app.prefs.resumePlayback
        subScale.floatValue = app.prefs.subtitleScale
        currentIndex.intValue = b.startIndex.coerceIn(0, b.playlist.lastIndex)

        initExoPlayer()
        loadCurrentFile()
        startTicker()

        setContent {
            XDriveTheme(darkTheme = true) {
                PlayerScreen()
            }
        }
    }

    private fun initExoPlayer() {
        val player = ExoPlayer.Builder(this).build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying.value = playing
                if (playing) scheduleHideControls() else showControls.value = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        durationMs.longValue = player.duration.coerceAtLeast(0L)
                        statusMsg.value = ""
                    }
                    Player.STATE_BUFFERING -> {
                        if (statusMsg.value.isBlank()) statusMsg.value = "Buffering…"
                    }
                    Player.STATE_ENDED -> {
                        saveCurrentProgress(force = true)
                        if (autoNext.value && !loopOn.value) {
                            navigate(1)
                        }
                    }
                    else -> {}
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                videoWidth.intValue = size.width
                videoHeight.intValue = size.height
            }

            override fun onPlayerError(error: PlaybackException) {
                statusMsg.value = "Gagal memutar (${error.errorCodeName}), memeriksa penyebab…"
                val f = currentFile() ?: return
                val tok = bridge?.tokenProvider?.invoke(f.acc) ?: return
                scope.launch {
                    val diag = app.driveApi.probeMedia(f.id, tok)
                    statusMsg.value = "Diagnosa: $diag"
                }
            }
        })
        exoPlayer = player
        mediaSession = MediaSession.Builder(this, player).build()
    }

    private fun currentFile(): DriveFile? {
        val b = bridge ?: return null
        return b.playlist.getOrNull(currentIndex.intValue)
    }

    private fun loadCurrentFile() {
        val b = bridge ?: return
        val f = currentFile() ?: return

        loadMediaJob?.cancel()

        imageBitmap.value = null
        positionMs.longValue = 0L
        durationMs.longValue = 0L
        bufferedMs.longValue = 0L
        lastSavedPosMs = 0L
        statusMsg.value = ""
        subTracks.clear()
        activeSubIndex.intValue = -1
        currentSubText.value = ""
        subOffsetMs.longValue = 0L
        resumeBannerMs.longValue = 0L
        videoWidth.intValue = 0
        videoHeight.intValue = 0
        droppedFrames.intValue = 0
        isFav.value = b.isFavorite(f)
        isPinned.value = b.isPinned(f)
        b.onFileOpened(f)

        val player = exoPlayer ?: return
        player.stop()
        player.clearMediaItems()

        if (f.isImage) {
            sourceLabel.value = "Gambar"
            loadImage(f)
            return
        }
        if (!f.isMedia) {
            sourceLabel.value = "Dokumen"
            statusMsg.value = "Jenis file ini tidak bisa dibuka di dalam aplikasi." +
                if (app.prefs.downloadEnabled) " Gunakan tombol Unduh." else ""
            return
        }

        val pinned = app.cacheManager.isPinnedComplete(f.id)
        val token = b.tokenProvider(f.acc)
        if (!pinned && token.isNullOrBlank()) {
            statusMsg.value = "Akun belum tersambung. Tutup dan sambung ulang akun."
            return
        }

        val resumeMs = if (resumeOn.value) b.getResumePositionMs(f) else 0L
        if (resumeMs >= 5_000L) resumeBannerMs.longValue = resumeMs

        val metadata = MediaMetadata.Builder()
            .setTitle(f.name)
            .setArtist(b.accountLabelProvider(f.acc))
            .build()

        val mediaSource = if (pinned) {
            sourceLabel.value = "Offline"
            val diskFile = app.cacheManager.pinFileOnDisk(f.id)
            val factory = DefaultDataSource.Factory(this)
            ProgressiveMediaSource.Factory(factory)
                .createMediaSource(MediaItem.Builder().setUri(Uri.fromFile(diskFile)).setMediaMetadata(metadata).build())
        } else {
            sourceLabel.value = if (app.prefs.cacheLimitBytes > 0L) "Stream + Cache" else "Stream"
            val okFactory = OkHttpDataSource.Factory(app.driveApi.http)
                .setDefaultRequestProperties(mapOf("Authorization" to "Bearer $token"))
            val cache = app.cacheManager.getSimpleCache()
            val dsFactory = if (cache != null) {
                CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(okFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            } else {
                okFactory
            }
            val uri = Uri.parse(DriveApiClient.mediaUrl(f.id))
            ProgressiveMediaSource.Factory(dsFactory)
                .createMediaSource(MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build())
        }

        player.repeatMode = if (loopOn.value) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.playbackParameters = PlaybackParameters(speed.floatValue)
        player.setMediaSource(mediaSource)
        if (resumeMs >= 5_000L) player.seekTo(resumeMs)
        player.prepare()
        player.playWhenReady = true
        statusMsg.value = "Memuat…"
        showControls.value = true
        scheduleHideControls()

        if (f.isVideo && !token.isNullOrBlank()) {
            loadDriveSubtitles(f, token)
        }
    }

    private fun loadImage(f: DriveFile) {
        val token = bridge?.tokenProvider?.invoke(f.acc) ?: return
        if (f.size > 60L * 1024L * 1024L) {
            statusMsg.value = "Gambar ${Formatters.bytes(f.size)} terlalu besar. Gunakan Unduh."
            return
        }
        statusMsg.value = "Memuat gambar…"
        loadMediaJob = scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url(DriveApiClient.mediaUrl(f.id))
                        .header("Authorization", "Bearer $token")
                        .build()
                    val bytes = app.driveApi.http.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}")
                        res.body?.bytes() ?: ByteArray(0)
                    }
                    decodeSampledBitmap(bytes, 2048, 2048)
                }
                imageBitmap.value = bmp
                statusMsg.value = if (bmp == null) "Gagal mendekode gambar." else ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusMsg.value = "Gagal memuat gambar: ${e.message}"
            }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqW: Int, reqH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > reqW * 2 || opts.outHeight / sample > reqH * 2) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    private fun loadDriveSubtitles(f: DriveFile, token: String) {
        val parent = f.parents.firstOrNull() ?: return
        val base = f.name.substringBeforeLast('.').replace("'", "\\'")
        scope.launch {
            try {
                val acc = DriveAccount(f.acc, token, Long.MAX_VALUE, 0, 0, 0)
                val q = "trashed=false and '$parent' in parents and (name contains '.srt' or name contains '.vtt')"
                val res = app.driveApi.listFiles(acc, q, "name", pageSize = 20)
                val matches = res.files.filter {
                    val nm = it.name.lowercase()
                    (nm.endsWith(".srt") || nm.endsWith(".vtt")) &&
                        nm.startsWith(base.lowercase().take(12))
                }
                matches.forEach { sf ->
                    val raw = app.driveApi.fetchText(DriveApiClient.mediaUrl(sf.id), token)
                    val cues = SubtitleParser.parse(SubtitleParser.decodeBytes(raw))
                    if (cues.isNotEmpty()) {
                        subTracks.add(
                            SubtitleTrack(
                                id = sf.id,
                                acc = sf.acc,
                                label = sf.name.substringBeforeLast('.').take(20),
                                cues = cues
                            )
                        )
                    }
                }
                if (subTracks.isNotEmpty() && app.prefs.autoSubtitle) {
                    activeSubIndex.intValue = 0
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun loadLocalSubtitle(uri: Uri) {
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                }
                val cues = SubtitleParser.parse(SubtitleParser.decodeBytes(bytes))
                if (cues.isEmpty()) {
                    Toast.makeText(this@PlayerActivity, "Subtitle tidak terbaca.", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                subTracks.add(
                    SubtitleTrack(
                        id = "local_${System.currentTimeMillis()}",
                        acc = "",
                        label = "Lokal ${subTracks.size + 1}",
                        cues = cues
                    )
                )
                activeSubIndex.intValue = subTracks.lastIndex
                Toast.makeText(this@PlayerActivity, "Subtitle dimuat (${cues.size} baris).", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@PlayerActivity, "Gagal membaca subtitle: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startTicker() {
        scope.launch {
            while (isActive) {
                val p = exoPlayer
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.coerceAtLeast(0L)
                    positionMs.longValue = pos
                    if (dur > 0L) durationMs.longValue = dur
                    bufferedMs.longValue = p.bufferedPosition.coerceAtLeast(0L)
                    droppedFrames.intValue = p.videoDecoderCounters?.droppedBufferCount ?: 0

                    val idx = activeSubIndex.intValue
                    currentSubText.value = if (idx in subTracks.indices) {
                        SubtitleParser.cueAt(subTracks[idx].cues, pos, subOffsetMs.longValue)
                    } else ""

                    if (p.isPlaying && System.currentTimeMillis() - lastSaveTimeMs > 10_000L) {
                        saveCurrentProgress(force = false)
                    }
                    val sleep = sleepAtMs.longValue
                    if (sleep > 0L && System.currentTimeMillis() >= sleep) {
                        sleepAtMs.longValue = 0L
                        p.pause()
                        showIndicator("Timer tidur selesai")
                    }
                }
                delay(250L)
            }
        }
    }

    private fun saveCurrentProgress(force: Boolean) {
        val f = currentFile() ?: return
        if (!f.isMedia) return
        val pos = positionMs.longValue
        val dur = durationMs.longValue
        if (!force && kotlin.math.abs(pos - lastSavedPosMs) < 3_000L) return
        lastSavedPosMs = pos
        lastSaveTimeMs = System.currentTimeMillis()
        bridge?.onSavePosition?.invoke(f, pos, dur)
    }

    private fun navigate(delta: Int) {
        val b = bridge ?: return
        val next = currentIndex.intValue + delta
        if (next !in b.playlist.indices) {
            showIndicator(if (delta > 0) "Ini file terakhir" else "Ini file pertama")
            return
        }
        saveCurrentProgress(force = true)
        currentIndex.intValue = next
        loadCurrentFile()
    }

    private fun scheduleHideControls() {
        hideCtlJob?.cancel()
        hideCtlJob = scope.launch {
            delay(3500L)
            if (isPlaying.value && !showMenu.value && !showStats.value) {
                showControls.value = false
            }
        }
    }

    private fun showIndicator(text: String) {
        indicatorText.value = text
        indicatorJob?.cancel()
        indicatorJob = scope.launch {
            delay(900L)
            indicatorText.value = ""
        }
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Toast.makeText(this, "PiP tidak didukung di versi Android ini.", Toast.LENGTH_SHORT).show()
            return
        }
        val builder = PictureInPictureParams.Builder()
        if (app.prefs.pipFollowOrientation && videoWidth.intValue > 0 && videoHeight.intValue > 0) {
            val w = videoWidth.intValue
            val h = videoHeight.intValue
            val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.42f, 2.39f)
            val rational = if (ratio >= 1f) Rational((ratio * 1000).roundToInt(), 1000)
            else Rational(1000, (1000 / ratio).roundToInt())
            builder.setAspectRatio(rational)
        }
        try {
            enterPictureInPictureMode(builder.build())
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal masuk mode mengambang: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFullscreen() {
        val next = !isFullscreen.value
        isFullscreen.value = next
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        if (next) {
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
            if (videoWidth.intValue > videoHeight.intValue) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        } else {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip.value = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            showControls.value = false
            showMenu.value = false
            showStats.value = false
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlaying.value && currentFile()?.isVideo == true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPip()
        }
    }

    override fun onPause() {
        super.onPause()
        saveCurrentProgress(force = true)
    }

    override fun onDestroy() {
        super.onDestroy()
        saveCurrentProgress(force = true)
        scope.cancel()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        bridge?.onPlayerClosed?.invoke()
    }

    @Composable
    private fun PlayerScreen() {
        val context = LocalContext.current
        val b = bridge
        val f = currentFile()
        if (b == null || f == null) return

        var zoom by remember(f.compositeKey) { mutableFloatStateOf(1f) }
        var offsetX by remember(f.compositeKey) { mutableFloatStateOf(0f) }
        var offsetY by remember(f.compositeKey) { mutableFloatStateOf(0f) }
        var seeking by remember { mutableStateOf(false) }
        var seekValue by remember { mutableFloatStateOf(0f) }
        val audioManager = remember { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
        val screenWidthPx = LocalConfiguration.current.screenWidthDp * resources.displayMetrics.density

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(f.compositeKey, zoom) {
                    if (zoom > 1f) {
                        detectTransformGestures { _, pan, z, _ ->
                            val nz = (zoom * z).coerceIn(1f, 5f)
                            zoom = nz
                            if (nz <= 1f) {
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                offsetX += pan.x
                                offsetY += pan.y
                            }
                        }
                    } else {
                        detectTapGestures(
                            onTap = {
                                if (!isInPip.value) {
                                    showControls.value = !showControls.value
                                    if (showControls.value) scheduleHideControls()
                                }
                            },
                            onDoubleTap = { pos ->
                                if (f.isMedia) {
                                    val back = pos.x < screenWidthPx / 2f
                                    val p = exoPlayer ?: return@detectTapGestures
                                    val target = (p.currentPosition + if (back) -10_000L else 10_000L)
                                        .coerceIn(0L, p.duration.coerceAtLeast(0L))
                                    p.seekTo(target)
                                    showIndicator(if (back) "⏪ -10 dtk" else "⏩ +10 dtk")
                                }
                            }
                        )
                    }
                }
                .pointerInput(f.compositeKey, zoom) {
                    if (zoom <= 1.01f && !isInPip.value && f.isMedia) {
                        detectVerticalDragGestures { change, dragAmount ->
                            val isLeft = change.position.x < screenWidthPx / 2f
                            if (isLeft) {
                                val lp = window.attributes
                                val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                val next = (cur - dragAmount / 600f).coerceIn(0.05f, 1f)
                                lp.screenBrightness = next
                                window.attributes = lp
                                showIndicator("☀ ${(next * 100).roundToInt()}%")
                            } else {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val delta = if (dragAmount < -18f) 1 else if (dragAmount > 18f) -1 else 0
                                if (delta != 0) {
                                    val next = (curVol + delta).coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                    showIndicator("🔊 ${(next * 100 / maxVol.coerceAtLeast(1))}%")
                                }
                            }
                        }
                    }
                }
        ) {
            // Video / Image / Document surface
            when {
                f.isMedia -> {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                player = exoPlayer
                            }
                        },
                        update = { it.player = exoPlayer },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = zoom,
                                scaleY = zoom,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
                f.isImage -> {
                    val bmp = imageBitmap.value
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = f.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = zoom,
                                    scaleY = zoom,
                                    translationX = offsetX,
                                    translationY = offsetY
                                )
                        )
                    } else {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.InsertDriveFile, null, tint = Color.White, modifier = Modifier.size(64.dp))
                        Text(f.name, color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(statusMsg.value, color = Color.LightGray, fontSize = 13.sp, textAlign = TextAlign.Center)
                        if (app.prefs.downloadEnabled) {
                            Button(onClick = { b.onDownload(f) }) {
                                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Unduh file")
                            }
                        }
                    }
                }
            }

            // Subtitle overlay
            if (currentSubText.value.isNotBlank() && !isInPip.value) {
                Text(
                    text = currentSubText.value,
                    color = Color.White,
                    fontSize = (15f * subScale.floatValue).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            horizontal = 16.dp,
                            vertical = if (showControls.value) 118.dp else 28.dp
                        )
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // Center gesture indicator pill
            if (indicatorText.value.isNotBlank() && !isInPip.value) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 74.dp)
                ) {
                    Text(
                        indicatorText.value,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            // Resume banner
            if (resumeBannerMs.longValue > 0L && showControls.value && !isInPip.value) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 118.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Dilanjutkan dari ${Formatters.time(resumeBannerMs.longValue)}",
                            color = Color.White,
                            fontSize = 12.sp
                        )
                        TextButton(
                            onClick = {
                                exoPlayer?.seekTo(0L)
                                b.onClearPosition(f)
                                resumeBannerMs.longValue = 0L
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Dari awal", color = XDriveColors.Accent2, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Stats diagnostic overlay
            if (showStats.value && !isInPip.value) {
                val bufAheadSec = ((bufferedMs.longValue - positionMs.longValue).coerceAtLeast(0L)) / 1000.0
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.8f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 72.dp, start = 12.dp)
                ) {
                    Text(
                        text = buildString {
                            appendLine("Sumber   : ${sourceLabel.value}")
                            appendLine("Resolusi : ${videoWidth.intValue}×${videoHeight.intValue}")
                            appendLine("Ukuran   : ${Formatters.bytes(f.size)}")
                            appendLine("Buffer   : ${String.format("%.1f", bufAheadSec)} dtk")
                            appendLine("Kecepatan: ${speed.floatValue}×")
                            append("Drop frm : ${droppedFrames.intValue}")
                        },
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Top & Bottom HUD Controls
            AnimatedVisibility(
                visible = showControls.value && !isInPip.value,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { navigate(-1) }) {
                            Icon(Icons.Rounded.ChevronLeft, "Sebelumnya", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = f.name,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${currentIndex.intValue + 1}/${b.playlist.size}" +
                                    if (statusMsg.value.isNotBlank()) " • ${statusMsg.value}" else "",
                                color = Color.LightGray,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { navigate(1) }) {
                            Icon(Icons.Rounded.ChevronRight, "Berikutnya", tint = Color.White)
                        }
                        IconButton(onClick = {
                            b.onToggleFavorite(f)
                            isFav.value = b.isFavorite(f)
                        }) {
                            Icon(
                                if (isFav.value) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                "Favorit",
                                tint = if (isFav.value) Color(0xFFFFB84D) else Color.White
                            )
                        }
                        if (f.isMedia) {
                            IconButton(onClick = {
                                b.onTogglePin(f)
                                isPinned.value = b.isPinned(f)
                            }) {
                                Icon(
                                    if (isPinned.value) Icons.Rounded.OfflinePin else Icons.Rounded.PushPin,
                                    "Offline",
                                    tint = if (isPinned.value) XDriveColors.Accent2 else Color.White
                                )
                            }
                        }
                        if (app.prefs.downloadEnabled) {
                            IconButton(onClick = { b.onDownload(f) }) {
                                Icon(Icons.Rounded.Download, "Unduh", tint = Color.White)
                            }
                        }
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.Rounded.Close, "Tutup", tint = Color.White)
                        }
                    }

                    // Bottom bar (media controls)
                    if (f.isMedia) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            val dur = durationMs.longValue.coerceAtLeast(1L)
                            val displayPos = if (seeking) (seekValue * dur).toLong() else positionMs.longValue
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Formatters.time(displayPos), color = Color.White, fontSize = 11.sp)
                                Slider(
                                    value = if (seeking) seekValue else (positionMs.longValue.toFloat() / dur).coerceIn(0f, 1f),
                                    onValueChange = {
                                        seeking = true
                                        seekValue = it
                                    },
                                    onValueChangeFinished = {
                                        exoPlayer?.seekTo((seekValue * dur).toLong())
                                        seeking = false
                                        scheduleHideControls()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp)
                                )
                                Text(Formatters.time(durationMs.longValue), color = Color.White, fontSize = 11.sp)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(onClick = {
                                    exoPlayer?.let { it.seekTo((it.currentPosition - 10_000L).coerceAtLeast(0L)) }
                                }) { Icon(Icons.Rounded.Replay10, "-10s", tint = Color.White) }
                                IconButton(onClick = {
                                    exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() }
                                }) {
                                    Icon(
                                        if (isPlaying.value) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        "Putar/Jeda",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                IconButton(onClick = {
                                    exoPlayer?.let { it.seekTo((it.currentPosition + 10_000L).coerceAtMost(it.duration.coerceAtLeast(0L))) }
                                }) { Icon(Icons.Rounded.Forward10, "+10s", tint = Color.White) }

                                TextButton(onClick = {
                                    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
                                    val next = speeds[(speeds.indexOf(speed.floatValue) + 1) % speeds.size]
                                    speed.floatValue = next
                                    app.prefs.playbackSpeed = next
                                    exoPlayer?.playbackParameters = PlaybackParameters(next)
                                }) {
                                    Text("${if (speed.floatValue % 1f == 0f) speed.floatValue.toInt() else speed.floatValue}×", color = Color.White)
                                }
                                IconButton(onClick = { zoom = (zoom / 1.4f).coerceAtLeast(1f); if (zoom <= 1f) { offsetX = 0f; offsetY = 0f } }) {
                                    Icon(Icons.Rounded.ZoomOut, "Perkecil", tint = Color.White)
                                }
                                IconButton(onClick = { zoom = (zoom * 1.4f).coerceAtMost(5f) }) {
                                    Icon(Icons.Rounded.ZoomIn, "Perbesar", tint = Color.White)
                                }
                                IconButton(onClick = { showStats.value = !showStats.value }) {
                                    Icon(Icons.Rounded.Info, "Info", tint = if (showStats.value) XDriveColors.Accent2 else Color.White)
                                }
                                IconButton(onClick = { showMenu.value = true }) {
                                    Icon(Icons.Rounded.MoreHoriz, "Menu", tint = Color.White)
                                }
                                if (f.isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    IconButton(onClick = { enterPip() }) {
                                        Icon(Icons.Rounded.PictureInPictureAlt, "PiP", tint = Color.White)
                                    }
                                }
                                IconButton(onClick = { toggleFullscreen() }) {
                                    Icon(
                                        if (isFullscreen.value) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        "Layar penuh",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Playback settings dialog
            if (showMenu.value) {
                AlertDialog(
                    onDismissRequest = { showMenu.value = false },
                    title = { Text("Pengaturan putar") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Kecepatan", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { sp ->
                                    FilterChip(
                                        selected = speed.floatValue == sp,
                                        onClick = {
                                            speed.floatValue = sp
                                            app.prefs.playbackSpeed = sp
                                            exoPlayer?.playbackParameters = PlaybackParameters(sp)
                                        },
                                        label = { Text("${sp}×", fontSize = 12.sp) }
                                    )
                                }
                            }
                            Text("Timer tidur", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0 to "Mati", 15 to "15 mnt", 30 to "30 mnt", 45 to "45 mnt", 60 to "60 mnt").forEach { (m, lbl) ->
                                    FilterChip(
                                        selected = (m == 0 && sleepAtMs.longValue == 0L),
                                        onClick = {
                                            sleepAtMs.longValue = if (m == 0) 0L else System.currentTimeMillis() + m * 60_000L
                                            showIndicator(if (m == 0) "Timer tidur mati" else "Tidur dalam $m mnt")
                                        },
                                        label = { Text(lbl, fontSize = 12.sp) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Putar otomatis berikutnya", fontSize = 13.sp)
                                Switch(checked = autoNext.value, onCheckedChange = { autoNext.value = it; app.prefs.autoNext = it })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Ulangi file ini", fontSize = 13.sp)
                                Switch(checked = loopOn.value, onCheckedChange = {
                                    loopOn.value = it
                                    exoPlayer?.repeatMode = if (it) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Lanjutkan posisi terakhir", fontSize = 13.sp)
                                Switch(checked = resumeOn.value, onCheckedChange = { resumeOn.value = it; app.prefs.resumePlayback = it })
                            }
                            HorizontalDivider()
                            Text("Subtitle (${if (activeSubIndex.intValue >= 0) "Aktif" else "Mati"})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = activeSubIndex.intValue < 0,
                                    onClick = { activeSubIndex.intValue = -1 },
                                    label = { Text("Mati", fontSize = 12.sp) }
                                )
                                subTracks.forEachIndexed { idx, t ->
                                    FilterChip(
                                        selected = activeSubIndex.intValue == idx,
                                        onClick = { activeSubIndex.intValue = idx },
                                        label = { Text(t.label, fontSize = 12.sp) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { subOffsetMs.longValue -= 500L }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("−0,5s", fontSize = 11.sp) }
                                OutlinedButton(onClick = { subOffsetMs.longValue += 500L }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("+0,5s", fontSize = 11.sp) }
                                OutlinedButton(onClick = { subScale.floatValue = (subScale.floatValue - 0.15f).coerceAtLeast(0.6f); app.prefs.subtitleScale = subScale.floatValue }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("A−", fontSize = 11.sp) }
                                OutlinedButton(onClick = { subScale.floatValue = (subScale.floatValue + 0.15f).coerceAtMost(2f); app.prefs.subtitleScale = subScale.floatValue }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("A+", fontSize = 11.sp) }
                            }
                            OutlinedButton(
                                onClick = {
                                    bridge?.onGraceLock?.invoke(60_000L)
                                    subPicker.launch(arrayOf("*/*"))
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Muat subtitle dari perangkat (.srt/.vtt)")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showMenu.value = false }) { Text("Tutup") }
                    }
                )
            }
        }
    }
}
