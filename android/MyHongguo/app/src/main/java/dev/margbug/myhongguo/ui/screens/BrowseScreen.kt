package dev.margbug.myhongguo.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.data.BrowseStore
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.CompactChip
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.SectionUnderlineTabs
import dev.margbug.myhongguo.ui.components.TheaterSeriesCard
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    store: BrowseStore,
    gridStates: MutableMap<String, LazyGridState> = remember { mutableMapOf() },
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenSearch: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dark = LocalIsDarkTheme.current
    var filtersExpanded by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        store.ensureCurrentLoaded(force = false)
    }

    val activeTab = store.section
    val feedState = store.currentFeedState
    val isNewRelease = activeTab == "上新"
    val displayItems = if (isNewRelease) store.displayedReleaseItems() else feedState.items
    val scrollKey = when (activeTab) {
        "分类" -> "cat:${store.currentFilterKey}"
        "上新" -> "new:${store.activeDateId}:${store.releaseKind}"
        else -> "disc:$activeTab"
    }
    val gridState = gridStates.getOrPut(scrollKey) { LazyGridState() }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pageBg = if (dark) MuYbabyColors.DarkPage else Color.White
    val showComicBadge = activeTab != "漫剧" && activeTab != "真人剧" && !(isNewRelease && store.releaseKind != "全部")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg),
    ) {
        // Ambient warm peach/coral top gradient matching iOS BrowseView
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 188.dp)
                .background(
                    Brush.verticalGradient(
                        colors = if (dark) {
                            listOf(Color(0xA6381F1A), pageBg)
                        } else {
                            listOf(Color(0xFFFFF0E8), Color(0xFFFCF7F5), pageBg)
                        },
                    )
                ),
        )

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    try {
                        store.refreshCurrent()
                    } finally {
                        refreshing = false
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop),
        ) {
            key(scrollKey) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Full-width iOS-style capsule search bar
                item(span = { GridItemSpan(3) }) {
                    val barFill = if (dark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.94f)
                    val borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .then(
                                if (!dark) Modifier.shadow(4.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.08f))
                                else Modifier
                            )
                            .clip(CircleShape)
                            .background(barFill)
                            .border(0.5.dp, borderColor, CircleShape)
                            .clickable(onClick = onOpenSearch)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "搜索短剧、漫剧或演员",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                }

                // Typography-first section underline tabs (推荐 / 真人剧 / 漫剧 / 分类 / 上新)
                item(span = { GridItemSpan(3) }) {
                    SectionUnderlineTabs(
                        tabs = BrowseStore.SECTIONS,
                        selectedTab = activeTab,
                        onSelect = { name ->
                            if (name == activeTab && name != "分类" && name != "上新") {
                                scope.launch {
                                    store.refreshCurrent()
                                    gridState.scrollToItem(0)
                                }
                            } else {
                                store.selectSection(name)
                            }
                        },
                    )
                }

                // Subcontrols for 分类 or 上新
                if (activeTab == "分类") {
                    item(span = { GridItemSpan(3) }) {
                        CategoryFilterCard(
                            store = store,
                            expanded = filtersExpanded,
                            onToggleExpand = { filtersExpanded = !filtersExpanded },
                            onRetry = { scope.launch { store.ensureCurrentLoaded(force = true) } },
                        )
                    }
                } else if (isNewRelease) {
                    item(span = { GridItemSpan(3) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (store.releaseDays.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(store.releaseDays, key = { it.id }) { day ->
                                        CompactChip(
                                            label = day.label,
                                            selected = day.id == store.activeDateId,
                                            onClick = { store.selectReleaseDate(day.id) },
                                        )
                                    }
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(BrowseStore.RELEASE_KINDS, key = { it }) { kind ->
                                    CompactChip(
                                        label = kind,
                                        selected = store.releaseKind == kind,
                                        onClick = { store.selectReleaseKind(kind) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Section Body
                when {
                    activeTab == "分类" && !store.filtersReady -> Unit
                    feedState.error != null && displayItems.isEmpty() -> {
                        item(span = { GridItemSpan(3) }) {
                            FailureBox(
                                message = feedState.error ?: "加载失败",
                                onRetry = { scope.launch { store.ensureCurrentLoaded(force = true) } },
                                modifier = Modifier.padding(top = 28.dp),
                            )
                        }
                    }
                    (feedState.loading || (isNewRelease && store.releaseHydrating)) && displayItems.isEmpty() -> {
                        item(span = { GridItemSpan(3) }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 72.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = MuYbabyColors.Coral,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(26.dp),
                                )
                                Text(
                                    text = "正在加载$activeTab…",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    displayItems.isEmpty() && feedState.loadedOnce && !feedState.hasMore -> {
                        item(span = { GridItemSpan(3) }) {
                            val emptyText = when {
                                isNewRelease && store.releaseKind == "真人剧" -> "当天暂无真人剧上新"
                                isNewRelease && store.releaseKind == "漫剧" -> "当天暂无漫剧上新"
                                isNewRelease -> "当天暂无上新剧集"
                                else -> "暂无符合条件的剧集"
                            }
                            EmptyBox(emptyText)
                        }
                    }
                    else -> {
                        items(displayItems, key = { it.id }) { series ->
                            TheaterSeriesCard(
                                series = series,
                                onPlay = onPlaySeries,
                                onOpenDetail = onOpenDetail,
                                showComicBadge = showComicBadge,
                            )
                        }

                        if (displayItems.isNotEmpty() || feedState.hasMore) {
                            item(span = { GridItemSpan(3) }) {
                                LaunchedEffect(feedState.hasMore, feedState.loading, displayItems.size) {
                                    if (feedState.hasMore && !feedState.loading && feedState.error == null) {
                                        store.loadMoreCurrent()
                                    }
                                }
                                if (feedState.error != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "加载失败，点击重试（${feedState.error}）",
                                            fontSize = 12.sp,
                                            color = MuYbabyColors.Coral,
                                            modifier = Modifier.clickable {
                                                scope.launch { store.loadMoreCurrent() }
                                            },
                                        )
                                    }
                                } else {
                                    LoadMoreButton(
                                        loading = feedState.loading || (isNewRelease && store.releaseHydrating),
                                        hasMore = feedState.hasMore,
                                        onClick = { scope.launch { store.loadMoreCurrent() } },
                                        endText = "已展示全部内容",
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
}

@Composable
private fun CategoryFilterCard(
    store: BrowseStore,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRetry: () -> Unit,
) {
    val dark = LocalIsDarkTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.055f else 0.032f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            store.filtersError != null -> {
                FailureBox(message = store.filtersError ?: "加载筛选条件失败", onRetry = onRetry)
            }
            store.filtersLoading && !store.filtersReady -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        color = MuYbabyColors.Coral,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("加载筛选条件…", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            store.filterRows.isNotEmpty() -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = store.activeFilterSummary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onToggleExpand)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = if (expanded) "收起筛选" else "展开筛选",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MuYbabyColors.Coral,
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MuYbabyColors.Coral,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(),
                    exit = shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        store.filterRows.forEach { row ->
                            val opts = row.options.orEmpty()
                            if (opts.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (row.name.isNotBlank()) {
                                        Text(
                                            text = row.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.widthIn(min = 28.dp),
                                        )
                                    }
                                    LazyRow(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(opts, key = { "${it.value}:${it.name}" }) { option ->
                                            val selected = (store.selectedFilters[row.id] ?: "") == option.value
                                            CompactChip(
                                                label = option.name,
                                                selected = selected,
                                                onClick = { store.selectFilter(row.id, option.value) },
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
    }
}
