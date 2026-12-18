package dev.margbug.myhongguo.ui.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeMute
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.bridge.PlaybackLease
import dev.margbug.myhongguo.bridge.PosterLoader
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Danmaku
import dev.margbug.myhongguo.model.DanmakuPage
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Season
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.formatClock
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PlayerPanel { EPISODES, OPTIONS, SPEED, QUALITY, DANMAKU, SLEEP }
private enum class LandscapeAdjustment { BRIGHTNESS, VOLUME }

private val PLAYBACK_SPEEDS = listOf(3f, 2.5f, 2f, 1.75f, 1.5f, 1.25f, 1f, 0.75f)
private val PLAYBACK_QUALITIES = listOf("auto", "360p", "480p", "540p", "720p", "1080p")

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    selection: PlayerSelection,
    library: WatchLibrary,
    settings: AppSettings,
    isFeed: Boolean = false,
    isActive: Boolean = true,
    onClose: (() -> Unit)? = null,
    onOpenFullStory: ((PlayerSelection) -> Unit)? = null,
    onOpenDetail: ((Series) -> Unit)? = null,
    onFeedSwipe: (suspend (Int) -> PlayerSelection?)? = null,
    onFullscreenChange: ((Boolean) -> Unit)? = null,
    onScrubbingChange: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var currentSelection by remember(selection.id) { mutableStateOf(selection) }
    var currentEpisode by remember(selection.id) { mutableStateOf(selection.initial) }
    var qualityOverride by remember { mutableStateOf<String?>(null) }
    val quality = qualityOverride ?: settings.quality

    var speed by remember { mutableFloatStateOf(1f) }
    var holdingSpeed by remember { mutableStateOf(false) }
    val effectiveSpeed = if (holdingSpeed) 2f else speed

    var wantsPlayback by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var renderedFirstFrame by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var playerGeneration by remember { mutableIntStateOf(0) }
    var decoderRecoveredForEp by remember { mutableStateOf<String?>(null) }
    var networkRecoveredForEp by remember { mutableStateOf<String?>(null) }

    var positionSec by remember { mutableDoubleStateOf(0.0) }
    var durationSec by remember { mutableDoubleStateOf(currentEpisode.seconds.coerceAtLeast(0.0)) }
    var videoRatio by remember { mutableFloatStateOf(9f / 16f) }

    var fullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(false) }
    var controlsLocked by remember { mutableStateOf(false) }
    var cleanMode by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf<PlayerPanel?>(null) }

    var landscapeAdjustment by remember { mutableStateOf<LandscapeAdjustment?>(null) }
    var adjustmentDragging by remember { mutableStateOf(false) }
    var brightnessLevel by remember { mutableFloatStateOf(readInitialBrightness(activity, context)) }
    var volumeLevel by remember { mutableFloatStateOf(readMediaVolume(audioManager)) }

    var scrubbing by remember { mutableStateOf(false) }
    var scrubTargetSec by remember { mutableDoubleStateOf(0.0) }
    var seekHudSec by remember { mutableStateOf<Double?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var sleepMinutes by remember { mutableStateOf<Int?>(null) }

    var verticalSwipeOffset by remember { mutableFloatStateOf(0f) }
    var switchingFeed by remember { mutableStateOf(false) }

    val danmakuItems = remember { mutableStateListOf<Danmaku>() }
    var danmakuEpisodeId by remember { mutableStateOf<String?>(null) }
    var danmakuCursor by remember { mutableStateOf("") }
    var danmakuHasMore by remember { mutableStateOf(false) }
    var danmakuTotal by remember { mutableIntStateOf(0) }

    var seasons by remember { mutableStateOf<List<Season>>(emptyList()) }
    var currentLease by remember { mutableStateOf<PlaybackLease?>(null) }
    var prefetchedLease by remember { mutableStateOf<Pair<String, PlaybackLease>?>(null) }
    var lastSavedPos by remember { mutableDoubleStateOf(0.0) }

    var controlsHideJob by remember { mutableStateOf<Job?>(null) }
    var adjustmentHideJob by remember { mutableStateOf<Job?>(null) }
    var toastJob by remember { mutableStateOf<Job?>(null) }
    var sleepJob by remember { mutableStateOf<Job?>(null) }

    var lifecycleStarted by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }

    val selectedIndex = remember(currentSelection, currentEpisode) {
        currentSelection.episodes.indexOfFirst { it.id == currentEpisode.id }.coerceAtLeast(0)
    }
    val previousEpisode = currentSelection.episodes.getOrNull(selectedIndex - 1)
    val nextEpisode = currentSelection.episodes.getOrNull(selectedIndex + 1)

    val latestIsActive by rememberUpdatedState(isActive)
    val latestWantsPlayback by rememberUpdatedState(wantsPlayback)
    val latestEpisode by rememberUpdatedState(currentEpisode)
    val latestSelection by rememberUpdatedState(currentSelection)
    val latestDuration by rememberUpdatedState(durationSec)
    val latestPosition by rememberUpdatedState(positionSec)

    // Preload series poster as dimmed placeholder before first video frame renders.
    val coverUrl = currentSelection.series.coverURL
    var coverBitmap by remember(coverUrl) { mutableStateOf(PosterLoader.cached(coverUrl)) }
    LaunchedEffect(coverUrl) {
        if (coverUrl.isNotBlank() && coverBitmap == null) {
            coverBitmap = PosterLoader.load(coverUrl)
        }
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        toastMessage = msg
        toastJob = scope.launch {
            delay(2000)
            toastMessage = null
        }
    }

    fun saveProgress(force: Boolean = true, finished: Boolean = false) {
        val ep = latestEpisode
        val p = exoPlayer
        val pos = if (p != null) (p.currentPosition / 1000.0).coerceAtLeast(0.0) else latestPosition
        val dur = if (latestDuration > 0.0) latestDuration else ep.seconds
        val normalized = if (dur > 0.0 && pos >= dur - 1.0) 0.0 else pos
        library.record(
            series = latestSelection.series,
            episode = ep,
            seconds = normalized,
            duration = dur,
            force = force,
            finished = finished || (dur > 0.0 && pos >= dur - 5.0),
        )
    }

    fun scheduleControlsHide() {
        controlsHideJob?.cancel()
        if (!fullscreen || !controlsVisible || activePanel != null || adjustmentDragging || scrubbing) return
        controlsHideJob = scope.launch {
            delay(2800)
            if (!adjustmentDragging && !scrubbing && activePanel == null) {
                controlsVisible = false
            }
        }
    }

    fun scheduleAdjustmentHide(delayMs: Long = 1400L) {
        adjustmentHideJob?.cancel()
        adjustmentHideJob = scope.launch {
            delay(delayMs)
            if (!adjustmentDragging) {
                landscapeAdjustment = null
                if (controlsVisible) scheduleControlsHide()
            }
        }
    }

    fun setFullscreenMode(enabled: Boolean) {
        fullscreen = enabled
        onFullscreenChange?.invoke(enabled)
        if (!enabled) {
            controlsLocked = false
            landscapeAdjustment = null
            adjustmentDragging = false
            controlsVisible = false
        } else {
            controlsVisible = true
            scheduleControlsHide()
        }
        activity?.let { act ->
            runCatching {
                val landscape = enabled && videoRatio > 1.0f
                act.requestedOrientation = if (landscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (enabled) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    fun switchToEpisode(ep: Episode) {
        if (ep.id == currentEpisode.id) return
        saveProgress(force = true)
        currentEpisode = ep
        durationSec = ep.seconds.coerceAtLeast(0.0)
        positionSec = library.savedPosition(currentSelection.series.id, ep.id)
        lastSavedPos = positionSec
        wantsPlayback = true
        ready = false
        renderedFirstFrame = false
        failure = null
        decoderRecoveredForEp = null
        networkRecoveredForEp = null
        activePanel = null
    }

    fun togglePlayback() {
        wantsPlayback = !wantsPlayback
        val p = exoPlayer ?: return
        if (wantsPlayback) {
            p.playWhenReady = true
            p.play()
            if (fullscreen && controlsVisible) scheduleControlsHide()
        } else {
            p.pause()
            saveProgress(force = true)
        }
    }

    fun seekToSec(targetSec: Double) {
        val clamped = targetSec.coerceIn(0.0, durationSec.coerceAtLeast(0.0))
        positionSec = clamped
        exoPlayer?.seekTo((clamped * 1000.0).toLong())
        saveProgress(force = true)
    }

    fun applyBrightness(level: Float) {
        val clamped = level.coerceIn(0.01f, 1f)
        brightnessLevel = clamped
        activity?.window?.let { win ->
            runCatching {
                val params = win.attributes
                params.screenBrightness = clamped
                win.attributes = params
            }
        }
    }

    fun applyVolume(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        volumeLevel = clamped
        val am = audioManager ?: return
        runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (clamped * max).roundToInt().coerceIn(0, max)
            // Flag 0 updates system media volume silently without popping system volume HUD.
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    fun loadDanmaku(startSec: Double, reset: Boolean) {
        val ep = currentEpisode
        val seriesId = currentSelection.series.id
        if (seriesId.isEmpty() || ep.id.isEmpty()) return
        scope.launch {
            runCatching {
                HongguoApi.call<DanmakuPage>(
                    BridgeRequest(
                        action = "danmaku",
                        seriesID = seriesId,
                        episodeID = ep.id,
                        startMS = if (reset) (startSec.coerceAtLeast(0.0) * 1000.0).toLong() else null,
                        cursor = if (reset) "" else danmakuCursor,
                    )
                )
            }.onSuccess { page ->
                if (latestEpisode.id != ep.id) return@onSuccess
                if (reset) danmakuItems.clear()
                val incoming = page.items.orEmpty().filter { it.text.isNotBlank() }
                val existingIds = danmakuItems.map { it.id }.toHashSet()
                danmakuItems.addAll(incoming.filter { existingIds.add(it.id) })
                danmakuItems.sortBy { it.at }
                danmakuEpisodeId = ep.id
                danmakuCursor = page.cursor
                danmakuHasMore = page.hasMore && page.cursor.isNotEmpty()
                page.total?.let { if (it > danmakuTotal) danmakuTotal = it }
            }
        }
    }

    LaunchedEffect(selection.id) {
        currentSelection = selection
        currentEpisode = selection.initial
        durationSec = selection.initial.seconds.coerceAtLeast(0.0)
        positionSec = library.savedPosition(selection.series.id, selection.initial.id)
        lastSavedPos = positionSec
        wantsPlayback = true
        ready = false
        renderedFirstFrame = false
        failure = null
        decoderRecoveredForEp = null
        networkRecoveredForEp = null
    }

    LaunchedEffect(scrubbing) {
        onScrubbingChange?.invoke(scrubbing)
    }

    // Keep screen awake during active playback.
    DisposableEffect(activity, isActive) {
        if (isActive) {
            runCatching { activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        onDispose {
            runCatching { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }

    // Observe Activity lifecycle without blocking Main Thread on JNI socket probes.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    lifecycleStarted = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    lifecycleStarted = true
                    scope.launch {
                        val alive = HongguoApi.checkMediaAliveAsync()
                        if (!alive && latestIsActive && latestWantsPlayback) {
                            attempt += 1
                        }
                    }
                    if (latestIsActive && latestWantsPlayback && ready) {
                        exoPlayer?.play()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    saveProgress(force = true)
                    exoPlayer?.pause()
                }
                Lifecycle.Event.ON_STOP -> {
                    saveProgress(force = true)
                    lifecycleStarted = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Single-active-decoder discipline: hold ExoPlayer ONLY while active and in foreground.
    // Releases hardware MediaCodec decoders immediately when covered by standalone player,
    // switched to another tab, or backgrounded (prevents dual-decoder SoC crashes!).
    val shouldOwnPlayer = isActive && lifecycleStarted
    DisposableEffect(shouldOwnPlayer, playerGeneration) {
        if (!shouldOwnPlayer) {
            onDispose { }
        } else {
            val built = runCatching { buildMuYbabyExoPlayer(context) }.getOrElse { err ->
                failure = "播放器初始化失败：${err.message ?: err.javaClass.simpleName}"
                isBuffering = false
                null
            }
            if (built == null) {
                onDispose { }
            } else {
                val listener = object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        isBuffering = state == Player.STATE_BUFFERING
                        if (state == Player.STATE_READY) {
                            ready = true
                            val durMs = built.duration
                            if (durMs > 0) durationSec = durMs / 1000.0
                        } else if (state == Player.STATE_ENDED) {
                            saveProgress(force = true, finished = true)
                            val eps = latestSelection.episodes
                            val curEp = latestEpisode
                            val nxt = eps.getOrNull(eps.indexOfFirst { it.id == curEp.id } + 1)
                            if ((isFeed || settings.autoplay) && nxt != null) {
                                switchToEpisode(nxt)
                            } else if (!isFeed && settings.autoplay && settings.autoplayNextSeason) {
                                val nextSeason = Season.nextAfter(latestSelection.series.id, seasons)?.first
                                if (nextSeason != null && !nextSeason.isUpcoming) {
                                    scope.launch {
                                        runCatching {
                                            val nextEps = HongguoApi.items<Episode>(
                                                BridgeRequest(action = "episodes", seriesID = nextSeason.id)
                                            )
                                            if (nextEps.isNotEmpty()) {
                                                currentSelection = PlayerSelection(
                                                    series = nextSeason.toSeries(),
                                                    episodes = nextEps,
                                                    initial = nextEps.first(),
                                                )
                                                currentEpisode = nextEps.first()
                                                wantsPlayback = true
                                                showToast("已自动连播下一季：${nextSeason.displayLabel(-1)}")
                                            }
                                        }
                                    }
                                } else {
                                    wantsPlayback = false
                                    showToast("全剧播放完毕")
                                }
                            } else {
                                wantsPlayback = false
                            }
                        }
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onRenderedFirstFrame() {
                        renderedFirstFrame = true
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        resolveVideoAspectRatio(videoSize)?.let { videoRatio = it }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        isBuffering = false
                        val epKey = "${latestEpisode.id}:$quality"
                        when {
                            isDecoderRecoveryError(error) && decoderRecoveredForEp != epKey -> {
                                decoderRecoveredForEp = epKey
                                failure = null
                                isBuffering = true
                                playerGeneration += 1
                            }
                            isNetworkOrIoError(error) && networkRecoveredForEp != epKey -> {
                                networkRecoveredForEp = epKey
                                failure = null
                                isBuffering = true
                                scope.launch {
                                    HongguoApi.resetMediaAndWait()
                                    attempt += 1
                                }
                            }
                            else -> {
                                failure = "视频播放失败（${error.errorCodeName}），请重试"
                            }
                        }
                    }
                }
                built.addListener(listener)
                built.playbackParameters = PlaybackParameters(effectiveSpeed)
                exoPlayer = built

                onDispose {
                    saveProgress(force = true)
                    exoPlayer = null
                    isPlaying = false
                    ready = false
                    renderedFirstFrame = false
                    runCatching {
                        built.removeListener(listener)
                        built.clearVideoSurface()
                        built.stop()
                        built.release()
                    }
                    currentLease?.release()
                    currentLease = null
                }
            }
        }
    }

    // Final cleanup when leaving PlayerScreen completely.
    DisposableEffect(Unit) {
        onDispose {
            controlsHideJob?.cancel()
            adjustmentHideJob?.cancel()
            toastJob?.cancel()
            sleepJob?.cancel()
            if (fullscreen) setFullscreenMode(false)
            prefetchedLease?.second?.release()
            prefetchedLease = null
        }
    }

    // Apply playback speed dynamically.
    LaunchedEffect(exoPlayer, effectiveSpeed) {
        exoPlayer?.playbackParameters = PlaybackParameters(effectiveSpeed)
    }

    // Load seasons for standalone player.
    LaunchedEffect(isFeed, currentSelection.series.id) {
        if (!isFeed && currentSelection.series.id.isNotEmpty()) {
            runCatching {
                HongguoApi.items<Season>(BridgeRequest(action = "seasons", seriesID = currentSelection.series.id))
            }.onSuccess { seasons = it }
        }
    }

    // Resolve and play episode through Go loopback proxy with explicit MediaSource + Proxy.NO_PROXY OkHttp.
    LaunchedEffect(exoPlayer, currentEpisode.id, quality, attempt) {
        val player = exoPlayer ?: return@LaunchedEffect
        val ep = currentEpisode
        val resumeSec = if (positionSec > 1.0) positionSec else library.savedPosition(currentSelection.series.id, ep.id)
        ready = false
        renderedFirstFrame = false
        isBuffering = true
        failure = null
        danmakuItems.clear()
        danmakuEpisodeId = null
        danmakuTotal = 0

        var freshLease: PlaybackLease? = null
        try {
            val cacheKey = "${ep.id}:$quality"
            val lease = if (prefetchedLease?.first == cacheKey) {
                prefetchedLease!!.second.also { prefetchedLease = null }
            } else {
                HongguoApi.play(ep, quality)
            }
            freshLease = lease
            val oldLease = currentLease
            currentLease = lease
            freshLease = null

            val mediaSource = buildLoopbackMediaSource(lease.url)
            val startPosMs = if (resumeSec > 1.0 && (ep.seconds <= 0 || resumeSec < ep.seconds - 2.0)) {
                (resumeSec * 1000.0).toLong()
            } else {
                0L
            }
            positionSec = startPosMs / 1000.0
            player.setMediaSource(mediaSource, startPosMs)
            player.playbackParameters = PlaybackParameters(effectiveSpeed)
            player.playWhenReady = wantsPlayback
            player.prepare()
            oldLease?.release()

            if (settings.showDanmaku) {
                loadDanmaku(positionSec, reset = true)
            }
        } catch (ce: CancellationException) {
            freshLease?.release()
            throw ce
        } catch (e: Throwable) {
            freshLease?.release()
            isBuffering = false
            failure = e.message ?: "无法解析播放地址"
        }
    }

    // Prefetch next episode lease once current episode is ready.
    LaunchedEffect(ready, nextEpisode?.id, quality, shouldOwnPlayer) {
        val nxt = nextEpisode ?: return@LaunchedEffect
        if (!ready || !shouldOwnPlayer) return@LaunchedEffect
        val key = "${nxt.id}:$quality"
        if (prefetchedLease?.first == key) return@LaunchedEffect
        runCatching { HongguoApi.play(nxt, quality) }.onSuccess { lease ->
            prefetchedLease?.second?.release()
            prefetchedLease = key to lease
        }
    }

    // Periodic progress polling & checkpoint saving.
    LaunchedEffect(exoPlayer, shouldOwnPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        if (!shouldOwnPlayer) return@LaunchedEffect
        while (true) {
            if (ready && !scrubbing) {
                val pos = (player.currentPosition / 1000.0).coerceAtLeast(0.0)
                positionSec = pos
                val dur = player.duration
                if (dur > 0) durationSec = dur / 1000.0
                if (abs(pos - lastSavedPos) >= 5.0) {
                    saveProgress(force = false)
                    lastSavedPos = pos
                }
                if (settings.showDanmaku && danmakuHasMore && danmakuEpisodeId == currentEpisode.id) {
                    val maxAt = danmakuItems.maxOfOrNull { it.seconds } ?: 0.0
                    if (pos + 12.0 >= maxAt) loadDanmaku(pos, reset = false)
                }
            }
            delay(350)
        }
    }

    // Handle system back button cleanly.
    BackHandler(enabled = activePanel != null || fullscreen || (!isFeed && onClose != null)) {
        when {
            activePanel != null -> activePanel = null
            fullscreen -> setFullscreenMode(false)
            !isFeed -> {
                saveProgress(force = true)
                onClose?.invoke()
            }
        }
    }

    val statusPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (fullscreen && videoRatio > 1f) Color.Black else MuYbabyColors.PortraitBackdrop)
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val isLandscape = maxWidth > maxHeight
        val isWideVideo = videoRatio > 1.05f
        val displayPos = if (scrubbing) scrubTargetSec else positionSec
        val totalEpisodes = maxOf(currentSelection.series.episodeCount, currentSelection.episodes.size)
        val statusText = if (currentSelection.series.releaseStatus == 3) "更新至${totalEpisodes}集" else "全${totalEpisodes}集"

        // 1. Video stage: direct hardware-accelerated TextureView (zero PlayerView XML bloat/crashes)
        val stageRatio = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val zoomFill = isFeed && fullscreen
        val (videoW, videoH) = computeSurfaceSize(
            stageWidth = maxWidth,
            stageHeight = maxHeight,
            stageRatio = stageRatio,
            videoRatio = videoRatio,
            zoomFill = zoomFill,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, verticalSwipeOffset.roundToInt()) },
            contentAlignment = Alignment.Center,
        ) {
            // Subtle poster backdrop while video frame is loading
            val poster = coverBitmap
            if (!renderedFirstFrame && poster != null) {
                Image(
                    bitmap = poster.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(videoW, videoH)
                        .alpha(0.38f),
                )
            }

            VideoTextureSurface(
                player = exoPlayer,
                modifier = Modifier.size(videoW, videoH),
            )
        }

        // 2. Danmaku overlay
        if (settings.showDanmaku && danmakuItems.isNotEmpty() && danmakuEpisodeId == currentEpisode.id && ready) {
            DanmakuCanvas(
                items = danmakuItems,
                positionSec = positionSec,
                lanes = settings.danmakuLanes,
                fontSizeSp = when (settings.danmakuSize) {
                    "小" -> 12f
                    "大" -> 19f
                    else -> 15f
                },
                opacity = settings.danmakuOpacity,
                topOffsetDp = if (isLandscape) 26f else (statusPadding.value + 54f),
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 3. Gesture layer
        //    - Portrait (Feed & Standalone): NO horizontal drag-to-seek in middle area!
        //      Only vertical drag (switch drama / episode), tap (play/pause), long-press edges (2x speed).
        //    - Landscape: single tap toggles controls, double tap toggles play/pause,
        //      horizontal drag seeks, left 30% vertical drag adjusts brightness (left capsule),
        //      right 30% vertical drag adjusts system volume (right capsule), middle 40% switches episode.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLandscape, controlsLocked, activePanel) {
                    detectTapGestures(
                        onTap = {
                            if (activePanel != null) {
                                activePanel = null
                                return@detectTapGestures
                            }
                            if (controlsLocked) return@detectTapGestures
                            if (isLandscape) {
                                if (landscapeAdjustment != null) {
                                    landscapeAdjustment = null
                                    scheduleControlsHide()
                                } else {
                                    controlsVisible = !controlsVisible
                                    if (controlsVisible) scheduleControlsHide()
                                }
                            } else {
                                togglePlayback()
                            }
                        },
                        onDoubleTap = {
                            if (activePanel != null || controlsLocked) return@detectTapGestures
                            if (isLandscape) togglePlayback()
                        },
                        onLongPress = { offset ->
                            if (activePanel != null || controlsLocked || !ready || !wantsPlayback) return@detectTapGestures
                            val sideEdge = widthPx * 0.25f
                            if (offset.x < sideEdge || offset.x > widthPx - sideEdge) {
                                holdingSpeed = true
                            }
                        },
                    )
                }
                .pointerInput(holdingSpeed) {
                    if (!holdingSpeed) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                        holdingSpeed = false
                    }
                }
                .pointerInput(isLandscape, controlsLocked, activePanel, isFeed, currentSelection.id, currentEpisode.id) {
                    if (controlsLocked || activePanel != null) return@pointerInput
                    var mode = 0 // 0=none, 1=landscapeSeek, 2=brightness, 3=volume, 4=verticalPage
                    var startX = 0f
                    var totalDx = 0f
                    var totalDy = 0f
                    var startVal = 0f
                    var startSeekSec = 0.0

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            mode = 0
                            startX = startOffset.x
                            totalDx = 0f
                            totalDy = 0f
                            startVal = 0f
                            startSeekSec = positionSec
                        },
                        onDragEnd = {
                            when (mode) {
                                1 -> {
                                    seekHudSec?.let { seekToSec(it) }
                                    seekHudSec = null
                                }
                                2, 3 -> {
                                    adjustmentDragging = false
                                    if (isLandscape) scheduleAdjustmentHide(1200L)
                                }
                                4 -> {
                                    val threshold = (heightPx * 0.14f).coerceAtMost(240f)
                                    val dir = if (totalDy < 0) 1 else -1
                                    verticalSwipeOffset = 0f
                                    if (abs(totalDy) >= threshold) {
                                        if (isFeed && onFeedSwipe != null && !switchingFeed) {
                                            switchingFeed = true
                                            scope.launch {
                                                try {
                                                    val next = onFeedSwipe(dir)
                                                    if (next != null) {
                                                        saveProgress(force = true)
                                                        currentSelection = next
                                                        currentEpisode = next.initial
                                                        positionSec = 0.0
                                                        durationSec = next.initial.seconds.coerceAtLeast(0.0)
                                                        wantsPlayback = true
                                                        ready = false
                                                        renderedFirstFrame = false
                                                        failure = null
                                                    }
                                                } finally {
                                                    switchingFeed = false
                                                }
                                            }
                                        } else {
                                            val target = if (dir > 0) nextEpisode else previousEpisode
                                            if (target != null) switchToEpisode(target)
                                        }
                                    }
                                }
                            }
                            mode = 0
                        },
                        onDragCancel = {
                            seekHudSec = null
                            verticalSwipeOffset = 0f
                            adjustmentDragging = false
                            if (mode == 2 || mode == 3) scheduleAdjustmentHide(900L)
                            mode = 0
                        },
                        onDrag = { change, dragAmount ->
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                            if (mode == 0 && (abs(totalDx) > 14f || abs(totalDy) > 14f)) {
                                if (abs(totalDx) > abs(totalDy)) {
                                    if (isLandscape && ready && durationSec > 0.0) {
                                        mode = 1
                                        controlsVisible = false
                                    } else {
                                        // Portrait horizontal drag in middle area is intentionally disabled!
                                        mode = -1
                                    }
                                } else {
                                    if (isLandscape) {
                                        val sideZone = widthPx * 0.30f
                                        when {
                                            startX < sideZone -> {
                                                mode = 2
                                                startVal = brightnessLevel
                                                adjustmentDragging = true
                                                adjustmentHideJob?.cancel()
                                                landscapeAdjustment = LandscapeAdjustment.BRIGHTNESS
                                            }
                                            startX > widthPx - sideZone -> {
                                                mode = 3
                                                volumeLevel = readMediaVolume(audioManager)
                                                startVal = volumeLevel
                                                adjustmentDragging = true
                                                adjustmentHideJob?.cancel()
                                                landscapeAdjustment = LandscapeAdjustment.VOLUME
                                            }
                                            else -> mode = 4
                                        }
                                    } else {
                                        mode = 4
                                    }
                                }
                            }

                            when (mode) {
                                1 -> {
                                    change.consume()
                                    val deltaSec = (totalDx / widthPx) * durationSec.coerceAtMost(120.0)
                                    seekHudSec = (startSeekSec + deltaSec).coerceIn(0.0, durationSec)
                                }
                                2 -> {
                                    change.consume()
                                    val next = (startVal - totalDy / (heightPx * 0.55f)).coerceIn(0.01f, 1f)
                                    applyBrightness(next)
                                }
                                3 -> {
                                    change.consume()
                                    val next = (startVal - totalDy / (heightPx * 0.55f)).coerceIn(0f, 1f)
                                    applyVolume(next)
                                }
                                4 -> {
                                    change.consume()
                                    verticalSwipeOffset = totalDy.coerceIn(-heightPx * 0.5f, heightPx * 0.5f)
                                }
                            }
                        },
                    )
                }
        )

        // 4. Center Play/Pause Button:
        //    - Pure white large bold rounded icon, NO circular background, subtle drop shadow.
        //    - In landscape: shown when paused OR when controls are visible (and unlocked).
        //    - In portrait: shown when paused.
        val showCenterButton = ready && failure == null && !isBuffering && activePanel == null &&
            seekHudSec == null && !holdingSpeed && !controlsLocked &&
            (if (isLandscape) (!wantsPlayback || controlsVisible) else !wantsPlayback)

        AnimatedVisibility(
            visible = showCenterButton,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clickable(onClick = { togglePlayback() }),
                contentAlignment = Alignment.Center,
            ) {
                val icon = if (wantsPlayback) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                val iconSize = if (isLandscape) 56.dp else 44.dp
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.Black.copy(alpha = 0.42f),
                    modifier = Modifier
                        .size(iconSize)
                        .offset(y = 2.dp),
                )
                Icon(
                    imageVector = icon,
                    contentDescription = if (wantsPlayback) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(iconSize),
                )
            }
        }

        // 5. Loading / Failure / Seek HUD / 2x Speed Pill / Toast
        if (failure != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
            ) {
                FailureBox(
                    message = failure ?: "视频播放失败",
                    onRetry = {
                        decoderRecoveredForEp = null
                        networkRecoveredForEp = null
                        scope.launch {
                            HongguoApi.resetMediaAndWait()
                            attempt += 1
                        }
                    },
                    dark = true,
                )
            }
        } else if (isBuffering && !showCenterButton) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(32.dp),
            )
        }

        seekHudSec?.let { target ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "${formatClock(target, isLandscape)} / ${formatClock(durationSec, isLandscape)}",
                    color = Color.White,
                    fontSize = if (isLandscape) 20.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (holdingSpeed) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isLandscape) 28.dp else statusPadding + 64.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "2.0× 倍速快进中",
                    color = MuYbabyColors.Mint,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        toastMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Text(msg, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 6. Chrome Overlays: Landscape vs Portrait
        if (isLandscape) {
            // Top bar
            AnimatedVisibility(
                visible = controlsVisible && !controlsLocked && activePanel == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))
                        )
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "退出全屏",
                        tint = Color.White,
                        modifier = Modifier
                            .size(36.dp)
                            .clickable { setFullscreenMode(false) }
                            .padding(6.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${currentSelection.series.title} · ${currentEpisode.shortLabel}",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "分享",
                        tint = Color.White,
                        modifier = Modifier
                            .size(36.dp)
                            .clickable { shareSeries(context, currentSelection.series, currentEpisode) }
                            .padding(6.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        tint = Color.White,
                        modifier = Modifier
                            .size(36.dp)
                            .clickable { activePanel = PlayerPanel.OPTIONS }
                            .padding(6.dp),
                    )
                }
            }

            // Left Brightness & Right Lock/Volume Square Buttons OR Vertical Control-Center Capsule Sliders
            if ((controlsVisible || controlsLocked || landscapeAdjustment != null) && activePanel == null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Left side: Brightness capsule or square button
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (!controlsLocked && landscapeAdjustment == LandscapeAdjustment.BRIGHTNESS) {
                            VerticalCapsuleSlider(
                                value = brightnessLevel,
                                icon = Icons.Rounded.WbSunny,
                                onBegin = {
                                    adjustmentDragging = true
                                    adjustmentHideJob?.cancel()
                                    controlsHideJob?.cancel()
                                },
                                onChange = { applyBrightness(it) },
                                onEnd = {
                                    adjustmentDragging = false
                                    scheduleAdjustmentHide(1400L)
                                },
                            )
                        } else if (controlsVisible && !controlsLocked) {
                            LandscapeSquareButton(
                                icon = Icons.Rounded.WbSunny,
                                contentDescription = "亮度",
                                onClick = {
                                    controlsHideJob?.cancel()
                                    landscapeAdjustment = LandscapeAdjustment.BRIGHTNESS
                                    scheduleAdjustmentHide(2600L)
                                },
                            )
                        }
                    }

                    // Right side: Volume capsule or Lock + Volume square buttons
                    Box(contentAlignment = Alignment.CenterEnd) {
                        if (!controlsLocked && landscapeAdjustment == LandscapeAdjustment.VOLUME) {
                            VerticalCapsuleSlider(
                                value = volumeLevel,
                                icon = volumeIcon(volumeLevel),
                                onBegin = {
                                    adjustmentDragging = true
                                    adjustmentHideJob?.cancel()
                                    controlsHideJob?.cancel()
                                },
                                onChange = { applyVolume(it) },
                                onEnd = {
                                    adjustmentDragging = false
                                    scheduleAdjustmentHide(1400L)
                                },
                            )
                        } else if (controlsVisible || controlsLocked) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                LandscapeSquareButton(
                                    icon = if (controlsLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = if (controlsLocked) "解锁" else "锁屏",
                                    onClick = {
                                        controlsLocked = !controlsLocked
                                        landscapeAdjustment = null
                                        controlsVisible = !controlsLocked
                                        if (controlsVisible) scheduleControlsHide()
                                    },
                                )
                                if (controlsVisible && !controlsLocked) {
                                    LandscapeSquareButton(
                                        icon = Icons.Rounded.VolumeUp,
                                        contentDescription = "音量",
                                        onClick = {
                                            volumeLevel = readMediaVolume(audioManager)
                                            controlsHideJob?.cancel()
                                            landscapeAdjustment = LandscapeAdjustment.VOLUME
                                            scheduleAdjustmentHide(2600L)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Landscape bottom bar (with relative drag-only progress bar)
            AnimatedVisibility(
                visible = controlsVisible && !controlsLocked && activePanel == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                        )
                        .padding(horizontal = 28.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(formatClock(displayPos, true), color = Color.White, fontSize = 12.sp)
                        DragOnlyProgressBar(
                            positionSec = displayPos,
                            durationSec = durationSec,
                            ready = ready,
                            activeColor = Color.White.copy(alpha = 0.9f),
                            scrubbing = scrubbing,
                            onScrubStart = { startPos ->
                                scrubTargetSec = startPos
                                scrubbing = true
                                controlsHideJob?.cancel()
                            },
                            onScrubChange = { scrubTargetSec = it },
                            onScrubEnd = { target ->
                                scrubbing = false
                                seekToSec(target)
                                scheduleControlsHide()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Text(formatClock(durationSec, true), color = Color.White, fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val isFav = library.isFavorite(currentSelection.series.id)
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "收藏",
                            tint = if (isFav) MuYbabyColors.Mint else Color.White,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable {
                                    library.toggleFavorite(currentSelection.series)
                                    scheduleControlsHide()
                                },
                        )
                        Icon(
                            imageVector = if (settings.showDanmaku) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                            contentDescription = "弹幕",
                            tint = if (settings.showDanmaku) MuYbabyColors.Mint else Color.White,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable {
                                    settings.updateShowDanmaku(!settings.showDanmaku)
                                    if (settings.showDanmaku) loadDanmaku(positionSec, reset = true)
                                    scheduleControlsHide()
                                },
                        )
                        Text(
                            text = "查看弹幕",
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.42f))
                                .clickable { activePanel = PlayerPanel.DANMAKU }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (effectiveSpeed == 1f) "倍速" else "${formatSpeed(effectiveSpeed)}×",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable { activePanel = PlayerPanel.SPEED }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = if (quality == "auto") "智能" else quality.uppercase(),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable { activePanel = PlayerPanel.QUALITY }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = "选集",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable { activePanel = PlayerPanel.EPISODES }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        } else {
            // Portrait Top Header (standalone player only)
            if (!isFeed && activePanel == null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = statusPadding + 4.dp, start = 10.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                        modifier = Modifier
                            .size(40.dp)
                            .clickable {
                                saveProgress(force = true)
                                onClose?.invoke()
                            }
                            .padding(8.dp),
                    )
                    Text(
                        text = currentEpisode.shortLabel,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (effectiveSpeed == 1f) "倍速" else "${formatSpeed(effectiveSpeed)}×",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable { activePanel = PlayerPanel.SPEED }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        tint = Color.White,
                        modifier = Modifier
                            .size(40.dp)
                            .clickable { activePanel = PlayerPanel.OPTIONS }
                            .padding(8.dp),
                    )
                }
            }

            // Wide-video "全屏观看" pill in portrait
            if (isWideVideo && !cleanMode && !scrubbing && activePanel == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 130.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { setFullscreenMode(true) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text("全屏观看", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Portrait Footer (Home Feed OR Standalone)
            if (activePanel == null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = 14.dp,
                            end = 14.dp,
                            bottom = if (isFeed) 8.dp else (navPadding + 10.dp),
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (scrubbing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatClock(displayPos),
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = " / ${formatClock(durationSec)}",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    } else if (!cleanMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Series info column
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (settings.showDanmaku) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                                    contentDescription = "弹幕开关",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.1f))
                                        .clickable {
                                            settings.updateShowDanmaku(!settings.showDanmaku)
                                            if (settings.showDanmaku) loadDanmaku(positionSec, reset = true)
                                        }
                                        .padding(6.dp)
                                        .size(18.dp),
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.clickable { onOpenDetail?.invoke(currentSelection.series) },
                                ) {
                                    if (!isFeed && currentSelection.series.category.isNotBlank()) {
                                        Text(
                                            text = currentSelection.series.category,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFFF05940))
                                                .padding(horizontal = 5.dp, vertical = 2.dp),
                                        )
                                    }
                                    Text(
                                        text = currentSelection.series.title,
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.8f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (currentSelection.series.abstract.isNotBlank()) {
                                    Text(
                                        text = currentSelection.series.abstract,
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable { onOpenDetail?.invoke(currentSelection.series) },
                                    )
                                }
                            }

                            // Right action rail (Favorite + Share)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val isFav = library.isFavorite(currentSelection.series.id)
                                val favLabel = currentSelection.series.formattedFollowCount
                                    ?: if (isFav) "已收藏" else "收藏"
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { library.toggleFavorite(currentSelection.series) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = "收藏",
                                        tint = if (isFav) MuYbabyColors.Mint else Color.White,
                                        modifier = Modifier.size(30.dp),
                                    )
                                    Text(favLabel, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable {
                                        shareSeries(context, currentSelection.series, currentEpisode)
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "分享",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Text("分享", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                                }
                            }
                        }

                        if (isFeed) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable {
                                        saveProgress(force = true)
                                        exoPlayer?.pause()
                                        onOpenFullStory?.invoke(
                                            currentSelection.copy(initial = currentEpisode)
                                        )
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "观看完整剧情 · $statusText",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Relative drag-only progress bar (never jumps on touch or tap!)
                    DragOnlyProgressBar(
                        positionSec = displayPos,
                        durationSec = durationSec,
                        ready = ready,
                        activeColor = if (scrubbing) Color.White.copy(alpha = 0.82f) else MuYbabyColors.Mint,
                        scrubbing = scrubbing,
                        onScrubStart = { startPos ->
                            scrubTargetSec = startPos
                            scrubbing = true
                        },
                        onScrubChange = { scrubTargetSec = it },
                        onScrubEnd = { target ->
                            scrubbing = false
                            seekToSec(target)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!isFeed && !scrubbing) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.11f))
                                    .clickable { activePanel = PlayerPanel.EPISODES }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "选集 · $statusText · 免费观看",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.11f))
                                    .clickable { setFullscreenMode(true) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = "全屏",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Drawer / Sheet Overlays (Episodes, Speed, Quality, Options, Danmaku, Sleep)
        activePanel?.let { panel ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { activePanel = null },
                contentAlignment = if (isLandscape) Alignment.CenterEnd else Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (isLandscape) {
                                Modifier
                                    .fillMaxHeight()
                                    .width(320.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(0.60f)
                            }
                        )
                        .clip(
                            if (isLandscape) RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
                            else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                        )
                        .background(Color(0xFF181A1F))
                        .clickable(enabled = false) {}
                        .padding(16.dp),
                ) {
                    when (panel) {
                        PlayerPanel.EPISODES -> EpisodeSelectorSheet(
                            seriesTitle = currentSelection.series.title,
                            episodes = currentSelection.episodes,
                            currentEpisodeId = currentEpisode.id,
                            onSelect = { ep -> switchToEpisode(ep) },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.SPEED -> ChoiceListSheet(
                            title = "倍速",
                            items = PLAYBACK_SPEEDS.map { it to (if (it == 1f) "1×（默认）" else "${formatSpeed(it)}×") },
                            selected = speed,
                            onSelect = {
                                speed = it
                                activePanel = null
                            },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.QUALITY -> ChoiceListSheet(
                            title = "清晰度",
                            items = PLAYBACK_QUALITIES.map { it to (if (it == "auto") "智能" else it.uppercase()) },
                            selected = quality,
                            onSelect = {
                                qualityOverride = it
                                activePanel = null
                            },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.OPTIONS -> OptionsPanelSheet(
                            cleanMode = cleanMode,
                            onToggleClean = {
                                cleanMode = !cleanMode
                                activePanel = null
                            },
                            settings = settings,
                            sleepMinutes = sleepMinutes,
                            onOpenSleep = { activePanel = PlayerPanel.SLEEP },
                            onOpenSpeed = { activePanel = PlayerPanel.SPEED },
                            onOpenQuality = { activePanel = PlayerPanel.QUALITY },
                            onDanmakuEnabled = { loadDanmaku(positionSec, reset = true) },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.DANMAKU -> DanmakuListSheet(
                            items = danmakuItems,
                            total = danmakuTotal,
                            showDanmaku = settings.showDanmaku,
                            onToggleShow = {
                                settings.updateShowDanmaku(it)
                                if (it) loadDanmaku(positionSec, reset = true)
                            },
                            onSeek = { sec ->
                                activePanel = null
                                seekToSec(sec)
                            },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.SLEEP -> ChoiceListSheet(
                            title = "定时关闭",
                            items = listOf(0 to "关闭", 15 to "15 分钟", 30 to "30 分钟", 60 to "60 分钟"),
                            selected = sleepMinutes ?: 0,
                            onSelect = { mins ->
                                sleepJob?.cancel()
                                sleepMinutes = if (mins > 0) mins else null
                                if (mins > 0) {
                                    sleepJob = scope.launch {
                                        delay(mins * 60_000L)
                                        wantsPlayback = false
                                        exoPlayer?.pause()
                                        saveProgress(force = true)
                                        sleepMinutes = null
                                    }
                                    showToast("将在 $mins 分钟后自动暂停")
                                }
                                activePanel = null
                            },
                            onClose = { activePanel = null },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Lightweight zero-XML TextureView bound directly to Media3 ExoPlayer.
 * Translates smoothly with Compose offset during vertical feed swiping without
 * SurfaceView punching holes or PlayerView inflating unused controller layouts.
 */
@Composable
private fun VideoTextureSurface(
    player: Player?,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
            }
        },
        modifier = modifier,
        onRelease = { view ->
            (view.tag as? Player)?.clearVideoTextureView(view)
            view.tag = null
        },
        update = { view ->
            val previous = view.tag as? Player
            if (previous !== player) {
                previous?.clearVideoTextureView(view)
                player?.setVideoTextureView(view)
                view.tag = player
            }
        },
    )
}

internal fun computeSurfaceSize(
    stageWidth: Dp,
    stageHeight: Dp,
    stageRatio: Float,
    videoRatio: Float,
    zoomFill: Boolean,
): Pair<Dp, Dp> {
    val safeVideo = videoRatio.takeIf { it.isFinite() && it > 0.1f } ?: (9f / 16f)
    return if (zoomFill) {
        if (safeVideo > stageRatio) {
            (stageHeight * safeVideo) to stageHeight
        } else {
            stageWidth to (stageWidth / safeVideo)
        }
    } else {
        if (safeVideo > stageRatio) {
            stageWidth to (stageWidth / safeVideo)
        } else {
            (stageHeight * safeVideo) to stageHeight
        }
    }
}

/**
 * Progress bar that strictly forbids tap-to-seek and uses RELATIVE scrubbing:
 * - Tapping anywhere on the track does nothing.
 * - Dragging past 8dp enters scrubbing mode anchored at the CURRENT playback position
 *   (never jumping to where the finger touched), then advances/rewinds relatively.
 */
@Composable
private fun DragOnlyProgressBar(
    positionSec: Double,
    durationSec: Double,
    ready: Boolean,
    activeColor: Color,
    scrubbing: Boolean,
    onScrubStart: (Double) -> Unit,
    onScrubChange: (Double) -> Unit,
    onScrubEnd: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val dragThresholdPx = with(density) { 8.dp.toPx() }
    val latestPosition by rememberUpdatedState(positionSec)
    val latestDuration by rememberUpdatedState(durationSec)
    val latestReady by rememberUpdatedState(ready)

    BoxWithConstraints(
        modifier = modifier
            .height(32.dp)
            .pointerInput(Unit) {
                // Swallow taps on progress track so tapping never jumps or pauses.
                detectTapGestures { }
            }
            .pointerInput(Unit) {
                var engaged = false
                var cumulativeDx = 0f
                var lastX = 0f
                var currentScrubSec = 0.0

                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        engaged = false
                        cumulativeDx = 0f
                        lastX = offset.x
                        currentScrubSec = latestPosition.coerceIn(0.0, latestDuration.coerceAtLeast(0.0))
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!latestReady || latestDuration <= 0.0) return@detectHorizontalDragGestures
                        cumulativeDx += dragAmount
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        if (!engaged) {
                            if (abs(cumulativeDx) < dragThresholdPx) return@detectHorizontalDragGestures
                            engaged = true
                            lastX = change.position.x
                            currentScrubSec = latestPosition.coerceIn(0.0, latestDuration)
                            onScrubStart(currentScrubSec)
                            change.consume()
                            return@detectHorizontalDragGestures
                        }
                        change.consume()
                        val deltaX = change.position.x - lastX
                        lastX = change.position.x
                        currentScrubSec = computeRelativeScrubPosition(
                            currentSec = currentScrubSec,
                            deltaX = deltaX,
                            widthPx = widthPx,
                            durationSec = latestDuration,
                        )
                        onScrubChange(currentScrubSec)
                    },
                    onDragEnd = {
                        if (engaged && latestDuration > 0.0) {
                            onScrubEnd(currentScrubSec)
                        }
                        engaged = false
                    },
                    onDragCancel = {
                        if (engaged) onScrubEnd(latestPosition)
                        engaged = false
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val fraction = if (durationSec > 0.0) (positionSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
        val trackHeight = if (scrubbing) 9.dp else 3.dp
        val thumbSize = if (scrubbing) 14.dp else 6.dp
        val barWidth = maxWidth

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.26f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(trackHeight)
                .clip(CircleShape)
                .background(activeColor),
        )
        if (scrubbing || fraction > 0f) {
            Box(
                modifier = Modifier
                    .offset(x = (barWidth * fraction - thumbSize / 2).coerceIn(0.dp, (barWidth - thumbSize).coerceAtLeast(0.dp)))
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun LandscapeSquareButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Control Center-style vertical capsule slider for landscape brightness & volume.
 * Dimensions: 44dp x 196dp, 14dp corner radius, frosted dark track, bottom-up light-white fill,
 * centered white sun / speaker icon.
 */
@Composable
private fun VerticalCapsuleSlider(
    value: Float,
    icon: ImageVector,
    onBegin: () -> Unit,
    onChange: (Float) -> Unit,
    onEnd: () -> Unit,
) {
    val clamped = value.coerceIn(0f, 1f)
    val capsuleWidth = 44.dp
    val capsuleHeight = 196.dp
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = Modifier
            .size(width = capsuleWidth, height = capsuleHeight)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(Color(0xB8181A1F))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), shape)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onBegin()
                    val next = (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onChange(next)
                    onEnd()
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        onBegin()
                        val next = (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onChange(next)
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val next = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onChange(next)
                    },
                    onDragEnd = { onEnd() },
                    onDragCancel = { onEnd() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(clamped)
                .background(Color(0xCCF2F2F5)),
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.Black.copy(alpha = 0.35f),
            modifier = Modifier
                .size(21.dp)
                .offset(y = 1.dp),
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun DanmakuCanvas(
    items: List<Danmaku>,
    positionSec: Double,
    lanes: Int,
    fontSizeSp: Float,
    opacity: Float,
    topOffsetDp: Float,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    Canvas(modifier = modifier) {
        val topPx = with(density) { topOffsetDp.dp.toPx() }
        val laneGapPx = with(density) { (fontSizeSp + 14f).dp.toPx() }
        val laneCount = lanes.coerceIn(1, 5)
        val style = TextStyle(
            color = Color.White.copy(alpha = opacity.coerceIn(0.3f, 1f)),
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.SemiBold,
            shadow = Shadow(color = Color.Black, offset = Offset(1f, 1f), blurRadius = 4f),
        )
        val usedLanes = HashSet<Int>(laneCount)
        for (i in items.indices) {
            val item = items[i]
            val flight = positionSec - item.seconds
            if (flight < 0.0 || flight > 6.0) continue
            val lane = i % laneCount
            if (!usedLanes.add(lane)) continue
            val layout = measurer.measure(item.text, style = style)
            val x = size.width - ((size.width + layout.size.width) * (flight / 6.0)).toFloat()
            val y = topPx + lane * laneGapPx
            drawText(layout, topLeft = Offset(x, y))
            if (usedLanes.size >= laneCount) break
        }
    }
}

@Composable
private fun EpisodeSelectorSheet(
    seriesTitle: String,
    episodes: List<Episode>,
    currentEpisodeId: String,
    onSelect: (Episode) -> Unit,
    onClose: () -> Unit,
) {
    val groupSize = 50
    val groupCount = ((episodes.size + groupSize - 1) / groupSize).coerceAtLeast(1)
    val initialGroup = remember(currentEpisodeId, episodes) {
        val idx = episodes.indexOfFirst { it.id == currentEpisodeId }.coerceAtLeast(0)
        (idx / groupSize).coerceIn(0, groupCount - 1)
    }
    var selectedGroup by remember(initialGroup) { mutableIntStateOf(initialGroup) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "选集 · $seriesTitle",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = Color.White,
                modifier = Modifier
                    .size(28.dp)
                    .clickable(onClick = onClose)
                    .padding(4.dp),
            )
        }
        if (groupCount > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (g in 0 until groupCount) {
                    val start = g * groupSize + 1
                    val end = minOf((g + 1) * groupSize, episodes.size)
                    val active = g == selectedGroup
                    Text(
                        text = "$start-$end",
                        color = if (active) MuYbabyColors.Warm else Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) MuYbabyColors.Warm.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
                            .clickable { selectedGroup = g }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
        val slice = episodes.drop(selectedGroup * groupSize).take(groupSize)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 56.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(slice, key = { it.id }) { ep ->
                val isCur = ep.id == currentEpisodeId
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isCur) MuYbabyColors.Coral else Color.White.copy(alpha = 0.1f))
                        .clickable { onSelect(ep) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (ep.index > 0) "${ep.index}" else ep.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceListSheet(
    title: String,
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.clickable(onClick = onClose))
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items) { (value, label) ->
                val active = value == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) MuYbabyColors.Warm.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f))
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        color = if (active) MuYbabyColors.Warm else Color.White,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionsPanelSheet(
    cleanMode: Boolean,
    onToggleClean: () -> Unit,
    settings: AppSettings,
    sleepMinutes: Int?,
    onOpenSleep: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenQuality: () -> Unit,
    onDanmakuEnabled: () -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("更多设置", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.clickable(onClick = onClose))
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { OptionRow("倍速选择", onClick = onOpenSpeed) }
            item { OptionRow("清晰度选择", onClick = onOpenQuality) }
            item { OptionRow(if (cleanMode) "退出清屏" else "清屏播放", onClick = onToggleClean) }
            item { OptionRow("定时关闭", value = sleepMinutes?.let { "$it 分钟" } ?: "关闭", onClick = onOpenSleep) }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("显示弹幕", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.showDanmaku,
                        onCheckedChange = {
                            settings.updateShowDanmaku(it)
                            if (it) onDanmakuEnabled()
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = MuYbabyColors.Mint),
                    )
                }
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("弹幕行数：${settings.danmakuLanes} 行", color = Color.White, fontSize = 13.sp)
                    Slider(
                        value = settings.danmakuLanes.toFloat(),
                        onValueChange = { settings.updateDanmakuLanes(it.roundToInt()) },
                        valueRange = 1f..5f,
                        steps = 3,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = MuYbabyColors.Mint),
                    )
                    Text("弹幕透明度：${(settings.danmakuOpacity * 100).roundToInt()}%", color = Color.White, fontSize = 13.sp)
                    Slider(
                        value = settings.danmakuOpacity,
                        onValueChange = { settings.updateDanmakuOpacity(it) },
                        valueRange = 0.3f..1f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = MuYbabyColors.Mint),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("小", "标准", "大").forEach { size ->
                            val selected = settings.danmakuSize == size
                            Text(
                                text = "字号：$size",
                                color = if (selected) Color.Black else Color.White,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f))
                                    .clickable { settings.updateDanmakuSize(size) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionRow(title: String, value: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun DanmakuListSheet(
    items: List<Danmaku>,
    total: Int,
    showDanmaku: Boolean,
    onToggleShow: (Boolean) -> Unit,
    onSeek: (Double) -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (total > 0) "弹幕（共 $total 条）" else "弹幕",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = showDanmaku,
                onCheckedChange = onToggleShow,
                colors = SwitchDefaults.colors(checkedTrackColor = MuYbabyColors.Mint),
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.clickable(onClick = onClose))
        }
        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("本集暂无弹幕", color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                items(items, key = { it.id }) { dm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { onSeek(dm.seconds) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(formatClock(dm.seconds), color = MuYbabyColors.Warm, fontSize = 12.sp)
                        Text(dm.text, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun volumeIcon(level: Float): ImageVector = when {
    level <= 0.01f -> Icons.Rounded.VolumeOff
    level < 0.35f -> Icons.Rounded.VolumeMute
    level < 0.70f -> Icons.Rounded.VolumeDown
    else -> Icons.Rounded.VolumeUp
}

private fun readMediaVolume(audioManager: AudioManager?): Float {
    val am = audioManager ?: return 0.5f
    return runCatching {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }.getOrDefault(0.5f)
}

private fun readInitialBrightness(activity: Activity?, context: Context): Float {
    val winVal = runCatching { activity?.window?.attributes?.screenBrightness }.getOrNull() ?: -1f
    if (winVal in 0f..1f) return winVal
    val sysVal = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
    }.getOrDefault(0.5f)
    return sysVal.coerceIn(0.05f, 1f)
}

private fun formatSpeed(rate: Float): String =
    if (rate % 1f == 0f) rate.toInt().toString() else rate.toString()

private fun shareSeries(context: Context, series: Series, episode: Episode) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "${series.title} · ${episode.shortLabel}（来自 MuYbaby）")
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "分享剧集")) }
}
