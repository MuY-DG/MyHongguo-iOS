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

    enum CodingKeys: String, CodingKey {
        case id = "ID", title = "Title", coverURL = "CoverURL", abstract = "Abstract"
        case score = "Score", category = "Category", statusText = "StatusText"
        case episodeCount = "EpisodeCount", releaseStatus = "ReleaseStatus", tags = "Tags", actors = "Actors"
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

    enum CodingKeys: String, CodingKey { case id = "ID", index = "Index", title = "Title", duration = "Duration" }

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

    var series: Series {
        Series(id: id, title: title, coverURL: coverURL, statusText: statusText,
               episodeCount: episodeCount, releaseStatus: releaseStatus)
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
    var id: String { value }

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

@MainActor
final class WatchLibrary: ObservableObject {
    struct Entry: Codable, Identifiable {
        var series: Series
        var favorite = false
        var episodeID: String?
        var episodeIndex: Int?
        var positions: [String: Double] = [:]
        var watchedAt: Date?
        var id: String { series.id }
    }

    private let defaults: UserDefaults
    private let key = "watchLibrary"
    @Published private var entries: [String: Entry]

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        entries = defaults.data(forKey: key)
            .flatMap { try? JSONDecoder().decode([String: Entry].self, from: $0) } ?? [:]
    }

    var favorites: [Entry] {
        entries.values.filter(\.favorite).sorted { $0.series.title < $1.series.title }
    }

    var recent: [Entry] {
        entries.values.compactMap { entry in
            entry.watchedAt.map { (entry, $0) }
        }.sorted { $0.1 > $1.1 }.map(\.0)
    }

    func entry(for series: Series) -> Entry? { entries[series.id] }

    func toggle(_ series: Series) {
        var entry = entries[series.id] ?? Entry(series: series)
        entry.series = series
        entry.favorite.toggle()
        if !entry.favorite && entry.watchedAt == nil {
            entries.removeValue(forKey: series.id)
        } else {
            entries[series.id] = entry
        }
        save()
    }

    func record(_ series: Series, _ episode: Episode, seconds: Double) {
        guard seconds.isFinite && seconds >= 0 else { return }
        var entry = entries[series.id] ?? Entry(series: series)
        entry.series = series
        entry.episodeID = episode.id
        entry.episodeIndex = episode.index
        entry.positions[episode.id] = seconds
        entry.watchedAt = Date()
        entries[series.id] = entry
        for old in recent.filter({ !$0.favorite }).dropFirst(200) {
            entries.removeValue(forKey: old.id)
        }
        save()
    }

    func removeHistory(_ series: Series) {
        guard var entry = entries[series.id] else { return }
        if entry.favorite {
            entry.watchedAt = nil
            entry.episodeID = nil
            entry.episodeIndex = nil
            entry.positions = [:]
            entries[series.id] = entry
        } else {
            entries.removeValue(forKey: series.id)
        }
        save()
    }

    private func save() {
        if let data = try? JSONEncoder().encode(entries) { defaults.set(data, forKey: key) }
    }
}
