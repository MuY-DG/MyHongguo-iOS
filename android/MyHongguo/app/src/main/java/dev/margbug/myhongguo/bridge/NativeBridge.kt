package dev.margbug.myhongguo.bridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.MediaLeaseDTO
import dev.margbug.myhongguo.model.ResponseEnvelope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.OkHttpClient
import java.io.File
import java.net.Proxy
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class HongguoException(message: String) : Exception(message)

object NativeBridge {
    @Volatile
    var loaded: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("hgbridge")
            loaded = true
        } catch (t: Throwable) {
            loadError = t.message ?: "无法加载内核 libhgbridge.so"
        }
    }

    external fun newRequest(): Long
    external fun cancel(token: Long)
    external fun deleteRequest(token: Long)
    external fun call(token: Long, directory: String, inputUtf8: ByteArray): ByteArray
    external fun releaseMedia(id: String)
    external fun resetMedia()
    external fun checkMediaAlive(): Boolean
    external fun mediaGeneration(): Long
}

/**
 * Dedicated OkHttpClient for talking to the in-process Go loopback media proxy
 * (`127.0.0.1`). Explicitly sets Proxy.NO_PROXY so Wi-Fi/VPN proxies on the device
 * never hijack local loopback requests.
 */
object MediaHttp {
    val loopbackClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

class PlaybackLease(
    val id: String,
    val url: String,
) {
    private val released = AtomicBoolean(false)

    fun release() {
        if (released.compareAndSet(false, true) && id.isNotEmpty()) {
            HongguoApi.releaseMediaAsync(id)
        }
    }
}

object HongguoApi {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = false
        isLenient = true
    }

    @Volatile
    private var profileDir: String = ""

    /**
     * Test hook for JVM / Robolectric tests where libhgbridge.so is not loaded.
     * Production builds leave this null.
     */
    @Volatile
    internal var testCallOverride: (suspend (BridgeRequest) -> String)? = null

    fun init(context: Context) {
        val dir = File(context.filesDir, "MyHongguo")
        if (!dir.exists()) dir.mkdirs()
        profileDir = dir.absolutePath
        PosterLoader.init(context)
    }

    suspend fun checkMediaAliveAsync(): Boolean = withContext(Dispatchers.IO) {
        if (NativeBridge.loaded) runCatching { NativeBridge.checkMediaAlive() }.getOrDefault(true) else true
    }

    fun releaseMediaAsync(id: String) {
        if (id.isEmpty() || !NativeBridge.loaded) return
        ioScope.launch {
            runCatching { NativeBridge.releaseMedia(id) }
        }
    }

    fun resetMediaAsync() {
        if (!NativeBridge.loaded) return
        ioScope.launch {
            runCatching { NativeBridge.resetMedia() }
        }
    }

    suspend fun resetMediaAndWait() = withContext(Dispatchers.IO) {
        if (NativeBridge.loaded) {
            runCatching { NativeBridge.resetMedia() }
        }
    }

    fun mediaGeneration(): Long = if (NativeBridge.loaded) runCatching { NativeBridge.mediaGeneration() }.getOrDefault(0L) else 0L

    suspend inline fun <reified T> call(request: BridgeRequest): T {
        return callWithSerializer(request, serializer())
    }

    suspend inline fun <reified T> items(request: BridgeRequest): List<T> {
        val env = send(request, ListSerializer(serializer<T>()))
        env.error?.let { throw HongguoException(it) }
        return env.value.orEmpty()
    }

    suspend fun play(episode: Episode, quality: String): PlaybackLease {
        val dto = callWithSerializer(
            BridgeRequest(action = "play", episodeID = episode.id, quality = quality),
            MediaLeaseDTO.serializer(),
        )
        if (dto.id.isEmpty() || dto.url.isEmpty()) {
            throw HongguoException("未能获取播放地址")
        }
        return PlaybackLease(id = dto.id, url = dto.url)
    }

    suspend fun <T> callWithSerializer(request: BridgeRequest, valueSerializer: KSerializer<T>): T {
        val env = send(request, valueSerializer)
        env.error?.let { throw HongguoException(it) }
        return env.value ?: throw HongguoException("服务未返回数据")
    }

    suspend fun <T> send(
        request: BridgeRequest,
        valueSerializer: KSerializer<T>,
    ): ResponseEnvelope<T> {
        testCallOverride?.let { override ->
            val replyText = override(request)
            val envSerializer = ResponseEnvelope.serializer(valueSerializer)
            return json.decodeFromString(envSerializer, replyText)
        }
        if (!NativeBridge.loaded) {
            throw HongguoException(NativeBridge.loadError ?: "内核未加载")
        }
        val payload = json.encodeToString(BridgeRequest.serializer(), request).toByteArray(Charsets.UTF_8)
        val token = NativeBridge.newRequest()
        try {
            val replyBytes = withContext(Dispatchers.IO) {
                NativeBridge.call(token, profileDir, payload)
            }
            val replyText = replyBytes.toString(Charsets.UTF_8)
            val envSerializer = ResponseEnvelope.serializer(valueSerializer)
            return json.decodeFromString(envSerializer, replyText)
        } catch (ce: CancellationException) {
            NativeBridge.cancel(token)
            throw ce
        } finally {
            NativeBridge.deleteRequest(token)
        }
    }
}

object PosterLoader {
    private val volatileKeys = setOf(
        "x-expires", "x-signature", "rk3s", "l", "expires", "signature", "token", "policy", "x-tos-signature"
    )

    private val memoryCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val mutex = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<Bitmap?>>()
    private var diskDir: File? = null

    fun init(context: Context) {
        val dir = File(context.cacheDir, "MyHongguoPosters")
        if (!dir.exists()) dir.mkdirs()
        diskDir = dir
    }

    fun cacheKey(rawUrl: String): String {
        if (rawUrl.isBlank()) return ""
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return rawUrl
        if (uri.scheme.isNullOrBlank() || uri.host.isNullOrBlank()) return rawUrl
        val names = uri.queryParameterNames
        if (names.isEmpty()) return rawUrl
        val builder = uri.buildUpon().clearQuery()
        for (name in names.sorted()) {
            if (name.lowercase() in volatileKeys) continue
            for (v in uri.getQueryParameters(name)) {
                builder.appendQueryParameter(name, v)
            }
        }
        return builder.build().toString()
    }

    fun cached(rawUrl: String): Bitmap? {
        if (rawUrl.isBlank()) return null
        return memoryCache.get(cacheKey(rawUrl))
    }

    fun isSignedUrlExpired(rawUrl: String): Boolean {
        if (rawUrl.isBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val names = uri.queryParameterNames ?: return false
        val nowSec = System.currentTimeMillis() / 1000L
        for (name in names) {
            val lower = name.lowercase()
            if (lower == "x-expires" || lower == "expires") {
                val ts = uri.getQueryParameter(name)?.toLongOrNull() ?: continue
                if (ts > 1_000_000_000L) {
                    return ts <= nowSec + 60L
                }
            }
        }
        return false
    }

    suspend fun prewarm(rawUrl: String) {
        if (rawUrl.isBlank() || cached(rawUrl) != null) return
        runCatching { load(rawUrl) }
    }

    suspend fun load(rawUrl: String): Bitmap? {
        if (rawUrl.isBlank()) return null
        val key = cacheKey(rawUrl)
        memoryCache.get(key)?.let { return it }

        var owner = false
        val deferred = mutex.withLock {
            val existing = inFlight[key]
            if (existing != null) {
                existing
            } else {
                owner = true
                CompletableDeferred<Bitmap?>().also { inFlight[key] = it }
            }
        }
        if (!owner) {
            return runCatching { deferred.await() }.getOrNull()
        }

        return try {
            val bmp = withContext(Dispatchers.IO) {
                loadFromDisk(key)?.also { memoryCache.put(key, it) }
            } ?: run {
                val base64 = HongguoApi.call<String>(BridgeRequest(action = "image", query = rawUrl))
                withContext(Dispatchers.IO) {
                    val bytes = Base64.decode(base64, Base64.DEFAULT)
                    decodeScaled(bytes)?.also { decoded ->
                        memoryCache.put(key, decoded)
                        saveToDisk(key, bytes)
                    }
                }
            }
            deferred.complete(bmp)
            bmp
        } catch (ce: CancellationException) {
            deferred.complete(null)
            throw ce
        } catch (_: Throwable) {
            deferred.complete(null)
            null
        } finally {
            mutex.withLock { inFlight.remove(key) }
        }
    }

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 640) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun diskFile(key: String): File? {
        val dir = diskDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(dir, name)
    }

    private fun loadFromDisk(key: String): Bitmap? {
        val file = diskFile(key) ?: return null
        if (!file.exists()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return decodeScaled(bytes)
    }

    private fun saveToDisk(key: String, bytes: ByteArray) {
        if (bytes.size > 4 * 1024 * 1024) return
        val file = diskFile(key) ?: return
        runCatching { file.writeBytes(bytes) }
    }
}
