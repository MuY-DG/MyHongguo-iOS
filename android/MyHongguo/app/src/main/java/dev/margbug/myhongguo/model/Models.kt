package dev.margbug.myhongguo.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

@Serializable
data class BridgeRequest(
    @SerialName("Action") val action: String,
    @SerialName("Query") val query: String? = null,
    @SerialName("Channel") val channel: String? = null,
    @SerialName("Scope") val scope: String? = null,
    @SerialName("Filter") val filter: String? = null,
    @SerialName("Cursor") val cursor: String? = null,
    @SerialName("SeriesID") val seriesID: String? = null,
    @SerialName("SeriesIDs") val seriesIDs: List<String>? = null,
    @SerialName("ItemIDs") val itemIDs: List<String>? = null,
    @SerialName("Online") val online: Boolean? = null,
    @SerialName("EpisodeID") val episodeID: String? = null,
    @SerialName("CommentID") val commentID: String? = null,
    @SerialName("UserID") val userID: String? = null,
    @SerialName("Content") val content: String? = null,
    @SerialName("Board") val board: String? = null,
    @SerialName("Selected") val selected: Map<String, String>? = null,
    @SerialName("Date") val date: String? = null,
    @SerialName("Quality") val quality: String? = null,
    @SerialName("StartMS") val startMS: Long? = null,
    @SerialName("AttemptID") val attemptID: String? = null,
    @SerialName("Cookies") val cookies: Map<String, String>? = null,
    @SerialName("Add") val add: Boolean? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("CoverURL") val coverURL: String? = null,
    @SerialName("EpisodeIndex") val episodeIndex: Int? = null,
    @SerialName("EpisodeCount") val episodeCount: Int? = null,
    @SerialName("PositionMS") val positionMS: Long? = null,
    @SerialName("DurationMS") val durationMS: Long? = null,
    @SerialName("BookType") val bookType: Int? = null,
    @SerialName("ContentType") val contentType: Int? = null,
)

@Serializable
data class ResponseEnvelope<T>(
    val value: T? = null,
    val error: String? = null,
)

@Serializable
data class MediaLeaseDTO(
    @SerialName("ID") val id: String = "",
    @SerialName("URL") val url: String = "",
)

@Serializable
data class Series(
    @SerialName("ID") val id: String = "",
    @SerialName("Title") val title: String = "",
    @SerialName("CoverURL") val coverURL: String = "",
    @SerialName("Abstract") val abstract: String = "",
    @SerialName("Score") val score: String = "",
    @SerialName("Category") val category: String = "",
    @SerialName("StatusText") val statusText: String = "",
    @SerialName("EpisodeCount") val episodeCount: Int = 0,
    @SerialName("ReleaseStatus") val releaseStatus: Int = 0,
    @SerialName("Tags") val tags: List<String>? = null,
    @SerialName("Actors") val actors: List<String>? = null,
    @SerialName("ContentType") val contentType: Int? = null,
    @SerialName("FollowCount") val followCount: Long? = null,
) {
    val resolvedContentType: Int get() = contentType ?: 0
    val resolvedFollowCount: Long get() = followCount ?: 0L
    val isUpcoming: Boolean get() = releaseStatus == 1
    val formattedFollowCount: String? get() = formatCompactCount(resolvedFollowCount)

    fun matchesFeedScope(scope: String): Boolean = when (scope) {
        "漫剧" -> resolvedContentType == 0 || resolvedContentType == MOTION_COMIC_TYPE
        "真人剧", "短剧" -> resolvedContentType != MOTION_COMIC_TYPE && resolvedContentType != PUGC_TYPE
        else -> true
    }

    val status: String
        get() {
            val hidden = setOf("全0集", "更新至0集", "共0集", "0集")
            if (statusText.isNotEmpty() && statusText !in hidden) return statusText
            if (releaseStatus == 1) return "暂未上线"
            if (episodeCount > 0) {
                return if (releaseStatus == 3) "更新至${episodeCount}集" else "全${episodeCount}集"
            }
            if (releaseStatus == 3) return "连载中"
            if (releaseStatus == 4) return "已完结"
            return ""
        }

    companion object {
        const val MOTION_COMIC_TYPE = 1004
        const val ALBUM_TYPE = 1003
        const val PUGC_TYPE = 1001

        fun formatCompactCount(count: Long): String? {
            if (count <= 0L) return null
            return when {
                count >= 100_000_000L -> {
                    val text = String.format(Locale.US, "%.1f", count / 100_000_000.0)
                    "${text.removeSuffix(".0")}亿"
                }
                count >= 10_000L -> {
                    val text = String.format(Locale.US, "%.1f", count / 10_000.0)
                    "${text.removeSuffix(".0")}万"
                }
                else -> count.toString()
            }
        }
    }
}

@Serializable
data class Episode(
    @SerialName("ID") val id: String = "",
    @SerialName("Index") val index: Int = 0,
    @SerialName("Title") val title: String = "",
    @SerialName("Duration") val duration: Long = 0L,
    @SerialName("ContentType") val contentType: Int? = null,
) {
    val resolvedContentType: Int get() = contentType ?: 0
    val label: String get() = if (index > 0) "第 $index 集" else title
    val shortLabel: String get() = if (index > 0) "第${index}集" else title
    val seconds: Double get() = duration / 1e9
    val durationMs: Long get() = duration / 1_000_000L
}

@Serializable
data class Season(
    @SerialName("SeriesID") val id: String = "",
    @SerialName("Title") val title: String = "",
    @SerialName("Label") val label: String = "",
    @SerialName("CoverURL") val coverURL: String = "",
    @SerialName("EpisodeCount") val episodeCount: Int = 0,
    @SerialName("ReleaseStatus") val releaseStatus: Int = 0,
    @SerialName("StatusText") val statusText: String = "",
    @SerialName("Current") val current: Boolean = false,
) {
    val isUpcoming: Boolean get() = releaseStatus == 1

    fun toSeries(): Series = Series(
        id = id,
        title = title,
        coverURL = coverURL,
        statusText = statusText,
        episodeCount = episodeCount,
        releaseStatus = releaseStatus,
    )

    fun displayLabel(index: Int): String = when {
        label.isNotBlank() -> label
        title.isNotBlank() -> title
        index >= 0 -> "第${index + 1}季"
        else -> "该季"
    }

    companion object {
        fun nextAfter(seriesID: String, seasons: List<Season>): Pair<Season, Int>? {
            val currentIdx = seasons.indexOfFirst { it.id == seriesID }
            if (currentIdx < 0) return null
            for (i in (currentIdx + 1) until seasons.size) {
                val cand = seasons[i]
                if (cand.id.isNotEmpty() && cand.id != seriesID) return cand to i
            }
            return null
        }
    }
}

@Serializable
data class CursorPageDTO<T>(
    @SerialName("Items") val items: List<T>? = null,
    @SerialName("Cursor") val cursor: String = "",
    @SerialName("HasMore") val hasMore: Boolean = false,
)

@Serializable
data class RankPage(
    @SerialName("Items") val items: List<RankItem>? = null,
    @SerialName("Contents") val contents: List<RankContent>? = null,
    @SerialName("Content") val content: String = "",
    @SerialName("Board") val board: String = "",
    @SerialName("Cursor") val cursor: String = "",
    @SerialName("HasMore") val hasMore: Boolean = false,
)

@Serializable
data class RankContent(
    @SerialName("ID") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Boards") val boards: List<RankBoard>? = null,
    @SerialName("Selected") val selected: Boolean = false,
)

@Serializable
data class RankBoard(
    @SerialName("ID") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Selected") val selected: Boolean = false,
)

@Serializable
data class RankItem(
    @SerialName("Position") val position: Int = 0,
    @SerialName("SeriesID") val seriesID: String = "",
    @SerialName("Title") val title: String = "",
    @SerialName("CoverURL") val coverURL: String = "",
    @SerialName("Score") val score: String = "",
    @SerialName("Actor") val actor: String = "",
    @SerialName("UserID") val userID: String = "",
    @SerialName("AvatarURL") val avatarURL: String = "",
    @SerialName("Intro") val intro: String = "",
    @SerialName("EpisodeCount") val episodeCount: Int = 0,
) {
    val stableId: String get() = "$position:$seriesID:$userID"
    fun toSeries(): Series = Series(
        id = seriesID,
        title = title,
        coverURL = coverURL,
        score = score,
        episodeCount = episodeCount,
    )
}

@Serializable
data class Person(
    @SerialName("Name") val name: String = "",
    @SerialName("AvatarURL") val avatarURL: String = "",
    @SerialName("Intro") val intro: String = "",
)

@Serializable
data class FilterRow(
    @SerialName("Key") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Options") val options: List<FilterOption>? = null,
)

@Serializable
data class FilterOption(
    @SerialName("Name") val name: String = "",
    @SerialName("Value") val value: String = "",
    @SerialName("Selected") val selected: Boolean = false,
)

@Serializable
data class ReleaseDay(
    @SerialName("Date") val id: String = "",
    @SerialName("Label") val label: String = "",
    @SerialName("Selected") val selected: Boolean = false,
)

@Serializable
data class ReleasePage(
    @SerialName("Items") val items: List<Series>? = null,
    @SerialName("Days") val days: List<ReleaseDay>? = null,
    @SerialName("Cursor") val cursor: String = "",
    @SerialName("HasMore") val hasMore: Boolean = false,
)

@Serializable
data class HotSearch(
    @SerialName("Guesses") val guesses: List<String>? = null,
    @SerialName("Boards") val boards: List<HotBoard>? = null,
)

@Serializable
data class HotBoard(
    @SerialName("Name") val name: String = "",
    @SerialName("Items") val items: List<HotItem>? = null,
)

@Serializable
data class HotItem(
    @SerialName("Word") val word: String = "",
    @SerialName("SeriesID") val seriesID: String = "",
    @SerialName("Score") val score: String = "",
)

@Serializable
data class Comment(
    @SerialName("ID") val id: String = "",
    @SerialName("Author") val author: String = "",
    @SerialName("Text") val text: String = "",
    @SerialName("ReplyCount") val replyCount: Int = 0,
    @SerialName("Score") val score: String = "",
    @SerialName("ReplyTo") val replyTo: String = "",
)

@Serializable
data class Danmaku(
    @SerialName("ID") val id: String = "",
    @SerialName("At") val at: Long = 0L,
    @SerialName("Text") val text: String = "",
) {
    val seconds: Double get() = at / 1e9
}

@Serializable
data class DanmakuPage(
    @SerialName("Items") val items: List<Danmaku>? = null,
    @SerialName("Cursor") val cursor: String = "",
    @SerialName("HasMore") val hasMore: Boolean = false,
    @SerialName("Total") val total: Int? = null,
)

@Serializable
data class HongguoAccount(
    @SerialName("user_id") val userID: String = "",
    @SerialName("biz_user_id") val bizUserID: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("avatar_url") val avatarURL: String = "",
) {
    val displayName: String get() = name.ifBlank { "MuYbaby 账号" }
    val accountNumber: String? get() = bizUserID.ifBlank { userID }.takeIf { it.isNotBlank() }
}

@Serializable
data class AccountStateDTO(
    @SerialName("SignedIn") val signedIn: Boolean = false,
    @SerialName("Account") val account: HongguoAccount = HongguoAccount(),
    @SerialName("ReportCooldownSec") val reportCooldownSec: Long? = null,
)

@Serializable
data class QRCodeDTO(
    @SerialName("AttemptID") val attemptID: String = "",
    @SerialName("ImageBase64") val imageBase64: String = "",
    @SerialName("ExpiresAt") val expiresAt: Long = 0L,
)

@Serializable
data class QRPollDTO(
    @SerialName("Status") val status: String = "",
    @SerialName("ImageBase64") val imageBase64: String? = null,
)

@Serializable
data class CloudProgressItem(
    @SerialName("Series") val series: Series = Series(),
    @SerialName("EpisodeID") val episodeID: String = "",
    @SerialName("EpisodeIndex") val episodeIndex: Int = 0,
    @SerialName("PositionMS") val positionMS: Long = 0L,
    @SerialName("DurationMS") val durationMS: Long = 0L,
    @SerialName("UpdatedAt") val updatedAt: Long = 0L,
    @SerialName("EpisodeCount") val episodeCount: Int = 0,
    @SerialName("BookType") val bookType: Int = 0,
) {
    val positionSeconds: Double get() = positionMS / 1000.0
}

@Serializable
data class CloudFavoriteItem(
    @SerialName("Series") val series: Series = Series(),
    @SerialName("CollectedAt") val collectedAt: Long = 0L,
)

@Serializable
data class CloudReservationItem(
    @SerialName("ItemID") val itemID: String? = null,
    @SerialName("Series") val series: Series = Series(),
    @SerialName("Online") val online: Boolean = false,
    @SerialName("Playable") val playable: Boolean = false,
    @SerialName("PublishAt") val publishAt: Long = 0L,
    @SerialName("PublishText") val publishText: String = "",
) {
    val deleteID: String
        get() = when {
            !itemID.isNullOrBlank() -> itemID
            series.id.startsWith("reservation:") -> series.id.removePrefix("reservation:")
            else -> series.id
        }

    val releaseSummary: String
        get() = when {
            online -> "已上线"
            publishText.isNotBlank() -> publishText
            publishAt > 0L -> {
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = publishAt * 1000L }
                "${cal.get(java.util.Calendar.MONTH) + 1}月${cal.get(java.util.Calendar.DAY_OF_MONTH)}日上线"
            }
            else -> "待上线"
        }
}

@Serializable
data class CloudReservationsDTO(
    @SerialName("Upcoming") val upcoming: List<CloudReservationItem>? = null,
    @SerialName("Online") val online: List<CloudReservationItem>? = null,
)

data class PlayerSelection(
    val series: Series,
    val episodes: List<Episode>,
    val initial: Episode,
    val id: String = UUID.randomUUID().toString(),
)
