package dev.margbug.myhongguo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.HomeFeedStore
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.FailureBox
import dev.margbug.myhongguo.ui.player.PlayerScreen
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch

private val FEED_SCOPES = listOf("全部", "真人剧", "漫剧")

@Composable
fun HomeFeedScreen(
    active: Boolean,
    store: HomeFeedStore,
    library: WatchLibrary,
    settings: AppSettings,
    onOpenSearch: () -> Unit,
    onOpenFullStory: (PlayerSelection) -> Unit,
    onOpenSeries: (Series) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onSpeedHoldChange: (Boolean) -> Unit = {},
) {
    val scopeName = settings.homeFeedScope
    val uiScope = rememberCoroutineScope()
    val state = store.stateFor(scopeName)
    var fullscreen by remember { mutableStateOf(false) }
    var speedHolding by remember { mutableStateOf(false) }

    LaunchedEffect(scopeName, active, library.authRevision) {
        if (active) {
            store.ensureLoaded(scopeName, library, force = false)
        } else {
            if (speedHolding) {
                speedHolding = false
                onSpeedHoldChange(false)
            }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MuYbabyColors.PortraitBackdrop),
    ) {
        val sel = state.selection
        when {
            sel != null -> {
                PlayerScreen(
                    selection = sel,
                    library = library,
                    settings = settings,
                    isFeed = true,
                    isActive = active,
                    onOpenFullStory = onOpenFullStory,
                    onOpenSeries = onOpenSeries,
                    onFullscreenChange = {
                        fullscreen = it
                        onFullscreenChange(it)
                    },
                    onSpeedHoldChange = {
                        speedHolding = it
                        onSpeedHoldChange(it)
                    },
                    onFeedPrepare = { direction ->
                        store.prepare(scopeName, direction, library)
                    },
                    onFeedCommit = { next, direction ->
                        store.commitSelection(scopeName, next, direction, library)
                    },
                    neighboringSelection = { direction ->
                        store.neighbor(scopeName, direction)
                    },
                )
            }
            state.error != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FailureBox(
                        message = state.error ?: "加载失败",
                        onRetry = {
                            uiScope.launch { store.ensureLoaded(scopeName, library, force = true) }
                        },
                        dark = true,
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    Text(
                        text = "正在为你随机挑选${if (scopeName == "全部") "短剧" else scopeName}",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp,
                    )
                }
            }
        }

        // Top translucent scope tabs + search icon (hidden in fullscreen or 2x speed hold, matching iOS)
        if (!fullscreen && !speedHolding) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.44f), Color.Transparent)
                        )
                    )
                    .padding(top = statusTop + 4.dp, start = 16.dp, end = 11.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FEED_SCOPES.forEach { name ->
                            val selected = name == scopeName
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { settings.updateHomeFeedScope(name) },
                                    )
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = name,
                                    color = Color.White.copy(alpha = if (selected) 1f else 0.62f),
                                    fontSize = 17.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                                Box(
                                    modifier = Modifier
                                        .width(16.dp)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) Color.White else Color.Transparent),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSearch),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = Color.White,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                }

                // Non-blocking retry pill when swipe fails while a drama is visible
                val err = state.error
                if (active && sel != null && err != null) {
                    Row(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.80f))
                            .clickable {
                                uiScope.launch { store.ensureLoaded(scopeName, library, force = true) }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "$err · 重试",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
