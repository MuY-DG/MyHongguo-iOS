package dev.margbug.myhongguo.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Season
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.EpisodeEqualizerIcon
import dev.margbug.myhongguo.ui.components.PosterImage
import kotlinx.coroutines.launch

private data class DetailPalette(
    val top: Color,
    val middle: Color,
    val surface: Color,
    val accent: Color,
)

private val DETAIL_PALETTES = listOf(
    DetailPalette(Color(0xFF31465D), Color(0xFF20374E), Color(0xFF152B41), Color(0xFF316095)), // dusk blue
    DetailPalette(Color(0xFF413450), Color(0xFF302944), Color(0xFF211E37), Color(0xFF6F4D88)), // iris
    DetailPalette(Color(0xFF2B4846), Color(0xFF1D3838), Color(0xFF132A2E), Color(0xFF2C665B)), // pine
    DetailPalette(Color(0xFF4B3445), Color(0xFF3B2838), Color(0xFF2B1C31), Color(0xFF854766)), // plum
    DetailPalette(Color(0xFF483C35), Color(0xFF3A2D2B), Color(0xFF2B2127), Color(0xFF885635)), // warm ember
    DetailPalette(Color(0xFF394251), Color(0xFF28354A), Color(0xFF192439), Color(0xFF4A5E8D)), // slate indigo
)

private fun paletteForSeries(id: String, title: String): DetailPalette {
    val key = id.ifEmpty { title }
    var hash = -3750763034362895579L // FNV-1a 64-bit offset basis (matching iOS)
    for (b in key.toByteArray(Charsets.UTF_8)) {
        hash = (hash xor (b.toLong() and 0xFF)) * 1099511628211L
    }
    val idx = ((hash.toULong() % DETAIL_PALETTES.size.toULong()).toInt()).coerceIn(DETAIL_PALETTES.indices)
    return DETAIL_PALETTES[idx]
}

/**
 * Full-screen dark rich color-graded detail sheet entered from inside PlayerScreen,
 * matching iOS PlaybackSeriesDetail 1:1.
 */
@Composable
fun PlaybackSeriesDetailOverlay(
    selection: PlayerSelection,
    currentEpisode: Episode,
    library: WatchLibrary,
    onSelectEpisode: (Episode) -> Unit,
    onPlaySeason: (PlayerSelection) -> Unit,
    onOpenSeries: (Series) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var metadata by remember(selection.series.id) { mutableStateOf<Series?>(null) }
    var seasons by remember(selection.series.id) { mutableStateOf<List<Season>>(emptyList()) }
    var browsingSeason by remember(selection.series.id) { mutableStateOf<Season?>(null) }
    var seasonEpisodes by remember(selection.series.id) { mutableStateOf<List<Episode>>(emptyList()) }
    var seasonLoading by remember(selection.series.id) { mutableStateOf(false) }
    var seasonError by remember(selection.series.id) { mutableStateOf<String?>(null) }
    var seasonRetry by remember { mutableIntStateOf(0) }
    var related by remember(selection.series.id) { mutableStateOf<List<Series>>(emptyList()) }
    var relatedLoaded by remember(selection.series.id) { mutableStateOf(false) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var activeTab by remember { mutableIntStateOf(0) } // 0=基本信息, 1=选集, 2=猜你喜欢
    var menuExpanded by remember { mutableStateOf(false) }
    var showReviews by remember { mutableStateOf(false) }

    val palette = remember(selection.series.id, selection.series.title) {
        paletteForSeries(selection.series.id, selection.series.title)
    }
    val secondaryInk = Color(0xFFCFD8E2)
    val subduedInk = Color(0xFFB8C5D2)
    val series = metadata ?: selection.series
    val browsedSeries = browsingSeason?.toSeries() ?: series
    val visibleEpisodes = if (browsingSeason != null) seasonEpisodes else selection.episodes
    val playingEpId = if (browsingSeason == null) currentEpisode.id else null
    val isFav = library.isFavorite(series.id)

    LaunchedEffect(selection.series.id) {
        runCatching {
            HongguoApi.call<Series>(BridgeRequest(action = "series", seriesID = selection.series.id))
        }.onSuccess { if (it.id.isNotEmpty()) metadata = it }
    }
    LaunchedEffect(selection.series.id) {
        runCatching {
            HongguoApi.items<Season>(BridgeRequest(action = "seasons", seriesID = selection.series.id))
        }.onSuccess {
            seasons = it
            library.rememberSeasons(it)
        }
    }
    LaunchedEffect(selection.series.id) {
        runCatching {
            HongguoApi.items<Series>(BridgeRequest(action = "related", seriesID = selection.series.id))
        }.onSuccess { list ->
            val seen = hashSetOf(selection.series.id)
            related = list.filter { it.id.isNotEmpty() && seen.add(it.id) }
        }
        relatedLoaded = true
    }
    LaunchedEffect(browsingSeason?.id, seasonRetry) {
        val target = browsingSeason ?: return@LaunchedEffect
        seasonLoading = true
        seasonError = null
        seasonEpisodes = emptyList()
        try {
            seasonEpisodes = HongguoApi.items(BridgeRequest(action = "episodes", seriesID = target.id))
        } catch (_: Throwable) {
            seasonError = "本季选集加载失败"
        } finally {
            seasonLoading = false
        }
    }

    fun playVisibleEpisode(ep: Episode) {
        val chosenSeason = browsingSeason
        if (chosenSeason != null) {
            if (visibleEpisodes.isNotEmpty()) {
                onPlaySeason(PlayerSelection(series = chosenSeason.toSeries(), episodes = visibleEpisodes, initial = ep))
            }
        } else {
            onSelectEpisode(ep)
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    0f to palette.top,
                    0.31f to palette.middle,
                    0.75f to palette.surface,
                    1f to palette.surface,
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop),
        ) {
            // Top bar: Back | Share + More menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "返回播放",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            runCatching {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, series.title)
                                }
                                context.startActivity(Intent.createChooser(intent, "分享剧名"))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "分享剧名", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Box {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { menuExpanded = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isFav) "取消收藏" else "收藏") },
                            leadingIcon = { Icon(if (isFav) Icons.Rounded.StarBorder else Icons.Rounded.Star, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                library.toggleFavorite(series)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("剧评") },
                            leadingIcon = { Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                showReviews = true
                            },
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 96.dp + navBottom),
            ) {
                // Hero
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 17.dp, end = 17.dp, top = 12.dp, bottom = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(17.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        PosterImage(
                            url = series.coverURL,
                            ratio = 0.70f,
                            cornerRadius = 12.dp,
                            modifier = Modifier.width(103.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = series.title,
                                color = Color.White,
                                fontSize = 21.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val statusText = series.status.ifBlank {
                                if (selection.episodes.isNotEmpty()) "全${selection.episodes.size}集" else ""
                            }
                            if (statusText.isNotEmpty()) {
                                Text(statusText, color = subduedInk, fontSize = 14.sp)
                            }
                            val heroTags = (listOf(series.category) + series.tags.orEmpty())
                                .filter { it.isNotBlank() }
                                .distinct()
                                .take(4)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (series.score.isNotBlank()) {
                                    item { HeroBadge(series.score, icon = Icons.Rounded.Star, ink = secondaryInk) }
                                }
                                series.formattedFollowCount?.let { count ->
                                    item { HeroBadge("${count}追剧", icon = Icons.Rounded.Favorite, ink = secondaryInk) }
                                }
                                items(heroTags) { tag ->
                                    HeroBadge(tag, icon = null, ink = secondaryInk)
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 17.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.06f)),
                    )
                }

                // Anchor Tabs: 基本信息 / 选集 / 猜你喜欢
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 17.dp, end = 17.dp, top = 12.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        listOf("基本信息", "选集", "猜你喜欢").forEachIndexed { idx, label ->
                            val selected = activeTab == idx
                            Text(
                                text = label,
                                color = if (selected) Color.White else subduedInk,
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                modifier = Modifier
                                    .clickable {
                                        activeTab = idx
                                        scope.launch { listState.animateScrollToItem(idx + 1) }
                                    }
                                    .padding(vertical = 6.dp),
                            )
                        }
                    }
                    // Synopsis
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 17.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = series.abstract.ifBlank { "暂无简介" },
                            color = secondaryInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = if (synopsisExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (series.abstract.isNotBlank()) {
                            Text(
                                text = if (synopsisExpanded) "收起" else "展开",
                                color = Color(0xFFADC7E2),
                                fontSize = 13.5.sp,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .clickable { synopsisExpanded = !synopsisExpanded }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                }

                // Episodes Section
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val totalCount = maxOf(browsedSeries.episodeCount, visibleEpisodes.size)
                        val completed = browsedSeries.releaseStatus == 4 || browsedSeries.status.contains("已完结")
                        val desc = listOfNotNull(
                            if (completed) "已完结" else null,
                            if (totalCount > 0) "共${totalCount}集" else browsedSeries.status.takeIf { it.isNotBlank() },
                        ).joinToString(" ")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 17.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("选集", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            if (desc.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(desc, color = subduedInk, fontSize = 12.sp)
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = subduedInk,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        if (seasons.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 17.dp),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                items(seasons.indices.toList(), key = { seasons[it].id }) { idx ->
                                    val season = seasons[idx]
                                    val isOrig = season.id == selection.series.id ||
                                        (season.current && seasons.none { it.id == selection.series.id })
                                    val isSelected = browsingSeason?.id == season.id || (browsingSeason == null && isOrig)
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) palette.accent else Color.Transparent)
                                            .clickable {
                                                browsingSeason = if (isOrig) null else season
                                            }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = season.displayLabel(idx),
                                            color = if (isSelected) Color.White else subduedInk,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }

                        when {
                            browsingSeason != null && seasonLoading -> {
                                Row(
                                    modifier = Modifier.padding(horizontal = 17.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    Text("正在加载本季选集", color = secondaryInk, fontSize = 13.5.sp)
                                }
                            }
                            browsingSeason != null && seasonError != null -> {
                                Row(
                                    modifier = Modifier.padding(horizontal = 17.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(seasonError ?: "加载失败", color = secondaryInk, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                    Text(
                                        text = "重试",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable { seasonRetry += 1 },
                                    )
                                }
                            }
                            visibleEpisodes.isNotEmpty() -> {
                                val epRowState = rememberLazyListState()
                                LaunchedEffect(playingEpId, visibleEpisodes.size) {
                                    val idx = visibleEpisodes.indexOfFirst { it.id == playingEpId }
                                    if (idx >= 5) epRowState.scrollToItem((idx - 2).coerceAtLeast(0))
                                }
                                LazyRow(
                                    state = epRowState,
                                    contentPadding = PaddingValues(horizontal = 17.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(visibleEpisodes, key = { it.id }) { ep ->
                                        val isCur = playingEpId == ep.id
                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isCur) palette.accent else Color.White.copy(alpha = 0.085f))
                                                .clickable { playVisibleEpisode(ep) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = if (ep.index > 0) "${ep.index}" else ep.title,
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                            )
                                            if (isCur) {
                                                EpisodeEqualizerIcon(
                                                    tint = Color.White,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(5.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Related 2-column grid (猜你喜欢)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 15.dp, end = 15.dp, top = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text("猜你喜欢", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        when {
                            related.isEmpty() && !relatedLoaded -> {
                                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                }
                            }
                            related.isEmpty() -> {
                                Text("暂无相关剧集", color = subduedInk, fontSize = 14.sp)
                            }
                            else -> {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    related.chunked(2).forEach { pair ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            pair.forEach { suggestion ->
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable { onOpenSeries(suggestion) },
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    PosterImage(
                                                        url = suggestion.coverURL,
                                                        ratio = 0.84f,
                                                        cornerRadius = 8.dp,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    Text(
                                                        text = suggestion.title,
                                                        color = Color.White,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky bottom action bar (White 收藏 + Translucent 继续观看)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, palette.surface.copy(alpha = 0.92f), palette.surface)
                    )
                )
                .padding(start = 17.dp, end = 17.dp, top = 16.dp, bottom = 14.dp + navBottom),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White)
                    .clickable { library.toggleFavorite(series) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = null,
                    tint = palette.surface,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isFav) "已收藏" else "收藏",
                    color = palette.surface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val canStart = browsingSeason == null || visibleEpisodes.isNotEmpty()
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(alpha = if (canStart) 0.16f else 0.08f))
                    .clickable(enabled = canStart) {
                        if (browsingSeason == null) {
                            onSelectEpisode(currentEpisode)
                        } else {
                            visibleEpisodes.firstOrNull()?.let { playVisibleEpisode(it) }
                        }
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (browsingSeason == null) "继续观看" else "开始观看",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (showReviews) {
            SeriesCommentsOverlay(
                seriesId = series.id,
                title = "剧评",
                onClose = { showReviews = false },
            )
        }
    }
}

@Composable
private fun HeroBadge(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    ink: Color,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White.copy(alpha = 0.085f))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(11.dp))
        }
        Text(label, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
