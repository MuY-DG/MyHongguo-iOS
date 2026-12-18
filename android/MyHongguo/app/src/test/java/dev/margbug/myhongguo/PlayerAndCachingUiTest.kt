package dev.margbug.myhongguo

import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.dp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.AppStores
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.PlayerSelection
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.BOTTOM_BAR_HEIGHT
import dev.margbug.myhongguo.ui.MuYbabyApp
import dev.margbug.myhongguo.ui.player.PlayerScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-port-xhdpi")
class PlayerAndCachingUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val recordedCalls = CopyOnWriteArrayList<BridgeRequest>()

    private val sampleSeries = Series(
        id = "s-player-1",
        title = "独立播放测试剧",
        abstract = "这是一部用于验证独立播放器的测试剧集",
        score = "9.8",
        category = "漫剧",
        episodeCount = 2,
        releaseStatus = 4,
        contentType = 1004,
    )

    private val sampleEpisodes = listOf(
        Episode(id = "ep-1", index = 1, title = "第1集", duration = 90_000_000_000L, contentType = 1004),
        Episode(id = "ep-2", index = 2, title = "第2集", duration = 95_000_000_000L, contentType = 1004),
    )

    @Before
    fun setUp() {
        recordedCalls.clear()
        HongguoApi.init(composeRule.activity.applicationContext)
        HongguoApi.testCallOverride = { req ->
            recordedCalls.add(req)
            when (req.action) {
                "account_state" -> """{"value":{"SignedIn":false,"Account":{}}}"""
                "feed_discover" -> """
                    {
                      "value": {
                        "Items": [
                          {
                            "ID": "s-feed-1",
                            "Title": "测试首页漫剧",
                            "Abstract": "首页测试简介",
                            "Score": "9.7",
                            "Category": "漫剧",
                            "EpisodeCount": 2,
                            "ReleaseStatus": 4,
                            "ContentType": 1004
                          }
                        ],
                        "Cursor": "",
                        "HasMore": false
                      }
                    }
                """.trimIndent()
                "discover" -> """
                    {
                      "value": {
                        "Items": [
                          {
                            "ID": "s-browse-1",
                            "Title": "测试剧场短剧",
                            "Abstract": "剧场测试简介",
                            "Score": "9.5",
                            "Category": "短剧",
                            "EpisodeCount": 3,
                            "ReleaseStatus": 4,
                            "ContentType": 1
                          }
                        ],
                        "Cursor": "",
                        "HasMore": false
                      }
                    }
                """.trimIndent()
                "rank" -> """
                    {
                      "value": {
                        "Content": "all",
                        "Board": "hot_play",
                        "Contents": [
                          {
                            "ID": "all",
                            "Name": "全部",
                            "Selected": true,
                            "Boards": [
                              {"ID": "hot_play", "Name": "热播榜", "Selected": true}
                            ]
                          }
                        ],
                        "Items": [
                          {
                            "Position": 1,
                            "SeriesID": "s-rank-1",
                            "Title": "测试榜单热剧",
                            "Score": "999万",
                            "EpisodeCount": 2
                          }
                        ],
                        "Cursor": "",
                        "HasMore": false
                      }
                    }
                """.trimIndent()
                "episodes" -> """
                    {
                      "value": [
                        {"ID": "${req.seriesID}-ep1", "Index": 1, "Title": "第1集", "Duration": 90000000000, "ContentType": 1004},
                        {"ID": "${req.seriesID}-ep2", "Index": 2, "Title": "第2集", "Duration": 95000000000, "ContentType": 1004}
                      ]
                    }
                """.trimIndent()
                "play" -> """{"value":{"ID":"lease-${req.episodeID}","URL":"http://127.0.0.1:18080/s/tok/stream.m3u8"}}"""
                "danmaku" -> """{"value":{"Items":[],"Cursor":"","HasMore":false,"Total":0}}"""
                "seasons", "related", "series_batch" -> """{"value":[]}"""
                "series" -> """{"value":{"ID":"${req.seriesID}","Title":"测试榜单热剧","EpisodeCount":2,"ReleaseStatus":4,"ContentType":1}}"""
                "reviews" -> """{"value":{"Items":[],"Cursor":"","HasMore":false}}"""
                "hot" -> """{"value":{"Guesses":["漫剧"],"Boards":[]}}"""
                else -> """{"value":true}"""
            }
        }
    }

    @After
    fun tearDown() {
        HongguoApi.testCallOverride = null
    }

    private fun findTextureView(root: View): TextureView? {
        if (root is TextureView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findTextureView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    @Test
    fun standalonePlayerMountsWithTextureSurfaceAndSurvivesActiveToggleWithoutCrashing() {
        val ctx = composeRule.activity.applicationContext
        val library = WatchLibrary(ctx)
        val settings = AppSettings(ctx)
        val selection = PlayerSelection(series = sampleSeries, episodes = sampleEpisodes, initial = sampleEpisodes.first())
        var active by mutableStateOf(true)

        composeRule.setContent {
            PlayerScreen(
                selection = selection,
                library = library,
                settings = settings,
                isFeed = false,
                isActive = active,
                onClose = {},
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            recordedCalls.any { it.action == "play" }
        }
        composeRule.onNodeWithText("独立播放测试剧").assertIsDisplayed()
        composeRule.onNodeWithText("第1集").assertIsDisplayed()

        // Verify lightweight TextureView is mounted cleanly (zero PlayerView XML inflation).
        var surface: TextureView? = null
        composeRule.runOnIdle {
            surface = findTextureView(composeRule.activity.window.decorView)
        }
        assertNotNull("Expected TextureView video surface in PlayerScreen", surface)

        // Open episode selector drawer (iOS-style sheet with 简介 / 选集 / 系列剧 tabs) and close it.
        composeRule.onNodeWithText("选集 · 全2集 · 免费观看").performClick()
        composeRule.onNodeWithText("系列剧").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("关闭").performClick()

        // Suspend and resume active playback (verifies clean decoder release & rebuild).
        composeRule.runOnIdle { active = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { active = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("独立播放测试剧").assertIsDisplayed()
    }

    @Test
    fun appTabsCacheBrowseAndRankingsAcrossSwitchesAndOpenPlayerCleanly() {
        val ctx = composeRule.activity.applicationContext
        val library = WatchLibrary(ctx)
        val settings = AppSettings(ctx)
        val stores = AppStores(ctx)

        composeRule.setContent {
            MuYbabyApp(library = library, settings = settings, stores = stores)
        }

        // Verify sleek iOS-style compact bottom tab bar height (50dp vs Material3's bulky 80dp).
        assertEquals(50.dp, BOTTOM_BAR_HEIGHT)
        composeRule.onNodeWithTag("bottom_tab_row").assertIsDisplayed().assertHeightIsEqualTo(50.dp)

        // Wait for Home Feed to load & mount PlayerScreen without crashing.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            recordedCalls.any { it.action == "play" && it.episodeID == "s-feed-1-ep1" }
        }
        composeRule.onNodeWithText("测试首页漫剧").assertIsDisplayed()

        // Switch to 剧场 tab -> triggers discover once for 推荐.
        composeRule.onNodeWithText("剧场").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            recordedCalls.any { it.action == "discover" && it.channel == "推荐" }
        }
        composeRule.onNodeWithText("测试剧场短剧").assertIsDisplayed()
        val discoverCountAfterFirstVisit = recordedCalls.count { it.action == "discover" && it.channel == "推荐" }

        // Switch to 榜单 tab -> triggers rank once.
        composeRule.onNodeWithText("榜单").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            recordedCalls.any { it.action == "rank" }
        }
        composeRule.onNodeWithText("《 MuYbaby 热播榜 》").assertIsDisplayed()
        composeRule.onNodeWithText("测试榜单热剧").assertIsDisplayed()
        val rankCountAfterFirstVisit = recordedCalls.count { it.action == "rank" }

        // Switch to 我的 tab -> verifies iOS-style Mine screen with 历史/收藏/预约 tabs & recorded home-feed history poster card.
        composeRule.onNodeWithText("我的").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("免费短剧 尽在 MuYbaby").assertIsDisplayed()
        composeRule.onNodeWithText("编辑").assertIsDisplayed()
        composeRule.onNodeWithText("测试首页漫剧").assertIsDisplayed()
        // Switching to 收藏 (empty) shows the iOS empty-state CTA button.
        composeRule.onNodeWithText("收藏").performClick()
        composeRule.waitForIdle()
        try {
            composeRule.onNodeWithText("暂无收藏剧集").assertIsDisplayed()
            composeRule.onNodeWithText("找短剧").assertIsDisplayed()
        } catch (err: AssertionError) {
            // Probe 1: Does advancing ShadowLooper + mainClock let a delayed click fire?
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            val afterIdle300 = runCatching {
                composeRule.onNodeWithText("暂无收藏剧集").assertIsDisplayed()
                true
            }.getOrDefault(false)

            // Probe 2: Does performClick work on a button OUTSIDE LazyColumn (dark mode toggle)?
            val beforeDark = settings.appearance
            composeRule.onNodeWithContentDescription("切换到深色模式").performClick()
            composeRule.waitForIdle()
            val afterDark = settings.appearance

            // Probe 3: Does performClick work on a button INSIDE LazyColumn item 0 (立即登录)?
            composeRule.onNodeWithText("立即登录").performClick()
            composeRule.waitForIdle()
            val loginOpened = runCatching {
                composeRule.onNodeWithText("发现更多精彩短剧").assertIsDisplayed()
                true
            }.getOrDefault(false)

            // Probe 4: Inspect Android View hierarchy from decorView
            val views = buildString {
                fun dump(v: View, indent: String) {
                    append("$indent${v.javaClass.simpleName} [${v.left},${v.top},${v.right},${v.bottom}] vis=${v.visibility}\n")
                    if (v is ViewGroup) {
                        for (i in 0 until v.childCount) dump(v.getChildAt(i), "$indent  ")
                    }
                }
                composeRule.runOnIdle { dump(composeRule.activity.window.decorView, "") }
            }

            throw AssertionError(
                "${err.message}\n" +
                    "PROBES: afterIdle300=$afterIdle300, darkToggle=$beforeDark->$afterDark, loginOpened=$loginOpened\n" +
                    "VIEWS:\n$views",
                err,
            )
        }

        // Switch back to 剧场 -> must reuse cached items with ZERO extra discover calls!
        composeRule.onNodeWithText("剧场").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("测试剧场短剧").assertIsDisplayed()
        assertEquals(
            discoverCountAfterFirstVisit,
            recordedCalls.count { it.action == "discover" && it.channel == "推荐" },
        )

        // Switch back to 榜单 -> must reuse cached items with ZERO extra rank calls!
        composeRule.onNodeWithText("榜单").performClick()
        composeRule.waitForIdle()
        assertEquals(rankCountAfterFirstVisit, recordedCalls.count { it.action == "rank" })

        // Tap title to open Detail -> wait for episodes to populate -> tap 开始播放 -> mounts standalone PlayerScreen without crashing!
        composeRule.onNodeWithText("测试榜单热剧").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithText("选集（共 2 集）").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText("开始播放").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            recordedCalls.any { it.action == "play" && it.episodeID == "s-rank-1-ep1" }
        }
        assertTrue(recordedCalls.any { it.action == "play" && it.episodeID == "s-rank-1-ep1" })
    }
}
