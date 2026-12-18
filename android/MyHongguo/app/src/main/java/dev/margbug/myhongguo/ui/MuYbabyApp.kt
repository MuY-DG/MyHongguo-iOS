package dev.margbug.myhongguo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.AppStores
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.player.PlayerScreen
import dev.margbug.myhongguo.ui.screens.BrowseScreen
import dev.margbug.myhongguo.ui.screens.DetailScreen
import dev.margbug.myhongguo.ui.screens.HomeFeedScreen
import dev.margbug.myhongguo.ui.screens.LibraryScreen
import dev.margbug.myhongguo.ui.screens.LoginScreen
import dev.margbug.myhongguo.ui.screens.PersonScreen
import dev.margbug.myhongguo.ui.screens.RankingsScreen
import dev.margbug.myhongguo.ui.screens.SearchScreen
import dev.margbug.myhongguo.ui.screens.SettingsScreen
import dev.margbug.myhongguo.ui.theme.LocalIsDarkTheme
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import dev.margbug.myhongguo.ui.theme.MuYbabyTheme
import dev.margbug.myhongguo.ui.theme.SystemBarStyleEffect
import kotlinx.coroutines.launch

internal val BOTTOM_BAR_HEIGHT = 50.dp

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("首页", Icons.Rounded.SmartDisplay, Icons.Outlined.SmartDisplay),
    BROWSE("剧场", Icons.Rounded.Explore, Icons.Outlined.Explore),
    RANK("榜单", Icons.AutoMirrored.Rounded.TrendingUp, Icons.AutoMirrored.Rounded.TrendingUp),
    MINE("我的", Icons.Rounded.Person, Icons.Outlined.Person),
}

private sealed interface NavRoute {
    data class Detail(val series: Series) : NavRoute
    data class Person(val id: String, val name: String) : NavRoute
    data class Search(val query: String = "") : NavRoute
    data object Settings : NavRoute
    data object Login : NavRoute
}

@Composable
fun MuYbabyApp(
    library: WatchLibrary,
    settings: AppSettings,
    stores: AppStores? = null,
) {
    val context = LocalContext.current
    val resolvedStores = remember(stores, context) { stores ?: AppStores(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(MainTab.HOME) }
    val backStack = remember { mutableStateListOf<NavRoute>() }
    var standalonePlayer by remember { mutableStateOf<PlayerSelection?>(null) }
    var pendingSeries by remember { mutableStateOf<Series?>(null) }
    var loadingSeries by remember { mutableStateOf<Series?>(null) }
    var playbackError by remember { mutableStateOf<Pair<Series, String>?>(null) }
    var homeFullscreen by remember { mutableStateOf(false) }
    var homeSpeedHolding by remember { mutableStateOf(false) }

    // Preserve scroll positions across tab switches (matching iOS UITabBarController).
    val browseGridStates = remember { mutableMapOf<String, LazyGridState>() }
    val rankListStates = remember { mutableMapOf<String, LazyListState>() }
    val libraryListState = remember { LazyListState() }

    // Launch session restore + quiet background prewarming (mirrors iOS MyHongguoApp).
    LaunchedEffect(Unit) {
        library.restoreSession()
    }
    LaunchedEffect(resolvedStores) {
        resolvedStores.rankings.prewarmAfterLaunch()
    }
    LaunchedEffect(resolvedStores) {
        resolvedStores.browse.prewarmAfterLaunch()
    }

    // Reset account-scoped discovery cursors when signing in or signing out.
    var observedAuthRev by remember { mutableIntStateOf(library.authRevision) }
    LaunchedEffect(library.authRevision) {
        if (library.authRevision != observedAuthRev) {
            observedAuthRev = library.authRevision
            resolvedStores.homeFeed.resetForAccountChange(clearDiskCache = true)
            resolvedStores.browse.resetDiscoveryForAccountChange()
        }
    }

    fun playSeries(series: Series) {
        if (standalonePlayer != null || loadingSeries != null) return
        val cachedEps = resolvedStores.detail.getEpisodes(series.id)
        if (!cachedEps.isNullOrEmpty()) {
            val savedEp = library.entry(series.id)?.episodeID
            val initial = cachedEps.firstOrNull { it.id == savedEp } ?: cachedEps.first()
            standalonePlayer = PlayerSelection(series = series, episodes = cachedEps, initial = initial)
            return
        }

        loadingSeries = series
        scope.launch {
            try {
                val episodes = HongguoApi.items<Episode>(
                    BridgeRequest(action = "episodes", seriesID = series.id)
                )
                if (episodes.isNotEmpty()) {
                    resolvedStores.detail.putEpisodes(series.id, episodes)
                }
                if (loadingSeries?.id != series.id) return@launch
                val savedEp = library.entry(series.id)?.episodeID
                val initial = episodes.firstOrNull { it.id == savedEp } ?: episodes.firstOrNull()
                if (initial == null) {
                    val msg = if (series.isUpcoming && !library.hasWatched(series.id)) {
                        "暂未上线"
                    } else {
                        "MuYbaby 暂未获取到这部剧的剧集列表"
                    }
                    playbackError = series to msg
                } else {
                    standalonePlayer = PlayerSelection(series = series, episodes = episodes, initial = initial)
                }
            } catch (e: Throwable) {
                if (loadingSeries?.id == series.id) {
                    playbackError = series to (e.message ?: "无法播放该剧集")
                }
            } finally {
                if (loadingSeries?.id == series.id) {
                    loadingSeries = null
                }
            }
        }
    }

    LaunchedEffect(standalonePlayer, pendingSeries) {
        val queued = pendingSeries
        if (standalonePlayer == null && queued != null) {
            pendingSeries = null
            playSeries(queued)
        }
    }

    fun pushRoute(route: NavRoute) {
        backStack.add(route)
    }

    fun popRoute() {
        if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex)
    }

    BackHandler(enabled = standalonePlayer == null && backStack.isNotEmpty()) {
        popRoute()
    }

    MuYbabyTheme(appearance = settings.appearance) {
        val isDark = LocalIsDarkTheme.current
        val currentRoute = backStack.lastOrNull()
        val showBottomBar = standalonePlayer == null && currentRoute == null && !homeFullscreen && !homeSpeedHolding
        val homeActive = activeTab == MainTab.HOME && currentRoute == null && standalonePlayer == null && loadingSeries == null

        // Keep Android status bar and navigation bar icons crisp on dark video stages vs light UI pages.
        val isDarkCanvas = isDark || standalonePlayer != null || (currentRoute == null && activeTab == MainTab.HOME)
        SystemBarStyleEffect(darkSurface = isDarkCanvas)

        val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val tabBarReservedHeight = if (showBottomBar) BOTTOM_BAR_HEIGHT + navBottomInset else 0.dp

        Box(Modifier.fillMaxSize()) {
            // Main 4-tab content host
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = tabBarReservedHeight),
            ) {
                when (activeTab) {
                    MainTab.HOME -> HomeFeedScreen(
                        active = homeActive,
                        store = resolvedStores.homeFeed,
                        library = library,
                        settings = settings,
                        onOpenSearch = { pushRoute(NavRoute.Search()) },
                        onOpenFullStory = { selection -> standalonePlayer = selection },
                        onOpenSeries = { series -> playSeries(series) },
                        onFullscreenChange = { homeFullscreen = it },
                        onSpeedHoldChange = { homeSpeedHolding = it },
                    )
                    MainTab.BROWSE -> BrowseScreen(
                        store = resolvedStores.browse,
                        gridStates = browseGridStates,
                        onPlaySeries = ::playSeries,
                        onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                        onOpenSearch = { pushRoute(NavRoute.Search()) },
                    )
                    MainTab.RANK -> RankingsScreen(
                        store = resolvedStores.rankings,
                        listStates = rankListStates,
                        onPlaySeries = ::playSeries,
                        onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                        onOpenPerson = { id, name -> pushRoute(NavRoute.Person(id, name)) },
                    )
                    MainTab.MINE -> LibraryScreen(
                        library = library,
                        settings = settings,
                        listState = libraryListState,
                        onPlaySeries = ::playSeries,
                        onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                        onOpenBrowse = { activeTab = MainTab.BROWSE },
                        onOpenSettings = { pushRoute(NavRoute.Settings) },
                        onOpenLogin = { pushRoute(NavRoute.Login) },
                    )
                }
            }

            // Sleek iOS-style compact 50dp bottom tab bar
            AnimatedVisibility(
                visible = showBottomBar,
                enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 2 },
                exit = fadeOut(tween(130)) + slideOutVertically(tween(150)) { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                MuYbabyBottomBar(
                    activeTab = activeTab,
                    darkBar = isDark || activeTab == MainTab.HOME,
                    navBottomInset = navBottomInset,
                    onSelectTab = { nextTab ->
                        if (nextTab != MainTab.HOME) {
                            homeFullscreen = false
                            homeSpeedHolding = false
                        }
                        activeTab = nextTab
                    },
                )
            }

            // Secondary route overlay with smooth horizontal slide transition
            AnimatedContent(
                targetState = currentRoute,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val transform = if (targetState != null && initialState == null) {
                        (slideInHorizontally(tween(240)) { it / 3 } + fadeIn(tween(200)))
                            .togetherWith(fadeOut(tween(150)))
                    } else if (targetState == null && initialState != null) {
                        fadeIn(tween(150))
                            .togetherWith(slideOutHorizontally(tween(220)) { it / 3 } + fadeOut(tween(180)))
                    } else {
                        fadeIn(tween(180)).togetherWith(fadeOut(tween(150)))
                    }
                    transform.using(SizeTransform(clip = false))
                },
                label = "secondaryRoute",
            ) { route ->
                if (route != null) {
                    when (route) {
                        is NavRoute.Detail -> DetailScreen(
                            seed = route.series,
                            detailStore = resolvedStores.detail,
                            library = library,
                            onBack = ::popRoute,
                            onOpenPlayer = { sel -> standalonePlayer = sel },
                            onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                            onOpenSearch = { q -> pushRoute(NavRoute.Search(q)) },
                            onPlaySeries = ::playSeries,
                        )
                        is NavRoute.Person -> PersonScreen(
                            userId = route.id,
                            initialName = route.name,
                            onBack = ::popRoute,
                            onPlaySeries = ::playSeries,
                            onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                        )
                        is NavRoute.Search -> SearchScreen(
                            initialQuery = route.query,
                            searchStore = resolvedStores.search,
                            onBack = ::popRoute,
                            onPlaySeries = ::playSeries,
                            onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                        )
                        NavRoute.Settings -> SettingsScreen(
                            library = library,
                            settings = settings,
                            onBack = ::popRoute,
                            onOpenLogin = { pushRoute(NavRoute.Login) },
                        )
                        NavRoute.Login -> LoginScreen(
                            onSuccess = { account ->
                                library.completeLogin(account)
                                popRoute()
                            },
                            onClose = ::popRoute,
                        )
                    }
                }
            }

            // Fullscreen standalone player overlay
            standalonePlayer?.let { sel ->
                PlayerScreen(
                    selection = sel,
                    library = library,
                    settings = settings,
                    isFeed = false,
                    isActive = true,
                    onClose = { standalonePlayer = null },
                    onOpenSeries = { series ->
                        pendingSeries = series
                        standalonePlayer = null
                    },
                )
            }

            // Loading episodes modal (matches iOS subtle translucent card)
            if (loadingSeries != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                            .padding(horizontal = 28.dp, vertical = 20.dp),
                    ) {
                        CircularProgressIndicator(
                            color = MuYbabyColors.Coral,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "正在加载剧集",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(onClick = { loadingSeries = null }) {
                            Text("取消", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Playback problem dialog
            playbackError?.let { (series, message) ->
                AlertDialog(
                    onDismissRequest = { playbackError = null },
                    title = { Text("无法播放") },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = {
                            playbackError = null
                            playSeries(series)
                        }) { Text("重试", color = MuYbabyColors.Coral) }
                    },
                    dismissButton = {
                        TextButton(onClick = { playbackError = null }) { Text("关闭") }
                    },
                )
            }
        }
    }
}

/**
 * Refined iOS-inspired compact bottom tab bar:
 * - Slim 50dp content height (vs Material 3's bulky 80dp NavigationBar)
 * - Crisp 0.5dp top hairline separator, zero chunky pill indicator
 * - Filled/outlined icon transition + subtle press spring + Coral/Warm brand tint
 */
@Composable
private fun MuYbabyBottomBar(
    activeTab: MainTab,
    darkBar: Boolean,
    navBottomInset: androidx.compose.ui.unit.Dp,
    onSelectTab: (MainTab) -> Unit,
) {
    val bgColor = if (darkBar) Color(0xFF0E1012) else Color(0xFCFFFFFF)
    val dividerColor = if (darkBar) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    val activeTint = if (darkBar) MuYbabyColors.Warm else MuYbabyColors.Coral
    val inactiveTint = if (darkBar) Color.White.copy(alpha = 0.56f) else Color(0xFF7B7F89)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(dividerColor),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BOTTOM_BAR_HEIGHT)
                .testTag("bottom_tab_row"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (pressed) 0.90f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "tabScale",
                )
                val tint by animateColorAsState(
                    targetValue = if (selected) activeTint else inactiveTint,
                    animationSpec = tween(durationMillis = 160),
                    label = "tabTint",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { this.selected = selected }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        )
                        .scale(scale),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = tab.label,
                        color = tint,
                        fontSize = 10.5.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        if (navBottomInset > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(navBottomInset)
                    .background(bgColor),
            )
        }
    }
}
