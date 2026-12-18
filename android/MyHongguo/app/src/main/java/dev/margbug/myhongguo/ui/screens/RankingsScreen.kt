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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.RankContent
import dev.margbug.myhongguo.model.RankItem
import dev.margbug.myhongguo.model.RankPage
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
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenPerson: (id: String, name: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var contents by remember { mutableStateOf<List<RankContent>>(emptyList()) }
    var selectedContentId by remember { mutableStateOf("") }
    var selectedBoardId by remember { mutableStateOf("") }

    val items = remember { mutableStateListOf<RankItem>() }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }

    val activeContent = contents.firstOrNull { it.id == selectedContentId } ?: contents.firstOrNull()
    val boards = activeContent?.boards.orEmpty()
    val activeBoard = boards.firstOrNull { it.id == selectedBoardId } ?: boards.firstOrNull()

    suspend fun loadRank(reset: Boolean) {
        if (loading) return
        if (!reset && (!hasMore || cursor.isEmpty())) return
        loading = true
        error = null
        val cur = if (reset) "" else cursor
        try {
            val page = HongguoApi.call<RankPage>(
                BridgeRequest(
                    action = "rank",
                    content = selectedContentId,
                    board = selectedBoardId,
                    cursor = cur,
                )
            )
            if (contents.isEmpty() && !page.contents.isNullOrEmpty()) {
                contents = page.contents
                if (selectedContentId.isEmpty()) {
                    val chosen = page.contents.firstOrNull { it.selected } ?: page.contents.first()
                    selectedContentId = chosen.id
                    val b = chosen.boards.orEmpty().firstOrNull { it.selected } ?: chosen.boards.orEmpty().firstOrNull()
                    if (b != null) selectedBoardId = b.id
                }
            }
            if (reset) items.clear()
            val existing = items.map { it.stableId }.toHashSet()
            items.addAll(page.items.orEmpty().filter { existing.add(it.stableId) })
            cursor = page.cursor
            hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
        } catch (e: Throwable) {
            error = e.message ?: "榜单加载失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selectedContentId, selectedBoardId, retryToken) {
        loadRank(reset = true)
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val boardName = activeBoard?.name?.ifBlank { "热播榜" } ?: "热播榜"
    val contentName = activeContent?.name?.ifBlank { "全部" } ?: "全部"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Branded Banner Header ("《MuYbaby {boardName}》")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MuYbabyColors.Coral.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.background,
                        )
                    )
                )
                .padding(top = statusTop + 14.dp, start = 18.dp, end = 18.dp, bottom = 12.dp),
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

        // Content tabs
        if (contents.isNotEmpty()) {
            ChoicePillRow(
                items = contents.map { it.id to it.name },
                selectedId = activeContent?.id.orEmpty(),
                onSelect = { cid ->
                    selectedContentId = cid
                    val chosen = contents.firstOrNull { it.id == cid }
                    val defaultBoard = chosen?.boards.orEmpty().firstOrNull { it.selected }
                        ?: chosen?.boards.orEmpty().firstOrNull()
                    selectedBoardId = defaultBoard?.id.orEmpty()
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        // Board pills
        if (boards.size > 1) {
            ChoicePillRow(
                items = boards.map { it.id to it.name },
                selectedId = activeBoard?.id.orEmpty(),
                onSelect = { selectedBoardId = it },
                tint = MuYbabyColors.AccentOrange,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        when {
            loading && items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MuYbabyColors.Coral)
                }
            }
            error != null && items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(message = error ?: "榜单加载失败", onRetry = { retryToken += 1 })
                }
            }
            items.isEmpty() -> EmptyBox("暂无榜单内容")
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.stableId }) { item ->
                        RankRow(
                            item = item,
                            onPlaySeries = onPlaySeries,
                            onOpenDetail = onOpenDetail,
                            onOpenPerson = onOpenPerson,
                        )
                    }
                    item {
                        LoadMoreButton(
                            loading = loading,
                            hasMore = hasMore,
                            onClick = { scope.launch { loadRank(reset = false) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RankRow(
    item: RankItem,
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenPerson: (id: String, name: String) -> Unit,
) {
    val isPerson = item.seriesID.isEmpty() && item.userID.isNotEmpty()
    val medalColor = when (item.position) {
        1 -> Color(0xFFFFB300)
        2 -> Color(0xFF9EA7B3)
        3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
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
                    onOpenDetail(item.toSeries())
                }
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "${item.position}",
            color = medalColor,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.width(26.dp),
        )
        PosterImage(
            url = if (isPerson) item.avatarURL.ifBlank { item.coverURL } else item.coverURL,
            ratio = if (isPerson) 1f else 3f / 4f,
            cornerRadius = if (isPerson) 28.dp else 9.dp,
            modifier = Modifier
                .width(56.dp)
                .clickable {
                    if (isPerson) onOpenPerson(item.userID, item.actor.ifBlank { item.title })
                    else onPlaySeries(item.toSeries())
                },
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (isPerson) item.actor.ifBlank { item.title } else item.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildList {
                if (item.actor.isNotBlank() && !isPerson) add(item.actor)
                if (item.episodeCount > 0) add("全${item.episodeCount}集")
                if (item.intro.isNotBlank()) add(item.intro)
            }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.score.isNotBlank()) {
                Text(
                    text = item.score,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MuYbabyColors.Coral,
                )
            }
        }
    }
}
