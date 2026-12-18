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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.HotSearch
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.ChoicePillRow
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.SeriesRowCard
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SEARCH_FILTERS = listOf("全部", "真人剧", "漫剧", "AI剧", "影视剧")

@Composable
fun SearchScreen(
    initialQuery: String = "",
    onBack: () -> Unit,
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var submittedQuery by remember { mutableStateOf(initialQuery) }
    var filter by remember { mutableStateOf("全部") }

    var hotSearch by remember { mutableStateOf<HotSearch?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    val results = remember { mutableStateListOf<Series>() }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching {
            HongguoApi.call<HotSearch>(BridgeRequest(action = "hot"))
        }.onSuccess { hotSearch = it }
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || trimmed == submittedQuery) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(240)
        runCatching {
            HongguoApi.items<String>(BridgeRequest(action = "suggest", query = trimmed))
        }.onSuccess { suggestions = it }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        // Search top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onBack)
                    .padding(8.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索短剧、漫剧或演员", fontSize = 14.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "清空",
                            modifier = Modifier.clickable {
                                query = ""
                                submittedQuery = ""
                                results.clear()
                                suggestions = emptyList()
                            },
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    submittedQuery = query.trim()
                    suggestions = emptyList()
                }),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "搜索",
                color = MuYbabyColors.Coral,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable {
                        submittedQuery = query.trim()
                        suggestions = emptyList()
                    }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }

        if (submittedQuery.isNotBlank()) {
            ChoicePillRow(
                items = SEARCH_FILTERS.map { it to it },
                selectedId = filter,
                onSelect = { filter = it },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        // Body: Suggestions, Hot search, or Results
        when {
            suggestions.isNotEmpty() && query.trim() != submittedQuery -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    items(suggestions) { word ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    query = word
                                    submittedQuery = word
                                    suggestions = emptyList()
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(word, fontSize = 15.sp)
                        }
                    }
                }
            }
            submittedQuery.isBlank() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val guesses = hotSearch?.guesses.orEmpty()
                    if (guesses.isNotEmpty()) {
                        item {
                            Text("猜你想搜", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        item {
                            ChoicePillRow(
                                items = guesses.map { it to it },
                                selectedId = "",
                                onSelect = {
                                    query = it
                                    submittedQuery = it
                                },
                            )
                        }
                    }
                    hotSearch?.boards.orEmpty().forEach { board ->
                        item {
                            Text(board.name.ifBlank { "热门搜索" }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        items(board.items.orEmpty()) { hot ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
                                    .clickable {
                                        query = hot.word
                                        submittedQuery = hot.word
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(hot.word, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                if (hot.score.isNotBlank()) {
                                    Text(hot.score, fontSize = 12.sp, color = MuYbabyColors.Coral)
                                }
                            }
                        }
                    }
                }
            }
            loading && results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MuYbabyColors.Coral)
                }
            }
            error != null && results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(message = error ?: "搜索失败", onRetry = {
                        scope.launch { runSearch(reset = true) }
                    })
                }
            }
            results.isEmpty() -> EmptyBox("未找到与「$submittedQuery」相关的剧集")
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(results, key = { it.id }) { series ->
                        val sub = listOfNotNull(
                            series.category.takeIf { it.isNotBlank() },
                            series.status.takeIf { it.isNotBlank() },
                            series.score.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        SeriesRowCard(
                            series = series,
                            subtitle = sub,
                            onPlay = { onPlaySeries(series) },
                            onOpenDetail = { onOpenDetail(series) },
                        )
                    }
                    item {
                        LoadMoreButton(
                            loading = loading,
                            hasMore = hasMore,
                            onClick = { scope.launch { runSearch(reset = false) } },
                        )
                    }
                }
            }
        }
    }
}
