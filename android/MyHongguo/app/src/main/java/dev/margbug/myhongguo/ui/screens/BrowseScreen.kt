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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.data.BrowseStore
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.ChoicePillRow
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.SeriesCard
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch

@Composable
fun BrowseScreen(
    store: BrowseStore,
    gridStates: MutableMap<String, LazyGridState> = remember { mutableMapOf() },
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenSearch: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filtersExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        store.ensureCurrentLoaded(force = false)
    }

    val activeTab = store.section
    val feedState = store.currentFeedState
    val displayItems = if (activeTab == "上新") store.displayedReleaseItems() else feedState.items
    val scrollKey = when (activeTab) {
        "分类" -> "cat:${store.currentFilterKey}"
        "上新" -> "new:${store.activeDateId}:${store.releaseKind}"
        else -> "disc:$activeTab"
    }
    val gridState = gridStates.getOrPut(scrollKey) { LazyGridState() }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        // Header with Search & Instant Refresh
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "剧场",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "搜索短剧、漫剧、演员",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            }
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "刷新",
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable {
                        scope.launch {
                            store.refreshCurrent()
                            gridState.scrollToItem(0)
                        }
                    }
                    .padding(7.dp),
            )
        }

        // Channel Tabs (instant switch from BrowseStore cache)
        ChoicePillRow(
            items = BrowseStore.SECTIONS.map { it to it },
            selectedId = activeTab,
            onSelect = { store.selectSection(it) },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        )

        // Category collapsible filter rows OR New Releases date & kind selector
        if (activeTab == "分类") {
            if (store.filtersError != null && !store.filtersReady) {
                FailureBox(
                    message = store.filtersError ?: "加载筛选失败",
                    onRetry = { scope.launch { store.ensureCurrentLoaded(force = true) } },
                )
            } else if (store.filterRows.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = store.activeFilterSummary,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { filtersExpanded = !filtersExpanded }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (filtersExpanded) "收起筛选" else "展开筛选",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MuYbabyColors.Coral,
                            )
                            Icon(
                                imageVector = if (filtersExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MuYbabyColors.Coral,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (filtersExpanded) {
                        store.filterRows.forEach { row ->
                            val opts = row.options.orEmpty()
                            if (opts.isNotEmpty()) {
                                ChoicePillRow(
                                    items = opts.map { it.value to it.name },
                                    selectedId = store.selectedFilters[row.id] ?: opts.first().value,
                                    onSelect = { v -> store.selectFilter(row.id, v) },
                                )
                            }
                        }
                    }
                }
            }
        } else if (activeTab == "上新") {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (store.releaseDays.isNotEmpty()) {
                    ChoicePillRow(
                        items = store.releaseDays.map { it.id to it.label },
                        selectedId = store.activeDateId,
                        onSelect = { store.selectReleaseDate(it) },
                    )
                }
                ChoicePillRow(
                    items = BrowseStore.RELEASE_KINDS.map { it to it },
                    selectedId = store.releaseKind,
                    onSelect = { store.selectReleaseKind(it) },
                    tint = MuYbabyColors.AccentOrange,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Grid Content
        when {
            (feedState.loading || (activeTab == "上新" && store.releaseHydrating)) && displayItems.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MuYbabyColors.Coral)
                }
            }
            feedState.error != null && displayItems.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(
                        message = feedState.error ?: "加载失败",
                        onRetry = { scope.launch { store.ensureCurrentLoaded(force = true) } },
                    )
                }
            }
            displayItems.isEmpty() -> {
                val emptyText = when {
                    activeTab == "上新" && store.releaseKind == "真人剧" -> "当天暂无真人剧上新"
                    activeTab == "上新" && store.releaseKind == "漫剧" -> "当天暂无漫剧上新"
                    activeTab == "上新" -> "当天暂无上新剧集"
                    else -> "暂无剧集内容"
                }
                EmptyBox(emptyText)
            }
            else -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(displayItems, key = { it.id }) { series ->
                        SeriesCard(
                            series = series,
                            onPlay = onPlaySeries,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                    item(span = { GridItemSpan(3) }) {
                        // Auto-load next page as soon as footer enters viewport (matching iOS)
                        LaunchedEffect(feedState.hasMore, feedState.loading, displayItems.size) {
                            if (feedState.hasMore && !feedState.loading && feedState.error == null) {
                                store.loadMoreCurrent()
                            }
                        }
                        if (feedState.error != null) {
                            FailureBox(
                                message = feedState.error ?: "加载更多失败",
                                onRetry = { scope.launch { store.loadMoreCurrent() } },
                            )
                        } else {
                            LoadMoreButton(
                                loading = feedState.loading,
                                hasMore = feedState.hasMore,
                                onClick = { scope.launch { store.loadMoreCurrent() } },
                            )
                        }
                    }
                }
            }
        }
    }
}
