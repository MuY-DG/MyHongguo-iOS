package dev.margbug.myhongguo.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessAlarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.Danmaku
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Season
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.EpisodeEqualizerIcon
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.components.formatClock
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlin.math.roundToInt

private enum class EpisodeDrawerTab(val label: String) {
    INTRO("简介"),
    EPISODES("选集"),
    SEASONS("系列剧"),
}

/**
 * Refined iOS-style Episode Drawer (matches iOS PlayerEpisodePanel):
 * - Portrait: crisp light sheet with drag pill, series hero (poster + title + chevron + Mint 收藏 pill),
 *   简介 / 选集 / 系列剧 tabs, 30-episode compact range row, 6-column square episode cells with 3-bar equalizer.
 * - Landscape: sleek dark right rail (300dp wide) with 4-column square cells.
 */
@Composable
internal fun PlayerEpisodeDrawer(
    selection: PlayerSelection,
    currentEpisode: Episode,
    seasons: List<Season>,
    library: WatchLibrary,
    landscape: Boolean,
    onChooseEpisode: (Episode) -> Unit,
    onOpenDetails: () -> Unit,
    onOpenSeries: (Series) -> Unit,
    onClose: () -> Unit,
) {
    val groupSize = 30
    val episodes = selection.episodes
    val groupCount = ((episodes.size + groupSize - 1) / groupSize).coerceAtLeast(1)
    val initialGroup = remember(currentEpisode.id, episodes.size) {
        val idx = episodes.indexOfFirst { it.id == currentEpisode.id }.coerceAtLeast(0)
        (idx / groupSize).coerceIn(0, groupCount - 1)
    }
    var selectedGroup by remember(initialGroup) { mutableIntStateOf(initialGroup) }
    var activeTab by remember { mutableStateOf(EpisodeDrawerTab.EPISODES) }

    val ink = if (landscape) Color.White else Color(0xFF1A1A1D)
    val subdued = if (landscape) Color(0xFFADAFB8) else Color(0xFF6B6E78)
    val tileSurface = if (landscape) Color(0xFF26282E) else Color(0xFFF4F4F6)
    val activeTint = if (landscape) MuYbabyColors.MintLight else MuYbabyColors.MintInk
    val activeBg = if (landscape) MuYbabyColors.MintLight.copy(alpha = 0.14f) else MuYbabyColors.MintLight.copy(alpha = 0.25f)
    val savedEntry = library.entry(selection.series.id)
    val watchedPositions = savedEntry?.positions ?: emptyMap()
    val isFav = library.isFavorite(selection.series.id)
    val currentSeason = seasons.firstOrNull { it.id == selection.series.id || it.current }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (landscape) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text(
                    text = "选集",
                    color = Color.White,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        } else {
            // Top drag handle pill (clickable to dismiss)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    )
                    .padding(top = 2.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFDFDFE4)),
                )
            }

            // Portrait Series Hero Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenDetails),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    PosterImage(
                        url = selection.series.coverURL,
                        ratio = 3f / 4f,
                        cornerRadius = 6.dp,
                        modifier = Modifier.width(46.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = selection.series.title,
                                color = ink,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = subdued,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        val total = maxOf(selection.series.episodeCount, episodes.size)
                        val statusLabel = selection.series.status.ifBlank { if (total > 0) "共${total}集" else "" }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            currentSeason?.label?.takeIf { it.isNotBlank() }?.let { lbl ->
                                Text(lbl, color = Color(0xFFA86626), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                            if (statusLabel.isNotBlank()) {
                                Text(statusLabel, color = subdued, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }

                // Mint 收藏 pill button (exact iOS PlayerEpisodePanel style)
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isFav) MuYbabyColors.MintLight.copy(alpha = 0.30f) else MuYbabyColors.MintLight)
                        .clickable { library.toggleFavorite(selection.series) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isFav) "已收藏" else "收藏",
                        color = Color(0xFF1A1A1D),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                // Accessible close button (also matches unit test contentDescription="关闭")
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = subdued, modifier = Modifier.size(18.dp))
                }
            }

            // 简介 / 选集 / 系列剧 tabs
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                EpisodeDrawerTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Text(
                        text = tab.label,
                        color = if (selected) ink else subdued,
                        fontSize = 15.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { activeTab = tab },
                            )
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }

        // Body
        if (landscape || activeTab == EpisodeDrawerTab.EPISODES) {
            if (!landscape && seasons.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(seasons, key = { _, s -> s.id }) { idx, s ->
                        val isCur = s.current || s.id == selection.series.id
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isCur) MuYbabyColors.MintLight.copy(alpha = 0.25f) else Color.Transparent)
                                .clickable { if (!isCur) onOpenSeries(s.toSeries()) }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = s.displayLabel(idx),
                                color = if (isCur) MuYbabyColors.MintInk else ink,
                                fontSize = 13.5.sp,
                                fontWeight = if (isCur) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            if (groupCount > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(if (landscape) 14.dp else 22.dp)) {
                    items((0 until groupCount).toList()) { batch ->
                        val startIdx = batch * groupSize
                        val endIdx = minOf(startIdx + groupSize, episodes.size) - 1
                        val firstNum = episodes.getOrNull(startIdx)?.index?.takeIf { it > 0 } ?: (startIdx + 1)
                        val lastNum = episodes.getOrNull(endIdx)?.index?.takeIf { it > 0 } ?: (endIdx + 1)
                        val active = batch == selectedGroup
                        Text(
                            text = "$firstNum–$lastNum",
                            color = if (active) ink else subdued,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clickable { selectedGroup = batch }
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }

            val slice = episodes.drop(selectedGroup * groupSize).take(groupSize)
            if (episodes.isEmpty()) {
                Text("暂无可播放的剧集", color = subdued, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            } else {
                val spacing = if (landscape) 10.dp else 8.dp
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (landscape) 4 else 6),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    contentPadding = PaddingValues(bottom = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(slice, key = { it.id }) { ep ->
                        val isCur = ep.id == currentEpisode.id
                        val watched = watchedPositions.containsKey(ep.id)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (isCur) activeBg else tileSurface)
                                .clickable { onChooseEpisode(ep) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (ep.index > 0) "${ep.index}" else ep.title,
                                color = when {
                                    isCur -> activeTint
                                    watched -> subdued
                                    else -> ink
                                },
                                fontSize = 14.sp,
                                fontWeight = if (isCur) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                            if (isCur) {
                                EpisodeEqualizerIcon(
                                    tint = activeTint,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else if (activeTab == EpisodeDrawerTab.INTRO) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = selection.series.abstract.ifBlank { "暂无剧情简介" },
                        color = if (selection.series.abstract.isBlank()) subdued else ink,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                    )
                }
                item {
                    Text(
                        text = "查看完整剧集详情 →",
                        color = MuYbabyColors.MintInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable(onClick = onOpenDetails)
                            .padding(vertical = 8.dp),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (seasons.isEmpty()) {
                    item { Text("暂无其他系列剧", color = subdued, fontSize = 14.sp) }
                } else {
                    itemsIndexed(seasons, key = { _, s -> s.id }) { idx, s ->
                        val isCur = s.current || s.id == selection.series.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCur) activeBg else tileSurface)
                                .clickable { if (!isCur) onOpenSeries(s.toSeries()) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PosterImage(url = s.coverURL, ratio = 3f / 4f, cornerRadius = 5.dp, modifier = Modifier.width(34.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = s.title.ifBlank { s.displayLabel(idx) },
                                    color = ink,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = listOfNotNull(
                                    s.label.takeIf { it.isNotBlank() },
                                    s.toSeries().status.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, color = subdued, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                            if (isCur) {
                                Text("当前", color = activeTint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Refined iOS-style Options Drawer (matches iOS playbackOptions):
 * - Portrait: clean grouped light cards with inline segmented speed & quality selectors!
 * - Landscape: frosted dark right rail with inline segmented speed & quality selectors!
 */
@Composable
internal fun PlayerOptionsDrawer(
    landscape: Boolean,
    effectiveSpeed: Float,
    quality: String,
    cleanMode: Boolean,
    settings: AppSettings,
    sleepMinutes: Int?,
    onSelectSpeed: (Float) -> Unit,
    onSelectQuality: (String) -> Unit,
    onToggleClean: () -> Unit,
    onOpenSleep: () -> Unit,
    onDanmakuEnabled: () -> Unit,
    onClose: () -> Unit,
) {
    var expandDanmakuSettings by remember { mutableStateOf(false) }

    val ink = if (landscape) Color.White else Color(0xFF141518)
    val subdued = if (landscape) Color.White.copy(alpha = 0.62f) else Color(0xFF70737C)
    val cardBg = if (landscape) Color.White.copy(alpha = 0.085f) else Color.White
    val pillTrackBg = if (landscape) Color.White.copy(alpha = 0.09f) else Color(0xFFF3F3F5)
    val dividerColor = if (landscape) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    val speedOptions = remember { listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 3f) }
    val qualityOptions = remember { listOf("auto", "480p", "720p", "1080p") }

    Column(modifier = Modifier.fillMaxSize()) {
        if (landscape) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text(
                    text = "更多",
                    color = Color.White,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    )
                    .padding(top = 2.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFDADAE0)),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 14.dp),
        ) {
            // Card 1: Speed, Quality, Clean Mode, Danmaku
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cardBg)
                        .padding(horizontal = 14.dp),
                ) {
                    // Inline segmented Speed row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OptionIconLabel("倍速", Icons.Rounded.Timer, ink, modifier = Modifier.width(72.dp))
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(pillTrackBg)
                                .padding(3.dp),
                        ) {
                            speedOptions.forEach { rate ->
                                val active = rate == effectiveSpeed
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color.White else Color.Transparent)
                                        .clickable { onSelectSpeed(rate) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${formatSpeed(rate)}x",
                                        color = if (active) Color.Black else subdued,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    // Inline segmented Quality row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OptionIconLabel("清晰度", Icons.Rounded.HighQuality, ink, modifier = Modifier.width(72.dp))
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(pillTrackBg)
                                .padding(3.dp),
                        ) {
                            qualityOptions.forEach { q ->
                                val active = q == quality
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color.White else Color.Transparent)
                                        .clickable { onSelectQuality(q) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (q == "auto") "智能" else q.uppercase(),
                                        color = if (active) Color.Black else subdued,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    OptionRowItem(
                        title = if (cleanMode) "退出清屏" else "清屏播放",
                        icon = Icons.Rounded.CropFree,
                        ink = ink,
                        subdued = subdued,
                        showArrow = false,
                        onClick = onToggleClean,
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    // Danmaku toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OptionIconLabel("弹幕", Icons.Rounded.Subtitles, ink, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.showDanmaku,
                            onCheckedChange = {
                                settings.updateShowDanmaku(it)
                                if (it) onDanmakuEnabled()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MuYbabyColors.Mint,
                            ),
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    OptionRowItem(
                        title = "弹幕设置",
                        icon = Icons.Rounded.Tune,
                        value = "${settings.danmakuLanes}行 · ${(settings.danmakuOpacity * 100).roundToInt()}%",
                        ink = ink,
                        subdued = subdued,
                        showArrow = true,
                        onClick = { expandDanmakuSettings = !expandDanmakuSettings },
                    )

                    if (expandDanmakuSettings) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("屏幕行数：${settings.danmakuLanes} 行", color = subdued, fontSize = 12.5.sp)
                            Slider(
                                value = settings.danmakuLanes.toFloat(),
                                onValueChange = { settings.updateDanmakuLanes(it.roundToInt()) },
                                valueRange = 1f..5f,
                                steps = 3,
                                colors = SliderDefaults.colors(thumbColor = MuYbabyColors.Mint, activeTrackColor = MuYbabyColors.Mint),
                            )
                            Text("透明度：${(settings.danmakuOpacity * 100).roundToInt()}%", color = subdued, fontSize = 12.5.sp)
                            Slider(
                                value = settings.danmakuOpacity,
                                onValueChange = { settings.updateDanmakuOpacity(it) },
                                valueRange = 0.3f..1f,
                                colors = SliderDefaults.colors(thumbColor = MuYbabyColors.Mint, activeTrackColor = MuYbabyColors.Mint),
                            )
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    // Font size inline pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OptionIconLabel("字体大小", Icons.Rounded.FormatSize, ink, modifier = Modifier.width(96.dp))
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(pillTrackBg)
                                .padding(3.dp),
                        ) {
                            listOf("小", "标准", "大").forEach { size ->
                                val active = settings.danmakuSize == size
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color.White else Color.Transparent)
                                        .clickable { settings.updateDanmakuSize(size) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = size,
                                        color = if (active) Color.Black else subdued,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Card 2: Sleep timer
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cardBg)
                        .padding(horizontal = 14.dp),
                ) {
                    OptionRowItem(
                        title = "定时关闭",
                        icon = Icons.Rounded.AccessAlarm,
                        value = sleepMinutes?.let { "$it 分钟" } ?: "关闭",
                        ink = ink,
                        subdued = subdued,
                        showArrow = true,
                        onClick = onOpenSleep,
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionIconLabel(
    title: String,
    icon: ImageVector,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Text(title, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun OptionRowItem(
    title: String,
    icon: ImageVector,
    ink: Color,
    subdued: Color,
    value: String? = null,
    showArrow: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OptionIconLabel(title, icon, ink, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, color = subdued, fontSize = 12.5.sp)
            Spacer(Modifier.width(4.dp))
        }
        if (showArrow) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = subdued, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun <T> PlayerChoiceSheet(
    title: String,
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.fillMaxWidth().height(38.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items) { (value, label) ->
                val active = value == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) MuYbabyColors.Warm.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f))
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        color = if (active) MuYbabyColors.Warm else Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    if (active) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MuYbabyColors.Warm, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerDanmakuListSheet(
    items: List<Danmaku>,
    total: Int,
    showDanmaku: Boolean,
    onToggleShow: (Boolean) -> Unit,
    onSeek: (Double) -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (total > 0) "弹幕（共 $total 条）" else "弹幕",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = showDanmaku,
                onCheckedChange = onToggleShow,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = MuYbabyColors.Mint),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("本集暂无弹幕", color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                items(items, key = { it.id }) { dm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { onSeek(dm.seconds) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(formatClock(dm.seconds), color = MuYbabyColors.Warm, fontSize = 12.sp)
                        Text(dm.text, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

internal fun formatSpeed(speed: Float): String {
    val rounded = speed.toInt()
    return if (speed == rounded.toFloat()) "$rounded" else "$speed"
}
