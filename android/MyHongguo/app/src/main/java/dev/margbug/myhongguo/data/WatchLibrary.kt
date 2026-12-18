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
import dev.margbug.myhongguo.bridge.PosterLoader
import dev.margbug.myhongguo.model.AccountStateDTO
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CloudFavoriteItem
import dev.margbug.myhongguo.model.CloudProgressItem
import dev.margbug.myhongguo.model.CloudReservationItem
import dev.margbug.myhongguo.model.CloudReservationsDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.HongguoAccount
import dev.margbug.myhongguo.model.Season
import dev.margbug.myhongguo.model.Series
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import kotlin.math.abs

@Serializable
data class LocalWatchEntry(
    val series: Series,
    val episodeID: String = "",
    val episodeIndex: Int = 0,
    val positions: Map<String, Double> = emptyMap(),
    val completedEpisodes: Set<String> = emptySet(),
    val duration: Double = 0.0,
    val finished: Boolean = false,
    val favorite: Boolean = false,
    val favoritedAtMs: Long = 0L,
    val watchedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
) {
    val effectiveWatchedAtMs: Long
        get() = when {
            watchedAtMs > 0L -> watchedAtMs
            episodeID.isNotEmpty() -> updatedAtMs
            else -> 0L
        }
}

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
    private val hiddenFile = File(context.filesDir, "muybaby_hidden_cloud_history_v1.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val uploadMutex = Mutex()

    private val localEntries = mutableMapOf<String, LocalWatchEntry>()
    private val hiddenCloudHistory = mutableMapOf<String, Long>()
    private val cloudHistory = mutableMapOf<String, CloudProgressItem>()
    private val cloudFavList = mutableListOf<CloudFavoriteItem>()
    private val cloudFavIds = hashSetOf<String>()
    private val cloudUpcoming = mutableListOf<CloudReservationItem>()
    private val cloudOnline = mutableListOf<CloudReservationItem>()
    private val hydratedCoverIds = hashSetOf<String>()
    private val seasonLinks = mutableMapOf<String, MutableSet<String>>()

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
    var reservingIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var deletingReservationIds by mutableStateOf<Set<String>>(emptySet())
        private set

    val recent = mutableStateListOf<LocalWatchEntry>()
    val favorites = mutableStateListOf<LocalWatchEntry>()
    val reservations = mutableStateListOf<CloudReservationItem>()

    private var sessionGeneration = 0
    private var lastUploadAtMs = 0L
    private var lastUploadEp = ""
    private var lastUploadPos = 0.0

    init {
        loadLocal()
        loadHiddenCloudHistory()
        rebuildMerged()
    }

    val cloudSummary: String
        get() {
            val resvCount = cloudUpcoming.size + cloudOnline.size
            if (cloudSyncing && cloudFavList.isEmpty() && cloudHistory.isEmpty()) {
                return "正在同步云端数据…"
            }
            return if (signedIn) {
                "云端追剧 ${cloudFavList.size} · 观看记录 ${cloudHistory.size} · 预约 $resvCount"
            } else {
                "未登录，仅保存在本机"
            }
        }

    private fun isCloudHistoryHidden(item: CloudProgressItem): Boolean {
        val hiddenAtSec = hiddenCloudHistory[item.series.id] ?: return false
        return item.updatedAt <= hiddenAtSec
    }

    fun entry(seriesID: String): LocalWatchEntry? {
        val local = localEntries[seriesID]
        val rawCloud = if (signedIn) cloudHistory[seriesID] else null
        val cloud = rawCloud?.takeUnless { isCloudHistoryHidden(it) }
        val isCloudFav = signedIn && seriesID in cloudFavIds
        val fav = isCloudFav || local?.favorite == true
        if (local == null && cloud == null && !fav) return null

        val cloudFavSeries = if (isCloudFav) cloudFavList.firstOrNull { it.series.id == seriesID }?.series else null
        val baseSeries = when {
            local != null && cloud != null -> mergeSeriesMeta(cloud.series, local.series)
            local != null && cloudFavSeries != null -> mergeSeriesMeta(cloudFavSeries, local.series)
            local != null -> local.series
            cloud != null -> cloud.series.let { if (it.episodeCount == 0 && cloud.episodeCount > 0) it.copy(episodeCount = cloud.episodeCount) else it }
            cloudFavSeries != null -> cloudFavSeries
            else -> return null
        }

        val localWatched = local?.effectiveWatchedAtMs ?: 0L
        val cloudWatched = (cloud?.updatedAt ?: 0L) * 1000L
        val useCloudProgress = cloud != null && cloud.episodeIndex > 0 && (localWatched <= 0L || cloudWatched > localWatched)

        val positions = (local?.positions ?: emptyMap()).toMutableMap()
        val completed = (local?.completedEpisodes ?: emptySet()).toMutableSet()
        var duration = local?.duration ?: 0.0
        var finished = local?.finished ?: false
        var epId = local?.episodeID.orEmpty()
        var epIdx = local?.episodeIndex ?: 0

        if (cloud != null && cloud.episodeID.isNotEmpty() && !positions.containsKey(cloud.episodeID)) {
            positions[cloud.episodeID] = cloud.positionSeconds
        }
        if (useCloudProgress && cloud != null) {
            if (cloud.episodeID.isNotEmpty()) {
                epId = cloud.episodeID
                positions[cloud.episodeID] = cloud.positionSeconds
            }
            epIdx = cloud.episodeIndex
            if (cloud.durationMS > 0L) {
                duration = cloud.durationMS / 1000.0
                if (cloud.episodeID.isNotEmpty() && cloud.positionSeconds >= duration - 5.0) {
                    completed.add(cloud.episodeID)
                    if (baseSeries.episodeCount > 0 && cloud.episodeIndex >= baseSeries.episodeCount) {
                        finished = true
                    }
                }
            }
        }
        val watchedMs = maxOf(localWatched, cloudWatched)
        val favAtMs = maxOf(
            local?.favoritedAtMs ?: 0L,
            (cloudFavList.firstOrNull { it.series.id == seriesID }?.collectedAt ?: 0L) * 1000L,
        )
        return LocalWatchEntry(
            series = baseSeries,
            episodeID = epId,
            episodeIndex = epIdx,
            positions = positions,
            completedEpisodes = completed,
            duration = duration,
            finished = finished,
            favorite = fav,
            favoritedAtMs = favAtMs,
            watchedAtMs = watchedMs,
            updatedAtMs = maxOf(local?.updatedAtMs ?: 0L, watchedMs, favAtMs),
        )
    }

    fun isFavorite(seriesID: String): Boolean =
        (signedIn && seriesID in cloudFavIds) || localEntries[seriesID]?.favorite == true

    fun hasWatched(seriesID: String): Boolean {
        if ((localEntries[seriesID]?.effectiveWatchedAtMs ?: 0L) > 0L) return true
        val cloud = if (signedIn) cloudHistory[seriesID] else null
        return cloud != null && !isCloudHistoryHidden(cloud)
    }

    fun savedPosition(seriesID: String, episodeID: String): Double =
        entry(seriesID)?.positions?.get(episodeID) ?: 0.0

    fun isReserved(seriesID: String): Boolean =
        signedIn && reservations.any { it.series.id == seriesID }

    suspend fun restoreSession() {
        try {
            val state = HongguoApi.call<AccountStateDTO>(BridgeRequest(action = "account_state"))
            signedIn = state.signedIn
            account = if (state.signedIn) state.account else null
            reportCooldownSec = state.reportCooldownSec ?: 0L
            if (state.signedIn) {
                refreshCloud()
                return
            }
        } catch (_: Throwable) {
            // Keep guest state if offline.
        }
        hydrateMissingCovers()
    }

    fun completeLogin(newAccount: HongguoAccount) {
        sessionGeneration += 1
        signedIn = true
        account = newAccount
        cloudError = null
        reportCooldownSec = 0L
        authRevision += 1
        scope.launch { refreshCloud() }
    }

    suspend fun logout(): String? {
        sessionGeneration += 1
        authRevision += 1
        signedIn = false
        account = null
        reportCooldownSec = 0L
        cloudError = null
        cloudHistory.clear()
        cloudFavList.clear()
        cloudFavIds.clear()
        cloudUpcoming.clear()
        cloudOnline.clear()
        reservingIds = emptySet()
        deletingReservationIds = emptySet()
        rebuildMerged()
        return try {
            HongguoApi.call<Boolean>(BridgeRequest(action = "account_logout"))
            null
        } catch (e: Throwable) {
            e.message ?: "退出登录失败"
        }
    }

    suspend fun refreshCloud() {
        if (!signedIn || cloudSyncing) return
        val gen = sessionGeneration
        cloudSyncing = true
        cloudError = null
        try {
            val state = runCatching {
                HongguoApi.call<AccountStateDTO>(BridgeRequest(action = "account_state"))
            }.getOrNull()
            if (sessionGeneration != gen) return
            if (state != null) {
                signedIn = state.signedIn
                account = if (state.signedIn) state.account else null
                reportCooldownSec = state.reportCooldownSec ?: 0L
                if (!state.signedIn) {
                    cloudHistory.clear()
                    cloudFavList.clear()
                    cloudFavIds.clear()
                    cloudUpcoming.clear()
                    cloudOnline.clear()
                    rebuildMerged()
                    return
                }
            }

            val errors = mutableListOf<String>()
            runCatching {
                HongguoApi.call<HongguoAccount>(BridgeRequest(action = "account_profile"))
            }.onSuccess { acc ->
                if (sessionGeneration == gen) account = acc
            }

            runCatching {
                HongguoApi.items<CloudProgressItem>(BridgeRequest(action = "cloud_history"))
            }.onSuccess { list ->
                if (sessionGeneration == gen) {
                    cloudHistory.clear()
                    list.forEach { if (it.series.id.isNotEmpty()) cloudHistory[it.series.id] = it }
                }
            }.onFailure { errors.add(it.message ?: "历史同步失败") }

            runCatching {
                HongguoApi.items<CloudFavoriteItem>(BridgeRequest(action = "cloud_favorites"))
            }.onSuccess { list ->
                if (sessionGeneration == gen) {
                    cloudFavList.clear()
                    cloudFavIds.clear()
                    list.forEach {
                        if (it.series.id.isNotEmpty()) {
                            cloudFavList.add(it)
                            cloudFavIds.add(it.series.id)
                        }
                    }
                }
            }.onFailure { errors.add(it.message ?: "收藏同步失败") }

            runCatching {
                HongguoApi.call<CloudReservationsDTO>(BridgeRequest(action = "cloud_reservations"))
            }.onSuccess { dto ->
                if (sessionGeneration == gen) {
                    cloudUpcoming.clear()
                    cloudUpcoming.addAll(dto.upcoming.orEmpty())
                    cloudOnline.clear()
                    cloudOnline.addAll(dto.online.orEmpty())
                }
            }.onFailure { errors.add(it.message ?: "预约同步失败") }

            if (sessionGeneration != gen) return
            cloudError = errors.firstOrNull()
            rebuildMerged()
            scope.launch { hydrateMissingCovers() }
        } finally {
            if (sessionGeneration == gen) {
                cloudSyncing = false
            }
        }
    }

    fun toggleFavorite(series: Series) {
        if (series.id.isEmpty()) return
        val now = System.currentTimeMillis()
        val nowFav = !isFavorite(series.id)
        val existing = localEntries[series.id]
        val updated = (existing ?: LocalWatchEntry(series = series)).copy(
            series = mergeSeriesMeta(existing?.series, series),
            favorite = nowFav,
            favoritedAtMs = if (nowFav) now else 0L,
            updatedAtMs = now,
        )
        if (!updated.favorite && updated.effectiveWatchedAtMs <= 0L) {
            localEntries.remove(series.id)
        } else {
            localEntries[series.id] = updated
        }
        saveLocal()

        if (!signedIn) {
            rebuildMerged()
            return
        }

        val gen = sessionGeneration
        val prevFavs = cloudFavList.toList()
        cloudFavList.removeAll { it.series.id == series.id }
        if (nowFav) {
            cloudFavList.add(0, CloudFavoriteItem(series = series, collectedAt = now / 1000L))
            cloudFavIds.add(series.id)
        } else {
            cloudFavIds.remove(series.id)
        }
        rebuildMerged()

        scope.launch {
            runCatching {
                HongguoApi.items<CloudFavoriteItem>(
                    BridgeRequest(action = "cloud_set_favorite", seriesID = series.id, add = nowFav)
                )
            }.onSuccess { list ->
                if (sessionGeneration != gen) return@onSuccess
                cloudFavList.clear()
                cloudFavIds.clear()
                list.forEach {
                    if (it.series.id.isNotEmpty()) {
                        cloudFavList.add(it)
                        cloudFavIds.add(it.series.id)
                    }
                }
                cloudError = null
                rebuildMerged()
            }.onFailure { err ->
                if (sessionGeneration != gen) return@onFailure
                cloudFavList.clear()
                cloudFavList.addAll(prevFavs)
                cloudFavIds.clear()
                prevFavs.forEach { cloudFavIds.add(it.series.id) }
                cloudError = err.message
                rebuildMerged()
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
        val mergedSeries = mergeSeriesMeta(existing?.series, series)
        val positions = (existing?.positions ?: emptyMap()).toMutableMap()
        positions[episode.id] = if (finished) 0.0 else seconds.coerceAtLeast(0.0)
        val resolvedDuration = if (duration > 0.0) duration else episode.seconds
        val nearEnd = resolvedDuration > 0.0 && seconds >= resolvedDuration - 5.0
        val playedThrough = finished || nearEnd
        val completed = (existing?.completedEpisodes ?: emptySet()).toMutableSet()
        if (playedThrough) completed.add(episode.id)

        val isSeriesFinished = when {
            mergedSeries.episodeCount > 0 && episode.index > 0 -> {
                if (episode.index < mergedSeries.episodeCount) false
                else if (playedThrough) true
                else existing?.finished ?: false
            }
            playedThrough -> true
            else -> existing?.finished ?: false
        }

        localEntries[series.id] = LocalWatchEntry(
            series = mergedSeries,
            episodeID = episode.id,
            episodeIndex = episode.index,
            positions = positions,
            completedEpisodes = completed,
            duration = if (resolvedDuration > 0.0) resolvedDuration else (existing?.duration ?: 0.0),
            finished = isSeriesFinished,
            favorite = existing?.favorite ?: (signedIn && series.id in cloudFavIds),
            favoritedAtMs = existing?.favoritedAtMs ?: 0L,
            watchedAtMs = now,
            updatedAtMs = now,
        )
        if (hiddenCloudHistory.remove(series.id) != null) {
            saveHiddenCloudHistory()
        }
        // Keep local non-favorite history bounded to 200 items (matching iOS).
        val overflow = localEntries.values
            .filter { !it.favorite && it.effectiveWatchedAtMs > 0L }
            .sortedByDescending { it.effectiveWatchedAtMs }
            .drop(200)
        overflow.forEach { localEntries.remove(it.series.id) }

        saveLocal()
        rebuildMerged()

        if (!signedIn || episode.index <= 0) return
        val moved = lastUploadEp != episode.id || abs(seconds - lastUploadPos) >= 10.0
        if (!force && (now - lastUploadAtMs < 15_000L || !moved)) return
        if (force && !finished && lastUploadEp == episode.id && abs(seconds - lastUploadPos) < 1.0) return
        lastUploadAtMs = now
        lastUploadEp = episode.id
        lastUploadPos = seconds

        val existingBookType = cloudHistory[series.id]?.bookType ?: 0
        val contentType = if (episode.resolvedContentType > 0) episode.resolvedContentType else series.resolvedContentType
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
                            durationMS = (resolvedDuration.coerceAtLeast(0.0) * 1000.0).toLong(),
                            bookType = existingBookType,
                            contentType = contentType,
                        )
                    )
                }
            }
        }
    }

    fun removeHistory(series: Series) = removeHistories(setOf(series.id))

    fun removeHistories(seriesIds: Set<String>) {
        if (seriesIds.isEmpty()) return
        var hiddenChanged = false
        val nowSec = System.currentTimeMillis() / 1000L
        for (id in seriesIds) {
            val local = localEntries[id]
            if (local != null) {
                if (local.favorite) {
                    localEntries[id] = local.copy(
                        episodeID = "",
                        episodeIndex = 0,
                        positions = emptyMap(),
                        completedEpisodes = emptySet(),
                        duration = 0.0,
                        finished = false,
                        watchedAtMs = 0L,
                    )
                } else {
                    localEntries.remove(id)
                }
            }
            if (signedIn || cloudHistory.containsKey(id)) {
                hiddenCloudHistory[id] = maxOf(cloudHistory[id]?.updatedAt ?: 0L, nowSec)
                hiddenChanged = true
            }
        }
        saveLocal()
        if (hiddenChanged) saveHiddenCloudHistory()
        rebuildMerged()
    }

    fun removeFavorites(seriesIds: Set<String>) {
        if (seriesIds.isEmpty()) return
        for (id in seriesIds) {
            val local = localEntries[id]
            if (local != null) {
                if (local.effectiveWatchedAtMs <= 0L) {
                    localEntries.remove(id)
                } else {
                    localEntries[id] = local.copy(favorite = false, favoritedAtMs = 0L)
                }
            }
        }
        saveLocal()
        if (!signedIn) {
            rebuildMerged()
            return
        }
        val gen = sessionGeneration
        val idsToSync = seriesIds.filter { it in cloudFavIds }
        cloudFavList.removeAll { it.series.id in seriesIds }
        cloudFavIds.removeAll(seriesIds)
        rebuildMerged()
        if (idsToSync.isEmpty()) return
        scope.launch {
            var latest: List<CloudFavoriteItem>? = null
            for (id in idsToSync) {
                if (sessionGeneration != gen) return@launch
                runCatching {
                    HongguoApi.items<CloudFavoriteItem>(
                        BridgeRequest(action = "cloud_set_favorite", seriesID = id, add = false)
                    )
                }.onSuccess { latest = it }
            }
            if (sessionGeneration == gen && latest != null) {
                cloudFavList.clear()
                cloudFavIds.clear()
                latest!!.forEach {
                    if (it.series.id.isNotEmpty()) {
                        cloudFavList.add(it)
                        cloudFavIds.add(it.series.id)
                    }
                }
                rebuildMerged()
            }
        }
    }

    suspend fun reserve(series: Series) {
        if (!signedIn) throw HongguoException("请先登录 MuYbaby 账号")
        if (series.id.isEmpty() || series.id in reservingIds) return
        reservingIds = reservingIds + series.id
        try {
            HongguoApi.call<Boolean>(BridgeRequest(action = "cloud_reserve", seriesID = series.id))
            refreshCloud()
        } finally {
            reservingIds = reservingIds - series.id
        }
    }

    suspend fun deleteReservation(item: CloudReservationItem) {
        if (!signedIn) return
        val deleteID = item.deleteID
        if (deleteID.isEmpty() || item.series.id in deletingReservationIds) return
        val gen = sessionGeneration
        deletingReservationIds = deletingReservationIds + item.series.id
        val prevUpcoming = cloudUpcoming.toList()
        val prevOnline = cloudOnline.toList()
        if (item.online) {
            cloudOnline.removeAll { it.series.id == item.series.id || it.deleteID == deleteID }
        } else {
            cloudUpcoming.removeAll { it.series.id == item.series.id || it.deleteID == deleteID }
        }
        rebuildMerged()
        try {
            val updated = HongguoApi.items<CloudReservationItem>(
                BridgeRequest(
                    action = "cloud_delete_reservations",
                    itemIDs = listOf(deleteID),
                    online = item.online,
                )
            )
            if (sessionGeneration != gen) return
            if (item.online) {
                cloudOnline.clear()
                cloudOnline.addAll(updated)
            } else {
                cloudUpcoming.clear()
                cloudUpcoming.addAll(updated)
            }
            cloudError = null
            rebuildMerged()
        } catch (e: Throwable) {
            if (sessionGeneration == gen) {
                cloudUpcoming.clear()
                cloudUpcoming.addAll(prevUpcoming)
                cloudOnline.clear()
                cloudOnline.addAll(prevOnline)
                cloudError = e.message
                rebuildMerged()
            }
        } finally {
            deletingReservationIds = deletingReservationIds - item.series.id
        }
    }

    fun rememberSeasons(seasons: List<Season>) {
        val ids = seasons.map { it.id }.filter { it.isNotEmpty() }.toSet()
        if (ids.size <= 1) return
        for (id in ids) {
            seasonLinks.getOrPut(id) { hashSetOf() }.addAll(ids)
        }
    }

    fun resumeTarget(series: Series): Series {
        if (series.id.isEmpty()) return series
        val candidates = recent.filter { it.episodeIndex > 0 && it.series.id.isNotEmpty() }
            .associateBy { it.series.id }
        var best = candidates[series.id]
        fun consider(id: String) {
            val item = candidates[id] ?: return
            if (best == null || item.effectiveWatchedAtMs > best!!.effectiveWatchedAtMs) {
                best = item
            }
        }
        seasonLinks[series.id]?.forEach { consider(it) }
        val (targetBase, targetExplicit) = seasonBase(series.title)
        if (targetBase.isNotEmpty()) {
            for ((id, item) in candidates) {
                val (otherBase, otherExplicit) = seasonBase(item.series.title)
                if (otherBase == targetBase && (targetExplicit || otherExplicit)) {
                    consider(id)
                }
            }
        }
        return best?.series ?: series
    }

    suspend fun hydrateMissingCovers() {
        val needIds = mutableListOf<String>()
        val seen = hashSetOf<String>()
        for (item in recent + favorites) {
            val id = item.series.id
            if (id.isEmpty() || id.startsWith("reservation:") || id in hydratedCoverIds || !seen.add(id)) continue
            val url = item.series.coverURL
            val needsCover = url.isBlank() || (PosterLoader.cached(url) == null && PosterLoader.isSignedUrlExpired(url))
            if (needsCover) needIds.add(id)
        }
        if (needIds.isEmpty()) return
        hydratedCoverIds.addAll(needIds)
        var changed = false
        for (batch in needIds.chunked(20)) {
            val details = runCatching {
                HongguoApi.items<Series>(BridgeRequest(action = "series_batch", seriesIDs = batch))
            }.getOrDefault(emptyList())
            for (detail in details) {
                if (detail.id.isEmpty() || detail.coverURL.isBlank()) continue
                localEntries[detail.id]?.let { local ->
                    localEntries[detail.id] = local.copy(series = mergeSeriesMeta(local.series, detail))
                    changed = true
                }
                cloudHistory[detail.id]?.let { cloud ->
                    cloudHistory[detail.id] = cloud.copy(
                        series = mergeSeriesMeta(cloud.series, detail),
                        episodeCount = maxOf(cloud.episodeCount, detail.episodeCount),
                    )
                    changed = true
                }
                val favIdx = cloudFavList.indexOfFirst { it.series.id == detail.id }
                if (favIdx >= 0) {
                    val cur = cloudFavList[favIdx]
                    cloudFavList[favIdx] = cur.copy(series = mergeSeriesMeta(cur.series, detail))
                    changed = true
                }
            }
        }
        if (changed) {
            saveLocal()
            rebuildMerged()
        }
    }

    private fun mergeSeriesMeta(old: Series?, fresh: Series): Series {
        if (old == null) return fresh
        val bestCover = when {
            fresh.coverURL.isNotBlank() && (old.coverURL.isBlank() || !PosterLoader.isSignedUrlExpired(fresh.coverURL)) -> fresh.coverURL
            else -> old.coverURL
        }
        return fresh.copy(
            title = fresh.title.ifBlank { old.title },
            coverURL = bestCover,
            abstract = fresh.abstract.ifBlank { old.abstract },
            score = fresh.score.ifBlank { old.score },
            category = fresh.category.ifBlank { old.category },
            statusText = fresh.statusText.ifBlank { old.statusText },
            episodeCount = if (fresh.episodeCount > 0) fresh.episodeCount else old.episodeCount,
            releaseStatus = if (fresh.releaseStatus != 0) fresh.releaseStatus else old.releaseStatus,
            tags = if (!fresh.tags.isNullOrEmpty()) fresh.tags else old.tags,
            actors = if (!fresh.actors.isNullOrEmpty()) fresh.actors else old.actors,
            contentType = fresh.contentType?.takeIf { it > 0 } ?: old.contentType,
            followCount = fresh.followCount?.takeIf { it > 0 } ?: old.followCount,
        )
    }

    private fun rebuildMerged() {
        // Favorites: preserve iOS #841 ordering (dated cloud shelf newest-first in their own slots,
        // undated cloud shelf in phone order, then local-only favorites newest-first).
        val mergedFavs = mutableListOf<LocalWatchEntry>()
        val seenFavIds = hashSetOf<String>()
        if (signedIn && cloudFavList.isNotEmpty()) {
            val orderedCloud = cloudFavList.toMutableList()
            val datedIndices = orderedCloud.indices.filter { orderedCloud[it].collectedAt > 0L }
            val sortedDated = datedIndices
                .map { idx -> idx to orderedCloud[idx] }
                .sortedWith(compareByDescending<Pair<Int, CloudFavoriteItem>> { it.second.collectedAt }.thenBy { it.first })
            datedIndices.zip(sortedDated).forEach { (slot, pair) ->
                orderedCloud[slot] = pair.second
            }
            for (fav in orderedCloud) {
                if (fav.series.id.isNotEmpty() && seenFavIds.add(fav.series.id)) {
                    entry(fav.series.id)?.let { mergedFavs.add(it.copy(favorite = true)) }
                }
            }
        }
        val localOnlyFavs = localEntries.values
            .filter { it.favorite && seenFavIds.add(it.series.id) }
            .mapNotNull { entry(it.series.id)?.copy(favorite = true) }
            .sortedWith(
                compareByDescending<LocalWatchEntry> { it.favoritedAtMs }
                    .thenByDescending { it.effectiveWatchedAtMs }
                    .thenBy { it.series.title }
            )
        favorites.clear()
        favorites.addAll(mergedFavs + localOnlyFavs)

        // Recent history
        val recentIds = hashSetOf<String>()
        localEntries.values.forEach { if (it.effectiveWatchedAtMs > 0L) recentIds.add(it.series.id) }
        if (signedIn) {
            cloudHistory.values.forEach {
                if (!isCloudHistoryHidden(it) && it.series.id.isNotEmpty()) recentIds.add(it.series.id)
            }
        }
        val recentList = recentIds.mapNotNull { entry(it) }
            .filter { it.effectiveWatchedAtMs > 0L || it.episodeID.isNotEmpty() || it.episodeIndex > 0 }
            .sortedByDescending { it.effectiveWatchedAtMs }
        recent.clear()
        recent.addAll(recentList)

        // Reservations: upcoming sorted by publishAt ascending, then online (matching iOS).
        val sortedUpcoming = cloudUpcoming.sortedBy { if (it.publishAt > 0L) it.publishAt else Long.MAX_VALUE }
        reservations.clear()
        reservations.addAll((sortedUpcoming + cloudOnline).distinctBy { it.series.id })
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

    private fun loadHiddenCloudHistory() {
        if (!hiddenFile.exists()) return
        runCatching {
            val text = hiddenFile.readText(Charsets.UTF_8)
            val map = HongguoApi.json.decodeFromString(
                MapSerializer(String.serializer(), Long.serializer()),
                text,
            )
            hiddenCloudHistory.clear()
            hiddenCloudHistory.putAll(map)
        }
    }

    private fun saveHiddenCloudHistory() {
        val snapshot = hiddenCloudHistory.toMap()
        scope.launch(Dispatchers.IO) {
            runCatching {
                val encoded = HongguoApi.json.encodeToString(
                    MapSerializer(String.serializer(), Long.serializer()),
                    snapshot,
                )
                val tmp = File(hiddenFile.parentFile, "${hiddenFile.name}.tmp")
                tmp.writeText(encoded, Charsets.UTF_8)
                if (!tmp.renameTo(hiddenFile)) {
                    hiddenFile.writeText(encoded, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    companion object {
        private val SEASON_SUFFIX_REGEX = Regex(
            """(?i)\s*[(（【]?\s*(第\s*[0-9一二三四五六七八九十百两]+\s*季|season\s*\d+|s\d+)\s*[)）】]?$"""
        )

        fun isEntryFinished(entry: LocalWatchEntry): Boolean {
            val ep = entry.episodeIndex
            val total = entry.series.episodeCount
            if (ep <= 0 || total <= 0 || ep < total) return false
            if (entry.finished) return true
            if (entry.episodeID.isNotEmpty()) {
                if (entry.episodeID in entry.completedEpisodes) return true
                val dur = entry.duration
                val pos = entry.positions[entry.episodeID] ?: 0.0
                if (dur > 0.0 && pos >= dur - 5.0) return true
            }
            return false
        }

        fun progressText(entry: LocalWatchEntry): String {
            if (entry.episodeIndex > 0) {
                val total = entry.series.episodeCount
                if (total > 0) {
                    return if (entry.series.releaseStatus == 3) {
                        "${entry.episodeIndex}集/更新至${total}集"
                    } else {
                        "${entry.episodeIndex}集/${total}集"
                    }
                }
                return "看到第${entry.episodeIndex}集"
            }
            return entry.series.status
        }

        private fun seasonBase(title: String): Pair<String, Boolean> {
            val trimmed = title.trim()
            if (trimmed.isEmpty()) return "" to false
            val stripped = SEASON_SUFFIX_REGEX.replace(trimmed, "")
            val cleaned = stripped.trim().trim('《', '》')
            return cleaned to (stripped != trimmed)
        }
    }
}
