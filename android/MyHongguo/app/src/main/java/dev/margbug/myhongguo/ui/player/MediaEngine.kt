package dev.margbug.myhongguo.ui.player

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dev.margbug.myhongguo.bridge.MediaHttp

internal enum class StreamKind { HLS, DASH, PROGRESSIVE }

/**
 * Classifies a Go loopback proxy URL without relying on DefaultMediaSourceFactory
 * reflection, matching tv/android PlaybackController.
 */
internal fun detectStreamKind(url: String): StreamKind {
    val path = runCatching { Uri.parse(url).path.orEmpty().lowercase() }
        .getOrDefault(url.substringBefore('?').lowercase())
    return when {
        path.endsWith(".m3u8") || path.contains(".m3u8") -> StreamKind.HLS
        path.endsWith(".mpd") || path.contains(".mpd") -> StreamKind.DASH
        else -> StreamKind.PROGRESSIVE
    }
}

/**
 * Builds an ExoPlayer tuned for phone short/comic drama playback through the
 * in-process Go loopback proxy:
 * - Decoder fallback enabled (handles OEM hardware MediaCodec quirks)
 * - Bounded LoadControl buffers (respects low-RAM devices)
 * - Proper Movie AudioAttributes with audio focus & noisy-headphone handling
 */
@OptIn(UnstableApi::class)
internal fun buildMuYbabyExoPlayer(context: Context): ExoPlayer {
    val renderers = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val targetBufferBytes = if (am?.isLowRamDevice == true) 16 * 1024 * 1024 else 32 * 1024 * 1024
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(15_000, 30_000, 1_000, 2_000)
        .setTargetBufferBytes(targetBufferBytes)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()
    val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()
    return ExoPlayer.Builder(context, renderers)
        .setLoadControl(loadControl)
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()
}

/**
 * Builds an explicit MediaSource backed by OkHttpDataSource with Proxy.NO_PROXY
 * so 127.0.0.1 loopback streams bypass any system/VPN proxy and require zero
 * reflective factory lookups under R8.
 */
@OptIn(UnstableApi::class)
internal fun buildLoopbackMediaSource(url: String): MediaSource {
    val http = OkHttpDataSource.Factory(MediaHttp.loopbackClient)
    val kind = detectStreamKind(url)
    val item = MediaItem.Builder()
        .setUri(url)
        .apply {
            when (kind) {
                StreamKind.HLS -> setMimeType(MimeTypes.APPLICATION_M3U8)
                StreamKind.DASH -> setMimeType(MimeTypes.APPLICATION_MPD)
                StreamKind.PROGRESSIVE -> Unit
            }
        }
        .build()
    return when (kind) {
        StreamKind.HLS -> HlsMediaSource.Factory(http)
            .setAllowChunklessPreparation(true)
            .createMediaSource(item)
        StreamKind.DASH -> DashMediaSource.Factory(http)
            .createMediaSource(item)
        StreamKind.PROGRESSIVE -> ProgressiveMediaSource.Factory(http)
            .createMediaSource(item)
    }
}

/** Resolves effective display aspect ratio while guarding against bogus SAR values. */
internal fun resolveVideoAspectRatio(size: VideoSize): Float? {
    if (size.width <= 0 || size.height <= 0) return null
    val raw = size.width.toFloat() / size.height.toFloat()
    val sar = size.pixelWidthHeightRatio
    val effective = if (sar.isFinite() && sar > 0f && !(size.height > size.width && sar > 1.05f)) {
        raw * sar
    } else {
        raw
    }
    return effective.takeIf { it.isFinite() && it > 0.1f && it < 6f }
}

internal fun isDecoderRecoveryError(error: PlaybackException): Boolean = when (error.errorCode) {
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED -> true
    else -> false
}

internal fun isNetworkOrIoError(error: PlaybackException): Boolean =
    error.errorCode in 2000..2999

/**
 * Pure relative scrubbing helper shared by Android portrait & landscape progress bars.
 * Starts from the current playback position without jumping to finger touch X, then
 * advances/rewinds proportionally to horizontal finger movement delta.
 */
internal fun computeRelativeScrubPosition(
    currentSec: Double,
    deltaX: Float,
    widthPx: Float,
    durationSec: Double,
): Double {
    if (!durationSec.isFinite() || durationSec <= 0.0 || !widthPx.isFinite() || widthPx <= 0f) {
        return currentSec.coerceAtLeast(0.0)
    }
    val deltaSec = (deltaX.toDouble() / widthPx.toDouble()) * durationSec
    return (currentSec + deltaSec).coerceIn(0.0, durationSec)
}
