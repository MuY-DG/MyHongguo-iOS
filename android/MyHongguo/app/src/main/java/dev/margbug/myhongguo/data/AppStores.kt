package dev.margbug.myhongguo.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.bridge.PosterLoader
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Comment
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.FilterRow
import dev.margbug.myhongguo.model.HotSearch
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.RankBoard
import dev.margbug.myhongguo.model.RankContent
import dev.margbug.myhongguo.model.RankItem
import dev.margbug.myhongguo.model.RankPage
import dev.margbug.myhongguo.model.ReleaseDay
import dev.margbug.myhongguo.model.ReleasePage
import dev.margbug.myhongguo.model.Season
import dev.margbug.myhongguo.model.Series
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

private const val DEFAULT_CACHE_TTL_MS = 10 * 60 * 1000L
private const val FEED_DISK_CACHE_TTL_MS = 18 * 60 * 60 * 1000L
private const val FEED_DISK_CACHE_MAX_BYTES = 512 * 1024
private const val FEED_DISK_CACHE_MAX_EPISODES = 2_500

data class FeedPageState(
    val items: List<Series> = emptyList(),
    val cursor: String = "",
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val fetchedAtMs: Long = 0L,
    val loadedOnce: Boolean = false,
) {
    fun isFresh(ttlMs: Long = DEFAULT_CACHE_TTL_MS): Boolean =
        loadedOnce && items.isNotEmpty() && (System.currentTimeMillis() - fetchedAtMs) < ttlMs
}

data class RankBoardState(
    val items: List<RankItem> = emptyList(),
    val cursor: String = "",
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val fetchedAtMs: Long = 0L,
) {
    fun isFresh(ttlMs: Long = DEFAULT_CACHE_TTL_MS): Boolean =
        items.isNotEmpty() && (System.currentTimeMillis() - fetchedAtMs) < ttlMs
}

data class SeriesDetailBundle(
    val series: Series,
    val episodes: List<Episode>,
    val seasons: List<Season>,
    val related: List<Series>,
    val reviews: List<Comment>,
    val fetchedAtMs: Long = System.currentTimeMillis(),
) {
    fun isFresh(ttlMs: Long = DEFAULT_CACHE_TTL_MS): Boolean =
        (System.currentTimeMillis() - fetchedAtMs) < ttlMs
}

@Serializable
data class CachedFeedSelection(
    val storedAtMs: Long = 0L,
    val series: Series = Series(),
    val episodes: List<Episode> = emptyList(),
)

/**
 * Persistent App-level home feed store mirroring iOS ComicFeed:
 * - Preserves active drama, history stack, queues & cursors per scope across tab & scope switches.
 * - Persists cold-start catalog/episode metadata on disk (18h TTL, never storing stream URLs/tokens).
 * - Background-primes the next playable drama so vertical swiping feels instant.
 */
class HomeFeedStore(context: Context) {
    private val cacheDir = File(context.filesDir, "MyHongguoFeedCache").apply { mkdirs() }
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    class ScopeState(val scopeName: String) {
        var selection by mutableStateOf<PlayerSelection?>(null)
        var loading by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        var preparedNext by mutableStateOf<PlayerSelection?>(null)

        val history = mutableListOf<PlayerSelection>()
        var historyIndex = -1
        val freshQueue = ArrayDeque<Series>()
        val watchedQueue = ArrayDeque<Series>()
        val catalogIds = hashSetOf<String>()
        val shownIds = hashSetOf<String>()
        val cursors = mutableMapOf<String, String>()
        val seenCursors = mutableMapOf<String, MutableSet<String>>()
        val exhausted = hashSetOf<String>()
        var channelTurn = 0
        var generation = 0
        var activeNextJob: Deferred<PlayerSelection?>? = null
    }

    private val scopes = mutableMapOf<String, ScopeState>()

    fun stateFor(scope: String): ScopeState {
        val normalized = normalizeScope(scope)
        return scopes.getOrPut(normalized) {
            ScopeState(normalized).also { restoreColdStartCache(it) }
        }
    }

    private fun normalizeScope(scope: String): String = when (scope) {
        "全部", "真人剧", "漫剧" -> scope
        "短剧" -> "真人剧"
        else -> "漫剧"
    }

    private fun channelsFor(scope: String): List<String> = when (scope) {
        "漫剧" -> listOf("漫剧")
        "真人剧" -> listOf("真人剧")
        else -> listOf("推荐", "真人剧", "漫剧")
    }

    private fun cacheFile(scope: String): File {
        val suffix = when (scope) {
            "漫剧" -> "comic"
            "真人剧" -> "live"
            else -> "all"
        }
        return File(cacheDir, "feed_startup_v2_$suffix.json")
    }

    private fun restoreColdStartCache(state: ScopeState) {
        val file = cacheFile(state.scopeName)
        if (!file.exists() || file.length() > FEED_DISK_CACHE_MAX_BYTES) return
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            val cached = HongguoApi.json.decodeFromString(CachedFeedSelection.serializer(), raw)
            val age = System.currentTimeMillis() - cached.storedAtMs
            if (age !in 0 until FEED_DISK_CACHE_TTL_MS) return
            if (cached.series.id.isEmpty() || cached.series.isUpcoming) return
            if (!cached.series.matchesFeedScope(state.scopeName)) return
            val seen = hashSetOf<String>()
            val episodes = cached.episodes
                .filter { it.id.isNotEmpty() && seen.add(it.id) }
                .take(FEED_DISK_CACHE_MAX_EPISODES)
            val first = episodes.firstOrNull() ?: return
            val restored = PlayerSelection(series = cached.series, episodes = episodes, initial = first)
            state.selection = restored
            state.history.clear()
            state.history.add(restored)
            state.historyIndex = 0
            state.shownIds.add(restored.series.id)
            state.catalogIds.add(restored.series.id)
        }
    }

    private fun persistColdStartCache(scope: String, selection: PlayerSelection) {
        if (selection.episodes.size > FEED_DISK_CACHE_MAX_EPISODES) return
        val catalogOnly = selection.series.copy(coverURL = "")
        val record = CachedFeedSelection(
            storedAtMs = System.currentTimeMillis(),
            series = catalogOnly,
            episodes = selection.episodes,
        )
        val target = cacheFile(scope)
        bgScope.launch(Dispatchers.IO) {
            runCatching {
                val encoded = HongguoApi.json.encodeToString(CachedFeedSelection.serializer(), record)
                if (encoded.toByteArray(Charsets.UTF_8).size <= FEED_DISK_CACHE_MAX_BYTES) {
                    val tmp = File(target.parentFile, "${target.name}.tmp")
                    tmp.writeText(encoded, Charsets.UTF_8)
                    if (!tmp.renameTo(target)) {
                        target.writeText(encoded, Charsets.UTF_8)
                        tmp.delete()
                    }
                }
            }
        }
    }

    suspend fun ensureLoaded(scope: String, library: WatchLibrary, force: Boolean = false) {
        val state = stateFor(scope)
        if (!force && state.selection != null) {
            schedulePrime(state, library)
            return
        }
        if (state.loading) return
        state.loading = true
        state.error = null
        if (force) {
            resetCatalog(state, keepingCurrent = state.selection != null)
        }
        try {
            val picked = loadNext(state, library)
            if (picked != null) {
                commit(state, picked, direction = 1)
                schedulePrime(state, library)
            } else if (state.selection == null) {
                val noun = if (state.scopeName == "全部") "短剧" else state.scopeName
                state.error = "暂时没有可播放的$noun"
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            state.error = e.message ?: "加载推荐失败"
        } finally {
            state.loading = false
        }
    }

    fun neighbor(scope: String, direction: Int): PlayerSelection? {
        val state = stateFor(scope)
        if (direction < 0) {
            val prev = state.historyIndex - 1
            return if (prev in state.history.indices) state.history[prev] else null
        }
        val next = state.historyIndex + 1
        if (next in state.history.indices) return state.history[next]
        return state.preparedNext
    }

    suspend fun prepare(scope: String, direction: Int, library: WatchLibrary): PlayerSelection? {
        val state = stateFor(scope)
        state.error = null
        if (direction < 0) {
            val prev = state.historyIndex - 1
            return if (prev in state.history.indices) state.history[prev] else null
        }
        neighbor(scope, 1)?.let { return it }
        return try {
            val next = loadNext(state, library)
            if (next == null) {
                val noun = if (state.scopeName == "全部") "短剧" else state.scopeName
                state.error = "暂时没有更多可播放的$noun"
            }
            next
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            state.error = e.message ?: "加载失败"
            null
        }
    }

    fun commitSelection(scope: String, next: PlayerSelection, direction: Int, library: WatchLibrary) {
        val state = stateFor(scope)
        commit(state, next, direction)
        if (direction > 0) {
            schedulePrime(state, library)
        }
    }

    suspend fun swipe(scope: String, direction: Int, library: WatchLibrary): PlayerSelection? {
        val next = prepare(scope, direction, library) ?: return null
        commitSelection(scope, next, direction, library)
        return next
    }

    fun schedulePrime(state: ScopeState, library: WatchLibrary) {
        if (state.preparedNext != null || state.activeNextJob?.isActive == true) return
        if (state.historyIndex + 1 < state.history.size) return
        bgScope.launch {
            runCatching { loadNext(state, library) }
        }
    }

    fun resetForAccountChange(clearDiskCache: Boolean = true) {
        scopes.values.forEach { state ->
            state.generation += 1
            state.activeNextJob?.cancel()
            state.activeNextJob = null
            state.preparedNext = null
            state.freshQueue.clear()
            state.watchedQueue.clear()
            state.cursors.clear()
            state.seenCursors.clear()
            state.exhausted.clear()
            state.channelTurn = 0
            state.error = null
            val current = state.selection
            state.shownIds.clear()
            state.catalogIds.clear()
            if (current != null) {
                state.shownIds.add(current.series.id)
                state.catalogIds.add(current.series.id)
            }
        }
        if (clearDiskCache) {
            listOf("全部", "真人剧", "漫剧").forEach { runCatching { cacheFile(it).delete() } }
        }
    }

    private fun resetCatalog(state: ScopeState, keepingCurrent: Boolean) {
        state.cursors.clear()
        state.seenCursors.clear()
        state.exhausted.clear()
        state.channelTurn = 0
        state.preparedNext = null
        state.shownIds.clear()
        if (keepingCurrent) {
            state.selection?.series?.id?.takeIf { it.isNotEmpty() }?.let { state.shownIds.add(it) }
        }
        state.catalogIds.clear()
        state.catalogIds.addAll(state.shownIds)
        state.freshQueue.forEach { state.catalogIds.add(it.id) }
        state.watchedQueue.forEach { state.catalogIds.add(it.id) }
    }

    private fun commit(state: ScopeState, next: PlayerSelection, direction: Int) {
        state.error = null
        val existingIdx = state.history.indexOfFirst { it.id == next.id }
        if (existingIdx >= 0) {
            state.historyIndex = existingIdx
        } else {
            state.shownIds.add(next.series.id)
            if (direction < 0 && state.history.isNotEmpty()) {
                state.history.add(0, next)
                state.historyIndex = 0
            } else {
                state.history.add(next)
                state.historyIndex = state.history.lastIndex
            }
        }
        if (state.preparedNext?.id == next.id) state.preparedNext = null
        state.selection = next
    }

    private suspend fun loadNext(state: ScopeState, library: WatchLibrary): PlayerSelection? {
        state.preparedNext?.let { return it }
        state.activeNextJob?.takeIf { it.isActive }?.let { return it.await() }

        val gen = state.generation
        val job = bgScope.async {
            val found = findPlayable(state, gen, library)
            if (found != null && state.generation == gen) {
                state.preparedNext = found
                persistColdStartCache(state.scopeName, found)
            }
            found
        }
        state.activeNextJob = job
        return try {
            job.await()
        } finally {
            if (state.activeNextJob === job) {
                state.activeNextJob = null
            }
        }
    }

    private suspend fun findPlayable(state: ScopeState, gen: Int, library: WatchLibrary): PlayerSelection? {
        val channels = channelsFor(state.scopeName)
        val apiScope = if (state.scopeName == "全部") "" else state.scopeName
        var pages = 0
        var attempts = 0
        var recycled = false
        var lastError: Throwable? = null

        while (attempts < 10) {
            if (state.generation != gen) return null

            // Demote items that became watched since queueing.
            if (state.freshQueue.isNotEmpty()) {
                val moved = mutableListOf<Series>()
                val iter = state.freshQueue.iterator()
                while (iter.hasNext()) {
                    val s = iter.next()
                    if (library.hasWatched(s.id)) {
                        iter.remove()
                        moved.add(s)
                    }
                }
                moved.forEach { state.watchedQueue.addLast(it) }
            }

            if ((state.freshQueue.isEmpty() || (state.freshQueue.size < 4 && state.watchedQueue.isEmpty())) && pages < 5) {
                val ch = nextChannel(state, channels)
                if (ch != null) {
                    pages += 1
                    val cur = state.cursors[ch].orEmpty()
                    try {
                        val page = HongguoApi.call<CursorPageDTO<Series>>(
                            BridgeRequest(
                                action = "feed_discover",
                                channel = ch,
                                scope = apiScope,
                                cursor = cur,
                            )
                        )
                        if (state.generation != gen) return null
                        val incoming = page.items.orEmpty().shuffled()
                        for (s in incoming) {
                            if (s.id.isEmpty() || s.title.isEmpty() || s.isUpcoming || !s.matchesFeedScope(state.scopeName)) continue
                            if (s.id !in state.shownIds && state.catalogIds.add(s.id)) {
                                if (library.hasWatched(s.id)) state.watchedQueue.addLast(s)
                                else state.freshQueue.addLast(s)
                            }
                        }
                        val nextCur = page.cursor
                        val visited = state.seenCursors.getOrPut(ch) { hashSetOf() }
                        if (page.hasMore && nextCur.isNotEmpty() && nextCur != cur && visited.add(nextCur)) {
                            state.cursors[ch] = nextCur
                        } else {
                            state.exhausted.add(ch)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Throwable) {
                        lastError = e
                        state.exhausted.add(ch)
                        if (channels.size == 1 && state.freshQueue.isEmpty() && state.watchedQueue.isEmpty()) {
                            throw e
                        }
                    }
                }
            }

            val candidate = state.freshQueue.removeFirstOrNull()
                ?: state.watchedQueue.removeFirstOrNull()
                ?: run {
                    if (!recycled && state.shownIds.size > 1) {
                        recycled = true
                        resetCatalog(state, keepingCurrent = true)
                        continue
                    }
                    break
                }

            attempts += 1
            val eps = try {
                HongguoApi.items<Episode>(BridgeRequest(action = "episodes", seriesID = candidate.id))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                lastError = e
                emptyList()
            }
            val seen = hashSetOf<String>()
            val usable = eps.filter { it.id.isNotEmpty() && seen.add(it.id) }
            if (usable.isNotEmpty()) {
                val epType = usable.firstOrNull { it.resolvedContentType > 0 }?.resolvedContentType
                val verified = if (candidate.resolvedContentType == 0 && epType != null) {
                    candidate.copy(contentType = epType)
                } else candidate
                if (verified.matchesFeedScope(state.scopeName)) {
                    return PlayerSelection(series = verified, episodes = usable, initial = usable.first())
                }
            }
        }
        if (lastError != null) throw lastError
        return null
    }

    private fun nextChannel(state: ScopeState, channels: List<String>): String? {
        for (offset in channels.indices) {
            val idx = (state.channelTurn + offset) % channels.size
            val ch = channels[idx]
            if (ch !in state.exhausted) {
                state.channelTurn = (idx + 1) % channels.size
                return ch
            }
        }
        return null
    }
}

/**
 * Persistent App-level BrowseStore mirroring iOS BrowseStore:
 * - Caches 推荐 / 真人剧 / 漫剧, 分类 (per filter combination), and 上新 (per date) with 10m TTL.
 * - Prefetches one screenful ahead in discovery channels for instant Refresh / Load More.
 * - Hydrates missing scores & episode counts via series_batch in the background.
 */
class BrowseStore {
    companion object {
        val SECTIONS = listOf("推荐", "真人剧", "漫剧", "分类", "上新")
        val RELEASE_KINDS = listOf("全部", "真人剧", "漫剧")
        private const val HYDRATE_BATCH_SIZE = 10
        private const val PREFETCH_TARGET = 12
    }

    private data class DiscoveryPrefetch(
        val items: List<Series> = emptyList(),
        val cursor: String = "",
        val hasMore: Boolean = false,
    )

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var section by mutableStateOf("推荐")
        private set

    val discoveries = mutableStateMapOf<String, FeedPageState>()
    var filterRows by mutableStateOf<List<FilterRow>>(emptyList())
        private set
    var selectedFilters by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var filtersReady by mutableStateOf(false)
        private set
    var filtersLoading by mutableStateOf(false)
        private set
    var filtersError by mutableStateOf<String?>(null)
        private set
    val categoryFeeds = mutableStateMapOf<String, FeedPageState>()

    var releaseDays by mutableStateOf<List<ReleaseDay>>(emptyList())
        private set
    var selectedDate by mutableStateOf("")
        private set
    var releaseKind by mutableStateOf("全部")
        private set
    val releaseFeeds = mutableStateMapOf<String, FeedPageState>()
    val releaseContentTypes = mutableStateMapOf<String, Int>()
    var releaseHydrating by mutableStateOf(false)
        private set

    private val inFlightDiscovery = hashSetOf<String>()
    private val prefetchingDiscovery = hashSetOf<String>()
    private val discoveryBuffer = mutableMapOf<String, DiscoveryPrefetch>()
    private val discoveryGen = mutableMapOf<String, Int>()
    private val inFlightCategory = hashSetOf<String>()
    private val inFlightRelease = hashSetOf<String>()
    private val releaseHydrateGen = mutableMapOf<String, Int>()

    val activeDateId: String
        get() = selectedDate.ifEmpty {
            releaseDays.firstOrNull { it.selected }?.id ?: releaseDays.firstOrNull()?.id.orEmpty()
        }

    val currentFilterKey: String
        get() = selectedFilters.keys.sorted().joinToString("&") { "$it=${selectedFilters[it].orEmpty()}" }

    val activeFilterSummary: String
        get() {
            val labels = filterRows.mapNotNull { row ->
                val v = selectedFilters[row.id].orEmpty()
                row.options.orEmpty().firstOrNull { it.value == v }?.name?.takeIf { it.isNotBlank() }
            }
            return if (labels.isEmpty()) "全部筛选" else labels.joinToString(" · ")
        }

    val currentFeedState: FeedPageState
        get() = when (section) {
            "分类" -> categoryFeeds[currentFilterKey] ?: FeedPageState()
            "上新" -> releaseFeeds[activeDateId] ?: releaseFeeds[selectedDate] ?: FeedPageState()
            else -> discoveries[section] ?: FeedPageState()
        }

    fun displayedReleaseItems(): List<Series> {
        val items = (releaseFeeds[activeDateId] ?: releaseFeeds[selectedDate])?.items.orEmpty()
        if (releaseKind == "全部") return items
        return items.filter { item ->
            val ct = if (item.resolvedContentType > 0) item.resolvedContentType else (releaseContentTypes[item.id] ?: 0)
            when (releaseKind) {
                "漫剧" -> ct == Series.MOTION_COMIC_TYPE
                "真人剧" -> ct > 0 && ct != Series.MOTION_COMIC_TYPE && ct != Series.PUGC_TYPE
                else -> true
            }
        }
    }

    suspend fun prewarmAfterLaunch() {
        delay(1_800)
        ensureDiscoveryLoaded("推荐")
    }

    fun selectSection(name: String) {
        if (name !in SECTIONS) return
        if (section == name && name != "分类" && name != "上新") {
            bgScope.launch { refreshCurrent() }
            return
        }
        section = name
        bgScope.launch { ensureCurrentLoaded() }
    }

    fun selectFilter(rowId: String, value: String) {
        if (selectedFilters[rowId] == value) return
        selectedFilters = selectedFilters.toMutableMap().apply { put(rowId, value) }
        bgScope.launch { ensureCategoryLoaded() }
    }

    fun selectReleaseDate(dateId: String) {
        if (dateId == activeDateId) return
        selectedDate = dateId
        bgScope.launch {
            ensureReleaseLoaded()
            scheduleReleaseKindEnrichment(dateId)
        }
    }

    fun selectReleaseKind(kind: String) {
        if (releaseKind == kind) return
        releaseKind = kind
        if (kind != "全部") {
            scheduleReleaseKindEnrichment(activeDateId)
        }
    }

    suspend fun ensureCurrentLoaded(force: Boolean = false) {
        when (section) {
            "分类" -> {
                if (!filtersReady) loadFilterPanel()
                if (filtersReady) ensureCategoryLoaded(force)
            }
            "上新" -> ensureReleaseLoaded(force)
            else -> ensureDiscoveryLoaded(section, force)
        }
    }

    suspend fun refreshCurrent() {
        when (section) {
            "分类", "上新" -> ensureCurrentLoaded(force = true)
            else -> refreshDiscovery(section)
        }
    }

    suspend fun loadMoreCurrent() {
        when (section) {
            "分类" -> loadMoreCategory()
            "上新" -> loadMoreRelease()
            else -> loadMoreDiscovery(section)
        }
    }

    suspend fun resetDiscoveryForAccountChange() {
        listOf("推荐", "真人剧", "漫剧").forEach { ch ->
            discoveryGen[ch] = (discoveryGen[ch] ?: 0) + 1
        }
        discoveries.clear()
        discoveryBuffer.clear()
        prefetchingDiscovery.clear()
        if (section != "分类" && section != "上新") {
            ensureDiscoveryLoaded(section, force = true)
        }
    }

    private suspend fun ensureDiscoveryLoaded(channel: String, force: Boolean = false) {
        if (!force && discoveries[channel]?.isFresh() == true) return
        if (channel in inFlightDiscovery) return
        fetchDiscovery(channel, reset = true)
    }

    private suspend fun refreshDiscovery(channel: String) {
        if (channel in inFlightDiscovery) return
        val buffered = discoveryBuffer.remove(channel)
        if (buffered != null && buffered.items.isNotEmpty()) {
            val gen = (discoveryGen[channel] ?: 0) + 1
            discoveryGen[channel] = gen
            val seen = hashSetOf<String>()
            val unique = buffered.items.filter { it.id.isNotEmpty() && seen.add(it.id) }
            discoveries[channel] = FeedPageState(
                items = unique,
                cursor = buffered.cursor,
                hasMore = buffered.hasMore && buffered.cursor.isNotEmpty(),
                loading = false,
                error = null,
                fetchedAtMs = System.currentTimeMillis(),
                loadedOnce = true,
            )
            prewarmCovers(unique)
            scheduleDiscoveryHydration(channel, gen, unique)
            scheduleDiscoveryPrefetch(channel, gen)
            return
        }
        fetchDiscovery(channel, reset = true)
    }

    private suspend fun loadMoreDiscovery(channel: String) {
        if (channel in inFlightDiscovery) return
        val existing = discoveries[channel] ?: return
        if (existing.loading) return

        val buffered = discoveryBuffer.remove(channel)
        if (buffered != null && buffered.items.isNotEmpty()) {
            val seen = existing.items.map { it.id }.toHashSet()
            val added = buffered.items.filter { it.id.isNotEmpty() && seen.add(it.id) }
            discoveries[channel] = existing.copy(
                items = existing.items + added,
                cursor = buffered.cursor,
                hasMore = buffered.hasMore && buffered.cursor.isNotEmpty(),
                error = null,
                fetchedAtMs = System.currentTimeMillis(),
            )
            prewarmCovers(added)
            val gen = discoveryGen[channel] ?: 0
            scheduleDiscoveryHydration(channel, gen, added)
            scheduleDiscoveryPrefetch(channel, gen)
            return
        }
        if (!existing.hasMore || existing.cursor.isEmpty()) return
        fetchDiscovery(channel, reset = false, cursor = existing.cursor)
    }

    private suspend fun fetchDiscovery(channel: String, reset: Boolean, cursor: String = "") {
        inFlightDiscovery.add(channel)
        if (reset) {
            discoveryGen[channel] = (discoveryGen[channel] ?: 0) + 1
            discoveryBuffer.remove(channel)
        }
        val gen = discoveryGen[channel] ?: 0
        val prev = discoveries[channel] ?: FeedPageState()
        discoveries[channel] = prev.copy(loading = true, error = null)
        try {
            val page = HongguoApi.call<CursorPageDTO<Series>>(
                BridgeRequest(action = "discover", channel = channel, cursor = cursor)
            )
            if ((discoveryGen[channel] ?: 0) != gen) return
            val incoming = page.items.orEmpty()
            val base = discoveries[channel] ?: prev
            val updated = applyPage(base, incoming, page.cursor, page.hasMore, cursor, reset)
            discoveries[channel] = updated
            prewarmCovers(incoming)
            scheduleDiscoveryHydration(channel, gen, incoming)
            scheduleDiscoveryPrefetch(channel, gen)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            if ((discoveryGen[channel] ?: 0) != gen) return
            val curState = discoveries[channel] ?: prev
            discoveries[channel] = curState.copy(loading = false, error = e.message ?: "加载失败")
        } finally {
            inFlightDiscovery.remove(channel)
        }
    }

    private fun scheduleDiscoveryHydration(channel: String, gen: Int, items: List<Series>) {
        val missingIds = items.filter { it.id.isNotEmpty() && it.score.isBlank() }.map { it.id }.distinct()
        if (missingIds.isEmpty()) return
        bgScope.launch {
            for (chunk in missingIds.chunked(HYDRATE_BATCH_SIZE)) {
                if ((discoveryGen[channel] ?: 0) != gen) return@launch
                val details = runCatching {
                    HongguoApi.items<Series>(BridgeRequest(action = "series_batch", seriesIDs = chunk))
                }.getOrDefault(emptyList())
                if (details.isEmpty() || (discoveryGen[channel] ?: 0) != gen) continue
                val state = discoveries[channel] ?: return@launch
                val byId = details.filter { it.id.isNotEmpty() }.associateBy { it.id }
                var changed = false
                val mergedItems = state.items.map { item ->
                    val detail = byId[item.id]
                    if (detail != null) {
                        val merged = mergeDiscoverMeta(item, detail)
                        if (merged != item) changed = true
                        merged
                    } else item
                }
                if (changed) {
                    discoveries[channel] = state.copy(items = mergedItems)
                }
            }
        }
    }

    private fun scheduleDiscoveryPrefetch(channel: String, gen: Int) {
        if (channel in prefetchingDiscovery) return
        val state = discoveries[channel] ?: return
        if (!state.hasMore || state.cursor.isEmpty()) return
        if ((discoveryBuffer[channel]?.items?.size ?: 0) >= PREFETCH_TARGET) return

        prefetchingDiscovery.add(channel)
        bgScope.launch {
            try {
                var cur = discoveryBuffer[channel]?.cursor?.ifEmpty { state.cursor } ?: state.cursor
                var more = discoveryBuffer[channel]?.hasMore ?: true
                var attempts = 0
                while (more && cur.isNotEmpty() && attempts < 3) {
                    if ((discoveryGen[channel] ?: 0) != gen || channel in inFlightDiscovery) return@launch
                    if ((discoveryBuffer[channel]?.items?.size ?: 0) >= PREFETCH_TARGET) return@launch
                    attempts += 1
                    val page = runCatching {
                        HongguoApi.call<CursorPageDTO<Series>>(
                            BridgeRequest(action = "discover", channel = channel, cursor = cur)
                        )
                    }.getOrNull() ?: return@launch
                    if ((discoveryGen[channel] ?: 0) != gen) return@launch
                    val shown = discoveries[channel]?.items.orEmpty().map { it.id }.toHashSet()
                    val existingBuf = discoveryBuffer[channel] ?: DiscoveryPrefetch()
                    val bufSeen = existingBuf.items.map { it.id }.toHashSet()
                    val added = page.items.orEmpty().filter { it.id.isNotEmpty() && it.id !in shown && bufSeen.add(it.id) }
                    val nextCur = if (page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur) page.cursor else ""
                    discoveryBuffer[channel] = DiscoveryPrefetch(
                        items = existingBuf.items + added,
                        cursor = nextCur,
                        hasMore = nextCur.isNotEmpty(),
                    )
                    prewarmCovers(added)
                    cur = nextCur
                    more = nextCur.isNotEmpty()
                }
            } finally {
                prefetchingDiscovery.remove(channel)
            }
        }
    }

    private suspend fun loadFilterPanel() {
        if (filtersLoading) return
        filtersLoading = true
        filtersError = null
        try {
            val rows = HongguoApi.items<FilterRow>(BridgeRequest(action = "filters"))
            filterRows = rows
            if (selectedFilters.isEmpty()) {
                val defaults = mutableMapOf<String, String>()
                rows.forEach { row ->
                    val picked = row.options.orEmpty().firstOrNull { it.selected } ?: row.options.orEmpty().firstOrNull()
                    if (picked != null) defaults[row.id] = picked.value
                }
                selectedFilters = defaults
            }
            filtersReady = true
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            filtersError = e.message ?: "筛选条件加载失败"
        } finally {
            filtersLoading = false
        }
    }

    private suspend fun ensureCategoryLoaded(force: Boolean = false) {
        if (!filtersReady) return
        val key = currentFilterKey
        if (!force && categoryFeeds[key]?.isFresh() == true) return
        if (key in inFlightCategory) return
        fetchCategory(key, selectedFilters, reset = true)
    }

    private suspend fun loadMoreCategory() {
        val key = currentFilterKey
        if (key in inFlightCategory) return
        val existing = categoryFeeds[key] ?: return
        if (existing.loading || !existing.hasMore || existing.cursor.isEmpty()) return
        fetchCategory(key, selectedFilters, reset = false, cursor = existing.cursor)
    }

    private suspend fun fetchCategory(key: String, filters: Map<String, String>, reset: Boolean, cursor: String = "") {
        inFlightCategory.add(key)
        val prev = categoryFeeds[key] ?: FeedPageState()
        categoryFeeds[key] = prev.copy(loading = true, error = null)
        try {
            val page = HongguoApi.call<CursorPageDTO<Series>>(
                BridgeRequest(
                    action = "category",
                    channel = filters["genre"],
                    selected = filters,
                    cursor = cursor,
                )
            )
            val incoming = page.items.orEmpty()
            val base = categoryFeeds[key] ?: prev
            categoryFeeds[key] = applyPage(base, incoming, page.cursor, page.hasMore, cursor, reset)
            prewarmCovers(incoming)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            val curState = categoryFeeds[key] ?: prev
            categoryFeeds[key] = curState.copy(loading = false, error = e.message ?: "分类加载失败")
        } finally {
            inFlightCategory.remove(key)
        }
    }

    private suspend fun ensureReleaseLoaded(force: Boolean = false) {
        val key = activeDateId
        if (!force && releaseFeeds[key]?.isFresh() == true) return
        if (key in inFlightRelease) return
        fetchRelease(key, reset = true)
    }

    private suspend fun loadMoreRelease() {
        val key = activeDateId
        if (key in inFlightRelease) return
        val existing = releaseFeeds[key] ?: return
        if (existing.loading || !existing.hasMore || existing.cursor.isEmpty()) return
        fetchRelease(key, reset = false, cursor = existing.cursor)
    }

    private suspend fun fetchRelease(dateKey: String, reset: Boolean, cursor: String = "") {
        inFlightRelease.add(dateKey)
        val prev = releaseFeeds[dateKey] ?: FeedPageState()
        releaseFeeds[dateKey] = prev.copy(loading = true, error = null)
        try {
            val page = HongguoApi.call<ReleasePage>(
                BridgeRequest(action = "new", date = dateKey, cursor = cursor)
            )
            if (!page.days.isNullOrEmpty()) {
                releaseDays = page.days
            }
            val resolvedKey = dateKey.ifEmpty {
                releaseDays.firstOrNull { it.selected }?.id ?: releaseDays.firstOrNull()?.id.orEmpty()
            }
            if (selectedDate.isEmpty() && resolvedKey.isNotEmpty()) {
                selectedDate = resolvedKey
            }
            val incoming = page.items.orEmpty()
            incoming.forEach { if (it.id.isNotEmpty() && it.resolvedContentType > 0) releaseContentTypes[it.id] = it.resolvedContentType }
            val base = releaseFeeds[resolvedKey] ?: if (resolvedKey == dateKey) prev else FeedPageState()
            releaseFeeds[resolvedKey] = applyPage(base, incoming, page.cursor, page.hasMore, cursor, reset)
            if (resolvedKey != dateKey) releaseFeeds.remove(dateKey)
            prewarmCovers(incoming)
            if (releaseKind != "全部") scheduleReleaseKindEnrichment(resolvedKey)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            val curState = releaseFeeds[dateKey] ?: prev
            releaseFeeds[dateKey] = curState.copy(loading = false, error = e.message ?: "上新加载失败")
        } finally {
            inFlightRelease.remove(dateKey)
        }
    }

    private fun scheduleReleaseKindEnrichment(dateKey: String) {
        if (releaseKind == "全部" || dateKey.isEmpty()) return
        val state = releaseFeeds[dateKey] ?: return
        val missing = state.items.filter { it.id.isNotEmpty() && it.resolvedContentType == 0 && !releaseContentTypes.containsKey(it.id) }.map { it.id }
        if (missing.isEmpty()) return
        val gen = (releaseHydrateGen[dateKey] ?: 0) + 1
        releaseHydrateGen[dateKey] = gen
        bgScope.launch {
            releaseHydrating = true
            try {
                for (chunk in missing.chunked(HYDRATE_BATCH_SIZE)) {
                    if ((releaseHydrateGen[dateKey] ?: 0) != gen) return@launch
                    val details = runCatching {
                        HongguoApi.items<Series>(BridgeRequest(action = "series_batch", seriesIDs = chunk))
                    }.getOrDefault(emptyList())
                    if ((releaseHydrateGen[dateKey] ?: 0) != gen) return@launch
                    val byId = details.filter { it.id.isNotEmpty() }.associateBy { it.id }
                    chunk.forEach { id ->
                        val ct = byId[id]?.resolvedContentType ?: 0
                        releaseContentTypes[id] = if (ct > 0) ct else -1
                    }
                    releaseFeeds[dateKey]?.let { cur ->
                        val updated = cur.items.map { item ->
                            byId[item.id]?.let { mergeDiscoverMeta(item, it) } ?: item
                        }
                        releaseFeeds[dateKey] = cur.copy(items = updated)
                    }
                }
            } finally {
                if ((releaseHydrateGen[dateKey] ?: 0) == gen) {
                    releaseHydrating = false
                }
            }
        }
    }

    private fun applyPage(
        base: FeedPageState,
        incoming: List<Series>,
        nextCursor: String,
        hasMore: Boolean,
        previousCursor: String,
        reset: Boolean,
    ): FeedPageState {
        val merged = if (reset) {
            val seen = hashSetOf<String>()
            incoming.filter { it.id.isNotEmpty() && seen.add(it.id) }
        } else {
            val seen = base.items.map { it.id }.toHashSet()
            base.items + incoming.filter { it.id.isNotEmpty() && seen.add(it.id) }
        }
        val validNext = if (hasMore && nextCursor.isNotEmpty() && nextCursor != previousCursor) nextCursor else ""
        return FeedPageState(
            items = merged,
            cursor = validNext,
            hasMore = validNext.isNotEmpty(),
            loading = false,
            error = null,
            fetchedAtMs = System.currentTimeMillis(),
            loadedOnce = true,
        )
    }

    private fun prewarmCovers(items: List<Series>) {
        items.take(6).forEach { s ->
            if (s.coverURL.isNotBlank()) {
                bgScope.launch(Dispatchers.IO) { PosterLoader.prewarm(s.coverURL) }
            }
        }
    }
}

/**
 * Persistent App-level RankingsStore mirroring iOS RankingsStore:
 * - Caches server-returned content tabs, board lists, ranked entries (10m TTL),
 *   and background-enriched series metadata (actors, category, abstract, contentType).
 */
class RankingsStore {
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var contents by mutableStateOf<List<RankContent>>(emptyList())
        private set
    var selectedContentId by mutableStateOf("")
        private set
    var selectedBoardId by mutableStateOf("")
        private set

    val boards = mutableStateMapOf<String, RankBoardState>()
    val detailsBySeriesId = mutableStateMapOf<String, Series>()

    private val inFlightKeys = hashSetOf<String>()
    private val enrichingIds = hashSetOf<String>()

    val activeContent: RankContent?
        get() = contents.firstOrNull { it.id == selectedContentId }
            ?: contents.firstOrNull { it.selected }
            ?: contents.firstOrNull()

    val activeBoard: RankBoard?
        get() {
            val list = activeContent?.boards.orEmpty()
            return list.firstOrNull { it.id == selectedBoardId }
                ?: list.firstOrNull { it.selected }
                ?: list.firstOrNull()
        }

    private fun boardKey(content: String, board: String): String = "$content|$board"

    val currentKey: String
        get() = boardKey(activeContent?.id ?: selectedContentId, activeBoard?.id ?: selectedBoardId)

    val currentState: RankBoardState
        get() = boards[currentKey] ?: boards[boardKey(selectedContentId, selectedBoardId)] ?: RankBoardState()

    suspend fun prewarmAfterLaunch() {
        delay(1_200)
        ensureLoaded()
    }

    fun selectContent(id: String) {
        if (id == activeContent?.id) return
        selectedContentId = id
        val chosen = contents.firstOrNull { it.id == id }
        val defaultBoard = chosen?.boards.orEmpty().firstOrNull { it.selected }
            ?: chosen?.boards.orEmpty().firstOrNull()
        selectedBoardId = defaultBoard?.id.orEmpty()
        bgScope.launch { ensureLoaded() }
    }

    fun selectBoard(id: String) {
        if (id == activeBoard?.id) return
        if (selectedContentId.isEmpty()) {
            activeContent?.id?.let { selectedContentId = it }
        }
        selectedBoardId = id
        bgScope.launch { ensureLoaded() }
    }

    suspend fun ensureLoaded(force: Boolean = false) {
        val cId = activeContent?.id ?: selectedContentId
        val bId = activeBoard?.id ?: selectedBoardId
        val key = boardKey(cId, bId)
        if (!force && boards[key]?.isFresh() == true) return
        if (key in inFlightKeys) return
        fetch(cId, bId, reset = true)
    }

    suspend fun loadMore() {
        val cId = activeContent?.id ?: selectedContentId
        val bId = activeBoard?.id ?: selectedBoardId
        val key = boardKey(cId, bId)
        if (key in inFlightKeys) return
        val existing = boards[key] ?: return
        if (existing.loading || !existing.hasMore || existing.cursor.isEmpty()) return
        fetch(cId, bId, reset = false, cursor = existing.cursor)
    }

    private suspend fun fetch(contentId: String, boardId: String, reset: Boolean, cursor: String = "") {
        val reqKey = boardKey(contentId, boardId)
        inFlightKeys.add(reqKey)
        val prev = boards[reqKey] ?: RankBoardState()
        boards[reqKey] = prev.copy(loading = true, error = null)
        try {
            val page = HongguoApi.call<RankPage>(
                BridgeRequest(
                    action = "rank",
                    content = contentId,
                    board = boardId,
                    cursor = cursor,
                )
            )
            if (!page.contents.isNullOrEmpty()) {
                contents = page.contents
            }
            val resolvedContent = page.content.ifBlank { contentId.ifBlank { activeContent?.id.orEmpty() } }
            val resolvedBoard = page.board.ifBlank { boardId.ifBlank { activeBoard?.id.orEmpty() } }
            if (selectedContentId.isEmpty() && resolvedContent.isNotEmpty()) selectedContentId = resolvedContent
            if (selectedBoardId.isEmpty() && resolvedBoard.isNotEmpty()) selectedBoardId = resolvedBoard

            val resolvedKey = boardKey(resolvedContent, resolvedBoard)
            val base = boards[resolvedKey] ?: if (resolvedKey == reqKey) prev else RankBoardState()
            val incoming = page.items.orEmpty()
            val merged = if (reset) {
                incoming
            } else {
                val seen = base.items.map { it.stableId }.toHashSet()
                base.items + incoming.filter { seen.add(it.stableId) }
            }
            val nextCur = if (page.hasMore && page.cursor.isNotEmpty() && page.cursor != cursor) page.cursor else ""
            boards[resolvedKey] = RankBoardState(
                items = merged,
                cursor = nextCur,
                hasMore = nextCur.isNotEmpty(),
                loading = false,
                error = null,
                fetchedAtMs = System.currentTimeMillis(),
            )
            if (resolvedKey != reqKey) boards.remove(reqKey)

            enrichAsync(incoming)
            incoming.take(6).forEach { item ->
                val url = if (item.seriesID.isEmpty()) item.avatarURL else item.coverURL
                if (url.isNotBlank()) {
                    bgScope.launch(Dispatchers.IO) { PosterLoader.prewarm(url) }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            val cur = boards[reqKey] ?: prev
            boards[reqKey] = cur.copy(loading = false, error = e.message ?: "榜单加载失败")
        } finally {
            inFlightKeys.remove(reqKey)
        }
    }

    private fun enrichAsync(items: List<RankItem>) {
        val ids = items.map { it.seriesID }
            .filter { it.isNotEmpty() && !detailsBySeriesId.containsKey(it) && it !in enrichingIds }
            .distinct()
        if (ids.isEmpty()) return
        enrichingIds.addAll(ids)
        bgScope.launch {
            try {
                for (chunk in ids.chunked(20)) {
                    val details = runCatching {
                        HongguoApi.items<Series>(BridgeRequest(action = "series_batch", seriesIDs = chunk))
                    }.getOrDefault(emptyList())
                    details.forEach { d ->
                        if (d.id.isNotEmpty()) detailsBySeriesId[d.id] = d
                    }
                }
            } finally {
                enrichingIds.removeAll(ids.toSet())
            }
        }
    }
}

/**
 * In-memory cache for Series details & episode lists so reopening details or tapping
 * Play from Browse / Rankings / Detail skips redundant bridge requests.
 */
class DetailStore {
    private val maxEntries = 40
    private val bundles = LinkedHashMap<String, SeriesDetailBundle>(maxEntries, 0.75f, true)
    private val episodesCache = LinkedHashMap<String, Pair<List<Episode>, Long>>(maxEntries, 0.75f, true)

    @Synchronized
    fun getBundle(seriesId: String): SeriesDetailBundle? {
        val b = bundles[seriesId] ?: return null
        return if (b.isFresh()) b else null
    }

    @Synchronized
    fun putBundle(bundle: SeriesDetailBundle) {
        if (bundle.series.id.isEmpty()) return
        bundles[bundle.series.id] = bundle
        if (bundle.episodes.isNotEmpty()) {
            episodesCache[bundle.series.id] = bundle.episodes to bundle.fetchedAtMs
        }
        trim(bundles)
        trim(episodesCache)
    }

    @Synchronized
    fun getEpisodes(seriesId: String): List<Episode>? {
        val entry = episodesCache[seriesId] ?: return null
        return if ((System.currentTimeMillis() - entry.second) < DEFAULT_CACHE_TTL_MS) entry.first else null
    }

    @Synchronized
    fun putEpisodes(seriesId: String, episodes: List<Episode>) {
        if (seriesId.isEmpty() || episodes.isEmpty()) return
        episodesCache[seriesId] = episodes to System.currentTimeMillis()
        trim(episodesCache)
    }

    private fun <K, V> trim(map: LinkedHashMap<K, V>) {
        while (map.size > maxEntries) {
            val eldest = map.entries.firstOrNull()?.key ?: break
            map.remove(eldest)
        }
    }
}

class SearchStore {
    var hotSearch by mutableStateOf<HotSearch?>(null)
        private set
    private var hotFetchedAtMs = 0L

    suspend fun ensureHotLoaded() {
        if (hotSearch != null && (System.currentTimeMillis() - hotFetchedAtMs) < DEFAULT_CACHE_TTL_MS) return
        runCatching {
            HongguoApi.call<HotSearch>(BridgeRequest(action = "hot"))
        }.onSuccess {
            hotSearch = it
            hotFetchedAtMs = System.currentTimeMillis()
        }
    }
}

class AppStores(context: Context) {
    val homeFeed = HomeFeedStore(context)
    val browse = BrowseStore()
    val rankings = RankingsStore()
    val detail = DetailStore()
    val search = SearchStore()
}

private fun mergeDiscoverMeta(base: Series, detail: Series): Series = base.copy(
    score = base.score.ifBlank { detail.score },
    episodeCount = if (base.episodeCount > 0) base.episodeCount else detail.episodeCount,
    releaseStatus = if (base.releaseStatus != 0) base.releaseStatus else detail.releaseStatus,
    statusText = base.statusText.ifBlank { detail.statusText },
    category = base.category.ifBlank { detail.category },
    abstract = base.abstract.ifBlank { detail.abstract },
    tags = if (!base.tags.isNullOrEmpty()) base.tags else detail.tags,
    actors = if (!base.actors.isNullOrEmpty()) base.actors else detail.actors,
    contentType = base.contentType?.takeIf { it > 0 } ?: detail.contentType,
    followCount = base.followCount?.takeIf { it > 0 } ?: detail.followCount,
)
