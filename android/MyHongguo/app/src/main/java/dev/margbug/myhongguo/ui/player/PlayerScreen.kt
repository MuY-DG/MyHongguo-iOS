package dev.margbug.myhongguo.ui.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeMute
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import dev.margbug.myhongguo.ui.screens.PlaybackSeriesDetailOverlay
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    onOpenSeries: ((Series) -> Unit)? = null,
    onFeedPrepare: (suspend (Int) -> PlayerSelection?)? = null,
    onFeedCommit: ((PlayerSelection, Int) -> Unit)? = null,
    neighboringSelection: ((Int) -> PlayerSelection?)? = null,
    onFullscreenChange: ((Boolean) -> Unit)? = null,
    onSpeedHoldChange: ((Boolean) -> Unit)? = null,
    onScrubbingChange: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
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
    var speedLockArmed by remember { mutableStateOf(false) }
    var speedLocked by remember { mutableStateOf(false) }
    var speedLockFlash by remember { mutableStateOf(false) }
    val effectiveSpeed = if (holdingSpeed || speedLocked) 2f else speed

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
    var showingDetails by remember { mutableStateOf(false) }

    var landscapeAdjustment by remember { mutableStateOf<LandscapeAdjustment?>(null) }
    var adjustmentDragging by remember { mutableStateOf(false) }
    var portraitLevelHud by remember { mutableStateOf<Pair<Boolean, Float>?>(null) } // Pair(isBrightness, level)
    var brightnessLevel by remember { mutableFloatStateOf(readInitialBrightness(activity, context)) }
    var volumeLevel by remember { mutableFloatStateOf(readMediaVolume(audioManager)) }

    var scrubbing by remember { mutableStateOf(false) }
    var scrubTargetSec by remember { mutableDoubleStateOf(0.0) }
    var seekHudSec by remember { mutableStateOf<Double?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var sleepMinutes by remember { mutableStateOf<Int?>(null) }

    // Smooth vertical page-turn animation (matching iOS PlayerScreen)
    val pageOffset = remember { Animatable(0f) }
    var previewDirection by remember { mutableIntStateOf(0) }
    var feedTurnTarget by remember { mutableStateOf<PlayerSelection?>(null) }
    var pageTurning by remember { mutableStateOf(false) }

    val followCounts = remember { mutableStateMapOf<String, Long>() }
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
    var speedLockFlashJob by remember { mutableStateOf<Job?>(null) }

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
    val latestReady by rememberUpdatedState(ready)

    // Preload current drama poster as subtle backdrop before first frame renders
    val coverUrl = currentSelection.series.coverURL
    var coverBitmap by remember(coverUrl) { mutableStateOf(PosterLoader.cached(coverUrl)) }
    LaunchedEffect(coverUrl) {
        if (coverUrl.isNotBlank() && coverBitmap == null) {
            coverBitmap = PosterLoader.load(coverUrl)
        }
    }

    // Hydrate followCount asynchronously (matching iOS loadFollowCount)
    LaunchedEffect(currentSelection.series.id) {
        val s = currentSelection.series
        if (s.id.isEmpty()) return@LaunchedEffect
        if (s.resolvedFollowCount > 0L) {
            followCounts[s.id] = s.resolvedFollowCount
            return@LaunchedEffect
        }
        if (followCounts.containsKey(s.id)) return@LaunchedEffect
        runCatching {
            HongguoApi.call<Series>(BridgeRequest(action = "series", seriesID = s.id))
        }.onSuccess { detail ->
            if (detail.resolvedFollowCount > 0L) followCounts[s.id] = detail.resolvedFollowCount
        }
    }

    fun formattedFollowCount(series: Series): String? {
        val count = maxOf(series.resolvedFollowCount, followCounts[series.id] ?: 0L)
        return Series.formatCompactCount(count)
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        toastMessage = msg
        toastJob = scope.launch {
            delay(2000)
            toastMessage = null
        }
    }

    fun unlockSpeed() {
        speedLockFlashJob?.cancel()
        speedLockFlash = false
        speedLocked = false
        speedLockArmed = false
    }

    fun triggerSpeedLockFlash() {
        speedLockFlashJob?.cancel()
        speedLockFlash = true
        speedLockFlashJob = scope.launch {
            delay(1100)
            speedLockFlash = false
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
            delay(2700)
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

    fun adoptSelection(next: PlayerSelection, fromStart: Boolean = false) {
        saveProgress(force = true)
        currentSelection = next
        currentEpisode = next.initial
        durationSec = next.initial.seconds.coerceAtLeast(0.0)
        positionSec = if (fromStart) 0.0 else library.savedPosition(next.series.id, next.initial.id)
        lastSavedPos = positionSec
        wantsPlayback = true
        ready = false
        renderedFirstFrame = false
        failure = null
        decoderRecoveredForEp = null
        networkRecoveredForEp = null
        activePanel = null
        unlockSpeed()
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

    fun openDetailsOverlay() {
        saveProgress(force = true)
        exoPlayer?.pause()
        if (fullscreen) setFullscreenMode(false)
        activePanel = null
        showingDetails = true
    }

    LaunchedEffect(selection.id) {
        if (selection.id != currentSelection.id) {
            adoptSelection(selection)
        }
    }

    LaunchedEffect(holdingSpeed) {
        onSpeedHoldChange?.invoke(holdingSpeed)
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

    // Observe Activity lifecycle cleanly.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> lifecycleStarted = true
                Lifecycle.Event.ON_RESUME -> {
                    lifecycleStarted = true
                    scope.launch {
                        val alive = HongguoApi.checkMediaAliveAsync()
                        if (!alive && latestIsActive && latestWantsPlayback) {
                            attempt += 1
                        }
                    }
                    if (latestIsActive && latestWantsPlayback && ready && !showingDetails) {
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
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Single-active-decoder discipline: hold ExoPlayer ONLY while active and in foreground.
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
                                                adoptSelection(
                                                    PlayerSelection(
                                                        series = nextSeason.toSeries(),
                                                        episodes = nextEps,
                                                        initial = nextEps.first(),
                                                    ),
                                                    fromStart = true,
                                                )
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

    // Final cleanup on leave
    DisposableEffect(Unit) {
        onDispose {
            controlsHideJob?.cancel()
            adjustmentHideJob?.cancel()
            toastJob?.cancel()
            sleepJob?.cancel()
            speedLockFlashJob?.cancel()
            onSpeedHoldChange?.invoke(false)
            onScrubbingChange?.invoke(false)
            if (fullscreen) setFullscreenMode(false)
            prefetchedLease?.second?.release()
            prefetchedLease = null
        }
    }

    LaunchedEffect(exoPlayer, effectiveSpeed) {
        exoPlayer?.playbackParameters = PlaybackParameters(effectiveSpeed)
    }

    LaunchedEffect(isFeed, currentSelection.series.id) {
        if (!isFeed && currentSelection.series.id.isNotEmpty()) {
            runCatching {
                HongguoApi.items<Season>(BridgeRequest(action = "seasons", seriesID = currentSelection.series.id))
            }.onSuccess {
                seasons = it
                library.rememberSeasons(it)
            }
        }
    }

    // Resolve and prepare stream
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
            player.playWhenReady = wantsPlayback && !showingDetails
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

    // Prefetch next episode lease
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

    // Periodic progress & danmaku polling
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

    BackHandler(enabled = showingDetails || activePanel != null || fullscreen || (!isFeed && onClose != null)) {
        when {
            showingDetails -> {
                showingDetails = false
                if (wantsPlayback) exoPlayer?.play()
            }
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
            .background(if (fullscreen && videoRatio > 1f) Color.Black else MuYbabyColors.PortraitBackdrop),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val isLandscape = maxWidth > maxHeight
        val isWideVideo = videoRatio > 1.05f
        val displayPos = if (scrubbing) scrubTargetSec else positionSec
        val totalEpisodes = maxOf(currentSelection.series.episodeCount, currentSelection.episodes.size)
        val statusText = if (currentSelection.series.releaseStatus == 3) "更新至${totalEpisodes}集" else "全${totalEpisodes}集"

        val hasBottomDrawer = !isLandscape && (activePanel == PlayerPanel.EPISODES || activePanel == PlayerPanel.OPTIONS)
        val hasLandscapeEpRail = isLandscape && activePanel == PlayerPanel.EPISODES
        val drawerReserveHeight = if (hasBottomDrawer) {
            maxHeight * (if (activePanel == PlayerPanel.EPISODES) 0.60f else 0.68f)
        } else 0.dp
        val stageW = if (hasLandscapeEpRail) (maxWidth - 300.dp).coerceAtLeast(100.dp) else maxWidth
        val stageH = if (hasBottomDrawer) (maxHeight - drawerReserveHeight).coerceAtLeast(120.dp) else maxHeight
        val animStageH by animateDpAsState(stageH, tween(240), label = "stageH")
        val animStageW by animateDpAsState(stageW, tween(240), label = "stageW")

        val stageRatio = (animStageW.value / animStageH.value.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val zoomFill = isFeed && fullscreen && activePanel == null
        val (videoW, videoH) = computeSurfaceSize(
            stageWidth = animStageW,
            stageHeight = animStageH,
            stageRatio = stageRatio,
            videoRatio = videoRatio,
            zoomFill = zoomFill,
        )

        // Incoming preview page during vertical swipe (matching iOS previewPage)
        val currentOffsetPx = pageOffset.value
        if (previewDirection != 0 && abs(currentOffsetPx) > 1f) {
            val upcomingSel = if (isFeed) (feedTurnTarget ?: neighboringSelection?.invoke(previewDirection)) else null
            val upcomingEp = if (isFeed) upcomingSel?.initial else (if (previewDirection > 0) nextEpisode else previousEpisode)
            val previewSeries = upcomingSel?.series ?: if (upcomingEp != null) currentSelection.series else null
            if (previewSeries != null) {
                val previewTravel = currentOffsetPx + previewDirection * heightPx
                SwipePreviewPage(
                    series = previewSeries,
                    episode = upcomingEp,
                    isLandscape = isLandscape,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(0, previewTravel.roundToInt()) },
                )
            }
        }

        // 1. Video stage (shrinks gracefully when bottom episode/options drawer opens, matching iOS)
        Box(
            modifier = Modifier
                .align(if (hasBottomDrawer) Alignment.TopCenter else if (hasLandscapeEpRail) Alignment.CenterStart else Alignment.Center)
                .size(animStageW, animStageH)
                .offset { IntOffset(0, currentOffsetPx.roundToInt()) },
            contentAlignment = Alignment.Center,
        ) {
            val poster = coverBitmap
            if (!renderedFirstFrame && poster != null) {
                Image(
                    bitmap = poster.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(videoW, videoH)
                        .alpha(0.36f),
                )
            }

            VideoTextureSurface(
                player = exoPlayer,
                modifier = Modifier.size(videoW, videoH),
            )
        }

        // 2. Danmaku overlay
        if (settings.showDanmaku && danmakuItems.isNotEmpty() && danmakuEpisodeId == currentEpisode.id && ready && activePanel == null) {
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
                topOffsetDp = if (isLandscape) 28f else (statusPadding.value + 54f),
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, currentOffsetPx.roundToInt()) },
            )
        }

        // 3. Gesture layer:
        //    - Portrait Feed & Standalone: NO middle-area horizontal drag-to-seek!
        //    - Portrait Standalone: right-swipe exits playback cleanly; narrow 13% edges vertical drag adjusts brightness/volume!
        //    - Long-press left/right 25% edges -> 2.0× speed; slide UP while holding -> lock 2.0× speed!
        //    - Landscape: tap toggles controls, double-tap toggles play/pause, horizontal drag seeks,
        //      left 30% vertical drag -> brightness capsule, right 30% vertical drag -> volume capsule, middle 40% -> switch episode.
        val upwardLockThresholdPx = with(density) { 28.dp.toPx() }
        val upwardUnlockHysteresisPx = with(density) { 14.dp.toPx() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLandscape, controlsLocked, activePanel, showingDetails) {
                    detectTapGestures(
                        onTap = {
                            if (activePanel != null) {
                                activePanel = null
                                return@detectTapGestures
                            }
                            if (controlsLocked || showingDetails) return@detectTapGestures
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
                            if (activePanel != null || controlsLocked || showingDetails) return@detectTapGestures
                            if (isLandscape) togglePlayback()
                        },
                        onLongPress = { offset ->
                            if (activePanel != null || controlsLocked || showingDetails || !latestReady || !latestWantsPlayback) {
                                return@detectTapGestures
                            }
                            val sideEdge = widthPx * 0.25f
                            if (offset.x < sideEdge || offset.x > widthPx - sideEdge) {
                                if (speedLocked) {
                                    unlockSpeed()
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else {
                                    holdingSpeed = true
                                    speedLockArmed = false
                                    if (fullscreen) controlsVisible = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        },
                    )
                }
                // Track thumb upward travel during 2x speed hold to arm & lock 2x speed (exact iOS behavior)
                .pointerInput(holdingSpeed, isLandscape) {
                    if (!holdingSpeed) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startY = down.position.y
                        var armed = false
                        do {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null && !isLandscape) {
                                val upward = startY - active.position.y
                                val nextArmed = upward >= (if (armed) upwardUnlockHysteresisPx else upwardLockThresholdPx)
                                if (nextArmed != armed) {
                                    armed = nextArmed
                                    speedLockArmed = armed
                                    if (armed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        holdingSpeed = false
                        if (!isLandscape && armed) {
                            speedLocked = true
                            speedLockArmed = false
                            triggerSpeedLockFlash()
                        } else {
                            speedLockArmed = false
                        }
                    }
                }
                .pointerInput(isLandscape, controlsLocked, activePanel, showingDetails, isFeed, fullscreen, currentSelection.id, currentEpisode.id) {
                    if (controlsLocked || activePanel != null || showingDetails) return@pointerInput
                    // mode: 0=none, -1=ignored, 1=landscapeSeek, 2=brightness, 3=volume, 4=verticalPage, 5=portraitSwipeBack
                    var mode = 0
                    var startX = 0f
                    var totalDx = 0f
                    var totalDy = 0f
                    var startVal = 0f
                    var startSeekSec = 0.0

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            if (holdingSpeed || pageTurning) {
                                mode = -1
                                return@detectDragGestures
                            }
                            mode = 0
                            startX = startOffset.x
                            totalDx = 0f
                            totalDy = 0f
                            startVal = 0f
                            startSeekSec = latestPosition
                        },
                        onDragEnd = {
                            when (mode) {
                                1 -> {
                                    seekHudSec?.let { seekToSec(it) }
                                    seekHudSec = null
                                }
                                2, 3 -> {
                                    adjustmentDragging = false
                                    portraitLevelHud = null
                                    if (isLandscape) scheduleAdjustmentHide(1200L)
                                }
                                5 -> {
                                    val backThreshold = (widthPx * 0.22f).coerceAtMost(240f)
                                    if (totalDx >= backThreshold && abs(totalDx) > abs(totalDy) * 1.25f) {
                                        saveProgress(force = true)
                                        onClose?.invoke()
                                    }
                                }
                                4 -> {
                                    val threshold = (heightPx * 0.14f).coerceAtMost(240f)
                                    val dir = if (totalDy < 0) 1 else -1
                                    val commit = abs(totalDy) >= threshold
                                    if (commit && !pageTurning) {
                                        if (isFeed && onFeedPrepare != null && onFeedCommit != null) {
                                            pageTurning = true
                                            scope.launch {
                                                try {
                                                    val next = onFeedPrepare(dir)
                                                    if (next != null) {
                                                        feedTurnTarget = next
                                                        previewDirection = dir
                                                        val targetOffset = -dir * heightPx
                                                        pageOffset.animateTo(targetOffset, tween(210))
                                                        adoptSelection(next)
                                                        onFeedCommit(next, dir)
                                                        pageOffset.snapTo(0f)
                                                        previewDirection = 0
                                                        feedTurnTarget = null
                                                    } else {
                                                        pageOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                                        previewDirection = 0
                                                    }
                                                } finally {
                                                    pageTurning = false
                                                }
                                            }
                                        } else {
                                            val target = if (dir > 0) nextEpisode else previousEpisode
                                            if (target != null) {
                                                pageTurning = true
                                                scope.launch {
                                                    try {
                                                        previewDirection = dir
                                                        pageOffset.animateTo(-dir * heightPx, tween(210))
                                                        switchToEpisode(target)
                                                        pageOffset.snapTo(0f)
                                                        previewDirection = 0
                                                    } finally {
                                                        pageTurning = false
                                                    }
                                                }
                                            } else {
                                                scope.launch {
                                                    pageOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                                    previewDirection = 0
                                                }
                                            }
                                        }
                                    } else {
                                        scope.launch {
                                            pageOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                            previewDirection = 0
                                        }
                                    }
                                }
                            }
                            mode = 0
                        },
                        onDragCancel = {
                            seekHudSec = null
                            portraitLevelHud = null
                            adjustmentDragging = false
                            if (mode == 2 || mode == 3) scheduleAdjustmentHide(900L)
                            if (mode == 4) {
                                scope.launch {
                                    pageOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                    previewDirection = 0
                                }
                            }
                            mode = 0
                        },
                        onDrag = { change, dragAmount ->
                            if (mode == -1 || holdingSpeed || pageTurning) return@detectDragGestures
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                            if (mode == 0 && (abs(totalDx) > 14f || abs(totalDy) > 14f)) {
                                if (abs(totalDx) > abs(totalDy)) {
                                    if (isLandscape && latestReady && latestDuration > 0.0) {
                                        mode = 1
                                        controlsVisible = false
                                    } else if (!isLandscape && !isFeed && !fullscreen && totalDx > 0f) {
                                        // Standalone portrait horizontal swipe-right exits player (never seeks!)
                                        mode = 5
                                    } else {
                                        // Portrait middle-area horizontal drag NEVER seeks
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
                                    } else if (isFeed && !fullscreen) {
                                        mode = 4
                                    } else {
                                        val edge = (widthPx * 0.13f).coerceIn(90f, 160f)
                                        when {
                                            startX < edge -> {
                                                mode = 2
                                                startVal = brightnessLevel
                                                adjustmentDragging = true
                                            }
                                            startX > widthPx - edge -> {
                                                mode = 3
                                                volumeLevel = readMediaVolume(audioManager)
                                                startVal = volumeLevel
                                                adjustmentDragging = true
                                            }
                                            else -> mode = 4
                                        }
                                    }
                                }
                            }

                            when (mode) {
                                1 -> {
                                    change.consume()
                                    val deltaSec = (totalDx / widthPx) * latestDuration.coerceAtMost(120.0)
                                    seekHudSec = (startSeekSec + deltaSec).coerceIn(0.0, latestDuration)
                                }
                                2 -> {
                                    change.consume()
                                    val next = (startVal - totalDy / (heightPx * 0.55f)).coerceIn(0.01f, 1f)
                                    applyBrightness(next)
                                    if (!isLandscape) portraitLevelHud = true to next
                                }
                                3 -> {
                                    change.consume()
                                    val next = (startVal - totalDy / (heightPx * 0.55f)).coerceIn(0f, 1f)
                                    applyVolume(next)
                                    if (!isLandscape) portraitLevelHud = false to next
                                }
                                4 -> {
                                    change.consume()
                                    val dir = if (totalDy < 0) 1 else -1
                                    previewDirection = dir
                                    val hasNeighbor = if (isFeed) {
                                        neighboringSelection?.invoke(dir) != null
                                    } else {
                                        (if (dir > 0) nextEpisode else previousEpisode) != null
                                    }
                                    val travel = if (hasNeighbor) totalDy.coerceIn(-heightPx, heightPx) else totalDy * 0.22f
                                    scope.launch { pageOffset.snapTo(travel) }
                                }
                            }
                        },
                    )
                },
        )

        // 4. Center Play/Pause Button (pure white large bold rounded icon, NO circular background)
        val showCenterButton = ready && failure == null && !isBuffering && activePanel == null &&
            seekHudSec == null && !holdingSpeed && !controlsLocked && abs(currentOffsetPx) < 1f &&
            (if (isLandscape) (!wantsPlayback || controlsVisible) else !wantsPlayback)

        AnimatedVisibility(
            visible = showCenterButton,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { togglePlayback() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val icon = if (wantsPlayback) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                val iconSize = if (isLandscape) 56.dp else 44.dp
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.Black.copy(alpha = 0.44f),
                    modifier = Modifier.size(iconSize).offset(y = 2.dp),
                )
                Icon(
                    imageVector = icon,
                    contentDescription = if (wantsPlayback) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(iconSize),
                )
            }
        }

        // 5. Buffering / Failure / Seek HUD / Portrait Level HUD / Toast
        if (failure != null && activePanel == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.78f)),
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
        } else if (isBuffering && !showCenterButton && activePanel == null && abs(currentOffsetPx) < 1f) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(30.dp),
            )
        }

        seekHudSec?.let { target ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 18.dp, vertical = 13.dp),
            ) {
                Text(
                    text = "${formatClock(target, isLandscape)} / ${formatClock(durationSec, isLandscape)}",
                    color = Color.White,
                    fontSize = if (isLandscape) 20.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        portraitLevelHud?.let { (isBrightness, level) ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (isBrightness) Icons.Rounded.WbSunny else volumeIcon(level),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(level.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }
                Text("${(level * 100).roundToInt()}%", color = Color.White, fontSize = 12.sp)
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

        // 2x Speed Hold & Lock Overlay (matching iOS speedOverlay)
        if (holdingSpeed && activePanel == null) {
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SpeedPulseArrows()
                    Text("2倍速", color = MuYbabyColors.Mint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("快进中", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = (if (isFeed) 14.dp else navPadding + 16.dp)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(if (speedLockArmed) Color.White.copy(alpha = 0.80f) else Color.Black.copy(alpha = 0.52f))
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (speedLockArmed) Icons.Rounded.LockOpen else Icons.Rounded.KeyboardDoubleArrowUp,
                            contentDescription = null,
                            tint = if (speedLockArmed) Color.Black else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (speedLockArmed) "松手锁定倍速" else "上滑锁定倍速",
                            color = if (speedLockArmed) Color.Black else Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    // Thin progress track
                    val frac = if (durationSec > 0.0) (positionSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.52f)),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SpeedPulseArrows()
                        Text("2.0", color = MuYbabyColors.Mint, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("倍速快进中", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (speedLocked && speedLockFlash && activePanel == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isLandscape) 26.dp else 110.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.80f))
                    .clickable { unlockSpeed() }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                Text("已锁定倍速", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 6. Chrome Overlays: Landscape vs Portrait
        if (!holdingSpeed) {
            if (isLandscape) {
                // Top bar with LandscapeStatus (clock + battery, matching iOS)
                AnimatedVisibility(
                    visible = controlsVisible && !controlsLocked && activePanel == null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.74f), Color.Transparent)))
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        LandscapeStatusBar(context = context)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable { setFullscreenMode(false) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "退出全屏",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${currentSelection.series.title} · ${currentEpisode.shortLabel}",
                                color = Color.White,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable { shareSeries(context, currentSelection.series, currentEpisode) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "分享", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable { activePanel = PlayerPanel.OPTIONS },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "更多", tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                        }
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

                // Landscape Bottom Bar
                AnimatedVisibility(
                    visible = controlsVisible && !controlsLocked && activePanel == null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                            .padding(horizontal = 28.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        // "观看完整剧情 >" button matching iOS landscapeFooter
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.38f))
                                .clickable { activePanel = PlayerPanel.EPISODES }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("观看完整剧情", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(formatClock(displayPos, true), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            DragOnlyProgressBar(
                                positionSec = displayPos,
                                durationSec = durationSec,
                                ready = ready,
                                activeColor = Color.White.copy(alpha = 0.9f),
                                scrubbing = scrubbing,
                                feedStyle = false,
                                onScrubStart = { startPos ->
                                    scrubTargetSec = startPos
                                    scrubbing = true
                                    controlsHideJob?.cancel()
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onScrubChange = { scrubTargetSec = it },
                                onScrubEnd = { target ->
                                    scrubbing = false
                                    seekToSec(target)
                                    scheduleControlsHide()
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Text(formatClock(durationSec, true), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.38f))
                                    .clickable { activePanel = PlayerPanel.DANMAKU }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = if (effectiveSpeed == 1f) "倍速" else "${formatSpeed(effectiveSpeed)}×",
                                color = if (speedLocked) MuYbabyColors.Mint else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable {
                                        if (speedLocked) unlockSpeed() else activePanel = PlayerPanel.SPEED
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                            Text(
                                text = if (quality == "auto") "智能" else quality.uppercase(),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable { activePanel = PlayerPanel.QUALITY }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                            Text(
                                text = "选集",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable { activePanel = PlayerPanel.EPISODES }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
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
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent)))
                            .padding(top = statusPadding + 4.dp, start = 6.dp, end = 6.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    saveProgress(force = true)
                                    onClose?.invoke()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "返回",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Text(
                            text = currentEpisode.shortLabel,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (speedLocked) unlockSpeed() else activePanel = PlayerPanel.SPEED
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = if (speedLocked) MuYbabyColors.Mint else Color.White,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = if (effectiveSpeed == 1f) "倍速" else "${formatSpeed(effectiveSpeed)}×",
                                color = if (speedLocked) MuYbabyColors.Mint else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { activePanel = PlayerPanel.OPTIONS },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多", tint = Color.White, modifier = Modifier.size(21.dp))
                        }
                    }
                }

                // Wide-video "全屏观看" pill in portrait
                if (isWideVideo && !cleanMode && !scrubbing && activePanel == null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(y = 132.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { setFullscreenMode(true) }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text("全屏观看", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // Portrait Footer (Home Feed OR Standalone) — tracks vertical swipe offset cleanly!
                if (activePanel == null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .offset { IntOffset(0, currentOffsetPx.roundToInt()) }
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.72f))
                                )
                            )
                            .padding(
                                start = 14.dp,
                                end = 14.dp,
                                top = 26.dp,
                                bottom = if (isFeed) 6.dp else (navPadding + 8.dp),
                            ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                                    text = " / ",
                                    color = Color.White.copy(alpha = 0.42f),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = formatClock(durationSec),
                                    color = Color.White.copy(alpha = 0.54f),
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
                                // Left Series Info Column (matching iOS episodeActions)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .clickable {
                                                settings.updateShowDanmaku(!settings.showDanmaku)
                                                if (settings.showDanmaku) loadDanmaku(positionSec, reset = true)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (settings.showDanmaku) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                                            contentDescription = "弹幕开关",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.clickable { openDetailsOverlay() },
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
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.8f),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }

                                    // Feed drama tags row (matching iOS)
                                    val feedTags = if (isFeed) currentSelection.series.tags.orEmpty().distinct().take(5) else emptyList()
                                    if (feedTags.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            feedTags.forEach { tag ->
                                                Text(
                                                    text = tag,
                                                    color = Color.White.copy(alpha = 0.74f),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .background(Color.White.copy(alpha = 0.12f))
                                                        .padding(horizontal = 5.dp, vertical = 2.5.dp),
                                                )
                                            }
                                        }
                                    }

                                    if (currentSelection.series.abstract.isNotBlank()) {
                                        Text(
                                            text = currentSelection.series.abstract,
                                            color = Color.White.copy(alpha = 0.68f),
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable { openDetailsOverlay() },
                                        )
                                    }
                                }

                                // Right Action Rail (Favorite with follow count + Share, matching iOS playbackRail)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.width(48.dp),
                                ) {
                                    val isFav = library.isFavorite(currentSelection.series.id)
                                    val favLabel = formattedFollowCount(currentSelection.series)
                                        ?: if (isFav) "已收藏" else "收藏"
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { library.toggleFavorite(currentSelection.series) },
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = "收藏",
                                            tint = if (isFav) MuYbabyColors.Mint else Color.White,
                                            modifier = Modifier.size(30.dp),
                                        )
                                        Text(
                                            text = favLabel,
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { shareSeries(context, currentSelection.series, currentEpisode) },
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = "分享",
                                            tint = Color.White,
                                            modifier = Modifier.size(27.dp),
                                        )
                                        Text(
                                            text = "分享",
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }

                            if (isFeed) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.11f))
                                        .clickable {
                                            saveProgress(force = true)
                                            exoPlayer?.pause()
                                            onOpenFullStory?.invoke(currentSelection.copy(initial = currentEpisode))
                                        }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Rounded.SmartDisplay, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "观看完整剧情·$statusText",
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

                        // Relative drag-only progress bar
                        DragOnlyProgressBar(
                            positionSec = displayPos,
                            durationSec = durationSec,
                            ready = ready,
                            activeColor = if (scrubbing) Color.White.copy(alpha = 0.75f) else MuYbabyColors.Mint,
                            scrubbing = scrubbing,
                            feedStyle = isFeed,
                            onScrubStart = { startPos ->
                                scrubTargetSec = startPos
                                scrubbing = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.10f))
                                        .clickable { activePanel = PlayerPanel.EPISODES }
                                        .padding(horizontal = 14.dp),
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
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.10f))
                                        .clickable {
                                            if (isWideVideo) cleanMode = !cleanMode else setFullscreenMode(true)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isWideVideo) Icons.Rounded.CropFree else Icons.Rounded.Fullscreen,
                                        contentDescription = if (isWideVideo) "清屏" else "全屏",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Animated Drawers & Sheets (matching iOS PlayerEpisodePanel / playbackOptions)
        AnimatedVisibility(
            visible = activePanel != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.40f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { activePanel = null },
                    ),
            )
        }

        AnimatedVisibility(
            visible = activePanel != null,
            enter = if (isLandscape) slideInHorizontally(tween(240)) { it } else slideInVertically(tween(240)) { it },
            exit = if (isLandscape) slideOutHorizontally(tween(200)) { it } else slideOutVertically(tween(200)) { it },
            modifier = Modifier.align(if (isLandscape) Alignment.CenterEnd else Alignment.BottomCenter),
        ) {
            val panel = activePanel
            if (panel != null) {
                val isLightSheet = !isLandscape && (panel == PlayerPanel.EPISODES || panel == PlayerPanel.OPTIONS)
                val sheetBg = when {
                    isLandscape && panel == PlayerPanel.OPTIONS -> Color(0xE614161A)
                    isLandscape -> Color(0xFF17181B)
                    panel == PlayerPanel.EPISODES -> Color.White
                    panel == PlayerPanel.OPTIONS -> Color(0xFFF6F6F8)
                    else -> Color(0xFF181A1F)
                }
                val sheetHeightFrac = when (panel) {
                    PlayerPanel.EPISODES -> 0.60f
                    PlayerPanel.OPTIONS -> 0.68f
                    else -> 0.56f
                }
                Box(
                    modifier = Modifier
                        .then(
                            if (isLandscape) {
                                Modifier
                                    .fillMaxHeight()
                                    .width(if (panel == PlayerPanel.EPISODES) 300.dp else 330.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(sheetHeightFrac)
                            }
                        )
                        .clip(
                            if (isLandscape) RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
                            else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                        )
                        .background(sheetBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = if (isLightSheet) 8.dp else 14.dp,
                            bottom = (if (isLandscape) 12.dp else navPadding + 10.dp),
                        ),
                ) {
                    when (panel) {
                        PlayerPanel.EPISODES -> PlayerEpisodeDrawer(
                            selection = currentSelection,
                            currentEpisode = currentEpisode,
                            seasons = seasons,
                            library = library,
                            landscape = isLandscape,
                            onChooseEpisode = { ep -> switchToEpisode(ep) },
                            onOpenDetails = { openDetailsOverlay() },
                            onOpenSeries = { s ->
                                activePanel = null
                                if (fullscreen) setFullscreenMode(false)
                                saveProgress(force = true)
                                onOpenSeries?.invoke(s)
                            },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.OPTIONS -> PlayerOptionsDrawer(
                            landscape = isLandscape,
                            effectiveSpeed = effectiveSpeed,
                            quality = quality,
                            cleanMode = cleanMode,
                            settings = settings,
                            sleepMinutes = sleepMinutes,
                            onSelectSpeed = { rate ->
                                unlockSpeed()
                                speed = rate
                            },
                            onSelectQuality = { q -> qualityOverride = q },
                            onToggleClean = {
                                cleanMode = !cleanMode
                                activePanel = null
                                if (cleanMode && isLandscape) controlsVisible = false
                            },
                            onOpenSleep = { activePanel = PlayerPanel.SLEEP },
                            onDanmakuEnabled = { loadDanmaku(positionSec, reset = true) },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.SPEED -> PlayerChoiceSheet(
                            title = "倍速",
                            items = PLAYBACK_SPEEDS.map { it to (if (it == 1f) "1×（默认）" else "${formatSpeed(it)}×") },
                            selected = effectiveSpeed,
                            onSelect = { rate ->
                                unlockSpeed()
                                speed = rate
                                activePanel = null
                            },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.QUALITY -> PlayerChoiceSheet(
                            title = "清晰度",
                            items = PLAYBACK_QUALITIES.map { it to (if (it == "auto") "智能" else it.uppercase()) },
                            selected = quality,
                            onSelect = { q ->
                                qualityOverride = q
                                activePanel = null
                            },
                            onClose = { activePanel = null },
                        )
                        PlayerPanel.DANMAKU -> PlayerDanmakuListSheet(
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
                        PlayerPanel.SLEEP -> PlayerChoiceSheet(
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

        // 8. In-Player Fullscreen Color-Graded Series Detail Sheet (exact iOS PlaybackSeriesDetail)
        AnimatedVisibility(
            visible = showingDetails,
            enter = slideInVertically(tween(240)) { it / 4 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it / 4 } + fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlaybackSeriesDetailOverlay(
                selection = currentSelection,
                currentEpisode = currentEpisode,
                library = library,
                onSelectEpisode = { chosen ->
                    showingDetails = false
                    if (isFeed) {
                        saveProgress(force = true)
                        exoPlayer?.pause()
                        onOpenFullStory?.invoke(currentSelection.copy(initial = chosen))
                    } else {
                        if (chosen.id != currentEpisode.id) switchToEpisode(chosen)
                        wantsPlayback = true
                        exoPlayer?.play()
                    }
                },
                onPlaySeason = { seasonSel ->
                    showingDetails = false
                    if (isFeed) {
                        saveProgress(force = true)
                        exoPlayer?.pause()
                        onOpenFullStory?.invoke(seasonSel)
                    } else {
                        adoptSelection(seasonSel)
                    }
                },
                onOpenSeries = { relatedSeries ->
                    showingDetails = false
                    onOpenSeries?.invoke(relatedSeries)
                },
                onDismiss = {
                    showingDetails = false
                    if (wantsPlayback) exoPlayer?.play()
                },
            )
        }
    }
}

@Composable
private fun SwipePreviewPage(
    series: Series,
    episode: Episode?,
    isLandscape: Boolean,
    modifier: Modifier = Modifier,
) {
    val coverUrl = series.coverURL
    var bmp by remember(coverUrl) { mutableStateOf(PosterLoader.cached(coverUrl)) }
    LaunchedEffect(coverUrl) {
        if (coverUrl.isNotBlank() && bmp == null) {
            bmp = PosterLoader.load(coverUrl)
        }
    }
    Box(
        modifier = modifier.background(if (isLandscape) Color.Black else MuYbabyColors.PortraitBackdrop),
        contentAlignment = Alignment.Center,
    ) {
        val img = bmp
        if (img != null) {
            Image(
                bitmap = img.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.32f),
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                .padding(horizontal = 16.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val epTag = episode?.shortLabel?.takeIf { it.isNotBlank() }
            Text(
                text = if (epTag != null) "${series.title} · $epTag" else series.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (series.abstract.isNotBlank()) {
                Text(
                    text = series.abstract,
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LandscapeStatusBar(context: Context) {
    var timeText by remember { mutableStateOf("") }
    var batteryPct by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            timeText = fmt.format(Date())
            batteryPct = runCatching {
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) (level * 100 / scale) else null
            }.getOrNull()
            delay(30_000)
        }
    }

    Box(modifier = Modifier.fillMaxWidth().height(18.dp)) {
        Text(
            text = timeText,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.Center),
        )
        batteryPct?.let { pct ->
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("$pct%", color = Color.White.copy(alpha = 0.88f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Rounded.BatteryStd, contentDescription = null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun SpeedPulseArrows() {
    val transition = rememberInfiniteTransition(label = "speedPulse")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720, easing = LinearEasing), RepeatMode.Restart),
        label = "pulsePhase",
    )
    val a1 = 0.30f + 0.70f * (1f - (phase * 2f).coerceIn(0f, 1f))
    val a2 = 0.30f + 0.70f * (1f - abs(phase - 0.5f) * 2f).coerceIn(0f, 1f)
    Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = a1), modifier = Modifier.size(14.dp))
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = a2), modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun VideoTextureSurface(
    player: Player?,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply { isOpaque = false }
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

@Composable
private fun DragOnlyProgressBar(
    positionSec: Double,
    durationSec: Double,
    ready: Boolean,
    activeColor: Color,
    scrubbing: Boolean,
    feedStyle: Boolean,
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

    val trackHeight by animateDpAsState(
        targetValue = when {
            scrubbing && feedStyle -> 10.dp
            scrubbing -> 6.dp
            else -> 3.dp
        },
        animationSpec = tween(140),
        label = "trackH",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (scrubbing && feedStyle) 6.dp else if (scrubbing) 12.dp else 5.5.dp,
        animationSpec = tween(140),
        label = "thumbW",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (scrubbing && feedStyle) 18.dp else if (scrubbing) 12.dp else 5.5.dp,
        animationSpec = tween(140),
        label = "thumbH",
    )

    BoxWithConstraints(
        modifier = modifier
            .height(if (feedStyle) 30.dp else 26.dp)
            .pointerInput(Unit) {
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
                        if (engaged && latestDuration > 0.0) onScrubEnd(currentScrubSec)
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
        val barWidth = maxWidth
        val trackShape = RoundedCornerShape(trackHeight / 2)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(trackShape)
                .background(Color.White.copy(alpha = 0.24f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(trackHeight)
                .clip(trackShape)
                .background(activeColor),
        )
        if (scrubbing || fraction > 0f) {
            Box(
                modifier = Modifier
                    .offset(x = (barWidth * fraction - thumbWidth / 2).coerceIn(0.dp, (barWidth - thumbWidth).coerceAtLeast(0.dp)))
                    .size(width = thumbWidth, height = thumbHeight)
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
            .background(Color.Black.copy(alpha = 0.40f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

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
            .shadow(10.dp, shape)
            .clip(shape)
            .background(Color(0xB8181A1F))
            .border(0.6.dp, Color.White.copy(alpha = 0.20f), shape)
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
                .background(Color(0xC2F0F0F2)),
        )
        Icon(icon, contentDescription = null, tint = Color.Black.copy(alpha = 0.35f), modifier = Modifier.size(20.dp).offset(y = 1.dp))
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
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

private fun volumeIcon(level: Float): ImageVector = when {
    level <= 0.01f -> Icons.Rounded.VolumeOff
    level < 0.35f -> Icons.Rounded.VolumeMute
    level < 0.70f -> Icons.Rounded.VolumeDown
    else -> Icons.Rounded.VolumeUp
}

private fun readInitialBrightness(activity: Activity?, context: Context): Float {
    val winVal = activity?.window?.attributes?.screenBrightness ?: -1f
    if (winVal in 0f..1f) return winVal
    return runCatching {
        val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        (raw / 255f).coerceIn(0.05f, 1f)
    }.getOrDefault(0.5f)
}

private fun readMediaVolume(audioManager: AudioManager?): Float {
    val am = audioManager ?: return 0.5f
    return runCatching {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }.getOrDefault(0.5f)
}

private fun shareSeries(context: Context, series: Series, episode: Episode) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${series.title} · ${episode.shortLabel}")
        }
        context.startActivity(Intent.createChooser(intent, "分享剧集"))
    }
}
