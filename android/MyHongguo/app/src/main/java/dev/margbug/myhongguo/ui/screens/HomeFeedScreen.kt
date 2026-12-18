package dev.margbug.myhongguo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.player.PlayerScreen
import dev.margbug.myhongguo.ui.theme.MuYbabyColors

private val FEED_SCOPES = listOf("全部", "真人剧", "漫剧")

@Composable
fun HomeFeedScreen(
    active: Boolean,
    library: WatchLibrary,
    settings: AppSettings,
    onOpenSearch: () -> Unit,
    onOpenFullStory: (PlayerSelection) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
) {
    val scope = settings.homeFeedScope
    var currentSelection by remember(scope) { mutableStateOf<PlayerSelection?>(null) }
    var loading by remember(scope) { mutableStateOf(true) }
    var error by remember(scope) { mutableStateOf<String?>(null) }
    var retryToken by remember(scope) { mutableIntStateOf(0) }
    var fullscreen by remember { mutableStateOf(false) }

    val history = remember(scope) { mutableListOf<PlayerSelection>() }
    var historyIdx by remember(scope) { mutableIntStateOf(-1) }
    val freshQueue = remember(scope) { ArrayDeque<Series>() }
    val watchedQueue = remember(scope) { ArrayDeque<Series>() }
    val seenIds = remember(scope) { hashSetOf<String>() }
    val cursors = remember(scope) { mutableMapOf<String, String>() }
    val exhausted = remember(scope) { hashSetOf<String>() }
    var channelTurn by remember(scope) { mutableIntStateOf(0) }

    val channels = remember(scope) {
        when (scope) {
            "漫剧" -> listOf("漫剧")
            "真人剧" -> listOf("真人剧")
            else -> listOf("推荐", "真人剧", "漫剧")
        }
    }

    suspend fun fetchNextPlayable(): PlayerSelection? {
        val apiScope = if (scope == "全部") "" else scope
        var attempts = 0
        while (attempts < 10) {
            if (freshQueue.isEmpty() && watchedQueue.isEmpty()) {
                val ch = channels.indices
                    .map { (channelTurn + it) % channels.size }
                    .map { channels[it] }
                    .firstOrNull { it !in exhausted }
                    ?: break
                channelTurn = (channels.indexOf(ch) + 1) % channels.size
                val cur = cursors[ch].orEmpty()
                val page = HongguoApi.call<CursorPageDTO<Series>>(
                    BridgeRequest(
                        action = "feed_discover",
                        channel = ch,
                        scope = apiScope,
                        cursor = cur,
                    )
                )
                val items = page.items.orEmpty().shuffled()
                for (s in items) {
                    if (s.id.isEmpty() || s.title.isEmpty() || s.isUpcoming || !s.matchesFeedScope(scope)) continue
                    if (seenIds.add(s.id)) {
                        if (library.hasWatched(s.id)) watchedQueue.addLast(s) else freshQueue.addLast(s)
                    }
                }
                if (page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur) {
                    cursors[ch] = page.cursor
                } else {
                    exhausted.add(ch)
                }
                if (freshQueue.isEmpty() && watchedQueue.isEmpty()) continue
            }

            val candidate = freshQueue.removeFirstOrNull() ?: watchedQueue.removeFirstOrNull() ?: break
            attempts += 1
            val eps = runCatching {
                HongguoApi.items<Episode>(BridgeRequest(action = "episodes", seriesID = candidate.id))
            }.getOrDefault(emptyList())
            if (eps.isNotEmpty()) {
                return PlayerSelection(series = candidate, episodes = eps, initial = eps.first())
            }
        }
        return null
    }

    LaunchedEffect(scope, retryToken, library.authRevision) {
        if (currentSelection != null && retryToken == 0) return@LaunchedEffect
        loading = true
        error = null
        try {
            val picked = fetchNextPlayable()
            if (picked != null) {
                history.clear()
                history.add(picked)
                historyIdx = 0
                currentSelection = picked
            } else {
                error = "暂时没有可播放的${if (scope == "全部") "短剧" else scope}"
            }
        } catch (e: Throwable) {
            error = e.message ?: "加载推荐失败"
        } finally {
            loading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MuYbabyColors.PortraitBackdrop),
    ) {
        val sel = currentSelection
        when {
            sel != null -> {
                PlayerScreen(
                    selection = sel,
                    library = library,
                    settings = settings,
                    isFeed = true,
                    isActive = active,
                    onOpenFullStory = onOpenFullStory,
                    onOpenDetail = onOpenDetail,
                    onFullscreenChange = {
                        fullscreen = it
                        onFullscreenChange(it)
                    },
                    onFeedSwipe = { direction ->
                        if (direction < 0) {
                            if (historyIdx > 0) {
                                historyIdx -= 1
                                history[historyIdx].also { currentSelection = it }
                            } else null
                        } else {
                            if (historyIdx + 1 < history.size) {
                                historyIdx += 1
                                history[historyIdx].also { currentSelection = it }
                            } else {
                                runCatching { fetchNextPlayable() }.getOrNull()?.also { next ->
                                    history.add(next)
                                    historyIdx = history.lastIndex
                                    currentSelection = next
                                }
                            }
                        }
                    },
                )
            }
            error != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(
                        message = error ?: "加载失败",
                        onRetry = { retryToken += 1 },
                        dark = true,
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                    Text(
                        text = "正在为你随机挑选${if (scope == "全部") "短剧" else scope}",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp,
                    )
                }
            }
        }

        // Top translucent scope tabs + search icon (hidden in fullscreen)
        if (!fullscreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = statusTop + 6.dp, start = 16.dp, end = 12.dp),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FEED_SCOPES.forEach { name ->
                        val selected = name == scope
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clickable { settings.updateHomeFeedScope(name) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = name,
                                color = Color.White.copy(alpha = if (selected) 1f else 0.65f),
                                fontSize = 17.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else Color.Transparent),
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(40.dp)
                        .clickable(onClick = onOpenSearch)
                        .padding(8.dp),
                )
            }
        }
    }
}
