package dev.margbug.myhongguo.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.DetailStore
import dev.margbug.myhongguo.data.SeriesDetailBundle
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Comment
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.Person
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Season
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.CompactChip
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.EpisodeEqualizerIcon
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.components.TheaterSeriesCard
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(
    seed: Series,
    detailStore: DetailStore,
    library: WatchLibrary,
    onBack: () -> Unit,
    onOpenPlayer: (PlayerSelection) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenSearch: (String) -> Unit = {},
    onPlaySeries: (Series) -> Unit = onOpenDetail,
) {
    val scope = rememberCoroutineScope()
    val dark = LocalIsDarkTheme.current
    var activeSeriesId by remember(seed.id) { mutableStateOf(seed.id) }
    val initialCached = remember(seed.id) { detailStore.getBundle(seed.id) }

    var detail by remember(seed.id) { mutableStateOf(initialCached?.series ?: seed) }
    var episodes by remember(seed.id) { mutableStateOf(initialCached?.episodes ?: emptyList()) }
    var seasons by remember(seed.id) { mutableStateOf(initialCached?.seasons ?: emptyList()) }
    var related by remember(seed.id) { mutableStateOf(initialCached?.related ?: emptyList()) }
    var loading by remember(seed.id) { mutableStateOf(initialCached == null) }
    var error by remember(seed.id) { mutableStateOf<String?>(null) }
    var reserveMsg by remember { mutableStateOf<String?>(null) }
    var epGroup by remember(activeSeriesId) { mutableIntStateOf(0) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var showingReviews by remember { mutableStateOf(false) }

    LaunchedEffect(activeSeriesId, reloadNonce) {
        val cached = if (reloadNonce == 0) detailStore.getBundle(activeSeriesId) else null
        if (cached != null) {
            detail = cached.series
            episodes = cached.episodes
            seasons = cached.seasons
            related = cached.related
            library.rememberSeasons(cached.seasons)
            loading = false
            error = null
            return@LaunchedEffect
        }

        loading = true
        error = null
        try {
            val sDef = async {
                runCatching { HongguoApi.call<Series>(BridgeRequest(action = "series", seriesID = activeSeriesId)) }.getOrNull()
            }
            val eDef = async {
                HongguoApi.items<Episode>(BridgeRequest(action = "episodes", seriesID = activeSeriesId))
            }
            val seaDef = async {
                runCatching { HongguoApi.items<Season>(BridgeRequest(action = "seasons", seriesID = activeSeriesId)) }.getOrDefault(emptyList())
            }
            val relDef = async {
                runCatching { HongguoApi.items<Series>(BridgeRequest(action = "related", seriesID = activeSeriesId)) }.getOrDefault(emptyList())
            }

            val resolvedEps = eDef.await()
            episodes = resolvedEps
            sDef.await()?.takeIf { it.id.isNotEmpty() }?.let { detail = it }
            loading = false
            if (resolvedEps.isEmpty() && !detail.isUpcoming) {
                error = if (library.hasWatched(detail.id)) "MuYbaby 暂未获取到这部剧的剧集列表" else "暂无可播放的剧集"
            }

            val resolvedSeasons = seaDef.await()
            val resolvedRelated = relDef.await()

            seasons = resolvedSeasons
            related = resolvedRelated
            library.rememberSeasons(resolvedSeasons)

            detailStore.putBundle(
                SeriesDetailBundle(
                    series = detail,
                    episodes = resolvedEps,
                    seasons = resolvedSeasons,
                    related = resolvedRelated,
                    reviews = emptyList(),
                )
            )
        } catch (e: Throwable) {
            error = e.message ?: "加载剧集详情失败"
        } finally {
            loading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val savedEntry = library.entry(detail.id)
    val savedEpId = savedEntry?.episodeID?.takeIf { it.isNotEmpty() }
    val resumeEp = episodes.firstOrNull { it.id == savedEpId } ?: episodes.firstOrNull()
    val isFav = library.isFavorite(detail.id)
    val isUpcoming = detail.isUpcoming && episodes.isEmpty() && !library.hasWatched(detail.id)
    val isReserved = library.isReserved(detail.id)
    val isReserving = detail.id in library.reservingIds
    val pageBg = if (dark) MuYbabyColors.DarkCanvas else MuYbabyColors.LightSurface

    Box(modifier = Modifier.fillMaxSize().background(pageBg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop),
        ) {
            // Crisp inline iOS navigation header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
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
                Text(
                    text = "剧集详情",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 8.dp,
                    bottom = 28.dp + navBottom,
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Rounded-22dp Overview Card (exact match to iOS DetailView.overview)
                item(span = { GridItemSpan(3) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.065f else 0.048f),
                                RoundedCornerShape(22.dp),
                            )
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            PosterImage(
                                url = detail.coverURL,
                                ratio = 3f / 4f,
                                cornerRadius = 13.dp,
                                modifier = Modifier
                                    .width(103.dp)
                                    .clickable(enabled = resumeEp != null) {
                                        resumeEp?.let { ep ->
                                            onOpenPlayer(PlayerSelection(series = detail, episodes = episodes, initial = ep))
                                        }
                                    },
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = detail.title,
                                    fontSize = 21.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (detail.score.isNotBlank()) {
                                    Text(
                                        text = detail.score,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MuYbabyColors.Coral,
                                    )
                                }
                                val metaParts = buildList {
                                    if (detail.status.isNotBlank()) add(detail.status)
                                    val labels = (listOf(detail.category) + detail.tags.orEmpty())
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                        .sorted()
                                    addAll(labels)
                                }
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        // Clickable Actor chips (navigate to Search matching iOS)
                        val actors = detail.actors.orEmpty().filter { it.isNotBlank() }
                        if (actors.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(actors, key = { it }) { actor ->
                                    Row(
                                        modifier = Modifier
                                            .height(32.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                            .clickable { onOpenSearch(actor) }
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = actor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        if (detail.abstract.isNotBlank()) {
                            Text(
                                text = detail.abstract,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // Primary Play/Reserve + Follow buttons (matching iOS DetailView)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isUpcoming && library.signedIn) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (isReserved || isReserving) MuYbabyColors.Coral.copy(alpha = 0.45f)
                                            else MuYbabyColors.Coral
                                        )
                                        .clickable(enabled = !isReserved && !isReserving) {
                                            scope.launch {
                                                reserveMsg = null
                                                runCatching { library.reserve(detail) }
                                                    .onSuccess { reserveMsg = "已提交云端预约" }
                                                    .onFailure { reserveMsg = it.message ?: "预约失败" }
                                            }
                                        },
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (isReserved) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = when {
                                            isReserved -> "已预约"
                                            isReserving -> "预约中…"
                                            else -> "预约上线"
                                        },
                                        color = Color.White,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else {
                                val canPlay = resumeEp != null
                                val playLabel = when {
                                    isUpcoming -> "暂未上线"
                                    savedEpId != null && resumeEp != null -> "续播第 ${resumeEp.index} 集"
                                    else -> "开始播放"
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (canPlay) MuYbabyColors.Coral else MuYbabyColors.Coral.copy(alpha = 0.42f)
                                        )
                                        .clickable(enabled = canPlay) {
                                            resumeEp?.let { ep ->
                                                onOpenPlayer(PlayerSelection(series = detail, episodes = episodes, initial = ep))
                                            }
                                        },
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = playLabel,
                                        color = Color.White,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            val favBase = if (isFav) "已追剧" else "追剧"
                            val favLabel = detail.formattedFollowCount?.let { "$favBase $it" } ?: favBase
                            Row(
                                modifier = Modifier
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                    .clickable { library.toggleFavorite(detail) }
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (isFav) MuYbabyColors.Coral else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = favLabel,
                                    color = if (isFav) MuYbabyColors.Coral else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        reserveMsg?.let { msg ->
                            Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Seasons switcher (系列)
                if (seasons.size > 1) {
                    item(span = { GridItemSpan(3) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "系列",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(seasons.indices.toList(), key = { seasons[it].id }) { idx ->
                                    val s = seasons[idx]
                                    CompactChip(
                                        label = s.displayLabel(idx),
                                        selected = s.id == activeSeriesId,
                                        onClick = {
                                            if (s.id != activeSeriesId) {
                                                activeSeriesId = s.id
                                                reloadNonce = 0
                                            }
                                        },
                                        height = 32.dp,
                                        horizontalPadding = 12.dp,
                                    )
                                }
                            }
                        }
                    }
                }

                // Episodes 6-column square grid
                item(span = { GridItemSpan(3) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (episodes.isNotEmpty()) "选集（共 ${episodes.size} 集）" else "选集",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        when {
                            loading -> Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = MuYbabyColors.Coral, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                            }
                            error != null -> FailureBox(
                                message = error ?: "加载失败",
                                onRetry = { reloadNonce += 1 },
                            )
                            episodes.isEmpty() -> EmptyBox(if (detail.isUpcoming) "暂未上线" else "暂无剧集")
                            else -> {
                                val groupSize = 30
                                val groups = ((episodes.size + groupSize - 1) / groupSize).coerceAtLeast(1)
                                if (groups > 1) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items((0 until groups).toList()) { g ->
                                            val start = g * groupSize + 1
                                            val end = minOf((g + 1) * groupSize, episodes.size)
                                            CompactChip(
                                                label = "$start–$end",
                                                selected = g == epGroup,
                                                onClick = { epGroup = g },
                                            )
                                        }
                                    }
                                }
                                val slice = episodes.drop(epGroup * groupSize).take(groupSize)
                                val watchedMap = savedEntry?.positions ?: emptyMap()
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    slice.chunked(6).forEach { row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            row.forEach { ep ->
                                                val isCur = ep.id == savedEpId
                                                val watched = watchedMap.containsKey(ep.id)
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (isCur) MuYbabyColors.Coral.copy(alpha = if (dark) 0.25f else 0.14f)
                                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.055f)
                                                        )
                                                        .then(
                                                            if (isCur) Modifier.border(
                                                                1.dp,
                                                                MuYbabyColors.Coral.copy(alpha = 0.45f),
                                                                RoundedCornerShape(10.dp),
                                                            ) else Modifier
                                                        )
                                                        .clickable {
                                                            onOpenPlayer(
                                                                PlayerSelection(series = detail, episodes = episodes, initial = ep)
                                                            )
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = if (ep.index > 0) "${ep.index}" else ep.title,
                                                        color = when {
                                                            isCur -> if (dark) MuYbabyColors.Warm else MuYbabyColors.Coral
                                                            watched -> MaterialTheme.colorScheme.onSurfaceVariant
                                                            else -> MaterialTheme.colorScheme.onSurface
                                                        },
                                                        fontSize = 14.sp,
                                                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                    )
                                                    if (isCur) {
                                                        EpisodeEqualizerIcon(
                                                            tint = if (dark) MuYbabyColors.Warm else MuYbabyColors.Coral,
                                                            modifier = Modifier
                                                                .align(Alignment.TopEnd)
                                                                .padding(5.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Full-width "剧评" trigger row (matching iOS DetailView)
                item(span = { GridItemSpan(3) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .clickable { showingReviews = true }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "剧评",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Related Series 3-column grid
                if (related.isNotEmpty()) {
                    item(span = { GridItemSpan(3) }) {
                        Text(
                            text = "相关推荐",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    items(related, key = { it.id }) { rec ->
                        TheaterSeriesCard(
                            series = rec,
                            onPlay = onPlaySeries,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
            }
        }

        // Reviews / Comments bottom sheet overlay (matching iOS CommentsSheet)
        if (showingReviews) {
            SeriesCommentsOverlay(
                seriesId = detail.id,
                title = "剧评",
                onClose = { showingReviews = false },
            )
        }
    }
}

@Composable
fun SeriesCommentsOverlay(
    seriesId: String,
    title: String,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val dark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    val comments = remember { mutableStateListOf<Comment>() }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val expandedReplies = remember { mutableStateMapOf<String, List<Comment>>() }
    val loadingReplies = remember { mutableStateMapOf<String, Boolean>() }

    suspend fun loadPage(reset: Boolean) {
        if (!reset && (!hasMore || cursor.isEmpty())) return
        loading = true
        error = null
        val cur = if (reset) "" else cursor
        try {
            val page = HongguoApi.call<CursorPageDTO<Comment>>(
                BridgeRequest(action = "reviews", seriesID = seriesId, cursor = cur)
            )
            if (reset) comments.clear()
            val seen = comments.map { it.id }.toHashSet()
            comments.addAll(page.items.orEmpty().filter { it.id.isNotEmpty() && seen.add(it.id) })
            cursor = page.cursor
            hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
        } catch (e: Throwable) {
            error = e.message ?: "加载剧评失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(seriesId) { loadPage(reset = true) }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .background(
                    if (dark) MuYbabyColors.DarkPage else Color.White,
                    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                )
                .clickable(enabled = false) {}
                .padding(bottom = navBottom),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.Center),
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(26.dp)
                        .clickable(onClick = onClose)
                        .padding(2.dp),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            when {
                loading && comments.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MuYbabyColors.Coral, strokeWidth = 2.5.dp)
                    }
                }
                error != null && comments.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        FailureBox(message = error ?: "加载失败", onRetry = { scope.launch { loadPage(reset = true) } })
                    }
                }
                comments.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        EmptyBox("暂无剧评")
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(comments, key = { it.id }) { comment ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = comment.author.ifBlank { "观众" },
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (comment.score.isNotBlank()) {
                                        Text(
                                            text = "${comment.score} 分",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MuYbabyColors.Coral,
                                        )
                                    }
                                }
                                Text(
                                    text = comment.text,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                )
                                if (comment.replyCount > 0) {
                                    val replies = expandedReplies[comment.id]
                                    if (replies == null) {
                                        val isBusy = loadingReplies[comment.id] == true
                                        Text(
                                            text = if (isBusy) "加载回复中…" else "查看 ${comment.replyCount} 条回复",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MuYbabyColors.Coral,
                                            modifier = Modifier
                                                .clickable(enabled = !isBusy) {
                                                    loadingReplies[comment.id] = true
                                                    scope.launch {
                                                        runCatching {
                                                            HongguoApi.call<CursorPageDTO<Comment>>(
                                                                BridgeRequest(
                                                                    action = "replies",
                                                                    seriesID = seriesId,
                                                                    commentID = comment.id,
                                                                )
                                                            ).items.orEmpty()
                                                        }.onSuccess { expandedReplies[comment.id] = it }
                                                        loadingReplies[comment.id] = false
                                                    }
                                                }
                                                .padding(top = 2.dp),
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            replies.forEach { rep ->
                                                val prefix = if (rep.replyTo.isNotBlank()) "${rep.author} 回复 ${rep.replyTo}：" else "${rep.author}："
                                                Text(
                                                    text = prefix + rep.text,
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 17.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            LaunchedEffect(hasMore, loading, comments.size) {
                                if (hasMore && !loading) loadPage(reset = false)
                            }
                            LoadMoreButton(
                                loading = loading,
                                hasMore = hasMore,
                                onClick = { scope.launch { loadPage(reset = false) } },
                                endText = "没有更多了",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PersonScreen(
    userId: String,
    initialName: String,
    onBack: () -> Unit,
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dark = LocalIsDarkTheme.current
    var person by remember { mutableStateOf<Person?>(null) }
    val works = remember { mutableStateListOf<Series>() }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }

    suspend fun loadWorks(reset: Boolean) {
        if (!reset && (!hasMore || cursor.isEmpty())) return
        loading = true
        val cur = if (reset) "" else cursor
        runCatching {
            HongguoApi.call<CursorPageDTO<Series>>(
                BridgeRequest(action = "works", userID = userId, cursor = cur)
            )
        }.onSuccess { page ->
            if (reset) works.clear()
            val seen = works.map { it.id }.toHashSet()
            works.addAll(page.items.orEmpty().filter { it.id.isNotEmpty() && seen.add(it.id) })
            cursor = page.cursor
            hasMore = page.hasMore && page.cursor.isNotEmpty() && page.cursor != cur
        }
        loading = false
    }

    LaunchedEffect(userId) {
        runCatching {
            HongguoApi.call<Person>(BridgeRequest(action = "person", userID = userId))
        }.onSuccess { person = it }
        loadWorks(reset = true)
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pageBg = if (dark) MuYbabyColors.DarkCanvas else MuYbabyColors.LightSurface

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .padding(top = statusTop),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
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
            Text(
                text = "演员",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 28.dp + navBottom),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(3) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val avatar = person?.avatarURL.orEmpty()
                        if (avatar.isNotBlank()) {
                            PosterImage(url = avatar, ratio = 1f, cornerRadius = 38.dp, modifier = Modifier.size(76.dp))
                        }
                        Text(
                            text = person?.name?.ifBlank { initialName } ?: initialName,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    val intro = person?.intro.orEmpty()
                    if (intro.isNotBlank()) {
                        Text(
                            text = intro,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "作品",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            items(works, key = { it.id }) { s ->
                TheaterSeriesCard(
                    series = s,
                    onPlay = onPlaySeries,
                    onOpenDetail = onOpenDetail,
                )
            }
            item(span = { GridItemSpan(3) }) {
                LaunchedEffect(hasMore, loading, works.size) {
                    if (hasMore && !loading) loadWorks(reset = false)
                }
                LoadMoreButton(
                    loading = loading,
                    hasMore = hasMore,
                    onClick = { scope.launch { loadWorks(reset = false) } },
                    endText = "没有更多了",
                )
            }
        }
    }
}
