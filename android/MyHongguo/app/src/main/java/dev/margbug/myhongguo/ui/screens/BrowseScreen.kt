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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.FilterRow
import dev.margbug.myhongguo.model.ReleaseDay
import dev.margbug.myhongguo.model.ReleasePage
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.ChoicePillRow
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.SeriesCard
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch

private val BROWSE_TABS = listOf("推荐", "真人剧", "漫剧", "分类", "上新")

@Composable
fun BrowseScreen(
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenSearch: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf("推荐") }

    // Discover / Category / New releases state
    val seriesItems = remember { mutableStateListOf<Series>() }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Category filters
    var filterRows by remember { mutableStateOf<List<FilterRow>>(emptyList()) }
    var selectedFilters by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    // New release days
    var releaseDays by remember { mutableStateOf<List<ReleaseDay>>(emptyList()) }
    var selectedDate by remember { mutableStateOf("") }
    var reloadKey by remember { mutableIntStateOf(0) }

    suspend fun loadPage(reset: Boolean) {
        if (loading) return
        if (!reset && (!hasMore || cursor.isEmpty())) return
        loading = true
        error = null
        val cur = if (reset) "" else cursor
        try {
            when (activeTab) {
                "分类" -> {
                    if (filterRows.isEmpty()) {
                        val rows = HongguoApi.items<FilterRow>(BridgeRequest(action = "filters"))
                        filterRows = rows
                        val defaults = mutableMapOf<String, String>()
                        rows.forEach { row ->
                            val picked = row.options.orEmpty().firstOrNull { it.selected } ?: row.options.orEmpty().firstOrNull()
                            if (picked != null) defaults[row.id] = picked.value
                        }
                        if (selectedFilters.isEmpty()) selectedFilters = defaults
                    }
                    val page = HongguoApi.call<CursorPageDTO<Series>>(
                        BridgeRequest(
                            action = "category",
                            selected = selectedFilters,
                            cursor = cur,
                        )
                    )
                    if (reset) seriesItems.clear()
                    val existing = seriesItems.map { it.id }.toHashSet()
                    seriesItems.addAll(page.items.orEmpty().filter { it.id.isNotEmpty() && existing.add(it.id) })
                    cursor = page.cursor
                    hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
                }
                "上新" -> {
                    val page = HongguoApi.call<ReleasePage>(
                        BridgeRequest(action = "new", date = selectedDate, cursor = cur)
                    )
                    if (releaseDays.isEmpty() && !page.days.isNullOrEmpty()) {
                        releaseDays = page.days
                        if (selectedDate.isEmpty()) {
                            selectedDate = page.days.firstOrNull { it.selected }?.id ?: page.days.first().id
                        }
                    }
                    if (reset) seriesItems.clear()
                    val existing = seriesItems.map { it.id }.toHashSet()
                    seriesItems.addAll(page.items.orEmpty().filter { it.id.isNotEmpty() && existing.add(it.id) })
                    cursor = page.cursor
                    hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
                }
                else -> {
                    val page = HongguoApi.call<CursorPageDTO<Series>>(
                        BridgeRequest(action = "discover", channel = activeTab, cursor = cur)
                    )
                    if (reset) seriesItems.clear()
                    val existing = seriesItems.map { it.id }.toHashSet()
                    seriesItems.addAll(page.items.orEmpty().filter { it.id.isNotEmpty() && existing.add(it.id) })
                    cursor = page.cursor
                    hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
                }
            }
        } catch (e: Throwable) {
            error = e.message ?: "加载失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(activeTab, selectedFilters, selectedDate, reloadKey) {
        loadPage(reset = true)
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        // Header with Search & Refresh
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
                    .clickable { reloadKey += 1 }
                    .padding(7.dp),
            )
        }

        // Channel Tabs
        ChoicePillRow(
            items = BROWSE_TABS.map { it to it },
            selectedId = activeTab,
            onSelect = { activeTab = it },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        )

        // Category filters or New release date selector
        if (activeTab == "分类" && filterRows.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                filterRows.forEach { row ->
                    val opts = row.options.orEmpty()
                    if (opts.isNotEmpty()) {
                        ChoicePillRow(
                            items = opts.map { it.value to it.name },
                            selectedId = selectedFilters[row.id] ?: opts.first().value,
                            onSelect = { v ->
                                selectedFilters = selectedFilters.toMutableMap().apply { put(row.id, v) }
                            },
                        )
                    }
                }
            }
        } else if (activeTab == "上新" && releaseDays.isNotEmpty()) {
            ChoicePillRow(
                items = releaseDays.map { it.id to it.label },
                selectedId = selectedDate,
                onSelect = { selectedDate = it },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        // Grid Content
        when {
            loading && seriesItems.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MuYbabyColors.Coral)
                }
            }
            error != null && seriesItems.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(message = error ?: "加载失败", onRetry = { reloadKey += 1 })
                }
            }
            seriesItems.isEmpty() -> {
                EmptyBox("暂无剧集内容")
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(seriesItems, key = { it.id }) { series ->
                        SeriesCard(
                            series = series,
                            onPlay = onPlaySeries,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                    item(span = { GridItemSpan(3) }) {
                        if (error != null) {
                            FailureBox(message = error ?: "加载更多失败", onRetry = {
                                scope.launch { loadPage(reset = false) }
                            })
                        } else {
                            LoadMoreButton(
                                loading = loading,
                                hasMore = hasMore,
                                onClick = { scope.launch { loadPage(reset = false) } },
                            )
                        }
                    }
                }
            }
        }
    }
}
