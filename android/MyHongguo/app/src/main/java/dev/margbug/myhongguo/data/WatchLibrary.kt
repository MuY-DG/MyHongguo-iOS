package dev.margbug.myhongguo.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.bridge.HongguoException
import dev.margbug.myhongguo.model.AccountStateDTO
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CloudFavoriteItem
import dev.margbug.myhongguo.model.CloudProgressItem
import dev.margbug.myhongguo.model.CloudReservationItem
import dev.margbug.myhongguo.model.CloudReservationsDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.HongguoAccount
import dev.margbug.myhongguo.model.Series
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

@Serializable
data class LocalWatchEntry(
    val series: Series,
    val episodeID: String = "",
    val episodeIndex: Int = 0,
    val positions: Map<String, Double> = emptyMap(),
    val favorite: Boolean = false,
    val updatedAtMs: Long = 0L,
)

class AppSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("muybaby_prefs", Context.MODE_PRIVATE)

    var appearance by mutableStateOf(prefs.getString("appearance", "system") ?: "system")
        private set
    var quality by mutableStateOf(prefs.getString("quality", "auto") ?: "auto")
        private set
    var autoplay by mutableStateOf(prefs.getBoolean("autoplay", true))
        private set
    var autoplayNextSeason by mutableStateOf(prefs.getBoolean("autoplayNextSeason", true))
        private set
    var showDanmaku by mutableStateOf(prefs.getBoolean("danmaku", true))
        private set
    var danmakuSize by mutableStateOf(prefs.getString("danmakuSize", "标准") ?: "标准")
        private set
    var danmakuLanes by mutableIntStateOf(prefs.getInt("danmakuLanes", 4).coerceIn(1, 5))
        private set
    var danmakuOpacity by mutableFloatStateOf(prefs.getFloat("danmakuOpacity", 1f).coerceIn(0.3f, 1f))
        private set
    var homeFeedScope by mutableStateOf(prefs.getString("homeFeedScope", "漫剧") ?: "漫剧")
        private set

    fun updateAppearance(v: String) {
        appearance = v
        prefs.edit().putString("appearance", v).apply()
    }

    fun updateQuality(v: String) {
        quality = v
        prefs.edit().putString("quality", v).apply()
    }

    fun updateAutoplay(v: Boolean) {
        autoplay = v
        prefs.edit().putBoolean("autoplay", v).apply()
    }

    fun updateAutoplayNextSeason(v: Boolean) {
        autoplayNextSeason = v
        prefs.edit().putBoolean("autoplayNextSeason", v).apply()
    }

    fun updateShowDanmaku(v: Boolean) {
        showDanmaku = v
        prefs.edit().putBoolean("danmaku", v).apply()
    }

    fun updateDanmakuSize(v: String) {
        danmakuSize = v
        prefs.edit().putString("danmakuSize", v).apply()
    }

    fun updateDanmakuLanes(v: Int) {
        val clamped = v.coerceIn(1, 5)
        danmakuLanes = clamped
        prefs.edit().putInt("danmakuLanes", clamped).apply()
    }

    fun updateDanmakuOpacity(v: Float) {
        val clamped = v.coerceIn(0.3f, 1f)
        danmakuOpacity = clamped
        prefs.edit().putFloat("danmakuOpacity", clamped).apply()
    }

    fun updateHomeFeedScope(v: String) {
        val normalized = when (v) {
            "全部", "真人剧", "漫剧" -> v
            "短剧" -> "真人剧"
            else -> "漫剧"
        }
        homeFeedScope = normalized
        prefs.edit().putString("homeFeedScope", normalized).apply()
    }
}

class WatchLibrary(context: Context) {
    private val storeFile = File(context.filesDir, "muybaby_library_v1.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val uploadMutex = Mutex()

    private val localEntries = mutableMapOf<String, LocalWatchEntry>()
    private val cloudHistory = mutableMapOf<String, CloudProgressItem>()
    private val cloudFavs = mutableMapOf<String, CloudFavoriteItem>()
    private val cloudUpcoming = mutableListOf<CloudReservationItem>()
    private val cloudOnline = mutableListOf<CloudReservationItem>()

    var signedIn by mutableStateOf(false)
        private set
    var account by mutableStateOf<HongguoAccount?>(null)
        private set
    var cloudSyncing by mutableStateOf(false)
        private set
    var cloudError by mutableStateOf<String?>(null)
        private set
    var reportCooldownSec by mutableLongStateOf(0L)
        private set
    var authRevision by mutableIntStateOf(0)
        private set

    val recent = mutableStateListOf<LocalWatchEntry>()
    val favorites = mutableStateListOf<LocalWatchEntry>()
    val reservations = mutableStateListOf<CloudReservationItem>()

    private var lastUploadAtMs = 0L
    private var lastUploadEp = ""
    private var lastUploadPos = 0.0

    init {
        loadLocal()
        rebuildMerged()
    }

    val cloudSummary: String
        get() = when {
            cloudSyncing -> "正在同步云端数据…"
            signedIn -> "历史 ${recent.size} · 收藏 ${favorites.size} · 预约 ${reservations.size}"
            else -> "未登录，仅保存在本机"
        }

    fun entry(seriesID: String): LocalWatchEntry? {
        val local = localEntries[seriesID]
        val cloud = cloudHistory[seriesID]
        val fav = cloudFavs.containsKey(seriesID) || local?.favorite == true
        if (local == null && cloud == null && !fav) return null
        val baseSeries = local?.series ?: cloud?.series ?: cloudFavs[seriesID]?.series ?: return null
        val positions = (local?.positions ?: emptyMap()).toMutableMap()
        if (cloud != null && cloud.episodeID.isNotEmpty() && !positions.containsKey(cloud.episodeID)) {
            positions[cloud.episodeID] = cloud.positionSeconds
        }
        val epId = local?.episodeID?.ifBlank { cloud?.episodeID.orEmpty() } ?: cloud?.episodeID.orEmpty()
        val epIdx = if ((local?.episodeIndex ?: 0) > 0) local!!.episodeIndex else (cloud?.episodeIndex ?: 0)
        val updated = maxOf(local?.updatedAtMs ?: 0L, (cloud?.updatedAt ?: 0L) * 1000L)
        return LocalWatchEntry(
            series = baseSeries,
            episodeID = epId,
            episodeIndex = epIdx,
            positions = positions,
            favorite = fav,
            updatedAtMs = updated,
        )
    }

    fun isFavorite(seriesID: String): Boolean =
        cloudFavs.containsKey(seriesID) || localEntries[seriesID]?.favorite == true

    fun hasWatched(seriesID: String): Boolean =
        cloudHistory.containsKey(seriesID) || (localEntries[seriesID]?.episodeID?.isNotEmpty() == true)

    fun savedPosition(seriesID: String, episodeID: String): Double =
        entry(seriesID)?.positions?.get(episodeID) ?: 0.0

    fun isReserved(seriesID: String): Boolean =
        reservations.any { it.series.id == seriesID }

    suspend fun restoreSession() {
        try {
            val state = HongguoApi.call<AccountStateDTO>(BridgeRequest(action = "account_state"))
            signedIn = state.signedIn
            account = if (state.signedIn) state.account else null
            reportCooldownSec = state.reportCooldownSec ?: 0L
            if (state.signedIn) {
                refreshCloud()
            }
        } catch (_: Throwable) {
            // Keep guest state if offline.
        }
    }

    fun completeLogin(newAccount: HongguoAccount) {
        signedIn = true
        account = newAccount
        cloudError = null
        authRevision += 1
        scope.launch { refreshCloud() }
    }

    suspend fun logout(): String? {
        return try {
            HongguoApi.call<Boolean>(BridgeRequest(action = "account_logout"))
            signedIn = false
            account = null
            reportCooldownSec = 0L
            cloudError = null
            cloudHistory.clear()
            cloudFavs.clear()
            cloudUpcoming.clear()
            cloudOnline.clear()
            authRevision += 1
            rebuildMerged()
            null
        } catch (e: Throwable) {
            e.message ?: "退出登录失败"
        }
    }

    suspend fun refreshCloud() {
        if (!signedIn || cloudSyncing) return
        cloudSyncing = true
        cloudError = null
        try {
            val state = runCatching {
                HongguoApi.call<AccountStateDTO>(BridgeRequest(action = "account_state"))
            }.getOrNull()
            if (state != null) {
                signedIn = state.signedIn
                account = if (state.signedIn) state.account else null
                reportCooldownSec = state.reportCooldownSec ?: 0L
                if (!state.signedIn) {
                    cloudHistory.clear()
                    cloudFavs.clear()
                    cloudUpcoming.clear()
                    cloudOnline.clear()
                    rebuildMerged()
                    return
                }
            }

            val errors = mutableListOf<String>()
            runCatching {
                HongguoApi.items<CloudProgressItem>(BridgeRequest(action = "cloud_history"))
            }.onSuccess { list ->
                cloudHistory.clear()
                list.forEach { if (it.series.id.isNotEmpty()) cloudHistory[it.series.id] = it }
            }.onFailure { errors.add(it.message ?: "历史同步失败") }

            runCatching {
                HongguoApi.items<CloudFavoriteItem>(BridgeRequest(action = "cloud_favorites"))
            }.onSuccess { list ->
                cloudFavs.clear()
                list.forEach { if (it.series.id.isNotEmpty()) cloudFavs[it.series.id] = it }
            }.onFailure { errors.add(it.message ?: "收藏同步失败") }

            runCatching {
                HongguoApi.call<CloudReservationsDTO>(BridgeRequest(action = "cloud_reservations"))
            }.onSuccess { dto ->
                cloudUpcoming.clear()
                cloudUpcoming.addAll(dto.upcoming.orEmpty())
                cloudOnline.clear()
                cloudOnline.addAll(dto.online.orEmpty())
            }.onFailure { errors.add(it.message ?: "预约同步失败") }

            cloudError = errors.firstOrNull()
            rebuildMerged()
        } finally {
            cloudSyncing = false
        }
    }

    fun toggleFavorite(series: Series) {
        if (series.id.isEmpty()) return
        val nowFav = !isFavorite(series.id)
        val existing = localEntries[series.id]
        localEntries[series.id] = (existing ?: LocalWatchEntry(series = series)).copy(
            series = mergeSeriesMeta(existing?.series, series),
            favorite = nowFav,
            updatedAtMs = System.currentTimeMillis(),
        )
        if (nowFav) {
            cloudFavs[series.id] = CloudFavoriteItem(series = series, collectedAt = System.currentTimeMillis() / 1000L)
        } else {
            cloudFavs.remove(series.id)
        }
        saveLocal()
        rebuildMerged()

        if (signedIn) {
            scope.launch {
                runCatching {
                    HongguoApi.items<CloudFavoriteItem>(
                        BridgeRequest(action = "cloud_set_favorite", seriesID = series.id, add = nowFav)
                    )
                }.onSuccess { updated ->
                    cloudFavs.clear()
                    updated.forEach { if (it.series.id.isNotEmpty()) cloudFavs[it.series.id] = it }
                    rebuildMerged()
                }
            }
        }
    }

    fun record(
        series: Series,
        episode: Episode,
        seconds: Double,
        duration: Double,
        force: Boolean = false,
        finished: Boolean = false,
    ) {
        if (series.id.isEmpty() || episode.id.isEmpty()) return
        val now = System.currentTimeMillis()
        val existing = localEntries[series.id]
        val positions = (existing?.positions ?: emptyMap()).toMutableMap()
        positions[episode.id] = if (finished) 0.0 else seconds.coerceAtLeast(0.0)
        localEntries[series.id] = LocalWatchEntry(
            series = mergeSeriesMeta(existing?.series, series),
            episodeID = episode.id,
            episodeIndex = episode.index,
            positions = positions,
            favorite = existing?.favorite ?: cloudFavs.containsKey(series.id),
            updatedAtMs = now,
        )
        saveLocal()
        rebuildMerged()

        if (!signedIn) return
        val moved = lastUploadEp != episode.id || kotlin.math.abs(seconds - lastUploadPos) >= 10.0
        if (!force && (now - lastUploadAtMs < 15_000L || !moved)) return
        if (force && !finished && lastUploadEp == episode.id && kotlin.math.abs(seconds - lastUploadPos) < 1.0) return
        lastUploadAtMs = now
        lastUploadEp = episode.id
        lastUploadPos = seconds

        val existingBookType = cloudHistory[series.id]?.bookType ?: 0
        val contentType = if (episode.resolvedContentType > 0) episode.resolvedContentType else series.resolvedContentType
        val totalDuration = if (duration > 0) duration else episode.seconds
        scope.launch {
            uploadMutex.withLock {
                runCatching {
                    HongguoApi.call<Boolean>(
                        BridgeRequest(
                            action = "cloud_upload_progress",
                            seriesID = series.id,
                            title = series.title,
                            coverURL = series.coverURL,
                            episodeID = episode.id,
                            episodeIndex = episode.index,
                            episodeCount = series.episodeCount,
                            positionMS = (seconds.coerceAtLeast(0.0) * 1000.0).toLong(),
                            durationMS = (totalDuration.coerceAtLeast(0.0) * 1000.0).toLong(),
                            bookType = existingBookType,
                            contentType = contentType,
                        )
                    )
                }
            }
        }
    }

    suspend fun reserve(series: Series) {
        if (!signedIn) throw HongguoException("请先登录 MuYbaby 账号")
        if (series.id.isEmpty()) return
        HongguoApi.call<Boolean>(BridgeRequest(action = "cloud_reserve", seriesID = series.id))
        refreshCloud()
    }

    suspend fun deleteReservation(item: CloudReservationItem) {
        if (!signedIn) return
        val deleteID = item.deleteID
        if (deleteID.isEmpty()) return
        runCatching {
            HongguoApi.items<CloudReservationItem>(
                BridgeRequest(
                    action = "cloud_delete_reservations",
                    itemIDs = listOf(deleteID),
                    online = item.online,
                )
            )
        }.onSuccess { updated ->
            if (item.online) {
                cloudOnline.clear()
                cloudOnline.addAll(updated)
            } else {
                cloudUpcoming.clear()
                cloudUpcoming.addAll(updated)
            }
            rebuildMerged()
        }
    }

    private fun mergeSeriesMeta(old: Series?, fresh: Series): Series {
        if (old == null) return fresh
        return fresh.copy(
            title = fresh.title.ifBlank { old.title },
            coverURL = fresh.coverURL.ifBlank { old.coverURL },
            abstract = fresh.abstract.ifBlank { old.abstract },
            score = fresh.score.ifBlank { old.score },
            category = fresh.category.ifBlank { old.category },
            statusText = fresh.statusText.ifBlank { old.statusText },
            episodeCount = if (fresh.episodeCount > 0) fresh.episodeCount else old.episodeCount,
            releaseStatus = if (fresh.releaseStatus != 0) fresh.releaseStatus else old.releaseStatus,
            tags = if (!fresh.tags.isNullOrEmpty()) fresh.tags else old.tags,
            actors = if (!fresh.actors.isNullOrEmpty()) fresh.actors else old.actors,
            contentType = fresh.contentType ?: old.contentType,
            followCount = fresh.followCount ?: old.followCount,
        )
    }

    private fun rebuildMerged() {
        val allIds = (localEntries.keys + cloudHistory.keys + cloudFavs.keys).toSet()
        val recentList = mutableListOf<LocalWatchEntry>()
        val favList = mutableListOf<LocalWatchEntry>()
        for (id in allIds) {
            val merged = entry(id) ?: continue
            if (merged.episodeID.isNotEmpty() || cloudHistory.containsKey(id)) {
                recentList.add(merged)
            }
            if (merged.favorite) {
                favList.add(merged)
            }
        }
        recent.clear()
        recent.addAll(recentList.sortedByDescending { it.updatedAtMs })

        favorites.clear()
        favorites.addAll(favList.sortedByDescending {
            maxOf(it.updatedAtMs, (cloudFavs[it.series.id]?.collectedAt ?: 0L) * 1000L)
        })

        reservations.clear()
        reservations.addAll((cloudOnline + cloudUpcoming).distinctBy { it.series.id })
    }

    private fun loadLocal() {
        if (!storeFile.exists()) return
        runCatching {
            val text = storeFile.readText(Charsets.UTF_8)
            val list = HongguoApi.json.decodeFromString(ListSerializer(LocalWatchEntry.serializer()), text)
            localEntries.clear()
            list.forEach { if (it.series.id.isNotEmpty()) localEntries[it.series.id] = it }
        }
    }

    private fun saveLocal() {
        val snapshot = localEntries.values.toList()
        scope.launch(Dispatchers.IO) {
            runCatching {
                val encoded = HongguoApi.json.encodeToString(ListSerializer(LocalWatchEntry.serializer()), snapshot)
                val tmp = File(storeFile.parentFile, "${storeFile.name}.tmp")
                tmp.writeText(encoded, Charsets.UTF_8)
                if (!tmp.renameTo(storeFile)) {
                    storeFile.writeText(encoded, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }
}
