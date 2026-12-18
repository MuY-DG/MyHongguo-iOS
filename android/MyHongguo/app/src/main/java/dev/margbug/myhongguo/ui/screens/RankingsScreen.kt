package dev.margbug.myhongguo.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.data.RankingsStore
import dev.margbug.myhongguo.model.RankItem
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.CompactChip
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch
import java.util.Calendar

private data class BannerPalette(
    val top: Color,
    val middle: Color,
    val accent: Color,
    val darkTop: Color,
    val darkMiddle: Color,
)

private fun paletteForBoard(boardId: String, contentId: String): BannerPalette = when {
    boardId.contains("new_rank") -> BannerPalette(
        top = Color(0xFF409EB8),
        middle = Color(0xFFBDDEE0),
        accent = Color(0xFFF5BD5C),
        darkTop = Color(0xFF143D4D),
        darkMiddle = Color(0xFF12242E),
    )
    boardId.contains("hot_play") || boardId.contains("hot_search") -> BannerPalette(
        top = Color(0xFFEB7352),
        middle = Color(0xFFFCDCC7),
        accent = Color(0xFFFFD68F),
        darkTop = Color(0xFF57241C),
        darkMiddle = Color(0xFF2B1717),
    )
    boardId.contains("subscribe") || boardId.contains("followed") || contentId == "comic_series_rank" -> BannerPalette(
        top = Color(0xFF7078DB),
        middle = Color(0xFFD6DBFA),
        accent = Color(0xFFB8E0FF),
        darkTop = Color(0xFF262957),
        darkMiddle = Color(0xFF1A1A30),
    )
    boardId.contains("prestige") || boardId.contains("must_watch") -> BannerPalette(
        top = Color(0xFFC78F3D),
        middle = Color(0xFFF7E8C7),
        accent = Color(0xFFFFE69E),
        darkTop = Color(0xFF4A361A),
        darkMiddle = Color(0xFF261F14),
    )
    else -> BannerPalette(
        top = Color(0xFF47C7A3),
        middle = Color(0xFFBFF0E0),
        accent = Color(0xFFFAE38A),
        darkTop = Color(0xFF144A3D),
        darkMiddle = Color(0xFF122624),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankingsScreen(
    store: RankingsStore,
    listStates: MutableMap<String, LazyListState> = remember { mutableMapOf() },
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenPerson: (id: String, name: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dark = LocalIsDarkTheme.current
    var refreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        store.ensureLoaded(force = false)
    }

    val activeContent = store.activeContent
    val boards = activeContent?.boards.orEmpty()
    val activeBoard = store.activeBoard
    val state = store.currentState
    val listState = listStates.getOrPut(store.currentKey) { LazyListState() }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val boardName = activeBoard?.name?.ifBlank { "推荐榜" } ?: "推荐榜"
    val contentName = activeContent?.name?.ifBlank { "全部" } ?: "全部"
    val todayLabel = remember {
        val cal = Calendar.getInstance()
        "${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日"
    }

    val palette = paletteForBoard(activeBoard?.id.orEmpty(), activeContent?.id.orEmpty())
    val topColor by animateColorAsState(if (dark) palette.darkTop else palette.top, tween(260), label = "rankTop")
    val midColor by animateColorAsState(if (dark) palette.darkMiddle else palette.middle, tween(260), label = "rankMid")
    val accentColor by animateColorAsState(palette.accent, tween(260), label = "rankAccent")
    val sheetBg = if (dark) MuYbabyColors.DarkPage else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(sheetBg),
    ) {
        // Dynamic full-bleed themed top gradient backdrop with decorative orb & rounded frame (exact iOS RankingsView)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 230.dp)
                .background(Brush.linearGradient(listOf(topColor, midColor))),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 30.dp, y = (-14).dp)
                    .size(164.dp)
                    .blur(26.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = if (dark) 0.22f else 0.42f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 18.dp, y = statusTop + 14.dp)
                    .rotate(-22f)
                    .size(width = 148.dp, height = 84.dp)
                    .border(
                        width = 10.dp,
                        color = Color.White.copy(alpha = if (dark) 0.12f else 0.36f),
                        shape = RoundedCornerShape(28.dp),
                    ),
            )
        }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    try {
                        store.ensureLoaded(force = true)
                    } finally {
                        refreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            key(store.currentKey) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                // Branded Banner Header
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = statusTop + 14.dp, start = 18.dp, end = 18.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = "《 MuYbaby $boardName 》",
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "${todayLabel}已更新 · $contentName · 实时榜单排行",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.68f),
                        )
                    }
                }

                // Elevated Rounded Sheet Header (Content tabs + Board pills)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                            .background(sheetBg)
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Clean typography Content tabs (全部 / 系列剧 / 漫剧 / 真人剧 / AI剧)
                        if (store.contents.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(store.contents, key = { it.id }) { content ->
                                    val selected = content.id == activeContent?.id
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .widthIn(min = 40.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .semantics { this.selected = selected }
                                            .clickable(role = Role.Tab) { store.selectContent(content.id) }
                                            .padding(horizontal = 6.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = content.name,
                                            fontSize = if (selected) 17.sp else 16.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Board pills (推荐榜 / 热播榜 / 臻果榜 / 预约榜 / 新剧榜 ...)
                        if (boards.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(boards, key = { it.id }) { board ->
                                    CompactChip(
                                        label = board.name,
                                        selected = board.id == activeBoard?.id,
                                        onClick = { store.selectBoard(board.id) },
                                        height = 32.dp,
                                        horizontalPadding = 13.dp,
                                    )
                                }
                            }
                        }
                    }
                }

                // Body inside sheet surface
                when {
                    state.error != null && state.items.isEmpty() -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg)
                                    .padding(top = 28.dp),
                            ) {
                                FailureBox(
                                    message = state.error ?: "榜单加载失败",
                                    onRetry = { scope.launch { store.ensureLoaded(force = true) } },
                                )
                            }
                        }
                    }
                    state.loading && state.items.isEmpty() -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg)
                                    .padding(top = 64.dp, bottom = 64.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = MuYbabyColors.Coral,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(26.dp),
                                )
                                Text(
                                    text = "正在加载$boardName…",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    state.items.isEmpty() -> {
                        item {
                            Box(Modifier.fillMaxWidth().background(sheetBg)) {
                                EmptyBox("暂无榜单内容")
                            }
                        }
                    }
                    else -> {
                        items(state.items, key = { it.stableId }) { item ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg)
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                RankRow(
                                    item = item,
                                    enriched = if (item.seriesID.isNotEmpty()) store.detailsBySeriesId[item.seriesID] else null,
                                    onPlaySeries = onPlaySeries,
                                    onOpenDetail = onOpenDetail,
                                    onOpenPerson = onOpenPerson,
                                )
                            }
                        }
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg),
                            ) {
                                LaunchedEffect(state.hasMore, state.loading, state.items.size) {
                                    if (state.hasMore && !state.loading && state.error == null) {
                                        store.loadMore()
                                    }
                                }
                                LoadMoreButton(
                                    loading = state.loading,
                                    hasMore = state.hasMore,
                                    onClick = { scope.launch { store.loadMore() } },
                                    endText = "已展示全部榜单",
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun RankRow(
    item: RankItem,
    enriched: Series?,
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenPerson: (id: String, name: String) -> Unit,
) {
    val dark = LocalIsDarkTheme.current
    val isSeries = item.seriesID.isNotEmpty()
    val mergedSeries = remember(item, enriched) {
        if (enriched == null) item.toSeries()
        else enriched.copy(
            id = enriched.id.ifBlank { item.seriesID },
            title = enriched.title.ifBlank { item.title },
            coverURL = enriched.coverURL.ifBlank { item.coverURL },
            score = enriched.score.ifBlank { item.score },
            episodeCount = if (enriched.episodeCount > 0) enriched.episodeCount else item.episodeCount,
        )
    }
    val coverUrl = if (isSeries) mergedSeries.coverURL else item.avatarURL.ifBlank { item.coverURL }
    val badgeBrush = when (item.position) {
        1 -> Brush.linearGradient(listOf(Color(0xFFFAB840), Color(0xFFE88024)))
        2 -> Brush.linearGradient(listOf(Color(0xFF29C799), Color(0xFF1AA37D)))
        3 -> Brush.linearGradient(listOf(Color(0xFF4D9EFA), Color(0xFF3375E0)))
        else -> Brush.linearGradient(listOf(Color(0xAD000000), Color(0xAD000000)))
    }

    val displayTitle = if (isSeries) mergedSeries.title else item.actor.ifBlank { item.title }
    val metaLine = remember(item, enriched, isSeries, mergedSeries) {
        if (!isSeries) {
            item.intro
        } else {
            buildList {
                when (enriched?.resolvedContentType) {
                    Series.MOTION_COMIC_TYPE -> add("漫剧")
                    1, 2, 7, 1002 -> add("真人剧")
                }
                enriched?.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                val actors = enriched?.actors.orEmpty().take(2).joinToString(" · ")
                if (actors.isNotBlank()) add(actors) else if (item.actor.isNotBlank()) add(item.actor)
                if (isEmpty() && item.episodeCount > 0) add("共${item.episodeCount}集")
            }.joinToString(" · ")
        }
    }
    val synopsis = enriched?.abstract?.takeIf { it.isNotBlank() } ?: item.intro
    val tagChips = remember(item, enriched, mergedSeries, isSeries) {
        if (!isSeries) emptyList()
        else buildList {
            if (mergedSeries.status.isNotBlank()) add(mergedSeries.status)
            else if (item.episodeCount > 0) add("全${item.episodeCount}集")
            enriched?.tags.orEmpty().forEach { tag ->
                if (tag.isNotBlank() && tag !in this && size < 3) add(tag)
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 78dp Poster with iOS gradient rank badge
        Box(
            modifier = Modifier
                .width(78.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable {
                    if (isSeries) onPlaySeries(mergedSeries)
                    else if (item.userID.isNotEmpty()) onOpenPerson(item.userID, item.actor.ifBlank { item.title })
                },
        ) {
            PosterImage(
                url = coverUrl,
                ratio = 3f / 4f,
                cornerRadius = 9.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (item.position > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .widthIn(min = 22.dp)
                        .heightIn(min = 20.dp)
                        .clip(RoundedCornerShape(topStart = 9.dp, bottomEnd = 8.dp))
                        .background(badgeBrush)
                        .padding(horizontal = if (item.position >= 10) 5.dp else 7.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${item.position}",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
            }
        }

        // Clean airy info column (tapping opens Detail or Person)
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 96.dp)
                .clickable {
                    if (isSeries) onOpenDetail(mergedSeries)
                    else if (item.userID.isNotEmpty()) onOpenPerson(item.userID, item.actor.ifBlank { item.title })
                },
            verticalArrangement = Arrangement.spacedBy(4.5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = displayTitle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.score.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = MuYbabyColors.FlameScore,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = item.score,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MuYbabyColors.FlameScore,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (synopsis.isNotBlank()) {
                Text(
                    text = synopsis,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (tagChips.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 1.dp),
                ) {
                    tagChips.forEach { chip ->
                        Text(
                            text = chip,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (dark) MuYbabyColors.RankTagInkDark else MuYbabyColors.RankTagInkLight,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (dark) MuYbabyColors.RankTagFillDark else MuYbabyColors.RankTagFillLight)
                                .padding(horizontal = 6.dp, vertical = 2.5.dp),
                        )
                    }
                }
            }
        }
    }
}
