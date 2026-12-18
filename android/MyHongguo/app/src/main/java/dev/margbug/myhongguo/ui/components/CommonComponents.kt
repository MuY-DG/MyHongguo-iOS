package dev.margbug.myhongguo.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.PosterLoader
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import java.util.Locale

@Composable
fun PosterImage(
    url: String,
    modifier: Modifier = Modifier,
    ratio: Float = 3f / 4f,
    cornerRadius: Dp = 10.dp,
) {
    val key = remember(url) { PosterLoader.cacheKey(url) }
    val initialCached = remember(key) { PosterLoader.cached(url) }
    var bitmap by remember(key) { mutableStateOf<Bitmap?>(initialCached) }
    var animatedIn by remember(key) { mutableStateOf(initialCached != null) }

    LaunchedEffect(key) {
        if (url.isBlank()) {
            bitmap = null
            animatedIn = false
            return@LaunchedEffect
        }
        val resolved = PosterLoader.cached(url) ?: PosterLoader.load(url)
        bitmap = resolved
        if (resolved != null) animatedIn = true
    }

    val imageAlpha by animateFloatAsState(
        targetValue = if (animatedIn && bitmap != null) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "posterFade",
    )

    Box(
        modifier = modifier
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.065f)),
        contentAlignment = Alignment.Center,
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(imageAlpha),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * Refined 3-column poster card matching iOS TheaterSeriesCard:
 * - 3:4 poster (10dp corner) with top-right 待上线/漫剧 badge
 * - Bottom-left subtle dark gradient scrim + warm flame icon + score (or status fallback)
 * - Clean single-line SemiBold title + secondary category/status subtitle
 */
@Composable
fun TheaterSeriesCard(
    series: Series,
    onPlay: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    modifier: Modifier = Modifier,
    showComicBadge: Boolean = true,
) {
    val isUpcoming = series.isUpcoming
    val topBadge = when {
        isUpcoming -> "待上线"
        showComicBadge && series.resolvedContentType == Series.MOTION_COMIC_TYPE -> "漫剧"
        else -> null
    }
    val scoreText = series.score.trim()
    val coverFooter = scoreText.ifEmpty { series.status }
    val subtitleText = remember(series.category, series.status, series.score, series.tags) {
        val cat = series.category.trim()
        val st = series.status
        when {
            cat.isNotEmpty() && scoreText.isNotEmpty() && st.isNotEmpty() -> "$cat · $st"
            cat.isNotEmpty() -> cat
            else -> series.tags?.firstOrNull { it.trim().isNotEmpty() } ?: st
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    if (isUpcoming) onOpenDetail(series) else onPlay(series)
                },
        ) {
            PosterImage(
                url = series.coverURL,
                ratio = 3f / 4f,
                cornerRadius = 10.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (topBadge != null) {
                Text(
                    text = topBadge,
                    color = Color.White,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            if (isUpcoming) MuYbabyColors.UpcomingIndigo else Color.Black.copy(alpha = 0.58f)
                        )
                        .padding(horizontal = 5.5.dp, vertical = 2.dp),
                )
            }
            if (coverFooter.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                            )
                        )
                        .padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (scoreText.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = MuYbabyColors.FlameAmber,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                    Text(
                        text = coverFooter,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenDetail(series) },
            verticalArrangement = Arrangement.spacedBy(1.5.dp),
        ) {
            Text(
                text = series.title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitleText.isNotEmpty()) {
                Text(
                    text = subtitleText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun SeriesCard(
    series: Series,
    onPlay: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    modifier: Modifier = Modifier,
) {
    TheaterSeriesCard(
        series = series,
        onPlay = onPlay,
        onOpenDetail = onOpenDetail,
        modifier = modifier,
    )
}

@Composable
fun SeriesRowCard(
    series: Series,
    subtitle: String,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
            .clickable { onOpenDetail() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PosterImage(
            url = series.coverURL,
            cornerRadius = 9.dp,
            modifier = Modifier
                .width(56.dp)
                .clickable { onPlay() },
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = series.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Compact 30dp iOS-style filter chip (matching iOS theaterChip / rankBoardPill / mineFilterPill).
 */
@Composable
fun CompactChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 30.dp,
    horizontalPadding: Dp = 11.dp,
) {
    val dark = LocalIsDarkTheme.current
    val fill = when {
        selected && dark -> MuYbabyColors.ActiveChipFillDark
        selected -> MuYbabyColors.ActiveChipFillLight
        dark -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.048f)
    }
    val ink = when {
        selected && dark -> MuYbabyColors.ActiveChipInkDark
        selected -> MuYbabyColors.ActiveChipInkLight
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
    }
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = ink,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/**
 * Typography-first horizontal section tab bar with crisp Coral underline pill (matching iOS BrowseView).
 */
@Composable
fun SectionUnderlineTabs(
    tabs: List<String>,
    selectedTab: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        items(tabs, key = { it }) { name ->
            val selected = name == selectedTab
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .widthIn(min = 42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .semantics { this.selected = selected }
                    .clickable(role = Role.Tab) { onSelect(name) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text(
                    text = name,
                    fontSize = if (selected) 18.sp else 16.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (selected) MuYbabyColors.Coral else Color.Transparent),
                )
            }
        }
    }
}

@Composable
fun ChoicePillRow(
    items: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MuYbabyColors.Coral,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        items(items, key = { it.first }) { (id, label) ->
            CompactChip(
                label = label,
                selected = id == selectedId,
                onClick = { onSelect(id) },
            )
        }
    }
}

/**
 * Compact 3-bar equalizer indicator shown on the currently playing episode tile (matching iOS).
 */
@Composable
fun EpisodeEqualizerIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        Box(Modifier.width(1.6.dp).height(4.dp).clip(CircleShape).background(tint))
        Box(Modifier.width(1.6.dp).height(8.dp).clip(CircleShape).background(tint))
        Box(Modifier.width(1.6.dp).height(5.5.dp).clip(CircleShape).background(tint))
    }
}

@Composable
fun FailureBox(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (dark) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = message,
            color = if (dark) Color.White else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
            Text("重试", color = if (dark) Color.White else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun EmptyBox(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val dark = LocalIsDarkTheme.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 64.dp, bottom = 36.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = message,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.12f else 0.055f))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun LoadMoreButton(
    loading: Boolean,
    hasMore: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    endText: String = "已展示全部内容",
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            hasMore -> Text(
                text = "加载更多…",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
            else -> Text(
                text = endText,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        }
    }
}

fun formatClock(seconds: Double, showHours: Boolean = false): String {
    if (!seconds.isFinite() || seconds < 0.0) {
        return if (showHours) "00:00:00" else "0:00"
    }
    val whole = seconds.toLong()
    val h = whole / 3600
    val m = (whole / 60) % 60
    val s = whole % 60
    return if (showHours || h > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%d:%02d", m, s)
    }
}
