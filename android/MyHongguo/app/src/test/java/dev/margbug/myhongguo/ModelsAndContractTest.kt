package dev.margbug.myhongguo

import androidx.compose.ui.unit.dp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.CachedFeedSelection
import dev.margbug.myhongguo.data.LocalWatchEntry
import dev.margbug.myhongguo.model.AccountStateDTO
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CloudReservationsDTO
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.MediaLeaseDTO
import dev.margbug.myhongguo.model.ResponseEnvelope
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.formatClock
import dev.margbug.myhongguo.ui.player.StreamKind
import dev.margbug.myhongguo.ui.player.computeRelativeScrubPosition
import dev.margbug.myhongguo.ui.player.computeSurfaceSize
import dev.margbug.myhongguo.ui.player.detectStreamKind
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsAndContractTest {
    private val json = HongguoApi.json

    @Test
    fun bridgeRequestUsesSharedGoFieldNames() {
        val raw = json.encodeToString(
            BridgeRequest(action = "feed_discover", channel = "漫剧", scope = "漫剧", cursor = "c1")
        )
        assertTrue(raw.contains("\"Action\":\"feed_discover\""))
        assertTrue(raw.contains("\"Channel\":\"漫剧\""))
        assertTrue(raw.contains("\"Scope\":\"漫剧\""))
        assertTrue(raw.contains("\"Cursor\":\"c1\""))
    }

    @Test
    fun decodesSeriesPageEnvelope() {
        val payload = """
            {
              "value": {
                "Items": [
                  {
                    "ID": "s100",
                    "Title": "示例漫剧",
                    "CoverURL": "https://example.test/c.jpg",
                    "EpisodeCount": 60,
                    "ReleaseStatus": 4,
                    "ContentType": 1004,
                    "FollowCount": 1250000
                  }
                ],
                "Cursor": "next-1",
                "HasMore": true
              }
            }
        """.trimIndent()
        val env = json.decodeFromString<ResponseEnvelope<CursorPageDTO<Series>>>(payload)
        assertNull(env.error)
        val page = env.value!!
        assertEquals("next-1", page.cursor)
        assertTrue(page.hasMore)
        val s = page.items!!.first()
        assertEquals("s100", s.id)
        assertEquals("全60集", s.status)
        assertEquals("125万", s.formattedFollowCount)
        assertTrue(s.matchesFeedScope("漫剧"))
        assertFalse(s.matchesFeedScope("真人剧"))
        assertTrue(s.matchesFeedScope("全部"))
    }

    @Test
    fun decodesMediaLeaseAndAccountState() {
        val leasePayload = """{"value":{"ID":"42","URL":"http://127.0.0.1:54321/v/1.m3u8"}}"""
        val leaseEnv = json.decodeFromString<ResponseEnvelope<MediaLeaseDTO>>(leasePayload)
        assertEquals("42", leaseEnv.value!!.id)
        assertEquals("http://127.0.0.1:54321/v/1.m3u8", leaseEnv.value!!.url)

        val acctPayload = """
            {
              "value": {
                "SignedIn": true,
                "Account": {"user_id": "u1", "biz_user_id": "b1", "name": ""},
                "ReportCooldownSec": 5
              }
            }
        """.trimIndent()
        val acctEnv = json.decodeFromString<ResponseEnvelope<AccountStateDTO>>(acctPayload)
        assertTrue(acctEnv.value!!.signedIn)
        assertEquals("MuYbaby 账号", acctEnv.value!!.account.displayName)
        assertEquals("b1", acctEnv.value!!.account.accountNumber)
        assertEquals(5L, acctEnv.value!!.reportCooldownSec)
    }

    @Test
    fun decodesReservationsAndEpisodes() {
        val resvPayload = """{"value":{"Upcoming":[{"ItemID":"i1","Series":{"ID":"s1","Title":"新剧"},"Online":false,"Playable":false,"PublishAt":0,"PublishText":"即将上线"}],"Online":[]}}"""
        val resv = json.decodeFromString<ResponseEnvelope<CloudReservationsDTO>>(resvPayload).value!!
        assertEquals(1, resv.upcoming!!.size)
        assertEquals("i1", resv.upcoming!!.first().deleteID)
        assertEquals("即将上线", resv.upcoming!!.first().releaseSummary)

        val ep = Episode(id = "e1", index = 3, title = "第三集", duration = 95_000_000_000L)
        assertEquals(95.0, ep.seconds, 0.001)
        assertEquals("第3集", ep.shortLabel)
        assertEquals("1:35", formatClock(ep.seconds))
        assertEquals("00:01:35", formatClock(ep.seconds, showHours = true))
    }

    @Test
    fun relativeScrubbingAdvancesAndRewindsWithoutJumpingToTouchX() {
        // Current playback is at 20s of a 100s episode on a 300px bar.
        // Zero movement keeps current position (never jumps to touch X).
        assertEquals(20.0, computeRelativeScrubPosition(20.0, 0f, 300f, 100.0), 0.001)
        // Dragging right by 10% of bar width (+30px) advances by +10s.
        assertEquals(30.0, computeRelativeScrubPosition(20.0, 30f, 300f, 100.0), 0.001)
        // Dragging left by 15% (-45px) rewinds by -15s.
        assertEquals(5.0, computeRelativeScrubPosition(20.0, -45f, 300f, 100.0), 0.001)
        // Clamps cleanly at 0 and duration, and responds immediately when reversing.
        val atZero = computeRelativeScrubPosition(5.0, -150f, 300f, 100.0)
        assertEquals(0.0, atZero, 0.001)
        assertEquals(10.0, computeRelativeScrubPosition(atZero, 30f, 300f, 100.0), 0.001)
        assertEquals(100.0, computeRelativeScrubPosition(90.0, 120f, 300f, 100.0), 0.001)
    }

    @Test
    fun detectsLoopbackStreamKindsAndSurfaceSizing() {
        assertEquals(StreamKind.HLS, detectStreamKind("http://127.0.0.1:41234/s/abc/stream.m3u8"))
        assertEquals(StreamKind.DASH, detectStreamKind("http://127.0.0.1:41234/s/abc/manifest.mpd?t=1"))
        assertEquals(StreamKind.PROGRESSIVE, detectStreamKind("http://127.0.0.1:41234/s/abc/video.mp4"))

        // 16:9 landscape video inside 400x800 portrait stage (FIT) -> width=400dp, height=225dp
        val (fitW, fitH) = computeSurfaceSize(400.dp, 800.dp, 0.5f, 16f / 9f, zoomFill = false)
        assertEquals(400f, fitW.value, 0.5f)
        assertEquals(225f, fitH.value, 0.5f)

        // 9:16 portrait video inside 400x800 portrait stage (ZOOM) -> fills height 800dp, width=450dp
        val (zoomW, zoomH) = computeSurfaceSize(400.dp, 800.dp, 0.5f, 9f / 16f, zoomFill = true)
        assertEquals(450f, zoomW.value, 0.5f)
        assertEquals(800f, zoomH.value, 0.5f)
    }

    @Test
    fun localWatchEntryAndFeedCacheSerializeWithExplicitSerializers() {
        val series = Series(id = "s9", title = "缓存测试剧", episodeCount = 24, contentType = 1004)
        val ep = Episode(id = "e1", index = 1, title = "第1集", duration = 60_000_000_000L)

        val entries = listOf(
            LocalWatchEntry(
                series = series,
                episodeID = ep.id,
                episodeIndex = 1,
                positions = mapOf(ep.id to 12.5),
                favorite = true,
                updatedAtMs = 123456L,
            )
        )
        val encodedEntries = json.encodeToString(ListSerializer(LocalWatchEntry.serializer()), entries)
        val decodedEntries = json.decodeFromString(ListSerializer(LocalWatchEntry.serializer()), encodedEntries)
        assertEquals(1, decodedEntries.size)
        assertEquals("s9", decodedEntries.first().series.id)
        assertEquals(12.5, decodedEntries.first().positions["e1"] ?: 0.0, 0.001)

        val cached = CachedFeedSelection(storedAtMs = 999L, series = series, episodes = listOf(ep))
        val encodedCache = json.encodeToString(CachedFeedSelection.serializer(), cached)
        val decodedCache = json.decodeFromString(CachedFeedSelection.serializer(), encodedCache)
        assertEquals("s9", decodedCache.series.id)
        assertEquals(1, decodedCache.episodes.size)
    }

    @Test
    fun watchLibraryProgressAndFinishedLogicMatchesIos() {
        val series = Series(id = "s-fin", title = "完结剧", episodeCount = 2, releaseStatus = 4)
        val unfinished = LocalWatchEntry(
            series = series,
            episodeID = "e2",
            episodeIndex = 2,
            positions = mapOf("e2" to 12.0),
            duration = 90.0,
            finished = false,
        )
        assertFalse(dev.margbug.myhongguo.data.WatchLibrary.isEntryFinished(unfinished))
        assertEquals("2集/2集", dev.margbug.myhongguo.data.WatchLibrary.progressText(unfinished))

        val finishedByEnd = unfinished.copy(positions = mapOf("e2" to 86.0))
        assertTrue(dev.margbug.myhongguo.data.WatchLibrary.isEntryFinished(finishedByEnd))

        val finishedByFlag = unfinished.copy(finished = true)
        assertTrue(dev.margbug.myhongguo.data.WatchLibrary.isEntryFinished(finishedByFlag))
    }
}
