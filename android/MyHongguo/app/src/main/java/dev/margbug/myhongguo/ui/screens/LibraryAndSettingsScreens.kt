package dev.margbug.myhongguo.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.CrashReporter
import dev.margbug.myhongguo.data.LocalWatchEntry
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.CompactChip
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class MineTab(val label: String) {
    HISTORY("历史"),
    FAVORITES("收藏"),
    RESERVATIONS("预约"),
}

private enum class HistoryFilter(val label: String) {
    ALL("全部"),
    FINISHED("已看完"),
    UNFINISHED("未看完"),
}

private enum class ContentFilter(val label: String) {
    ALL("全部"),
    LIVE("真人剧"),
    COMIC("漫剧"),
}

private enum class ReservationFilter(val label: String) {
    ALL("全部"),
    UPCOMING("待上线"),
    ONLINE("已上线"),
}

private enum class BatchEditTarget(val title: String) {
    HISTORY("全部历史"),
    FAVORITES("全部收藏"),
}

@Composable
fun LibraryScreen(
    library: WatchLibrary,
    settings: AppSettings,
    listState: LazyListState = remember { LazyListState() },
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val context = LocalContext.current
    val dark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(MineTab.HISTORY) }
    var historyFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var favFilter by remember { mutableStateOf(ContentFilter.ALL) }
    var resvFilter by remember { mutableStateOf(ReservationFilter.ALL) }
    var batchEditTarget by remember { mutableStateOf<BatchEditTarget?>(null) }
    var showingAccountSheet by remember { mutableStateOf(false) }
    var copiedId by remember { mutableStateOf(false) }
    var contextAction by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }

    val filteredHistory = when (historyFilter) {
        HistoryFilter.ALL -> library.recent
        HistoryFilter.FINISHED -> library.recent.filter { WatchLibrary.isEntryFinished(it) }
        HistoryFilter.UNFINISHED -> library.recent.filter { !WatchLibrary.isEntryFinished(it) }
    }
    val filteredFavorites = when (favFilter) {
        ContentFilter.ALL -> library.favorites
        ContentFilter.COMIC -> library.favorites.filter { it.series.resolvedContentType == Series.MOTION_COMIC_TYPE }
        ContentFilter.LIVE -> library.favorites.filter { it.series.resolvedContentType != Series.MOTION_COMIC_TYPE }
    }
    val filteredReservations = when (resvFilter) {
        ReservationFilter.ALL -> library.reservations
        ReservationFilter.UPCOMING -> library.reservations.filter { !it.online }
        ReservationFilter.ONLINE -> library.reservations.filter { it.online }
    }

    val canEdit = when (activeTab) {
        MineTab.HISTORY -> library.recent.isNotEmpty()
        MineTab.FAVORITES -> library.favorites.isNotEmpty()
        MineTab.RESERVATIONS -> false
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerSurface = if (dark) Color(0xFF0D0E10) else Color(0xFFF5F6F9)
    val sheetBg = if (dark) MuYbabyColors.DarkPage else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(sheetBg),
    ) {
        // Ambient dual-radial gradient header backdrop (exact match to iOS LibraryView)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 250.dp)
                .background(headerSurface),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = if (dark) {
                                listOf(Color(0x73245757), Color.Transparent)
                            } else {
                                listOf(Color(0x9EB8EBED), Color.Transparent)
                            },
                            center = Offset(900f, 80f),
                            radius = 650f,
                        )
                    )
                    .background(
                        Brush.radialGradient(
                            colors = if (dark) {
                                listOf(Color(0x5C573524), Color.Transparent)
                            } else {
                                listOf(Color(0x9EFFE0C7), Color.Transparent)
                            },
                            center = Offset(520f, 180f),
                            radius = 560f,
                        )
                    ),
            )
        }

        // Scrollable single-canvas profile + elevated rounded-22dp sheet (single LazyColumn matching iOS LibraryView)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            // Profile Hero section
            item(key = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = statusTop + 50.dp, start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (library.signedIn) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val avatar = library.account?.avatarURL.orEmpty()
                            Box(
                                modifier = Modifier
                                    .size(66.dp)
                                    .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.08f))
                                    .clip(CircleShape)
                                    .background(if (dark) Color(0xFF24262B) else Color.White)
                                    .border(
                                        2.dp,
                                        Color.White.copy(alpha = if (dark) 0.16f else 0.88f),
                                        CircleShape,
                                    )
                                    .clickable { showingAccountSheet = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (avatar.isNotBlank()) {
                                    PosterImage(
                                        url = avatar,
                                        ratio = 1f,
                                        cornerRadius = 33.dp,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MuYbabyColors.Coral,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = library.account?.displayName ?: "MuYbaby 账号",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { showingAccountSheet = true },
                                )
                                val num = library.account?.accountNumber
                                if (num != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("MuYbaby ID", num))
                                            copiedId = true
                                            scope.launch {
                                                delay(1600)
                                                copiedId = false
                                            }
                                        },
                                    ) {
                                        Text(
                                            text = "MuYbaby 号：$num",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Icon(
                                            imageVector = if (copiedId) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = "复制",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        if (copiedId) {
                                            Text("已复制", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "已开启云端追剧与进度同步",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                StatCounter(library.recent.size, "历史") { activeTab = MineTab.HISTORY }
                                StatCounter(library.favorites.size, "收藏") { activeTab = MineTab.FAVORITES }
                                StatCounter(library.reservations.size, "预约") { activeTab = MineTab.RESERVATIONS }
                            }
                            Spacer(Modifier.weight(1f))
                            Row(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.14f else 0.07f))
                                    .clickable(enabled = !library.cloudSyncing) {
                                        scope.launch { library.refreshCloud() }
                                    }
                                    .padding(horizontal = 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (library.cloudSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 1.8.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = if (library.cloudSyncing) "同步中…" else "云端同步",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "免费短剧 尽在 MuYbaby",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "欢迎来到 MuYbaby",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MuYbabyColors.AccentOrange)
                                    .clickable(onClick = onOpenLogin)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "立即登录",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // Elevated Rounded Sheet Header (Cloud error + 历史/收藏/预约 tabs + sub-filter bar + 编辑)
            item(key = "sheet_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        .background(sheetBg)
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val cloudErr = library.cloudError
                    if (cloudErr != null && library.signedIn) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MuYbabyColors.AccentOrange.copy(alpha = 0.12f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MuYbabyColors.AccentOrange,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = cloudErr,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "重试",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MuYbabyColors.AccentOrange,
                                modifier = Modifier.clickable { scope.launch { library.refreshCloud() } },
                            )
                        }
                    }

                    // 历史 / 收藏 / 预约 clean typography tabs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MineTab.entries.forEach { tab ->
                            key(tab) {
                                val selected = tab == activeTab
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .widthIn(min = 44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .semantics { this.selected = selected }
                                        .clickable(role = Role.Tab) { activeTab = tab }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = tab.label,
                                        fontSize = 17.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // Sub-filter strip + 编辑 button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when (activeTab) {
                                MineTab.HISTORY -> items(HistoryFilter.entries) { item ->
                                    CompactChip(
                                        label = item.label,
                                        selected = historyFilter == item,
                                        onClick = { historyFilter = item },
                                        horizontalPadding = 13.dp,
                                    )
                                }
                                MineTab.FAVORITES -> items(ContentFilter.entries) { item ->
                                    CompactChip(
                                        label = item.label,
                                        selected = favFilter == item,
                                        onClick = { favFilter = item },
                                        horizontalPadding = 13.dp,
                                    )
                                }
                                MineTab.RESERVATIONS -> items(ReservationFilter.entries) { item ->
                                    CompactChip(
                                        label = item.label,
                                        selected = resvFilter == item,
                                        onClick = { resvFilter = item },
                                        horizontalPadding = 13.dp,
                                    )
                                }
                            }
                        }

                        if (activeTab == MineTab.HISTORY || activeTab == MineTab.FAVORITES) {
                            Text(
                                text = "编辑",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (canEdit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = canEdit) {
                                        batchEditTarget = if (activeTab == MineTab.HISTORY) BatchEditTarget.HISTORY else BatchEditTarget.FAVORITES
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // 3-column Poster Grid Content (exact iOS LibraryView)
            when (activeTab) {
                MineTab.HISTORY -> {
                    if (filteredHistory.isEmpty()) {
                        item(key = "empty_history") {
                            Box(Modifier.fillMaxWidth().background(sheetBg)) {
                                EmptyBox(
                                    message = "暂无浏览历史",
                                    actionLabel = "找短剧",
                                    onAction = onOpenBrowse,
                                )
                            }
                        }
                    } else {
                        items(filteredHistory.chunked(3), key = { row -> "hrow:${row.first().series.id}" }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg)
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                row.forEach { entry ->
                                    MinePosterCard(
                                        series = entry.series,
                                        subtitle = WatchLibrary.progressText(entry),
                                        badge = if (entry.series.resolvedContentType == Series.MOTION_COMIC_TYPE) "漫剧" else null,
                                        playable = true,
                                        onPlay = { onPlaySeries(entry.series) },
                                        onOpenDetail = { onOpenDetail(entry.series) },
                                        onLongPress = {
                                            contextAction = Triple(entry.series.title, "移除记录") {
                                                library.removeHistory(entry.series)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                MineTab.FAVORITES -> {
                    if (filteredFavorites.isEmpty()) {
                        item(key = "empty_favorites") {
                            Box(Modifier.fillMaxWidth().background(sheetBg)) {
                                EmptyBox(
                                    message = "暂无收藏剧集",
                                    actionLabel = "找短剧",
                                    onAction = onOpenBrowse,
                                )
                            }
                        }
                    } else {
                        items(filteredFavorites.chunked(3), key = { row -> "frow:${row.first().series.id}" }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg)
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                row.forEach { entry ->
                                    MinePosterCard(
                                        series = entry.series,
                                        subtitle = WatchLibrary.progressText(entry),
                                        badge = if (entry.series.resolvedContentType == Series.MOTION_COMIC_TYPE) "漫剧" else null,
                                        playable = true,
                                        onPlay = { onPlaySeries(library.resumeTarget(entry.series)) },
                                        onOpenDetail = { onOpenDetail(entry.series) },
                                        onLongPress = {
                                            contextAction = Triple(entry.series.title, "取消收藏") {
                                                library.toggleFavorite(entry.series)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                MineTab.RESERVATIONS -> {
                    if (!library.signedIn && library.reservations.isEmpty()) {
                        item(key = "empty_resv_guest") {
                            Box(Modifier.fillMaxWidth().background(sheetBg)) {
                                EmptyBox(
                                    message = "登录后查看云端预约",
                                    actionLabel = "立即登录",
                                    onAction = onOpenLogin,
                                )
                            }
                        }
                    } else if (filteredReservations.isEmpty()) {
                        item(key = "empty_resv") {
                            Box(Modifier.fillMaxWidth().background(sheetBg)) {
                                EmptyBox(
                                    message = "暂无预约剧集",
                                    actionLabel = "找短剧",
                                    onAction = onOpenBrowse,
                                )
                            }
                        }
                    } else {
                        items(filteredReservations.chunked(3), key = { row -> "rrow:${row.first().series.id}" }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(sheetBg)
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                row.forEach { resv ->
                                    val canOpen = !resv.series.id.startsWith("reservation:")
                                    MinePosterCard(
                                        series = resv.series,
                                        subtitle = resv.releaseSummary,
                                        badge = if (resv.online) "已上线" else "待上线",
                                        playable = resv.playable && resv.online,
                                        onPlay = {
                                            if (resv.playable && resv.online) onPlaySeries(resv.series)
                                            else if (canOpen) onOpenDetail(resv.series)
                                        },
                                        onOpenDetail = { if (canOpen) onOpenDetail(resv.series) },
                                        onLongPress = {
                                            contextAction = Triple(resv.series.title, "移除预约") {
                                                scope.launch { library.deleteReservation(resv) }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

        // Top floating utility bar (Sun/Moon appearance toggle + Settings menu)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = statusTop + 4.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { settings.updateAppearance(if (dark) "light" else "dark") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (dark) "切换到浅色模式" else "切换到深色模式",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = "设置",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Fullscreen Batch Edit Overlay (matching iOS MineBatchEditView)
        batchEditTarget?.let { target ->
            MineBatchEditOverlay(
                target = target,
                library = library,
                onDismiss = { batchEditTarget = null },
            )
        }
    }

    // Account Detail Modal (matching iOS AccountDetailSheet)
    if (showingAccountSheet) {
        AccountDetailDialog(
            library = library,
            onDismiss = { showingAccountSheet = false },
        )
    }

    // Long-press quick remove confirmation
    contextAction?.let { (title, actionLabel, action) ->
        AlertDialog(
            onDismissRequest = { contextAction = null },
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = {
                    contextAction = null
                    action()
                }) { Text(actionLabel, color = MuYbabyColors.Coral) }
            },
            dismissButton = {
                TextButton(onClick = { contextAction = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinePosterCard(
    series: Series,
    subtitle: String,
    badge: String?,
    playable: Boolean,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (playable) onPlay() else onOpenDetail() },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            ),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PosterImage(
                url = series.coverURL,
                ratio = 3f / 4f,
                cornerRadius = 10.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    color = Color.White,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = series.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDetail),
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MineBatchEditOverlay(
    target: BatchEditTarget,
    library: WatchLibrary,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val dark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val entries = if (target == BatchEditTarget.HISTORY) library.recent else library.favorites
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val allSelected = entries.isNotEmpty() && selectedIds.size == entries.size
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val accentOrange = Color(0xFFF56B29)
    val bg = if (dark) Color(0xFF0F1012) else Color.White

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(top = statusTop),
    ) {
        // Top bar: 全选 | 全部历史 + 已选择 N 个 | 完成
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = if (allSelected) "取消全选" else "全选",
                fontSize = 15.5.sp,
                color = if (entries.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f) else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clickable(enabled = entries.isNotEmpty()) {
                        selectedIds = if (allSelected) emptySet() else entries.map { it.series.id }.toSet()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    .padding(vertical = 6.dp),
            )
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = target.title,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "已选择 ${selectedIds.size} 个",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "完成",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 6.dp),
            )
        }

        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (target == BatchEditTarget.HISTORY) "暂无浏览历史" else "暂无收藏剧集",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(entries, key = { it.series.id }) { entry ->
                    val isSelected = entry.series.id in selectedIds
                    EditPosterCard(
                        entry = entry,
                        selected = isSelected,
                        accent = accentOrange,
                        onToggle = {
                            selectedIds = if (isSelected) selectedIds - entry.series.id else selectedIds + entry.series.id
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    )
                }
            }
        }

        // Bottom delete bar
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (dark) MuYbabyColors.DarkPage else Color.White)
                .clickable(enabled = selectedIds.isNotEmpty()) {
                    val ids = selectedIds
                    selectedIds = emptySet()
                    if (target == BatchEditTarget.HISTORY) {
                        library.removeHistories(ids)
                    } else {
                        library.removeFavorites(ids)
                    }
                    if ((if (target == BatchEditTarget.HISTORY) library.recent else library.favorites).isEmpty()) {
                        onDismiss()
                    }
                }
                .padding(top = 14.dp, bottom = 14.dp + navBottom),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = if (selectedIds.isEmpty()) accentOrange.copy(alpha = 0.30f) else accentOrange
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "删除",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = tint,
            )
        }
    }
}

@Composable
private fun EditPosterCard(
    entry: LocalWatchEntry,
    selected: Boolean,
    accent: Color,
    onToggle: () -> Unit,
) {
    val subtitle = WatchLibrary.progressText(entry)
    val badge = if (entry.series.resolvedContentType == Series.MOTION_COMIC_TYPE) "漫剧" else null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PosterImage(
                url = entry.series.coverURL,
                ratio = 3f / 4f,
                cornerRadius = 10.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (badge != null) {
                Text(
                    text = badge,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) accent else Color.Black.copy(alpha = 0.38f))
                    .border(1.2.dp, Color.White.copy(alpha = if (selected) 0f else 0.85f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Text(
            text = entry.series.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AccountDetailDialog(
    library: WatchLibrary,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    var logoutErr by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val avatar = library.account?.avatarURL.orEmpty()
                if (avatar.isNotBlank()) {
                    PosterImage(url = avatar, ratio = 1f, cornerRadius = 24.dp, modifier = Modifier.size(48.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = MuYbabyColors.Coral,
                        modifier = Modifier.size(46.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = library.account?.displayName ?: "MuYbaby 账号",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = library.cloudSummary,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (library.reportCooldownSec > 0) {
                    Text(
                        text = "进度上报冷却中（约 ${library.reportCooldownSec} 秒后恢复）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                (logoutErr ?: library.cloudError)?.let { err ->
                    Text(err, fontSize = 12.5.sp, color = MuYbabyColors.AccentOrange)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .clickable(enabled = !library.cloudSyncing) {
                            scope.launch { library.refreshCloud() }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("刷新云端数据", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    if (library.cloudSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirmLogout = true }) {
                Text("退出登录", color = MuYbabyColors.Coral)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出 MuYbaby 账号") },
            text = { Text("本地观看记录与追剧会保留，仅断开云端同步。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    scope.launch {
                        val err = library.logout()
                        if (err != null) {
                            logoutErr = err
                        } else {
                            onDismiss()
                        }
                    }
                }) { Text("退出登录", color = MuYbabyColors.Coral) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun StatCounter(count: Int, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.Start,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
    ) {
        Text(
            text = "$count",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SettingsScreen(
    library: WatchLibrary,
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val context = LocalContext.current
    val dark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var accountMsg by remember { mutableStateOf<String?>(null) }
    var resetMsg by remember { mutableStateOf<String?>(null) }
    var crashLog by remember { mutableStateOf(CrashReporter.readLatestCrash(context)) }
    var crashCopied by remember { mutableStateOf(false) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val groupBg = if (dark) MuYbabyColors.DarkCanvas else MuYbabyColors.LightGroupBg

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(groupBg)
            .padding(top = statusTop),
    ) {
        // Clean iOS inline navigation bar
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
                text = "设置",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + navBottom),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Account Section
            item {
                InsetSettingsGroup(
                    title = "MuYbaby 账号",
                    footer = "支持手机号短信网页登录与扫码登录，同步云端追剧、观看进度与预约。",
                ) {
                    if (library.signedIn) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val avatar = library.account?.avatarURL.orEmpty()
                            if (avatar.isNotBlank()) {
                                PosterImage(url = avatar, ratio = 1f, cornerRadius = 20.dp, modifier = Modifier.size(40.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = MuYbabyColors.Coral,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = library.account?.displayName ?: "MuYbaby 账号",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = library.cloudSummary,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        InsetDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !library.cloudSyncing) {
                                    scope.launch { library.refreshCloud() }
                                }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("刷新云端数据", fontSize = 15.sp, modifier = Modifier.weight(1f))
                            if (library.cloudSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            }
                        }
                        InsetDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { confirmLogout = true }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("退出 MuYbaby 账号", fontSize = 15.sp, color = MuYbabyColors.Coral)
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenLogin)
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = MuYbabyColors.Coral,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "登录 MuYbaby 账号",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MuYbabyColors.Coral,
                            )
                        }
                    }
                    (accountMsg ?: library.cloudError)?.let { msg ->
                        InsetDivider()
                        Text(
                            text = msg,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // Display Section
            item {
                InsetSettingsGroup(title = "显示") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("外观", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        SegmentedSelector(
                            options = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色"),
                            selectedId = settings.appearance,
                            onSelect = { settings.updateAppearance(it) },
                        )
                    }
                }
            }

            // Playback Section
            item {
                InsetSettingsGroup(
                    title = "播放",
                    footer = "多季短剧播完本季最后一集时，自动连播下一季第 1 集（刷剧时不切换）。",
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("默认画质", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        SegmentedSelector(
                            options = listOf("auto" to "智能", "1080p" to "1080p", "720p" to "720p", "480p" to "480p"),
                            selectedId = settings.quality,
                            onSelect = { settings.updateQuality(it) },
                        )
                    }
                    InsetDivider()
                    ToggleSettingRow("自动连播", settings.autoplay) { settings.updateAutoplay(it) }
                    InsetDivider()
                    ToggleSettingRow("自动连播下一季", settings.autoplayNextSeason, enabled = settings.autoplay) {
                        settings.updateAutoplayNextSeason(it)
                    }
                    InsetDivider()
                    ToggleSettingRow("显示弹幕", settings.showDanmaku) { settings.updateShowDanmaku(it) }
                }
            }

            // MuYbaby Section
            item {
                InsetSettingsGroup(title = "MuYbaby") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { confirmReset = true }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("重置匿名设备", fontSize = 15.sp, color = MuYbabyColors.Coral)
                    }
                    resetMsg?.let { msg ->
                        InsetDivider()
                        Text(
                            text = msg,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // Optional crash diagnostics
            crashLog?.let { logText ->
                item {
                    InsetSettingsGroup(
                        title = "诊断日志",
                        footer = "检测到上次异常退出记录，可复制用于定位问题。",
                    ) {
                        Text(
                            text = logText.lines().take(8).joinToString("\n"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                        InsetDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TextButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("MuYbaby Crash Log", logText))
                                crashCopied = true
                            }) {
                                Text(if (crashCopied) "已复制" else "复制日志", color = MuYbabyColors.Coral)
                            }
                            TextButton(onClick = {
                                CrashReporter.clear(context)
                                crashLog = null
                            }) {
                                Text("清除", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出 MuYbaby 账号") },
            text = { Text("本地观看记录与追剧会保留，仅断开云端同步。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    scope.launch {
                        val err = library.logout()
                        accountMsg = if (err != null) "退出失败：$err" else "已退出 MuYbaby 账号"
                    }
                }) { Text("退出登录", color = MuYbabyColors.Coral) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("取消") } },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("重置匿名设备") },
            text = { Text("确定重新生成匿名设备资料？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch {
                        runCatching { HongguoApi.call<Boolean>(BridgeRequest(action = "reset")) }
                            .onSuccess { resetMsg = "匿名设备已重置" }
                            .onFailure { resetMsg = it.message ?: "重置失败" }
                    }
                }) { Text("重置", color = MuYbabyColors.Coral) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun InsetSettingsGroup(
    title: String,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    val dark = LocalIsDarkTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (dark) Color(0xFF1A1B1F) else Color.White),
        ) {
            content()
        }
        if (footer != null) {
            Text(
                text = footer,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

@Composable
private fun InsetDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 14.dp),
    )
}

@Composable
private fun SegmentedSelector(
    options: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val dark = LocalIsDarkTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.055f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (id, label) ->
            val selected = id == selectedId
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (selected) (if (dark) Color(0xFF2E313A) else Color.White) else Color.Transparent
                    )
                    .clickable { onSelect(id) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MuYbabyColors.Coral,
            ),
        )
    }
}
