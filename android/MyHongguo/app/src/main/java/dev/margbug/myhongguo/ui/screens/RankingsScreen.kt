package dev.margbug.myhongguo.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.data.RankingsStore
import dev.margbug.myhongguo.model.RankItem
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.ChoicePillRow
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch

@Composable
fun RankingsScreen(
    store: RankingsStore,
    listStates: MutableMap<String, LazyListState> = remember { mutableMapOf() },
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenPerson: (id: String, name: String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        store.ensureLoaded(force = false)
    }

    val activeContent = store.activeContent
    val boards = activeContent?.boards.orEmpty()
    val activeBoard = store.activeBoard
    val state = store.currentState
    val listState = listStates.getOrPut(store.currentKey) { LazyListState() }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val boardName = activeBoard?.name?.ifBlank { "热播榜" } ?: "热播榜"
    val contentName = activeContent?.name?.ifBlank { "全部" } ?: "全部"
    val bannerTint = bannerAccentForBoard(activeBoard?.id.orEmpty(), activeContent?.id.orEmpty())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Branded Banner Header ("《 MuYbaby {boardName} 》")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            bannerTint.copy(alpha = 0.24f),
                            MaterialTheme.colorScheme.background,
                        )
                    )
                )
                .padding(top = statusTop + 14.dp, start = 18.dp, end = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "《 MuYbaby $boardName 》",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "今日已更新 · $contentName · 实时榜单排行",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "刷新榜单",
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable {
                        scope.launch {
                            store.ensureLoaded(force = true)
                            listState.scrollToItem(0)
                        }
                    }
                    .padding(7.dp),
            )
        }

        // Content tabs
        if (store.contents.isNotEmpty()) {
            ChoicePillRow(
                items = store.contents.map { it.id to it.name },
                selectedId = activeContent?.id.orEmpty(),
                onSelect = { store.selectContent(it) },
                tint = bannerTint,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        // Board pills
        if (boards.size > 1) {
            ChoicePillRow(
                items = boards.map { it.id to it.name },
                selectedId = activeBoard?.id.orEmpty(),
                onSelect = { store.selectBoard(it) },
                tint = MuYbabyColors.AccentOrange,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        when {
            state.loading && state.items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = bannerTint)
                }
            }
            state.error != null && state.items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(
                        message = state.error ?: "榜单加载失败",
                        onRetry = { scope.launch { store.ensureLoaded(force = true) } },
                    )
                }
            }
            state.items.isEmpty() -> EmptyBox("暂无榜单内容")
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.items, key = { it.stableId }) { item ->
                        RankRow(
                            item = item,
                            enriched = if (item.seriesID.isNotEmpty()) store.detailsBySeriesId[item.seriesID] else null,
                            onPlaySeries = onPlaySeries,
                            onOpenDetail = onOpenDetail,
                            onOpenPerson = onOpenPerson,
                        )
                    }
                    item {
                        LaunchedEffect(state.hasMore, state.loading, state.items.size) {
                            if (state.hasMore && !state.loading && state.error == null) {
                                store.loadMore()
                            }
                        }
                        LoadMoreButton(
                            loading = state.loading,
                            hasMore = state.hasMore,
                            onClick = { scope.launch { store.loadMore() } },
                        )
                    }
                }
            }
        }
    }
}

private fun bannerAccentForBoard(boardId: String, contentId: String): Color = when {
    boardId.contains("new_rank") -> Color(0xFF2896A8)
    boardId.contains("hot_play") || boardId.contains("hot_search") -> MuYbabyColors.Coral
    boardId.contains("subscribe") || boardId.contains("followed") || contentId == "comic_series_rank" -> MuYbabyColors.Violet
    boardId.contains("prestige") || boardId.contains("must_watch") -> Color(0xFFC88F3B)
    else -> MuYbabyColors.Mint
}

@Composable
private fun RankRow(
    item: RankItem,
    enriched: Series?,
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenPerson: (id: String, name: String) -> Unit,
) {
    val isPerson = item.seriesID.isEmpty() && item.userID.isNotEmpty()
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
    val coverUrl = if (isPerson) item.avatarURL.ifBlank { item.coverURL } else mergedSeries.coverURL
    val badgeBg = when (item.position) {
        1 -> Color(0xFFF5A623)
        2 -> Color(0xFF24B890)
        3 -> Color(0xFF3E8CEE)
        else -> Color(0xB0000000)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .clickable {
                if (isPerson) {
                    onOpenPerson(item.userID, item.actor.ifBlank { item.title })
                } else {
                    onOpenDetail(mergedSeries)
                }
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Poster with top-left rank badge (matches iOS RankingsView)
        Box(
            modifier = Modifier
                .width(68.dp)
                .clickable {
                    if (isPerson) onOpenPerson(item.userID, item.actor.ifBlank { item.title })
                    else onPlaySeries(mergedSeries)
                },
        ) {
            PosterImage(
                url = coverUrl,
                ratio = if (isPerson) 1f else 3f / 4f,
                cornerRadius = if (isPerson) 34.dp else 9.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (item.position > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(RoundedCornerShape(topStart = 9.dp, bottomEnd = 8.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${item.position}",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (isPerson) item.actor.ifBlank { item.title } else mergedSeries.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.score.isNotBlank()) {
                    Text(
                        text = item.score,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MuYbabyColors.Coral,
                    )
                }
            }
            val meta = buildList {
                if (!isPerson) {
                    when (enriched?.resolvedContentType) {
                        Series.MOTION_COMIC_TYPE -> add("漫剧")
                        1, 2, 7, 1002 -> add("真人剧")
                    }
                    enriched?.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                    val actors = enriched?.actors.orEmpty().take(2).joinToString(" · ")
                    if (actors.isNotBlank()) add(actors) else if (item.actor.isNotBlank()) add(item.actor)
                    if (mergedSeries.episodeCount > 0) add("全${mergedSeries.episodeCount}集")
                }
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val synopsis = enriched?.abstract?.takeIf { it.isNotBlank() } ?: item.intro
            if (synopsis.isNotBlank()) {
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
