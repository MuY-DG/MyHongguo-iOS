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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import dev.margbug.myhongguo.ui.components.ChoicePillRow
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.components.LoadMoreButton
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.components.SeriesCard
import dev.margbug.myhongguo.ui.components.SeriesRowCard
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
) {
    val scope = rememberCoroutineScope()
    var activeSeriesId by remember(seed.id) { mutableStateOf(seed.id) }
    val initialCached = remember(seed.id) { detailStore.getBundle(seed.id) }

    var detail by remember(seed.id) { mutableStateOf(initialCached?.series ?: seed) }
    var episodes by remember(seed.id) { mutableStateOf(initialCached?.episodes ?: emptyList()) }
    var seasons by remember(seed.id) { mutableStateOf(initialCached?.seasons ?: emptyList()) }
    var related by remember(seed.id) { mutableStateOf(initialCached?.related ?: emptyList()) }
    var reviews by remember(seed.id) { mutableStateOf(initialCached?.reviews ?: emptyList()) }
    var loading by remember(seed.id) { mutableStateOf(initialCached == null) }
    var error by remember(seed.id) { mutableStateOf<String?>(null) }
    var reserveMsg by remember { mutableStateOf<String?>(null) }
    var epGroup by remember(activeSeriesId) { mutableIntStateOf(0) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeSeriesId, reloadNonce) {
        val cached = if (reloadNonce == 0) detailStore.getBundle(activeSeriesId) else null
        if (cached != null) {
            detail = cached.series
            episodes = cached.episodes
            seasons = cached.seasons
            related = cached.related
            reviews = cached.reviews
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
            val revDef = async {
                runCatching {
                    HongguoApi.call<CursorPageDTO<Comment>>(BridgeRequest(action = "reviews", seriesID = activeSeriesId)).items.orEmpty()
                }.getOrDefault(emptyList())
            }

            val resolvedSeries = sDef.await()?.takeIf { it.id.isNotEmpty() } ?: detail
            val resolvedEps = eDef.await()
            val resolvedSeasons = seaDef.await()
            val resolvedRelated = relDef.await()
            val resolvedReviews = revDef.await()

            detail = resolvedSeries
            episodes = resolvedEps
            seasons = resolvedSeasons
            related = resolvedRelated
            reviews = resolvedReviews

            detailStore.putBundle(
                SeriesDetailBundle(
                    series = resolvedSeries,
                    episodes = resolvedEps,
                    seasons = resolvedSeasons,
                    related = resolvedRelated,
                    reviews = resolvedReviews,
                )
            )
            if (resolvedEps.isEmpty() && !resolvedSeries.isUpcoming) {
                error = if (library.hasWatched(resolvedSeries.id)) "MuYbaby 暂未获取到这部剧的剧集列表" else "暂无可播放的剧集"
            }
        } catch (e: Throwable) {
            error = e.message ?: "加载剧集详情失败"
        } finally {
            loading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val savedEpId = library.entry(detail.id)?.episodeID
    val resumeEp = episodes.firstOrNull { it.id == savedEpId } ?: episodes.firstOrNull()
    val isFav = library.isFavorite(detail.id)
    val isReserved = library.isReserved(detail.id)
    val accent = if (detail.resolvedContentType == Series.MOTION_COMIC_TYPE) MuYbabyColors.Violet else MuYbabyColors.Coral

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        // Gradient Hero Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(accent.copy(alpha = 0.25f), MaterialTheme.colorScheme.background)
                        )
                    )
                    .padding(top = statusTop + 6.dp, start = 14.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onBack)
                        .padding(8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PosterImage(
                        url = detail.coverURL,
                        cornerRadius = 14.dp,
                        modifier = Modifier.width(114.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = detail.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        )
                        val meta = listOfNotNull(
                            detail.score.takeIf { it.isNotBlank() },
                            detail.category.takeIf { it.isNotBlank() },
                            detail.status.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                fontSize = 13.sp,
                                color = accent,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (!detail.tags.isNullOrEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(detail.tags.orEmpty().distinct().take(6)) { tag ->
                                    Text(
                                        text = tag,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                        if (!detail.actors.isNullOrEmpty()) {
                            Text(
                                text = "主演：${detail.actors.orEmpty().joinToString(" / ")}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (detail.isUpcoming) {
                        Button(
                            onClick = {
                                scope.launch {
                                    runCatching { library.reserve(detail) }
                                        .onSuccess { reserveMsg = "已预约上线提醒" }
                                        .onFailure { reserveMsg = it.message ?: "预约失败" }
                                }
                            },
                            enabled = !isReserved,
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (isReserved) "已预约" else "预约上线")
                        }
                    } else {
                        Button(
                            onClick = {
                                resumeEp?.let { ep ->
                                    onOpenPlayer(PlayerSelection(series = detail, episodes = episodes, initial = ep))
                                }
                            },
                            enabled = resumeEp != null,
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (savedEpId != null && resumeEp != null) "续播第 ${resumeEp.index} 集" else "开始播放")
                        }
                    }
                    OutlinedButton(onClick = { library.toggleFavorite(detail) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = null,
                            tint = if (isFav) MuYbabyColors.Mint else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isFav) "已收藏" else "收藏")
                    }
                }

                reserveMsg?.let { msg ->
                    Text(msg, fontSize = 12.sp, color = accent)
                }

                if (detail.abstract.isNotBlank()) {
                    Text(
                        text = detail.abstract,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Seasons switcher
        if (seasons.size > 1) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("分季", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    ChoicePillRow(
                        items = seasons.mapIndexed { idx, s -> s.id to s.displayLabel(idx) },
                        selectedId = activeSeriesId,
                        onSelect = {
                            if (it != activeSeriesId) {
                                activeSeriesId = it
                                reloadNonce = 0
                            }
                        },
                        tint = accent,
                    )
                }
            }
        }

        // Episodes Section
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (episodes.isNotEmpty()) "选集（共 ${episodes.size} 集）" else "选集",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                when {
                    loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accent)
                    }
                    error != null -> FailureBox(message = error ?: "加载失败", onRetry = {
                        reloadNonce += 1
                    })
                    episodes.isEmpty() -> EmptyBox(if (detail.isUpcoming) "暂未上线" else "暂无剧集")
                    else -> {
                        val groupSize = 50
                        val groups = ((episodes.size + groupSize - 1) / groupSize).coerceAtLeast(1)
                        if (groups > 1) {
                            ChoicePillRow(
                                items = (0 until groups).map { g ->
                                    val s = g * groupSize + 1
                                    val e = minOf((g + 1) * groupSize, episodes.size)
                                    g.toString() to "$s-$e"
                                },
                                selectedId = epGroup.toString(),
                                onSelect = { epGroup = it.toIntOrNull() ?: 0 },
                                tint = accent,
                            )
                        }
                        val slice = episodes.drop(epGroup * groupSize).take(groupSize)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            slice.chunked(5).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    row.forEach { ep ->
                                        val isSaved = ep.id == savedEpId
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isSaved) accent
                                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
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
                                                color = if (isSaved) Color.White else MaterialTheme.colorScheme.onSurface,
                                                fontSize = 14.sp,
                                                fontWeight = if (isSaved) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Related Series
        if (related.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "相关推荐",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(related, key = { it.id }) { rec ->
                            Box(Modifier.width(106.dp)) {
                                SeriesCard(
                                    series = rec,
                                    onPlay = { onOpenDetail(rec) },
                                    onOpenDetail = onOpenDetail,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Series Reviews
        if (reviews.isNotEmpty()) {
            item {
                Text(
                    text = "剧评",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(reviews.take(10), key = { it.id }) { review ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(review.author.ifBlank { "观众" }, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        if (review.score.isNotBlank()) {
                            Text("${review.score} 分", fontSize = 12.sp, color = MuYbabyColors.Coral)
                        }
                    }
                    Text(review.text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onBack)
                    .padding(8.dp),
            )
            Text(
                text = person?.name?.ifBlank { initialName } ?: initialName,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            person?.let { p ->
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        PosterImage(
                            url = p.avatarURL,
                            ratio = 1f,
                            cornerRadius = 32.dp,
                            modifier = Modifier.size(64.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.name.ifBlank { initialName }, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            if (p.intro.isNotBlank()) {
                                Text(p.intro, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            items(works, key = { it.id }) { s ->
                SeriesRowCard(
                    series = s,
                    subtitle = listOfNotNull(s.status.takeIf { it.isNotBlank() }, s.score.takeIf { it.isNotBlank() }).joinToString(" · "),
                    onPlay = { onPlaySeries(s) },
                    onOpenDetail = { onOpenDetail(s) },
                )
            }
            item {
                LoadMoreButton(loading = loading, hasMore = hasMore, onClick = {
                    scope.launch { loadWorks(reset = false) }
                })
            }
        }
    }
}
