package dev.margbug.myhongguo

import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.model.AccountStateDTO
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.CloudReservationsDTO
import dev.margbug.myhongguo.model.CursorPageDTO
import dev.margbug.myhongguo.model.Episode
import dev.margbug.myhongguo.model.MediaLeaseDTO
import dev.margbug.myhongguo.model.ResponseEnvelope
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.formatClock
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
}
