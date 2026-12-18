package dev.margbug.myhongguo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import dev.margbug.myhongguo.ui.theme.MuYbabyTheme
import kotlinx.coroutines.launch

private enum class MainTab { HOME, BROWSE, RANK, MINE }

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
    var loadingSeries by remember { mutableStateOf<Series?>(null) }
    var playbackError by remember { mutableStateOf<Pair<Series, String>?>(null) }
    var homeFullscreen by remember { mutableStateOf(false) }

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
        // Instant open if episodes are already cached in DetailStore.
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
        val currentRoute = backStack.lastOrNull()
        val showBottomBar = standalonePlayer == null && currentRoute == null && !homeFullscreen
        val homeActive = activeTab == MainTab.HOME && currentRoute == null && standalonePlayer == null && loadingSeries == null

        Box(Modifier.fillMaxSize()) {
            Scaffold(
                bottomBar = {
                    if (showBottomBar) {
                        val isHome = activeTab == MainTab.HOME
                        NavigationBar(
                            containerColor = if (isHome) Color(0xFF0E1012) else MaterialTheme.colorScheme.surface,
                            contentColor = if (isHome) Color.White else MaterialTheme.colorScheme.onSurface,
                        ) {
                            NavigationBarItem(
                                selected = activeTab == MainTab.HOME,
                                onClick = { activeTab = MainTab.HOME },
                                icon = { Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null) },
                                label = { Text("首页") },
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.BROWSE,
                                onClick = {
                                    homeFullscreen = false
                                    activeTab = MainTab.BROWSE
                                },
                                icon = { Icon(Icons.Rounded.Explore, contentDescription = null) },
                                label = { Text("剧场") },
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.RANK,
                                onClick = {
                                    homeFullscreen = false
                                    activeTab = MainTab.RANK
                                },
                                icon = { Icon(Icons.AutoMirrored.Rounded.TrendingUp, contentDescription = null) },
                                label = { Text("榜单") },
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.MINE,
                                onClick = {
                                    homeFullscreen = false
                                    activeTab = MainTab.MINE
                                },
                                icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                label = { Text("我的") },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp),
                ) {
                    when (activeTab) {
                        MainTab.HOME -> HomeFeedScreen(
                            active = homeActive,
                            store = resolvedStores.homeFeed,
                            library = library,
                            settings = settings,
                            onOpenSearch = { pushRoute(NavRoute.Search()) },
                            onOpenFullStory = { selection -> standalonePlayer = selection },
                            onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
                            onFullscreenChange = { homeFullscreen = it },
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
                            onOpenSearch = { pushRoute(NavRoute.Search()) },
                            onOpenSettings = { pushRoute(NavRoute.Settings) },
                            onOpenLogin = { pushRoute(NavRoute.Login) },
                        )
                    }
                }
            }

            // Secondary route overlay
            currentRoute?.let { route ->
                when (route) {
                    is NavRoute.Detail -> DetailScreen(
                        seed = route.series,
                        detailStore = resolvedStores.detail,
                        library = library,
                        onBack = ::popRoute,
                        onOpenPlayer = { sel -> standalonePlayer = sel },
                        onOpenDetail = { pushRoute(NavRoute.Detail(it)) },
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

            // Fullscreen standalone player overlay
            standalonePlayer?.let { sel ->
                PlayerScreen(
                    selection = sel,
                    library = library,
                    settings = settings,
                    isFeed = false,
                    isActive = true,
                    onClose = { standalonePlayer = null },
                    onOpenDetail = { series ->
                        standalonePlayer = null
                        pushRoute(NavRoute.Detail(series))
                    },
                )
            }

            // Loading episodes modal
            if (loadingSeries != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(22.dp),
                    ) {
                        CircularProgressIndicator(color = MuYbabyColors.Coral)
                        Text("正在加载剧集", modifier = Modifier.padding(top = 12.dp))
                        TextButton(onClick = { loadingSeries = null }) { Text("取消") }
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
                        }) { Text("重试") }
                    },
                    dismissButton = {
                        TextButton(onClick = { playbackError = null }) { Text("关闭") }
                    },
                )
            }
        }
    }
}
