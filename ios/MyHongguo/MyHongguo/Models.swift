import Foundation
import SwiftUI

struct Series: Identifiable, Hashable, Codable {
    var id: String
    var title: String
    var coverURL: String
    var abstract = ""
    var score = ""
    var category = ""
    var statusText = ""
    var episodeCount = 0
    var releaseStatus = 0
    var tags: [String]?
    var actors: [String]?
    var contentType: Int? = nil
    var followCount: Int64? = nil

    enum CodingKeys: String, CodingKey {
        case id = "ID", title = "Title", coverURL = "CoverURL", abstract = "Abstract"
        case score = "Score", category = "Category", statusText = "StatusText"
        case episodeCount = "EpisodeCount", releaseStatus = "ReleaseStatus", tags = "Tags", actors = "Actors"
        case contentType = "ContentType", followCount = "FollowCount"
    }

    static let motionComicType = 1004
    static let albumType = 1003
    static let pugcType = 1001

    var resolvedContentType: Int { contentType ?? 0 }
    var resolvedFollowCount: Int64 { followCount ?? 0 }
    var formattedFollowCount: String? { Self.formatCompactCount(resolvedFollowCount) }

    static func formatCompactCount(_ count: Int64) -> String? {
        guard count > 0 else { return nil }
        if count >= 100_000_000 {
            let value = Double(count) / 100_000_000.0
            let text = String(format: "%.1f", value)
            return "\(text.hasSuffix(".0") ? String(text.dropLast(2)) : text)亿"
        }
        if count >= 10_000 {
            let value = Double(count) / 10_000.0
            let text = String(format: "%.1f", value)
            return "\(text.hasSuffix(".0") ? String(text.dropLast(2)) : text)万"
        }
        return "\(count)"
    }

    func matchesFeedScope(_ scope: String) -> Bool {
        switch scope {
        case "漫剧":
            return resolvedContentType == 0 || resolvedContentType == Self.motionComicType
        case "真人剧", "短剧":
            return resolvedContentType != Self.motionComicType && resolvedContentType != Self.pugcType
        default:
            return true
        }
    }

    var status: String {
        let hidden = ["全0集", "更新至0集", "共0集", "0集"]
        if !statusText.isEmpty && !hidden.contains(statusText) { return statusText }
        if releaseStatus == 1 { return "暂未上线" }
        if episodeCount > 0 {
            return releaseStatus == 3 ? "更新至\(episodeCount)集" : "全\(episodeCount)集"
        }
        if releaseStatus == 3 { return "连载中" }
        if releaseStatus == 4 { return "已完结" }
        return ""
    }
}

struct Episode: Identifiable, Hashable, Decodable {
    let id: String
    let index: Int
    let title: String
    let duration: Int64
    var contentType: Int? = nil

    enum CodingKeys: String, CodingKey {
        case id = "ID", index = "Index", title = "Title", duration = "Duration", contentType = "ContentType"
    }

    var resolvedContentType: Int { contentType ?? 0 }
    var label: String { index > 0 ? "第 \(index) 集" : title }
    var seconds: Double { Double(duration) / 1e9 }
}

struct Season: Identifiable, Decodable {
    let id: String
    let title: String
    let label: String
    let coverURL: String
    let episodeCount: Int
    let releaseStatus: Int
    let statusText: String
    let current: Bool

    enum CodingKeys: String, CodingKey {
        case id = "SeriesID", title = "Title", label = "Label", coverURL = "CoverURL"
        case releaseStatus = "ReleaseStatus", episodeCount = "EpisodeCount", statusText = "StatusText"
        case current = "Current"
    }

    var isUpcoming: Bool { releaseStatus == 1 }

    var series: Series {
        Series(id: id, title: title, coverURL: coverURL, statusText: statusText,
               episodeCount: episodeCount, releaseStatus: releaseStatus)
    }

    func displayLabel(index: Int) -> String {
        if let text = label.nonempty { return text }
        if let text = title.nonempty { return text }
        return index >= 0 ? "第\(index + 1)季" : "该季"
    }

    static func next(after seriesID: String, in seasons: [Season]) -> (season: Season, index: Int)? {
        guard let currentIndex = seasons.firstIndex(where: { $0.id == seriesID }) else { return nil }
        for index in (currentIndex + 1)..<seasons.count {
            let candidate = seasons[index]
            if !candidate.id.isEmpty && candidate.id != seriesID {
                return (candidate, index)
            }
        }
        return nil
    }
}

protocol CursorPage: Decodable, Sendable {
    associatedtype Item: Identifiable
    var items: [Item]? { get }
    var cursor: String { get }
    var hasMore: Bool { get }
}

struct Page<T: Identifiable & Decodable & Sendable>: CursorPage {
    let items: [T]?
    let cursor: String
    let hasMore: Bool

    enum CodingKeys: String, CodingKey { case items = "Items", cursor = "Cursor", hasMore = "HasMore" }
}

struct RankPage: CursorPage {
    let items: [RankItem]?
    let contents: [RankContent]?
    let content: String
    let board: String
    let cursor: String
    let hasMore: Bool

    enum CodingKeys: String, CodingKey {
        case items = "Items", contents = "Contents", content = "Content", board = "Board"
        case cursor = "Cursor", hasMore = "HasMore"
    }
}

struct RankContent: Identifiable, Decodable {
    let id: String
    let name: String
    let boards: [RankBoard]?
    let selected: Bool

    enum CodingKeys: String, CodingKey { case id = "ID", name = "Name", boards = "Boards", selected = "Selected" }
}

struct RankBoard: Identifiable, Decodable {
    let id: String
    let name: String
    let selected: Bool

    enum CodingKeys: String, CodingKey { case id = "ID", name = "Name", selected = "Selected" }
}

struct RankItem: Identifiable, Decodable {
    let position: Int
    let seriesID: String
    let title: String
    let coverURL: String
    let score: String
    let actor: String
    let userID: String
    let avatarURL: String
    let intro: String
    let episodeCount: Int

    enum CodingKeys: String, CodingKey {
        case position = "Position", seriesID = "SeriesID", title = "Title", coverURL = "CoverURL"
        case score = "Score", actor = "Actor", userID = "UserID", avatarURL = "AvatarURL"
        case intro = "Intro", episodeCount = "EpisodeCount"
    }

    var id: String { "\(position):\(seriesID):\(userID)" }
    var series: Series {
        Series(id: seriesID, title: title, coverURL: coverURL, score: score, episodeCount: episodeCount)
    }
}

struct Person: Decodable {
    let name: String
    let avatarURL: String
    let intro: String

    enum CodingKeys: String, CodingKey { case name = "Name", avatarURL = "AvatarURL", intro = "Intro" }
}

struct FilterRow: Identifiable, Decodable {
    let id: String
    let name: String
    let options: [FilterOption]?

    enum CodingKeys: String, CodingKey { case id = "Key", name = "Name", options = "Options" }
}

struct FilterOption: Identifiable, Decodable {
    let name: String
    let value: String
    let selected: Bool
    var id: String { "\(value):\(name)" }

    enum CodingKeys: String, CodingKey { case name = "Name", value = "Value", selected = "Selected" }
}

struct ReleaseDay: Identifiable, Decodable {
    let id: String
    let label: String
    let selected: Bool

    enum CodingKeys: String, CodingKey { case id = "Date", label = "Label", selected = "Selected" }
}

struct ReleasePage: CursorPage {
    let items: [Series]?
    let days: [ReleaseDay]?
    let cursor: String
    let hasMore: Bool

    enum CodingKeys: String, CodingKey {
        case items = "Items", days = "Days", cursor = "Cursor", hasMore = "HasMore"
    }
}

struct HotSearch: Decodable {
    let guesses: [String]?
    let boards: [HotBoard]?

    enum CodingKeys: String, CodingKey { case guesses = "Guesses", boards = "Boards" }
}

struct HotBoard: Identifiable, Decodable {
    let name: String
    let items: [HotItem]?
    var id: String { name }

    enum CodingKeys: String, CodingKey { case name = "Name", items = "Items" }
}

struct HotItem: Identifiable, Decodable {
    let word: String
    let seriesID: String
    let score: String
    var id: String { word }

    enum CodingKeys: String, CodingKey { case word = "Word", seriesID = "SeriesID", score = "Score" }
}

struct Comment: Identifiable, Decodable {
    let id: String
    let author: String
    let text: String
    let replyCount: Int
    let score: String
    let replyTo: String

    enum CodingKeys: String, CodingKey {
        case id = "ID", author = "Author", text = "Text", replyCount = "ReplyCount"
        case score = "Score", replyTo = "ReplyTo"
    }
}

struct Danmaku: Identifiable, Decodable {
    let id: String
    let at: Int64
    let text: String
    var seconds: Double { Double(at) / 1e9 }

    enum CodingKeys: String, CodingKey { case id = "ID", at = "At", text = "Text" }
}

struct DanmakuPage: CursorPage {
    let items: [Danmaku]?
    let cursor: String
    let hasMore: Bool
    let total: Int?

    enum CodingKeys: String, CodingKey {
        case items = "Items", cursor = "Cursor", hasMore = "HasMore", total = "Total"
    }
}

struct PlayerSelection: Identifiable {
    let id = UUID()
    let series: Series
    let episodes: [Episode]
    let initial: Episode
}

enum Route: Hashable {
    case series(Series)
    case person(id: String, name: String)
    case search(query: String)
    case settings
}

struct HongguoAccount: Codable, Equatable, Sendable {
    var userID: String = ""
    var bizUserID: String = ""
    var name: String = ""
    var avatarURL: String = ""

    enum CodingKeys: String, CodingKey {
        case userID = "user_id"
        case bizUserID = "biz_user_id"
        case name = "name"
        case avatarURL = "avatar_url"
    }

    init(userID: String = "", bizUserID: String = "", name: String = "", avatarURL: String = "") {
        self.userID = userID
        self.bizUserID = bizUserID
        self.name = name
        self.avatarURL = avatarURL
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        userID = try c.decodeIfPresent(String.self, forKey: .userID) ?? ""
        bizUserID = try c.decodeIfPresent(String.self, forKey: .bizUserID) ?? ""
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        avatarURL = try c.decodeIfPresent(String.self, forKey: .avatarURL) ?? ""
    }

    var displayName: String { name.isEmpty ? "MuYbaby 账号" : name }
}

struct AccountStateDTO: Decodable, Sendable {
    let signedIn: Bool
    let account: HongguoAccount
    let reportCooldownSec: Int64?

    enum CodingKeys: String, CodingKey {
        case signedIn = "SignedIn", account = "Account", reportCooldownSec = "ReportCooldownSec"
    }
}

struct QRCodeDTO: Decodable, Sendable {
    let attemptID: String
    let imageBase64: String
    let expiresAt: Int64

    enum CodingKeys: String, CodingKey {
        case attemptID = "AttemptID", imageBase64 = "ImageBase64", expiresAt = "ExpiresAt"
    }
}

struct QRPollDTO: Decodable, Sendable {
    let status: String
    let imageBase64: String?

    enum CodingKeys: String, CodingKey { case status = "Status", imageBase64 = "ImageBase64" }
}

struct CloudProgressItem: Identifiable, Decodable, Sendable {
    let series: Series
    let episodeID: String
    let episodeIndex: Int
    let positionMS: Int64
    let durationMS: Int64
    let updatedAt: Int64
    let episodeCount: Int
    let bookType: Int

    var id: String { series.id }
    var positionSeconds: Double { Double(positionMS) / 1000.0 }
    var updatedDate: Date { updatedAt > 0 ? Date(timeIntervalSince1970: TimeInterval(updatedAt)) : .distantPast }

    enum CodingKeys: String, CodingKey {
        case series = "Series", episodeID = "EpisodeID", episodeIndex = "EpisodeIndex"
        case positionMS = "PositionMS", durationMS = "DurationMS", updatedAt = "UpdatedAt"
        case episodeCount = "EpisodeCount", bookType = "BookType"
    }
}

struct CloudFavoriteItem: Identifiable, Decodable, Sendable {
    let series: Series
    let collectedAt: Int64

    var id: String { series.id }
    var collectedDate: Date { collectedAt > 0 ? Date(timeIntervalSince1970: TimeInterval(collectedAt)) : .distantPast }

    enum CodingKeys: String, CodingKey { case series = "Series", collectedAt = "CollectedAt" }
}

struct CloudReservationItem: Identifiable, Decodable, Sendable {
    let itemID: String?
    let series: Series
    let online: Bool
    let playable: Bool
    let publishAt: Int64
    let publishText: String

    var id: String { series.id }
    var deleteID: String {
        if let itemID, !itemID.isEmpty { return itemID }
        if series.id.hasPrefix("reservation:") {
            return String(series.id.dropFirst("reservation:".count))
        }
        return series.id
    }
    var publishDate: Date? { publishAt > 0 ? Date(timeIntervalSince1970: TimeInterval(publishAt)) : nil }

    var releaseSummary: String {
        if online { return "已上线" }
        if !publishText.isEmpty { return publishText }
        if let publishDate {
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "zh_CN")
            formatter.dateFormat = "M月d日上线"
            return formatter.string(from: publishDate)
        }
        return "待上线"
    }

    enum CodingKeys: String, CodingKey {
        case itemID = "ItemID", series = "Series", online = "Online", playable = "Playable"
        case publishAt = "PublishAt", publishText = "PublishText"
    }
}

struct CloudReservationsDTO: Decodable, Sendable {
    let upcoming: [CloudReservationItem]?
    let online: [CloudReservationItem]?

    enum CodingKeys: String, CodingKey { case upcoming = "Upcoming", online = "Online" }
}

@MainActor
final class WatchLibrary: ObservableObject {
    struct Entry: Codable, Identifiable {
        var series: Series
        var favorite = false
        var favoritedAt: Date? = nil
        var episodeID: String?
        var episodeIndex: Int?
        var positions: [String: Double] = [:]
        var completedEpisodes: Set<String> = []
        var duration: Double? = nil
        var finished: Bool? = nil
        var watchedAt: Date?
        var inCloud = false
        var id: String { series.id }

        enum CodingKeys: String, CodingKey {
            case series, favorite, favoritedAt, episodeID, episodeIndex, positions, completedEpisodes, duration, finished, watchedAt
        }

        init(
            series: Series,
            favorite: Bool = false,
            favoritedAt: Date? = nil,
            episodeID: String? = nil,
            episodeIndex: Int? = nil,
            positions: [String: Double] = [:],
            completedEpisodes: Set<String> = [],
            duration: Double? = nil,
            finished: Bool? = nil,
            watchedAt: Date? = nil,
            inCloud: Bool = false
        ) {
            self.series = series
            self.favorite = favorite
            self.favoritedAt = favoritedAt
            self.episodeID = episodeID
            self.episodeIndex = episodeIndex
            self.positions = positions
            self.completedEpisodes = completedEpisodes
            self.duration = duration
            self.finished = finished
            self.watchedAt = watchedAt
            self.inCloud = inCloud
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            series = try c.decode(Series.self, forKey: .series)
            favorite = try c.decodeIfPresent(Bool.self, forKey: .favorite) ?? false
            favoritedAt = try c.decodeIfPresent(Date.self, forKey: .favoritedAt)
            episodeID = try c.decodeIfPresent(String.self, forKey: .episodeID)
            episodeIndex = try c.decodeIfPresent(Int.self, forKey: .episodeIndex)
            positions = try c.decodeIfPresent([String: Double].self, forKey: .positions) ?? [:]
            completedEpisodes = try c.decodeIfPresent(Set<String>.self, forKey: .completedEpisodes) ?? []
            duration = try c.decodeIfPresent(Double.self, forKey: .duration)
            finished = try c.decodeIfPresent(Bool.self, forKey: .finished)
            watchedAt = try c.decodeIfPresent(Date.self, forKey: .watchedAt)
            inCloud = false
        }
    }

    private struct PendingUpload {
        let series: Series
        let episodeID: String
        let episodeIndex: Int
        let position: Double
        let duration: Double
        let contentType: Int
        let bookType: Int
        let updatedAt: Date
        var retries: Int = 0
    }

    private static let cloudUploadInterval: TimeInterval = 30
    private static let cloudUploadMinDelta: Double = 5

    private let defaults: UserDefaults
    private let key = "watchLibrary"
    private let hiddenCloudHistoryKey = "watchLibrary.hiddenCloudHistory"
    private var entries: [String: Entry]
    private var hiddenCloudHistory: [String: Int64]

    @Published private(set) var favorites: [Entry] = []
    @Published private(set) var recent: [Entry] = []
    @Published private(set) var reservations: [CloudReservationItem] = []

    @Published private(set) var signedIn = false
    @Published private(set) var account: HongguoAccount?
    @Published private(set) var authRevision = 0
    @Published private(set) var cloudFavorites: [CloudFavoriteItem] = []
    @Published private(set) var cloudHistory: [CloudProgressItem] = []
    @Published private(set) var cloudUpcomingReservations: [CloudReservationItem] = []
    @Published private(set) var cloudOnlineReservations: [CloudReservationItem] = []
    @Published private(set) var cloudSyncing = false
    @Published private(set) var cloudError: String?
    @Published private(set) var reportCooldownSec: Int64 = 0
    @Published private(set) var reservingIDs: Set<String> = []
    @Published private(set) var deletingReservationIDs: Set<String> = []

    private var sessionChecked = false
    private var sessionGeneration = 0
    private var hydratedCoverIDs: Set<String> = []
    private var seasonLinks: [String: Set<String>] = [:]
    private var cloudHistoryBySeries: [String: CloudProgressItem] = [:]
    private var cloudFavoriteIDs: Set<String> = []
    private var uploadBusy = false
    private var pendingUploads: [PendingUpload] = []
    private var uploadTask: Task<Void, Never>?
    private var retryUploadTask: Task<Void, Never>?
    private var lastUploadAt = Date.distantPast
    private var lastUploadPos: Double = -1
    private var lastUploadEp: String = ""

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        entries = defaults.data(forKey: key)
            .flatMap { try? JSONDecoder().decode([String: Entry].self, from: $0) } ?? [:]
        hiddenCloudHistory = defaults.data(forKey: hiddenCloudHistoryKey)
            .flatMap { try? JSONDecoder().decode([String: Int64].self, from: $0) } ?? [:]
        rebuildMergedLists()
    }

    var cloudSummary: String {
        let resvCount = cloudUpcomingReservations.count + cloudOnlineReservations.count
        if cloudSyncing && cloudFavorites.isEmpty && cloudHistory.isEmpty {
            return "正在同步云端数据…"
        }
        return "云端追剧 \(cloudFavorites.count) · 观看记录 \(cloudHistory.count) · 预约 \(resvCount)"
    }

    private func rebuildMergedLists() {
        // Favorites (#841): sort dated cloud shelf entries newest-first by
        // collect_time in their own slots while keeping undated shelf items in
        // phone order, then append local-only favorites by favoritedAt.
        var mergedFavs: [Entry] = []
        var seenFavIDs: Set<String> = []
        if signedIn && !cloudFavorites.isEmpty {
            var orderedCloud = cloudFavorites
            let datedIndices = orderedCloud.indices.filter { orderedCloud[$0].collectedAt > 0 }
            let sortedDated = datedIndices
                .map { (index: $0, item: orderedCloud[$0]) }
                .sorted { lhs, rhs in
                    if lhs.item.collectedAt != rhs.item.collectedAt {
                        return lhs.item.collectedAt > rhs.item.collectedAt
                    }
                    return lhs.index < rhs.index
                }
            for (slot, pair) in zip(datedIndices, sortedDated) {
                orderedCloud[slot] = pair.item
            }
            for fav in orderedCloud where seenFavIDs.insert(fav.series.id).inserted {
                var item = mergedProgress(for: fav.series) ?? Entry(series: fav.series)
                item.series = fillSeries(item.series, from: fav.series)
                item.favorite = true
                item.inCloud = true
                if fav.collectedAt > 0 {
                    item.favoritedAt = fav.collectedDate
                }
                mergedFavs.append(item)
            }
        }
        var localOnlyFavs: [Entry] = []
        for local in entries.values where local.favorite && seenFavIDs.insert(local.series.id).inserted {
            var item = mergedProgress(for: local.series) ?? local
            item.favorite = true
            localOnlyFavs.append(item)
        }
        localOnlyFavs.sort {
            let lhs = $0.favoritedAt ?? .distantPast
            let rhs = $1.favoritedAt ?? .distantPast
            if lhs != rhs { return lhs > rhs }
            let lhsWatch = $0.watchedAt ?? .distantPast
            let rhsWatch = $1.watchedAt ?? .distantPast
            if lhsWatch != rhsWatch { return lhsWatch > rhsWatch }
            return $0.series.title < $1.series.title
        }
        favorites = mergedFavs + localOnlyFavs

        // Recent history
        var mergedRecent: [Entry] = []
        var recentIdx: [String: Int] = [:]
        for local in entries.values where local.watchedAt != nil {
            var item = mergedProgress(for: local.series) ?? local
            item.favorite = local.favorite || (signedIn && cloudFavoriteIDs.contains(local.series.id))
            recentIdx[local.series.id] = mergedRecent.count
            mergedRecent.append(item)
        }
        if signedIn {
            for item in cloudHistory {
                if isCloudHistoryHidden(item) {
                    continue
                }
                if let idx = recentIdx[item.series.id] {
                    mergedRecent[idx].inCloud = true
                    mergedRecent[idx].series = fillSeries(mergedRecent[idx].series, from: item.series)
                } else {
                    let durationSec = item.durationMS > 0 ? Double(item.durationMS) / 1000.0 : nil
                    var entry = Entry(
                        series: item.series,
                        favorite: cloudFavoriteIDs.contains(item.series.id),
                        episodeID: item.episodeID.isEmpty ? nil : item.episodeID,
                        episodeIndex: item.episodeIndex > 0 ? item.episodeIndex : nil,
                        positions: item.episodeID.isEmpty ? [:] : [item.episodeID: item.positionSeconds],
                        duration: durationSec,
                        watchedAt: item.updatedDate,
                        inCloud: true
                    )
                    if entry.series.episodeCount == 0 && item.episodeCount > 0 {
                        entry.series.episodeCount = item.episodeCount
                    }
                    recentIdx[item.series.id] = mergedRecent.count
                    mergedRecent.append(entry)
                }
            }
        }
        recent = mergedRecent.sorted { ($0.watchedAt ?? .distantPast) > ($1.watchedAt ?? .distantPast) }

        // Reservations
        let upcoming = cloudUpcomingReservations.sorted {
            ($0.publishDate ?? .distantFuture) < ($1.publishDate ?? .distantFuture)
        }
        reservations = upcoming + cloudOnlineReservations
    }

    private func isCloudHistoryHidden(_ item: CloudProgressItem) -> Bool {
        if let hiddenAt = hiddenCloudHistory[item.series.id], item.updatedAt <= hiddenAt {
            return true
        }
        return false
    }

    func hasWatched(_ seriesID: String) -> Bool {
        if entries[seriesID]?.watchedAt != nil { return true }
        if signedIn, let cloud = cloudHistoryBySeries[seriesID], !isCloudHistoryHidden(cloud) {
            return true
        }
        return false
    }

    func isReserved(_ seriesID: String) -> Bool {
        guard signedIn else { return false }
        return cloudUpcomingReservations.contains { $0.series.id == seriesID }
            || cloudOnlineReservations.contains { $0.series.id == seriesID }
    }

    func entry(for series: Series) -> Entry? {
        var result = mergedProgress(for: series)
        if signedIn && cloudFavoriteIDs.contains(series.id) {
            if result == nil {
                result = Entry(series: series, favorite: true, inCloud: true)
            } else {
                result?.favorite = true
                result?.inCloud = true
            }
        }
        return result
    }

    func restoreSession() async {
        guard !sessionChecked else { return }
        sessionChecked = true
        do {
            let state: AccountStateDTO = try await HongguoAPI.call(Request(action: "account_state"))
            reportCooldownSec = state.reportCooldownSec ?? 0
            if state.signedIn {
                signedIn = true
                account = state.account
                await refreshCloud()
                return
            }
        } catch {
            // Anonymous mode stays ready even if reading saved account fails.
        }
        await hydrateMissingCovers()
    }

    func completeLogin(with account: HongguoAccount) {
        sessionGeneration += 1
        authRevision += 1
        sessionChecked = true
        self.account = account
        self.signedIn = true
        self.cloudError = nil
        self.reportCooldownSec = 0
        Task { await refreshCloud() }
    }

    func refreshCloud() async {
        guard signedIn else { return }
        let gen = sessionGeneration
        cloudSyncing = true
        cloudError = nil
        defer { if sessionGeneration == gen { cloudSyncing = false } }

        async let profileResult: Result<HongguoAccount, Error> = {
            do { return .success(try await HongguoAPI.call(Request(action: "account_profile"))) }
            catch { return .failure(error) }
        }()
        async let historyResult: Result<[CloudProgressItem], Error> = {
            do { return .success(try await HongguoAPI.items(Request(action: "cloud_history"))) }
            catch { return .failure(error) }
        }()
        async let favResult: Result<[CloudFavoriteItem], Error> = {
            do { return .success(try await HongguoAPI.items(Request(action: "cloud_favorites"))) }
            catch { return .failure(error) }
        }()
        async let resvResult: Result<CloudReservationsDTO, Error> = {
            do { return .success(try await HongguoAPI.call(Request(action: "cloud_reservations"))) }
            catch { return .failure(error) }
        }()

        let (profile, history, favs, resv) = await (profileResult, historyResult, favResult, resvResult)
        guard sessionGeneration == gen else { return }

        var errors: [String] = []
        switch profile {
        case .success(let acc):
            self.account = acc
        case .failure(let err):
            if !(err is CancellationError) { errors.append(err.localizedDescription) }
        }
        switch history {
        case .success(let list):
            self.cloudHistory = list
            self.cloudHistoryBySeries = Dictionary(uniqueKeysWithValues: list.map { ($0.series.id, $0) })
        case .failure(let err):
            if !(err is CancellationError) { errors.append(err.localizedDescription) }
        }
        switch favs {
        case .success(let list):
            self.cloudFavorites = list
            self.cloudFavoriteIDs = Set(list.map(\.series.id))
        case .failure(let err):
            if !(err is CancellationError) { errors.append(err.localizedDescription) }
        }
        switch resv {
        case .success(let dto):
            self.cloudUpcomingReservations = dto.upcoming ?? []
            self.cloudOnlineReservations = dto.online ?? []
        case .failure(let err):
            if !(err is CancellationError) { errors.append(err.localizedDescription) }
        }
        self.cloudError = errors.first
        if let state: AccountStateDTO = try? await HongguoAPI.call(Request(action: "account_state")),
           sessionGeneration == gen {
            self.reportCooldownSec = state.reportCooldownSec ?? 0
        }
        rebuildMergedLists()
        Task { await hydrateMissingCovers() }
    }

    func logout() async -> String? {
        sessionGeneration += 1
        authRevision += 1
        uploadTask?.cancel()
        uploadTask = nil
        retryUploadTask?.cancel()
        retryUploadTask = nil
        uploadBusy = false
        pendingUploads.removeAll()
        lastUploadAt = .distantPast
        lastUploadPos = -1
        lastUploadEp = ""

        signedIn = false
        account = nil
        cloudFavorites = []
        cloudFavoriteIDs = []
        cloudHistory = []
        cloudHistoryBySeries = [:]
        cloudUpcomingReservations = []
        cloudOnlineReservations = []
        cloudSyncing = false
        cloudError = nil
        reportCooldownSec = 0
        reservingIDs = []
        deletingReservationIDs = []
        rebuildMergedLists()

        do {
            let _: Bool = try await HongguoAPI.call(Request(action: "account_logout"))
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    func toggle(_ series: Series) {
        let currentlyFavorite = entry(for: series)?.favorite == true
        let nextFavorite = !currentlyFavorite
        let now = Date()
        var entry = entries[series.id] ?? Entry(series: series)
        entry.series = mergeSeries(existing: entry.series, incoming: series)
        entry.favorite = nextFavorite
        if nextFavorite {
            entry.favoritedAt = now
        } else {
            entry.favoritedAt = nil
        }
        if !entry.favorite && entry.watchedAt == nil {
            entries.removeValue(forKey: series.id)
        } else {
            entries[series.id] = entry
        }
        save()

        guard signedIn, !series.id.isEmpty else {
            rebuildMergedLists()
            return
        }
        let gen = sessionGeneration
        let previousFavs = cloudFavorites
        if !nextFavorite {
            cloudFavorites.removeAll { $0.series.id == series.id }
            cloudFavoriteIDs.remove(series.id)
        } else {
            cloudFavorites.removeAll { $0.series.id == series.id }
            cloudFavorites.insert(
                CloudFavoriteItem(series: series, collectedAt: Int64(now.timeIntervalSince1970)),
                at: 0
            )
            cloudFavoriteIDs.insert(series.id)
        }
        rebuildMergedLists()
        Task {
            do {
                let updated: [CloudFavoriteItem] = try await HongguoAPI.items(
                    Request(action: "cloud_set_favorite", seriesID: series.id, add: nextFavorite)
                )
                guard sessionGeneration == gen else { return }
                cloudFavorites = updated
                cloudFavoriteIDs = Set(updated.map(\.series.id))
                cloudError = nil
                rebuildMergedLists()
            } catch {
                guard sessionGeneration == gen else { return }
                cloudFavorites = previousFavs
                cloudFavoriteIDs = Set(previousFavs.map(\.series.id))
                cloudError = error.localizedDescription
                rebuildMergedLists()
            }
        }
    }

    func record(_ series: Series, _ episode: Episode, seconds: Double, duration: Double = 0, force: Bool = false, finished: Bool = false) {
        guard seconds.isFinite && seconds >= 0 else { return }
        let now = Date()
        let previousHead = recent.first
        let sameHeadAndEpisode = previousHead?.series.id == series.id && previousHead?.episodeIndex == episode.index
        var entry = entries[series.id] ?? Entry(series: series)
        entry.series = mergeSeries(existing: entry.series, incoming: series)
        entry.episodeID = episode.id
        entry.episodeIndex = episode.index
        entry.positions[episode.id] = seconds
        let resolvedDuration = duration > 0 ? duration : episode.seconds
        if resolvedDuration > 0 {
            entry.duration = resolvedDuration
        }
        let nearEnd = resolvedDuration > 0 && seconds >= resolvedDuration - 5
        let playedThrough = finished || nearEnd
        if playedThrough && !episode.id.isEmpty {
            entry.completedEpisodes.insert(episode.id)
        }
        if entry.series.episodeCount > 0 && episode.index > 0 {
            if episode.index < entry.series.episodeCount {
                entry.finished = false
            } else if playedThrough {
                entry.finished = true
            }
        } else if playedThrough {
            entry.finished = true
        }
        entry.watchedAt = now
        entries[series.id] = entry
        if hiddenCloudHistory.removeValue(forKey: series.id) != nil {
            saveHiddenCloudHistory()
        }
        for old in entries.values
            .compactMap({ e in e.watchedAt.map { (e, $0) } })
            .sorted(by: { $0.1 > $1.1 })
            .map(\.0)
            .filter({ !$0.favorite })
            .dropFirst(200) {
            entries.removeValue(forKey: old.id)
        }
        save()
        if !sameHeadAndEpisode || force {
            rebuildMergedLists()
        }

        guard signedIn, !series.id.isEmpty, episode.index > 0 else { return }
        let moved = lastUploadEp != episode.id || abs(seconds - lastUploadPos) >= Self.cloudUploadMinDelta
        if !force && (now.timeIntervalSince(lastUploadAt) < Self.cloudUploadInterval || !moved) {
            return
        }
        if force && !finished && lastUploadEp == episode.id && abs(seconds - lastUploadPos) < 1 {
            return
        }
        lastUploadAt = now
        lastUploadPos = seconds
        lastUploadEp = episode.id

        let existingBookType = cloudHistoryBySeries[series.id]?.bookType ?? 0
        let contentType = episode.resolvedContentType > 0 ? episode.resolvedContentType : series.resolvedContentType
        let upload = PendingUpload(
            series: series,
            episodeID: episode.id,
            episodeIndex: episode.index,
            position: seconds,
            duration: duration > 0 ? duration : episode.seconds,
            contentType: contentType,
            bookType: existingBookType,
            updatedAt: now
        )
        enqueueCloudUpload(upload)
    }

    func reserve(_ series: Series) async throws {
        guard signedIn else { throw HongguoError(message: "请先登录 MuYbaby 账号") }
        guard !series.id.isEmpty, !reservingIDs.contains(series.id) else { return }
        reservingIDs.insert(series.id)
        defer { reservingIDs.remove(series.id) }
        let _: Bool = try await HongguoAPI.call(Request(action: "cloud_reserve", seriesID: series.id))
        await refreshCloud()
    }

    func deleteReservation(_ item: CloudReservationItem) async {
        guard signedIn else { return }
        let deleteID = item.deleteID
        guard !deleteID.isEmpty, !deletingReservationIDs.contains(item.id) else { return }
        let gen = sessionGeneration
        deletingReservationIDs.insert(item.id)
        defer { deletingReservationIDs.remove(item.id) }

        let previousUpcoming = cloudUpcomingReservations
        let previousOnline = cloudOnlineReservations
        if item.online {
            cloudOnlineReservations.removeAll { $0.id == item.id || $0.deleteID == deleteID }
        } else {
            cloudUpcomingReservations.removeAll { $0.id == item.id || $0.deleteID == deleteID }
        }
        rebuildMergedLists()

        do {
            let updated: [CloudReservationItem] = try await HongguoAPI.items(
                Request(action: "cloud_delete_reservations", itemIDs: [deleteID], online: item.online)
            )
            guard sessionGeneration == gen else { return }
            if item.online {
                cloudOnlineReservations = updated
            } else {
                cloudUpcomingReservations = updated
            }
            cloudError = nil
            rebuildMergedLists()
        } catch {
            guard sessionGeneration == gen else { return }
            cloudUpcomingReservations = previousUpcoming
            cloudOnlineReservations = previousOnline
            cloudError = error.localizedDescription
            rebuildMergedLists()
        }
    }

    /// Caches multi-season sibling IDs so favorite playback resumes the latest
    /// watched season (#937).
    func rememberSeasons(_ seasons: [Season]) {
        let ids = Set(seasons.map(\.id).filter { !$0.isEmpty })
        guard ids.count > 1 else { return }
        for id in ids {
            seasonLinks[id, default: []].formUnion(ids)
        }
    }

    /// Resolves a favorited series to the most recently watched season across
    /// linked seasons or matching explicit season titles (#937).
    func resumeTarget(for series: Series) -> Series {
        guard !series.id.isEmpty else { return series }
        var candidates: [String: Entry] = [:]
        for item in recent where (item.episodeIndex ?? 0) > 0 && !item.series.id.isEmpty {
            candidates[item.series.id] = item
        }
        var best = candidates[series.id]
        func consider(_ id: String) {
            guard let item = candidates[id] else { return }
            if let current = best {
                if (item.watchedAt ?? .distantPast) > (current.watchedAt ?? .distantPast) {
                    best = item
                }
            } else {
                best = item
            }
        }
        if let linked = seasonLinks[series.id] {
            for id in linked { consider(id) }
        }
        let targetBase = Self.seasonBase(title: series.title)
        if !targetBase.base.isEmpty {
            for (id, item) in candidates {
                let other = Self.seasonBase(title: item.series.title)
                if other.base == targetBase.base && (targetBase.explicit || other.explicit) {
                    consider(id)
                }
            }
        }
        return best?.series ?? series
    }

    private static let seasonSuffixRegex: NSRegularExpression? = try? NSRegularExpression(
        pattern: #"(?i)\s*[(（【]?\s*(第\s*[0-9一二三四五六七八九十百两]+\s*季|season\s*\d+|s\d+)\s*[)）】]?$"#
    )

    private static func seasonBase(title: String) -> (base: String, explicit: Bool) {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, let regex = seasonSuffixRegex else { return ("", false) }
        let range = NSRange(trimmed.startIndex..<trimmed.endIndex, in: trimmed)
        let stripped = regex.stringByReplacingMatches(in: trimmed, options: [], range: range, withTemplate: "")
        let cleaned = stripped
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "《》"))
        return (cleaned, stripped != trimmed)
    }

    func removeHistory(_ series: Series) {
        removeHistories([series.id])
    }

    func removeHistories(_ seriesIDs: Set<String>) {
        guard !seriesIDs.isEmpty else { return }
        var changedHidden = false
        let nowSec = Int64(Date().timeIntervalSince1970)
        for id in seriesIDs {
            if var entry = entries[id] {
                if entry.favorite {
                    entry.watchedAt = nil
                    entry.episodeID = nil
                    entry.episodeIndex = nil
                    entry.positions = [:]
                    entry.duration = nil
                    entry.finished = nil
                    entries[id] = entry
                } else {
                    entries.removeValue(forKey: id)
                }
            }
            if signedIn || cloudHistoryBySeries[id] != nil {
                hiddenCloudHistory[id] = max(cloudHistoryBySeries[id]?.updatedAt ?? 0, nowSec)
                changedHidden = true
            }
        }
        save()
        if changedHidden { saveHiddenCloudHistory() }
        rebuildMergedLists()
    }

    func removeFavorites(_ seriesIDs: Set<String>) {
        guard !seriesIDs.isEmpty else { return }
        for id in seriesIDs {
            if var entry = entries[id] {
                entry.favorite = false
                if entry.watchedAt == nil {
                    entries.removeValue(forKey: id)
                } else {
                    entries[id] = entry
                }
            }
        }
        save()
        guard signedIn else {
            rebuildMergedLists()
            return
        }
        let gen = sessionGeneration
        let idsToSync = seriesIDs.filter { cloudFavoriteIDs.contains($0) }
        cloudFavorites.removeAll { seriesIDs.contains($0.series.id) }
        cloudFavoriteIDs.subtract(seriesIDs)
        rebuildMergedLists()
        guard !idsToSync.isEmpty else { return }
        Task {
            var latest: [CloudFavoriteItem]?
            for id in idsToSync {
                guard sessionGeneration == gen else { return }
                if let updated: [CloudFavoriteItem] = try? await HongguoAPI.items(
                    Request(action: "cloud_set_favorite", seriesID: id, add: false)
                ) {
                    latest = updated
                }
            }
            guard sessionGeneration == gen, let latest else { return }
            cloudFavorites = latest
            cloudFavoriteIDs = Set(latest.map(\.series.id))
            rebuildMergedLists()
        }
    }

    private func saveHiddenCloudHistory() {
        if let data = try? JSONEncoder().encode(hiddenCloudHistory) {
            defaults.set(data, forKey: hiddenCloudHistoryKey)
        }
    }

    private func mergedProgress(for series: Series) -> Entry? {
        let local = entries[series.id]
        guard signedIn, let cloud = cloudHistoryBySeries[series.id], cloud.episodeIndex > 0,
              !isCloudHistoryHidden(cloud) else {
            return local
        }
        // Prevent stale/undated cloud records from overriding newer local timestamps (#562).
        if let local, let localDate = local.watchedAt {
            if cloud.updatedAt <= 0 || !(cloud.updatedDate > localDate) {
                var out = local
                out.inCloud = true
                return out
            }
        }
        // Preserve existing per-episode positions & completed set when merging cloud (#839).
        var out = local ?? Entry(series: series)
        out.series = fillSeries(out.series, from: cloud.series)
        if out.series.episodeCount == 0 && cloud.episodeCount > 0 {
            out.series.episodeCount = cloud.episodeCount
        }
        out.episodeID = cloud.episodeID.isEmpty ? out.episodeID : cloud.episodeID
        out.episodeIndex = cloud.episodeIndex
        if !cloud.episodeID.isEmpty {
            out.positions[cloud.episodeID] = cloud.positionSeconds
        }
        if cloud.durationMS > 0 {
            let dur = Double(cloud.durationMS) / 1000.0
            out.duration = dur
            if !cloud.episodeID.isEmpty && cloud.positionSeconds >= dur - 5 {
                out.completedEpisodes.insert(cloud.episodeID)
                if out.series.episodeCount > 0 && cloud.episodeIndex >= out.series.episodeCount {
                    out.finished = true
                }
            }
        }
        out.watchedAt = cloud.updatedDate
        out.inCloud = true
        return out
    }

    private func mergeSeries(existing: Series, incoming: Series) -> Series {
        var out = existing
        if !incoming.id.isEmpty { out.id = incoming.id }
        if !incoming.title.isEmpty { out.title = incoming.title }
        if !incoming.coverURL.isEmpty &&
            (out.coverURL.isEmpty || !PosterLoader.isSignedURLExpired(incoming.coverURL)) {
            out.coverURL = incoming.coverURL
        }
        if !incoming.abstract.isEmpty { out.abstract = incoming.abstract }
        if !incoming.score.isEmpty { out.score = incoming.score }
        if !incoming.category.isEmpty { out.category = incoming.category }
        if !incoming.statusText.isEmpty { out.statusText = incoming.statusText }
        if incoming.episodeCount > 0 { out.episodeCount = incoming.episodeCount }
        if incoming.releaseStatus != 0 { out.releaseStatus = incoming.releaseStatus }
        if let tags = incoming.tags, !tags.isEmpty { out.tags = tags }
        if let actors = incoming.actors, !actors.isEmpty { out.actors = actors }
        if let ct = incoming.contentType, ct > 0 { out.contentType = ct }
        if let fc = incoming.followCount, fc > 0 { out.followCount = fc }
        return out
    }

    private func fillSeries(_ base: Series, from extra: Series) -> Series {
        var out = base
        if out.title.isEmpty { out.title = extra.title }
        if !extra.coverURL.isEmpty &&
            (out.coverURL.isEmpty || PosterLoader.isSignedURLExpired(out.coverURL) || !PosterLoader.isSignedURLExpired(extra.coverURL)) {
            out.coverURL = extra.coverURL
        }
        if out.abstract.isEmpty { out.abstract = extra.abstract }
        if out.score.isEmpty { out.score = extra.score }
        if out.episodeCount == 0 { out.episodeCount = extra.episodeCount }
        if out.contentType == nil || out.contentType == 0 { out.contentType = extra.contentType }
        if (out.followCount ?? 0) <= 0, let fc = extra.followCount, fc > 0 { out.followCount = fc }
        return out
    }

    /// Backfills missing or expired cover URLs for saved history/favorites using series_batch.
    func hydrateMissingCovers() async {
        var needIDs: [String] = []
        var seen: Set<String> = []
        for item in recent + favorites {
            let id = item.series.id
            guard !id.isEmpty, !id.hasPrefix("reservation:"),
                  !hydratedCoverIDs.contains(id), seen.insert(id).inserted else { continue }
            let url = item.series.coverURL
            let needsCover = url.isEmpty || (PosterLoader.cached(url) == nil && PosterLoader.isSignedURLExpired(url))
            if needsCover {
                needIDs.append(id)
            }
        }
        guard !needIDs.isEmpty else { return }
        hydratedCoverIDs.formUnion(needIDs)

        var updatedAny = false
        for start in stride(from: 0, to: needIDs.count, by: 20) {
            guard !Task.isCancelled else { return }
            let batch = Array(needIDs[start..<min(start + 20, needIDs.count)])
            guard let details: [Series] = try? await HongguoAPI.items(
                Request(action: "series_batch", seriesIDs: batch)
            ) else { continue }
            for detail in details where !detail.id.isEmpty && !detail.coverURL.isEmpty {
                if var local = entries[detail.id] {
                    local.series = mergeSeries(existing: local.series, incoming: detail)
                    entries[detail.id] = local
                    updatedAny = true
                }
                if let cloud = cloudHistoryBySeries[detail.id] {
                    let healed = CloudProgressItem(
                        series: mergeSeries(existing: cloud.series, incoming: detail),
                        episodeID: cloud.episodeID,
                        episodeIndex: cloud.episodeIndex,
                        positionMS: cloud.positionMS,
                        durationMS: cloud.durationMS,
                        updatedAt: cloud.updatedAt,
                        episodeCount: max(cloud.episodeCount, detail.episodeCount),
                        bookType: cloud.bookType
                    )
                    cloudHistoryBySeries[detail.id] = healed
                    if let idx = cloudHistory.firstIndex(where: { $0.series.id == detail.id }) {
                        cloudHistory[idx] = healed
                    }
                    updatedAny = true
                }
                if let idx = cloudFavorites.firstIndex(where: { $0.series.id == detail.id }) {
                    let fav = cloudFavorites[idx]
                    cloudFavorites[idx] = CloudFavoriteItem(
                        series: mergeSeries(existing: fav.series, incoming: detail),
                        collectedAt: fav.collectedAt
                    )
                    updatedAny = true
                }
            }
        }
        if updatedAny {
            save()
            rebuildMergedLists()
        }
    }

    private func enqueueCloudUpload(_ item: PendingUpload) {
        // Coalesce waiting updates per series and send sequentially (#83).
        if uploadBusy {
            if let idx = pendingUploads.firstIndex(where: { $0.series.id == item.series.id }) {
                pendingUploads[idx] = item
            } else {
                pendingUploads.append(item)
            }
            return
        }
        sendCloudUpload(item)
    }

    private func sendCloudUpload(_ item: PendingUpload) {
        let gen = sessionGeneration
        uploadBusy = true
        uploadTask = Task {
            let req = Request(
                action: "cloud_upload_progress",
                seriesID: item.series.id,
                episodeID: item.episodeID,
                title: item.series.title,
                coverURL: item.series.coverURL,
                episodeIndex: item.episodeIndex,
                episodeCount: item.series.episodeCount,
                positionMS: Int64(max(0, item.position) * 1000),
                durationMS: Int64(max(0, item.duration) * 1000),
                bookType: item.bookType,
                contentType: item.contentType
            )
            let ok: Bool
            do {
                ok = try await HongguoAPI.call(req)
            } catch {
                ok = false
            }
            guard sessionGeneration == gen else { return }
            uploadBusy = false
            uploadTask = nil
            if ok {
                reportCooldownSec = 0
                let updated = CloudProgressItem(
                    series: item.series,
                    episodeID: item.episodeID,
                    episodeIndex: item.episodeIndex,
                    positionMS: Int64(max(0, item.position) * 1000),
                    durationMS: Int64(max(0, item.duration) * 1000),
                    updatedAt: Int64(item.updatedAt.timeIntervalSince1970),
                    episodeCount: item.series.episodeCount,
                    bookType: item.bookType
                )
                cloudHistoryBySeries[item.series.id] = updated
                cloudHistory.removeAll { $0.series.id == item.series.id }
                cloudHistory.insert(updated, at: 0)
                rebuildMergedLists()
            } else {
                if let state: AccountStateDTO = try? await HongguoAPI.call(Request(action: "account_state")),
                   sessionGeneration == gen {
                    reportCooldownSec = state.reportCooldownSec ?? 0
                }
                if reportCooldownSec == 0 && item.retries < 2 &&
                    !pendingUploads.contains(where: { $0.series.id == item.series.id }) {
                    var retryItem = item
                    retryItem.retries += 1
                    let delaySec = retryItem.retries * 2
                    retryUploadTask?.cancel()
                    retryUploadTask = Task { @MainActor [weak self] in
                        do { try await Task.sleep(for: .seconds(delaySec)) } catch { return }
                        guard let self, self.sessionGeneration == gen, self.signedIn else { return }
                        self.enqueueCloudUpload(retryItem)
                    }
                }
            }
            if !pendingUploads.isEmpty {
                let next = pendingUploads.removeFirst()
                sendCloudUpload(next)
            }
        }
    }

    private func save() {
        if let data = try? JSONEncoder().encode(entries) { defaults.set(data, forKey: key) }
    }
}
