package dev.margbug.myhongguo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.SearchStore
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.CompactChip
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.TheaterSeriesCard
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SEARCH_FILTERS = listOf(
    "" to "全部",
    "content_type_short_play" to "真人剧",
    "content_type_dynamic_comic" to "漫剧",
    "content_type_ai_dynamic_comic" to "AI剧",
    "content_type_long_video" to "影视剧",
)

@Composable
fun SearchScreen(
    initialQuery: String = "",
    searchStore: SearchStore,
    onBack: () -> Unit,
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dark = LocalIsDarkTheme.current
    val keyboard = LocalSoftwareKeyboardController.current

    var input by remember { mutableStateOf(initialQuery) }
    var submittedQuery by remember { mutableStateOf(initialQuery) }
    var filter by remember { mutableStateOf("") }

    val hotSearch = searchStore.hotSearch
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    val results = remember { mutableStateListOf<Series>() }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        input = trimmed
        submittedQuery = trimmed
        suggestions = emptyList()
        keyboard?.hide()
    }

    LaunchedEffect(Unit) {
        searchStore.ensureHotLoaded()
    }

    LaunchedEffect(input) {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed == submittedQuery) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(240)
        runCatching {
            HongguoApi.items<String>(BridgeRequest(action = "suggest", query = trimmed))
        }.onSuccess { list ->
            suggestions = list.distinct().take(8)
        }
    }

    suspend fun runSearch(reset: Boolean) {
        val q = submittedQuery.trim()
        if (q.isEmpty() || loading) return
        if (!reset && (!hasMore || cursor.isEmpty())) return
        loading = true
        error = null
        val cur = if (reset) "" else cursor
        try {
            val page = HongguoApi.call<CursorPageDTO<Series>>(
                BridgeRequest(action = "search", query = q, filter = filter, cursor = cur)
            )
            if (reset) results.clear()
            val seen = results.map { it.id }.toHashSet()
            results.addAll(page.items.orEmpty().filter { it.id.isNotEmpty() && seen.add(it.id) })
            cursor = page.cursor
            hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
        } catch (e: Throwable) {
            error = e.message ?: "搜索失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(submittedQuery, filter) {
        if (submittedQuery.isNotBlank()) runSearch(reset = true)
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pageBg = if (dark) MuYbabyColors.DarkCanvas else MuYbabyColors.LightSurface

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .padding(top = statusTop),
    ) {
        // Sleek 44dp iOS-style capsule search header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(28.dp),
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.10f else 0.06f))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (input.isEmpty()) {
                        Text(
                            text = "搜索短剧、漫剧、演员",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.5.sp,
                        ),
                        cursorBrush = SolidColor(MuYbabyColors.Coral),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(input) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (input.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Cancel,
                        contentDescription = "清空搜索",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .size(18.dp)
                            .clickable {
                                input = ""
                                submittedQuery = ""
                                results.clear()
                                suggestions = emptyList()
                            },
                    )
                }
                Text(
                    text = "搜索",
                    color = if (input.trim().isNotEmpty()) MuYbabyColors.Coral else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(enabled = input.trim().isNotEmpty()) { submit(input) },
                )
            }
        }

        // Canonical filter chips when results are displayed
        if (submittedQuery.isNotBlank() && suggestions.isEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SEARCH_FILTERS, key = { it.first }) { (id, label) ->
                    CompactChip(
                        label = label,
                        selected = filter == id,
                        onClick = { filter = id },
                    )
                }
            }
        }

        // Body: Autocomplete suggestions / Hot search / 3-column results grid
        when {
            suggestions.isNotEmpty() && input.trim() != submittedQuery -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                ) {
                    items(suggestions, key = { it }) { word ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { submit(word) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = word,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            submittedQuery.isBlank() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val guesses = hotSearch?.guesses.orEmpty()
                    if (guesses.isNotEmpty()) {
                        item {
                            Text(
                                text = "猜你想搜",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(guesses, key = { it }) { word ->
                                    CompactChip(
                                        label = word,
                                        selected = false,
                                        onClick = { submit(word) },
                                        height = 32.dp,
                                        horizontalPadding = 12.dp,
                                    )
                                }
                            }
                        }
                    }
                    hotSearch?.boards.orEmpty().forEach { board ->
                        item {
                            Text(
                                text = board.name.ifBlank { "热门搜索" },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        itemsIndexed(board.items.orEmpty()) { index, hot ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (hot.seriesID.isNotEmpty()) {
                                            onOpenDetail(Series(id = hot.seriesID, title = hot.word))
                                        } else {
                                            submit(hot.word)
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (index < 3) MuYbabyColors.Coral else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.widthIn(min = 22.dp),
                                )
                                Text(
                                    text = hot.word,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (hot.score.isNotBlank()) {
                                    Text(
                                        text = hot.score,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (hotSearch == null) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 36.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = MuYbabyColors.Coral,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }
            }
            loading && results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MuYbabyColors.Coral, strokeWidth = 2.5.dp)
                }
            }
            error != null && results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(
                        message = error ?: "搜索失败",
                        onRetry = { scope.launch { runSearch(reset = true) } },
                    )
                }
            }
            results.isEmpty() -> EmptyBox("没有找到相关剧集")
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(results, key = { it.id }) { series ->
                        TheaterSeriesCard(
                            series = series,
                            onPlay = onPlaySeries,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                    item(span = { GridItemSpan(3) }) {
                        LaunchedEffect(hasMore, loading, results.size) {
                            if (hasMore && !loading && error == null) {
                                runSearch(reset = false)
                            }
                        }
                        LoadMoreButton(
                            loading = loading,
                            hasMore = hasMore,
                            onClick = { scope.launch { runSearch(reset = false) } },
                            endText = "没有更多了",
                        )
                    }
                }
            }
        }
    }
}
