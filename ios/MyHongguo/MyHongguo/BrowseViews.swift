import SwiftUI
import UIKit

@MainActor
final class BrowseStore: ObservableObject {
    enum ReleaseKindFilter: String, CaseIterable {
        case all = "全部"
        case drama = "真人剧"
        case comic = "漫剧"

        var emptyTitle: String {
            switch self {
            case .all: return "当天暂无上新剧集"
            case .drama: return "当天暂无真人剧上新"
            case .comic: return "当天暂无漫剧上新"
            }
        }

        func matches(contentType: Int) -> Bool {
            switch self {
            case .all: return true
            case .comic: return contentType == Series.motionComicType
            case .drama: return contentType > 0 && contentType != Series.motionComicType && contentType != Series.pugcType
            }
        }
    }

    struct FeedState {
        var items: [Series] = []
        var cursor: String? = nil
        var hasMore = false
        var loading = false
        var error: String? = nil
        var fetchedAt: Date? = nil
        var loadedOnce = false
    }

    private struct DiscoveryPrefetch {
        var items: [Series] = []
        var cursor: String? = nil
        var hasMore = false
    }

    static let sections = ["推荐", "真人剧", "漫剧", "分类", "上新"]
    private static let cacheTTL: TimeInterval = 10 * 60
    private static let hydrateBatchSize = 10
    private static let discoveryPrefetchTarget = 12
    private static let releaseFilterMinVisible = 12
    private static let releaseFilterMaxAutoPages = 6

    @Published var section = "推荐"
    @Published private(set) var discoveries: [String: FeedState] = [:]

    @Published private(set) var filterRows: [FilterRow] = []
    @Published var selectedFilters: [String: String] = [:]
    @Published private(set) var filtersReady = false
    @Published private(set) var filtersLoading = false
    @Published private(set) var filtersError: String? = nil
    @Published private(set) var categoryFeeds: [String: FeedState] = [:]

    @Published private(set) var releaseDays: [ReleaseDay] = []
    @Published var selectedDate = ""
    @Published var releaseKind: ReleaseKindFilter = .all
    @Published private(set) var releaseFeeds: [String: FeedState] = [:]
    @Published private(set) var releaseHydrating = false

    private var inFlightDiscovery: Set<String> = []
    private var prefetchingDiscovery: Set<String> = []
    private var discoveryBuffer: [String: DiscoveryPrefetch] = [:]
    private var inFlightCategory: Set<String> = []
    private var inFlightRelease: Set<String> = []
    private var discoveryGen: [String: Int] = [:]
    private var releaseContentTypes: [String: Int] = [:]
    private var releaseHydrateGen: [String: Int] = [:]
    private var releaseAutoPages: [String: Int] = [:]

    var activeDateID: String {
        if !selectedDate.isEmpty { return selectedDate }
        return releaseDays.first(where: \.selected)?.id ?? releaseDays.first?.id ?? ""
    }

    var currentFilterKey: String {
        selectedFilters.keys.sorted().map { "\($0)=\(selectedFilters[$0] ?? "")" }.joined(separator: "&")
    }

    var activeFilterSummary: String {
        var labels: [String] = []
        for row in filterRows {
            let value = selectedFilters[row.id] ?? ""
            if let option = row.options?.first(where: { $0.value == value }), !option.name.isEmpty {
                labels.append(option.name)
            }
        }
        return labels.isEmpty ? "全部筛选" : labels.joined(separator: " · ")
    }

    var currentFeedState: FeedState {
        switch section {
        case "分类":
            return categoryFeeds[currentFilterKey] ?? FeedState()
        case "上新":
            return releaseFeeds[activeDateID] ?? releaseFeeds[selectedDate] ?? FeedState()
        default:
            return discoveries[section] ?? FeedState()
        }
    }

    func prewarmAfterLaunch() async {
        do { try await Task.sleep(for: .milliseconds(2_200)) } catch { return }
        guard !Task.isCancelled else { return }
        await ensureDiscoveryLoaded(channel: "推荐")
    }

    func selectSection(_ name: String) {
        guard Self.sections.contains(name) else { return }
        section = name
        Task { await ensureCurrentLoaded() }
    }

    func selectFilter(rowID: String, value: String) {
        guard selectedFilters[rowID] != value else { return }
        selectedFilters[rowID] = value
        Task { await ensureCategoryLoaded() }
    }

    func selectReleaseDate(_ dateID: String) {
        guard dateID != activeDateID else { return }
        selectedDate = dateID
        releaseAutoPages[dateID] = 0
        Task {
            await ensureReleaseLoaded()
            scheduleReleaseKindEnrichment(for: dateID)
        }
    }

    func selectReleaseKind(_ kind: ReleaseKindFilter) {
        guard releaseKind != kind else { return }
        releaseKind = kind
        let key = activeDateID
        releaseAutoPages[key] = 0
        if kind != .all {
            scheduleReleaseKindEnrichment(for: key)
        }
    }

    var displayedReleaseItems: [Series] {
        let items = (releaseFeeds[activeDateID] ?? releaseFeeds[selectedDate])?.items ?? []
        guard releaseKind != .all else { return items }
        return items.filter { item in
            let ct = item.resolvedContentType > 0 ? item.resolvedContentType : (releaseContentTypes[item.id] ?? 0)
            return ct > 0 && releaseKind.matches(contentType: ct)
        }
    }

    func ensureCurrentLoaded(force: Bool = false) async {
        switch section {
        case "分类":
            if !filtersReady {
                await loadFilterPanel()
            }
            if filtersReady {
                await ensureCategoryLoaded(force: force)
            }
        case "上新":
            await ensureReleaseLoaded(force: force)
        default:
            await ensureDiscoveryLoaded(channel: section, force: force)
        }
    }

    func refreshCurrent() async {
        switch section {
        case "分类", "上新":
            await ensureCurrentLoaded(force: true)
        default:
            await refreshDiscovery(channel: section)
        }
    }

    /// Resets discovery feeds and cursors when account login state changes (#686)
    /// so signed-in and guest recommendation sessions never mix cursors.
    func resetDiscoveryForAccountChange() async {
        for channel in ["推荐", "真人剧", "漫剧"] {
            discoveryGen[channel, default: 0] += 1
        }
        discoveries.removeAll()
        discoveryBuffer.removeAll()
        prefetchingDiscovery.removeAll()
        if section != "分类" && section != "上新" {
            await ensureDiscoveryLoaded(channel: section, force: true)
        }
    }

    func loadMoreCurrent() async {
        switch section {
        case "分类":
            await loadMoreCategory()
        case "上新":
            await loadMoreRelease()
        default:
            await loadMoreDiscovery(channel: section)
        }
    }

    // MARK: - Discovery Channels (推荐 / 真人剧 / 漫剧)

    func ensureDiscoveryLoaded(channel: String, force: Bool = false) async {
        if !force, let existing = discoveries[channel], !existing.items.isEmpty,
           let fetched = existing.fetchedAt, Date().timeIntervalSince(fetched) < Self.cacheTTL {
            return
        }
        guard !inFlightDiscovery.contains(channel) else { return }
        await fetchDiscovery(channel: channel, reset: true)
    }

    /// Swaps pre-fetched unseen cards onto screen immediately (#904), falling
    /// back to a fresh feed only when no lookahead cards are buffered.
    func refreshDiscovery(channel: String) async {
        guard !inFlightDiscovery.contains(channel) else { return }
        if let buffered = discoveryBuffer.removeValue(forKey: channel), !buffered.items.isEmpty {
            discoveryGen[channel, default: 0] += 1
            let gen = discoveryGen[channel, default: 0]
            var state = FeedState()
            var seen: Set<String> = []
            state.items = buffered.items.filter { seen.insert($0.id).inserted }
            state.cursor = buffered.cursor
            state.hasMore = buffered.hasMore && !(buffered.cursor ?? "").isEmpty
            state.loading = false
            state.error = nil
            state.fetchedAt = Date()
            state.loadedOnce = true
            discoveries[channel] = state
            prewarmCovers(state.items)
            scheduleDiscoveryHydration(channel: channel, gen: gen, items: state.items)
            scheduleDiscoveryPrefetch(channel: channel, gen: gen)
            return
        }
        await fetchDiscovery(channel: channel, reset: true)
    }

    private func loadMoreDiscovery(channel: String) async {
        guard !inFlightDiscovery.contains(channel),
              var existing = discoveries[channel],
              !existing.loading else { return }
        if let buffered = discoveryBuffer.removeValue(forKey: channel), !buffered.items.isEmpty {
            var seen = Set(existing.items.map(\.id))
            let added = buffered.items.filter { seen.insert($0.id).inserted }
            existing.items.append(contentsOf: added)
            existing.cursor = buffered.cursor
            existing.hasMore = buffered.hasMore && !(buffered.cursor ?? "").isEmpty
            existing.error = nil
            existing.fetchedAt = Date()
            discoveries[channel] = existing
            prewarmCovers(added)
            let gen = discoveryGen[channel, default: 0]
            scheduleDiscoveryHydration(channel: channel, gen: gen, items: added)
            scheduleDiscoveryPrefetch(channel: channel, gen: gen)
            return
        }
        guard existing.hasMore, let cursor = existing.cursor, !cursor.isEmpty else { return }
        await fetchDiscovery(channel: channel, reset: false, cursor: cursor)
    }

    private func fetchDiscovery(channel: String, reset: Bool, cursor: String = "") async {
        inFlightDiscovery.insert(channel)
        if reset {
            discoveryGen[channel, default: 0] += 1
            discoveryBuffer.removeValue(forKey: channel)
        }
        let gen = discoveryGen[channel, default: 0]
        var state = discoveries[channel] ?? FeedState()
        state.loading = true
        state.error = nil
        discoveries[channel] = state
        defer { inFlightDiscovery.remove(channel) }

        do {
            let page: Page<Series> = try await HongguoAPI.call(
                Request(action: "discover", channel: channel, cursor: cursor)
            )
            guard discoveryGen[channel, default: 0] == gen else { return }
            var updated = discoveries[channel] ?? state
            let incoming = page.items ?? []
            apply(incoming: incoming, cursor: page.cursor, hasMore: page.hasMore,
                  previousCursor: cursor, reset: reset, to: &updated)
            discoveries[channel] = updated
            prewarmCovers(incoming)
            scheduleDiscoveryHydration(channel: channel, gen: gen, items: incoming)
            scheduleDiscoveryPrefetch(channel: channel, gen: gen)
        } catch {
            guard discoveryGen[channel, default: 0] == gen else { return }
            handleError(error, key: channel, map: &discoveries)
        }
    }

    private func scheduleDiscoveryHydration(channel: String, gen: Int, items: [Series]) {
        let missingScoreIDs = items.compactMap { item -> String? in
            guard !item.id.isEmpty,
                  item.score.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
            return item.id
        }
        guard !missingScoreIDs.isEmpty else { return }
        Task { [weak self] in
            await self?.hydrateDiscoveryMeta(channel: channel, gen: gen, ids: missingScoreIDs)
        }
    }

    /// Quietly fetches one screenful ahead in the same session so refreshing or
    /// scrolling feels instant without chaining pages indefinitely (#904).
    private func scheduleDiscoveryPrefetch(channel: String, gen: Int) {
        guard !prefetchingDiscovery.contains(channel),
              let state = discoveries[channel],
              state.hasMore, let startCursor = state.cursor, !startCursor.isEmpty else { return }
        let existingCount = discoveryBuffer[channel]?.items.count ?? 0
        guard existingCount < Self.discoveryPrefetchTarget else { return }

        prefetchingDiscovery.insert(channel)
        Task(priority: .utility) { [weak self] in
            guard let self else { return }
            defer { self.prefetchingDiscovery.remove(channel) }
            var cursor = self.discoveryBuffer[channel]?.cursor ?? startCursor
            var hasMore = self.discoveryBuffer[channel]?.hasMore ?? true
            var attempts = 0
            while hasMore, !cursor.isEmpty, attempts < 3 {
                guard !Task.isCancelled, self.discoveryGen[channel, default: 0] == gen else { return }
                let bufferedCount = self.discoveryBuffer[channel]?.items.count ?? 0
                if bufferedCount >= Self.discoveryPrefetchTarget || self.inFlightDiscovery.contains(channel) {
                    return
                }
                attempts += 1
                guard let page: Page<Series> = try? await HongguoAPI.call(
                    Request(action: "discover", channel: channel, cursor: cursor)
                ) else { return }
                guard !Task.isCancelled, self.discoveryGen[channel, default: 0] == gen else { return }

                let shownIDs = Set((self.discoveries[channel]?.items ?? []).map(\.id))
                var buf = self.discoveryBuffer[channel] ?? DiscoveryPrefetch(items: [], cursor: cursor, hasMore: hasMore)
                var bufIDs = Set(buf.items.map(\.id))
                let incoming = (page.items ?? []).filter { !shownIDs.contains($0.id) && bufIDs.insert($0.id).inserted }
                buf.items.append(contentsOf: incoming)
                let nextCursor = (page.hasMore && !page.cursor.isEmpty && page.cursor != cursor) ? page.cursor : nil
                buf.cursor = nextCursor
                buf.hasMore = nextCursor != nil
                self.discoveryBuffer[channel] = buf
                self.prewarmCovers(incoming)
                cursor = nextCursor ?? ""
                hasMore = buf.hasMore
            }
        }
    }

    /// Backfills missing Discover card heat/score (and episode/category metadata)
    /// via series_batch (#400). Hongguo's Discover feed omits hot_score while
    /// multi_video_detail returns it in 10-item batches.
    private func hydrateDiscoveryMeta(channel: String, gen: Int, ids: [String]) async {
        var uniqueIDs: [String] = []
        var seen: Set<String> = []
        for id in ids where seen.insert(id).inserted {
            uniqueIDs.append(id)
        }
        for start in stride(from: 0, to: uniqueIDs.count, by: Self.hydrateBatchSize) {
            guard !Task.isCancelled, discoveryGen[channel, default: 0] == gen else { return }
            let chunk = Array(uniqueIDs[start..<min(start + Self.hydrateBatchSize, uniqueIDs.count)])
            guard let details: [Series] = try? await HongguoAPI.items(
                Request(action: "series_batch", seriesIDs: chunk)
            ), !details.isEmpty else { continue }
            guard !Task.isCancelled, discoveryGen[channel, default: 0] == gen,
                  var state = discoveries[channel] else { return }
            let byID = Dictionary(uniqueKeysWithValues: details.filter { !$0.id.isEmpty }.map { ($0.id, $0) })
            var changed = false
            for idx in state.items.indices {
                guard let detail = byID[state.items[idx].id] else { continue }
                let merged = Self.mergeDiscoverMeta(base: state.items[idx], detail: detail)
                if merged != state.items[idx] {
                    state.items[idx] = merged
                    changed = true
                }
            }
            if changed {
                discoveries[channel] = state
            }
        }
    }

    private static func mergeDiscoverMeta(base: Series, detail: Series) -> Series {
        var out = base
        if out.score.isEmpty && !detail.score.isEmpty { out.score = detail.score }
        if out.episodeCount == 0 && detail.episodeCount > 0 { out.episodeCount = detail.episodeCount }
        if out.releaseStatus == 0 && detail.releaseStatus != 0 { out.releaseStatus = detail.releaseStatus }
        if out.statusText.isEmpty && !detail.statusText.isEmpty { out.statusText = detail.statusText }
        if out.category.isEmpty && !detail.category.isEmpty { out.category = detail.category }
        if (out.tags ?? []).isEmpty, let tags = detail.tags, !tags.isEmpty { out.tags = tags }
        if (out.actors ?? []).isEmpty, let actors = detail.actors, !actors.isEmpty { out.actors = actors }
        if out.resolvedContentType == 0, let ct = detail.contentType, ct > 0 { out.contentType = ct }
        if out.resolvedFollowCount <= 0, let fc = detail.followCount, fc > 0 { out.followCount = fc }
        return out
    }

    // MARK: - Category Filter Panel & Results (分类)

    func loadFilterPanel() async {
        guard !filtersLoading else { return }
        filtersLoading = true
        filtersError = nil
        defer { filtersLoading = false }
        do {
            let rows: [FilterRow] = try await HongguoAPI.items(Request(action: "filters"))
            filterRows = rows
            if selectedFilters.isEmpty {
                for row in rows {
                    selectedFilters[row.id] = row.options?.first(where: \.selected)?.value ?? ""
                }
            }
            filtersReady = true
        } catch {
            if !(error is CancellationError) {
                filtersError = error.localizedDescription
            }
        }
    }

    func ensureCategoryLoaded(force: Bool = false) async {
        guard filtersReady else { return }
        let key = currentFilterKey
        if !force, let existing = categoryFeeds[key], existing.loadedOnce,
           let fetched = existing.fetchedAt, Date().timeIntervalSince(fetched) < Self.cacheTTL {
            return
        }
        guard !inFlightCategory.contains(key) else { return }
        await fetchCategory(key: key, filters: selectedFilters, reset: true)
    }

    private func loadMoreCategory() async {
        let key = currentFilterKey
        guard !inFlightCategory.contains(key),
              let existing = categoryFeeds[key],
              !existing.loading, existing.hasMore, let cursor = existing.cursor, !cursor.isEmpty else { return }
        await fetchCategory(key: key, filters: selectedFilters, reset: false, cursor: cursor)
    }

    private func fetchCategory(key: String, filters: [String: String], reset: Bool, cursor: String = "") async {
        inFlightCategory.insert(key)
        var state = categoryFeeds[key] ?? FeedState()
        state.loading = true
        state.error = nil
        categoryFeeds[key] = state
        defer { inFlightCategory.remove(key) }

        do {
            let page: Page<Series> = try await HongguoAPI.call(
                Request(action: "category", channel: filters["genre"], cursor: cursor, selected: filters)
            )
            var updated = categoryFeeds[key] ?? state
            let incoming = page.items ?? []
            apply(incoming: incoming, cursor: page.cursor, hasMore: page.hasMore,
                  previousCursor: cursor, reset: reset, to: &updated)
            categoryFeeds[key] = updated
            prewarmCovers(incoming)
        } catch {
            handleError(error, key: key, map: &categoryFeeds)
        }
    }

    // MARK: - New Releases (上新)

    func ensureReleaseLoaded(force: Bool = false) async {
        let key = activeDateID
        if !force, let existing = releaseFeeds[key], existing.loadedOnce,
           let fetched = existing.fetchedAt, Date().timeIntervalSince(fetched) < Self.cacheTTL {
            return
        }
        guard !inFlightRelease.contains(key) else { return }
        await fetchRelease(dateKey: key, reset: true)
    }

    private func loadMoreRelease() async {
        let key = activeDateID
        guard !inFlightRelease.contains(key),
              let existing = releaseFeeds[key],
              !existing.loading, existing.hasMore, let cursor = existing.cursor, !cursor.isEmpty else { return }
        await fetchRelease(dateKey: key, reset: false, cursor: cursor)
    }

    private func fetchRelease(dateKey: String, reset: Bool, cursor: String = "") async {
        inFlightRelease.insert(dateKey)
        var state = releaseFeeds[dateKey] ?? FeedState()
        state.loading = true
        state.error = nil
        releaseFeeds[dateKey] = state
        defer { inFlightRelease.remove(dateKey) }

        do {
            let page: ReleasePage = try await HongguoAPI.call(
                Request(action: "new", cursor: cursor, date: dateKey)
            )
            if let days = page.days, !days.isEmpty {
                releaseDays = days
            }
            let resolvedKey = dateKey.isEmpty
                ? (releaseDays.first(where: \.selected)?.id ?? releaseDays.first?.id ?? "")
                : dateKey
            if selectedDate.isEmpty && !resolvedKey.isEmpty {
                selectedDate = resolvedKey
            }
            var updated = releaseFeeds[resolvedKey] ?? (resolvedKey == dateKey ? state : FeedState())
            let incoming = page.items ?? []
            for item in incoming where !item.id.isEmpty && item.resolvedContentType > 0 {
                releaseContentTypes[item.id] = item.resolvedContentType
            }
            apply(incoming: incoming, cursor: page.cursor, hasMore: page.hasMore,
                  previousCursor: cursor, reset: reset, to: &updated)
            releaseFeeds[resolvedKey] = updated
            if resolvedKey != dateKey {
                releaseFeeds.removeValue(forKey: dateKey)
            }
            prewarmCovers(incoming)
            if releaseKind != .all {
                scheduleReleaseKindEnrichment(for: resolvedKey)
            }
        } catch {
            handleError(error, key: dateKey, map: &releaseFeeds)
        }
    }

    private func scheduleReleaseKindEnrichment(for dateKey: String) {
        guard releaseKind != .all, !dateKey.isEmpty, let state = releaseFeeds[dateKey] else { return }
        let missingIDs = state.items.compactMap { item -> String? in
            guard !item.id.isEmpty, item.resolvedContentType == 0, releaseContentTypes[item.id] == nil else {
                return nil
            }
            return item.id
        }
        if !missingIDs.isEmpty {
            releaseHydrateGen[dateKey, default: 0] += 1
            let gen = releaseHydrateGen[dateKey, default: 0]
            Task { [weak self] in
                await self?.hydrateReleaseContentTypes(dateKey: dateKey, gen: gen, ids: missingIDs)
            }
            return
        }
        maybeAutoLoadMoreReleases(for: dateKey)
    }

    private func hydrateReleaseContentTypes(dateKey: String, gen: Int, ids: [String]) async {
        releaseHydrating = true
        defer {
            if releaseHydrateGen[dateKey, default: 0] == gen {
                releaseHydrating = false
            }
        }
        for start in stride(from: 0, to: ids.count, by: Self.hydrateBatchSize) {
            guard !Task.isCancelled, releaseHydrateGen[dateKey, default: 0] == gen else { return }
            let chunk = Array(ids[start..<min(start + Self.hydrateBatchSize, ids.count)])
            let details: [Series] = (try? await HongguoAPI.items(
                Request(action: "series_batch", seriesIDs: chunk)
            )) ?? []
            guard !Task.isCancelled, releaseHydrateGen[dateKey, default: 0] == gen else { return }
            let byID = Dictionary(uniqueKeysWithValues: details.filter { !$0.id.isEmpty }.map { ($0.id, $0) })
            for id in chunk {
                if let detail = byID[id], detail.resolvedContentType > 0 {
                    releaseContentTypes[id] = detail.resolvedContentType
                } else if releaseContentTypes[id] == nil {
                    releaseContentTypes[id] = -1
                }
            }
            if var state = releaseFeeds[dateKey] {
                var changed = false
                for idx in state.items.indices {
                    let id = state.items[idx].id
                    if let detail = byID[id] {
                        let merged = Self.mergeDiscoverMeta(base: state.items[idx], detail: detail)
                        if merged != state.items[idx] {
                            state.items[idx] = merged
                            changed = true
                        }
                    }
                }
                if changed {
                    releaseFeeds[dateKey] = state
                }
            }
        }
        if releaseHydrateGen[dateKey, default: 0] == gen {
            maybeAutoLoadMoreReleases(for: dateKey)
        }
    }

    private func maybeAutoLoadMoreReleases(for dateKey: String) {
        guard releaseKind != .all, dateKey == activeDateID,
              let state = releaseFeeds[dateKey],
              state.hasMore, !state.loading, !inFlightRelease.contains(dateKey) else { return }
        guard displayedReleaseItems.count < Self.releaseFilterMinVisible else { return }
        let pages = releaseAutoPages[dateKey, default: 0]
        guard pages < Self.releaseFilterMaxAutoPages else { return }
        releaseAutoPages[dateKey] = pages + 1
        Task { [weak self] in
            await self?.loadMoreRelease()
        }
    }

    // MARK: - Helpers

    private func apply(incoming: [Series], cursor: String, hasMore: Bool,
                       previousCursor: String, reset: Bool, to state: inout FeedState) {
        if reset {
            var seen: Set<String> = []
            state.items = incoming.filter { seen.insert($0.id).inserted }
        } else {
            var seen = Set(state.items.map(\.id))
            for item in incoming where seen.insert(item.id).inserted {
                state.items.append(item)
            }
        }
        state.cursor = (hasMore && !cursor.isEmpty && cursor != previousCursor) ? cursor : nil
        state.hasMore = state.cursor != nil
        state.loading = false
        state.error = nil
        state.fetchedAt = Date()
        state.loadedOnce = true
    }

    private func handleError(_ error: Error, key: String, map: inout [String: FeedState]) {
        var state = map[key] ?? FeedState()
        state.loading = false
        if !(error is CancellationError) {
            state.error = error.localizedDescription
        }
        map[key] = state
    }

    private func prewarmCovers(_ items: [Series]) {
        for item in items.prefix(6) where !item.coverURL.isEmpty {
            let url = item.coverURL
            Task(priority: .utility) { await PosterLoader.prewarm(url) }
        }
    }
}

struct BrowseView: View {
    @ObservedObject var store: BrowseStore
    @Environment(\.colorScheme) private var scheme
    @State private var filtersExpanded = true

    private var pageBackground: Color {
        scheme == .dark ? Color(white: 0.08) : .white
    }

    private var ambientBackdrop: some View {
        ZStack(alignment: .top) {
            pageBackground
            LinearGradient(
                colors: scheme == .dark
                    ? [Color(red: 0.22, green: 0.12, blue: 0.10).opacity(0.65), pageBackground]
                    : [Color(red: 1.0, green: 0.94, blue: 0.91), Color(red: 0.99, green: 0.97, blue: 0.96), pageBackground],
                startPoint: .topLeading,
                endPoint: .bottom
            )
            .frame(height: 190)
        }
        .ignoresSafeArea()
    }

    var body: some View {
        ZStack(alignment: .top) {
            ambientBackdrop

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    searchBar
                    sectionTabs
                    sectionSubcontrols
                    sectionBody
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 28)
            }
            .scrollIndicators(.hidden)
            .refreshable {
                await store.refreshCurrent()
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task { await store.ensureCurrentLoaded() }
    }

    private var searchBar: some View {
        NavigationLink(value: Route.search(query: "")) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.secondary)
                Text("搜索短剧、漫剧或演员")
                    .font(.system(size: 14.5))
                    .foregroundStyle(.secondary)
                Spacer()
            }
            .padding(.horizontal, 14)
            .frame(height: 40)
            .background(
                scheme == .dark ? Color.white.opacity(0.09) : Color.white.opacity(0.92),
                in: Capsule()
            )
            .overlay(
                Capsule()
                    .strokeBorder(Color.primary.opacity(scheme == .dark ? 0.08 : 0.06), lineWidth: 0.5)
            )
            .shadow(color: Color.black.opacity(scheme == .dark ? 0 : 0.04), radius: 6, y: 2)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("搜索短剧、漫剧或演员")
    }

    private var sectionTabs: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 22) {
                ForEach(BrowseStore.sections, id: \.self) { name in
                    let selected = store.section == name
                    Button {
                        if selected && name != "分类" && name != "上新" {
                            Task { await store.refreshCurrent() }
                        } else {
                            withAnimation(.snappy(duration: 0.22)) {
                                store.selectSection(name)
                            }
                        }
                    } label: {
                        VStack(spacing: 5) {
                            Text(name)
                                .font(.system(size: selected ? 18 : 16, weight: selected ? .bold : .medium))
                                .foregroundStyle(selected ? Color.primary : .secondary)
                            Capsule()
                                .fill(selected ? HongguoStyle.coral : .clear)
                                .frame(width: 18, height: 3)
                        }
                        .frame(minHeight: 34)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            .padding(.horizontal, 2)
        }
    }

    @ViewBuilder
    private var sectionSubcontrols: some View {
        switch store.section {
        case "分类":
            categoryFilterCard
        case "上新":
            releaseDayStrip
        default:
            EmptyView()
        }
    }

    private var categoryFilterCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let error = store.filtersError {
                FailureView(message: error) {
                    Task { await store.ensureCurrentLoaded(force: true) }
                }
            } else if store.filtersLoading && !store.filtersReady {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text("加载筛选条件…").font(.footnote).foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
            } else if !store.filterRows.isEmpty {
                HStack(spacing: 8) {
                    Text(store.activeFilterSummary)
                        .font(.system(size: 12.5, weight: .medium))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    Spacer()
                    Button {
                        withAnimation(.snappy(duration: 0.22)) {
                            filtersExpanded.toggle()
                        }
                    } label: {
                        HStack(spacing: 3) {
                            Text(filtersExpanded ? "收起筛选" : "展开筛选")
                            Image(systemName: filtersExpanded ? "chevron.up" : "chevron.down")
                                .font(.system(size: 10, weight: .semibold))
                        }
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(HongguoStyle.coral)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }

                if filtersExpanded {
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(store.filterRows) { row in
                            HStack(alignment: .center, spacing: 8) {
                                if !row.name.isEmpty {
                                    Text(row.name)
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(.secondary)
                                        .frame(minWidth: 28, alignment: .leading)
                                }
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 6) {
                                        ForEach(row.options ?? []) { option in
                                            let selected = (store.selectedFilters[row.id] ?? "") == option.value
                                            theaterChip(option.name, selected: selected) {
                                                store.selectFilter(rowID: row.id, value: option.value)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(
            Color.primary.opacity(scheme == .dark ? 0.055 : 0.032),
            in: RoundedRectangle(cornerRadius: 14)
        )
    }

    @ViewBuilder
    private var releaseDayStrip: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !store.releaseDays.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(store.releaseDays) { day in
                            let selected = day.id == store.activeDateID
                            theaterChip(day.label, selected: selected) {
                                store.selectReleaseDate(day.id)
                            }
                        }
                    }
                }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(BrowseStore.ReleaseKindFilter.allCases, id: \.self) { kind in
                        theaterChip(kind.rawValue, selected: store.releaseKind == kind) {
                            store.selectReleaseKind(kind)
                        }
                    }
                }
            }
        }
    }

    private func theaterChip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        let activeFill = scheme == .dark
            ? HongguoStyle.coral.opacity(0.24)
            : Color(red: 1.0, green: 0.94, blue: 0.90)
        let activeInk = scheme == .dark
            ? HongguoStyle.warm
            : Color(red: 0.88, green: 0.35, blue: 0.16)
        let idleFill = Color.primary.opacity(scheme == .dark ? 0.08 : 0.05)
        return Button(action: action) {
            Text(title)
                .font(.system(size: 12.5, weight: selected ? .semibold : .medium))
                .foregroundStyle(selected ? activeInk : .primary.opacity(0.8))
                .padding(.horizontal, 11)
                .frame(height: 30)
                .background(selected ? activeFill : idleFill, in: RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    @ViewBuilder
    private var sectionBody: some View {
        let state = store.currentFeedState
        let isNewRelease = store.section == "上新"
        let items = isNewRelease ? store.displayedReleaseItems : state.items
        if store.section == "分类" && !store.filtersReady {
            EmptyView()
        } else if let error = state.error, items.isEmpty {
            FailureView(message: error) {
                Task { await store.ensureCurrentLoaded(force: true) }
            }
            .padding(.top, 28)
        } else if (state.loading || (isNewRelease && store.releaseHydrating)) && items.isEmpty {
            VStack(spacing: 12) {
                ProgressView()
                Text("正在加载\(store.section)…")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 72)
        } else if items.isEmpty && state.loadedOnce && !state.hasMore {
            EmptyState(title: isNewRelease ? store.releaseKind.emptyTitle : "暂无符合条件的剧集")
                .padding(.top, 48)
        } else {
            TheaterSeriesGrid(
                series: items,
                showComicBadge: store.section != "漫剧" && store.section != "真人剧" && !(isNewRelease && store.releaseKind != .all)
            )

            if state.hasMore {
                HStack {
                    Spacer()
                    if state.loading || (isNewRelease && store.releaseHydrating) {
                        ProgressView().controlSize(.small)
                    } else if let error = state.error {
                        Button("加载失败，点击重试（\(error)）") {
                            Task { await store.loadMoreCurrent() }
                        }
                        .font(.caption)
                        .foregroundStyle(HongguoStyle.coral)
                    } else {
                        Text("加载更多…")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                }
                .padding(.vertical, 12)
                .onAppear {
                    if state.error == nil {
                        Task { await store.loadMoreCurrent() }
                    }
                }
            } else if !items.isEmpty {
                Text("已展示全部内容")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
        }
    }
}

private struct TheaterSeriesGrid: View {
    let series: [Series]
    var showComicBadge = true

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 10, alignment: .top), count: 3)

    var body: some View {
        LazyVGrid(columns: columns, spacing: 16) {
            ForEach(series) { item in
                TheaterSeriesCard(series: item, showComicBadge: showComicBadge)
            }
        }
    }
}

private struct TheaterSeriesCard: View {
    let series: Series
    let showComicBadge: Bool
    @Environment(\.playSeries) private var playSeries

    private var isUpcoming: Bool { series.releaseStatus == 1 }

    private var topBadgeText: String? {
        if isUpcoming { return "待上线" }
        if showComicBadge && series.resolvedContentType == Series.motionComicType { return "漫剧" }
        return nil
    }

    private var coverFooterText: String {
        let score = series.score.trimmingCharacters(in: .whitespacesAndNewlines)
        if !score.isEmpty { return score }
        return series.status
    }

    private var subtitleText: String {
        let category = series.category.trimmingCharacters(in: .whitespacesAndNewlines)
        let status = series.status
        if !category.isEmpty {
            if !series.score.isEmpty && !status.isEmpty {
                return "\(category) · \(status)"
            }
            return category
        }
        if let firstTag = series.tags?.first(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) {
            return firstTag
        }
        return status
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Group {
                if isUpcoming {
                    NavigationLink(value: Route.series(series)) {
                        posterView
                    }
                    .buttonStyle(.plain)
                } else {
                    Button { playSeries(series) } label: {
                        posterView
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("播放 \(series.title)")
                }
            }

            NavigationLink(value: Route.series(series)) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(series.title)
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    if !subtitleText.isEmpty {
                        Text(subtitleText)
                            .font(.system(size: 11.5))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var posterView: some View {
        PosterImage(url: series.coverURL, radius: 10)
            .overlay(alignment: .topTrailing) {
                if let badge = topBadgeText {
                    Text(badge)
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5.5)
                        .padding(.vertical, 2.5)
                        .background(
                            isUpcoming ? Color(red: 0.36, green: 0.42, blue: 0.85).opacity(0.90) : Color.black.opacity(0.58),
                            in: RoundedRectangle(cornerRadius: 5)
                        )
                        .padding(5)
                }
            }
            .overlay(alignment: .bottomLeading) {
                if !coverFooterText.isEmpty {
                    HStack(spacing: 2.5) {
                        if !series.score.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Image(systemName: "flame.fill")
                                .font(.system(size: 9))
                                .foregroundStyle(Color(red: 1.0, green: 0.68, blue: 0.36))
                        }
                        Text(coverFooterText)
                            .font(.system(size: 10.5, weight: .semibold).monospacedDigit())
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                    .padding(.horizontal, 6)
                    .padding(.bottom, 5)
                    .padding(.top, 14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        LinearGradient(
                            colors: [.clear, .black.opacity(0.68)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                }
            }
            .contentShape(Rectangle())
    }
}

@MainActor
final class RankingsStore: ObservableObject {
    struct BoardKey: Hashable {
        let content: String
        let board: String
    }

    struct BoardState {
        var items: [RankItem] = []
        var cursor: String? = nil
        var hasMore = false
        var loading = false
        var error: String? = nil
        var fetchedAt: Date? = nil
    }

    @Published private(set) var contents: [RankContent] = []
    @Published var selectedContent = ""
    @Published var selectedBoard = ""
    @Published private(set) var boards: [BoardKey: BoardState] = [:]
    @Published private(set) var detailsBySeriesID: [String: Series] = [:]

    private static let cacheTTL: TimeInterval = 10 * 60
    private var enrichingIDs: Set<String> = []
    private var inFlightKeys: Set<BoardKey> = []

    var activeContent: RankContent? {
        if !selectedContent.isEmpty, let match = contents.first(where: { $0.id == selectedContent }) {
            return match
        }
        return contents.first(where: \.selected) ?? contents.first
    }

    var activeBoard: RankBoard? {
        guard let content = activeContent, let list = content.boards, !list.isEmpty else { return nil }
        if !selectedBoard.isEmpty, let match = list.first(where: { $0.id == selectedBoard }) {
            return match
        }
        return list.first(where: \.selected) ?? list.first
    }

    var currentKey: BoardKey {
        BoardKey(content: activeContent?.id ?? selectedContent,
                 board: activeBoard?.id ?? selectedBoard)
    }

    var currentState: BoardState {
        boards[currentKey] ?? boards[BoardKey(content: selectedContent, board: selectedBoard)] ?? BoardState()
    }

    func prewarmAfterLaunch() async {
        do { try await Task.sleep(for: .milliseconds(1_400)) } catch { return }
        guard !Task.isCancelled else { return }
        await ensureLoaded()
    }

    func selectContent(_ id: String) {
        guard id != activeContent?.id else { return }
        selectedContent = id
        let content = contents.first(where: { $0.id == id })
        selectedBoard = content?.boards?.first(where: \.selected)?.id ?? content?.boards?.first?.id ?? ""
        Task { await ensureLoaded() }
    }

    func selectBoard(_ id: String) {
        guard id != activeBoard?.id else { return }
        if selectedContent.isEmpty, let active = activeContent {
            selectedContent = active.id
        }
        selectedBoard = id
        Task { await ensureLoaded() }
    }

    func ensureLoaded(force: Bool = false) async {
        let key = currentKey
        if !force, let existing = boards[key], !existing.items.isEmpty,
           let fetched = existing.fetchedAt, Date().timeIntervalSince(fetched) < Self.cacheTTL {
            return
        }
        guard !inFlightKeys.contains(key) else { return }
        await fetch(key: key, reset: true)
    }

    func loadMore() async {
        let key = currentKey
        guard !inFlightKeys.contains(key),
              let existing = boards[key],
              !existing.loading, existing.hasMore, let cursor = existing.cursor, !cursor.isEmpty else { return }
        await fetch(key: key, reset: false, cursor: cursor)
    }

    private func fetch(key: BoardKey, reset: Bool, cursor: String = "") async {
        inFlightKeys.insert(key)
        var state = boards[key] ?? BoardState()
        state.loading = true
        state.error = nil
        boards[key] = state

        defer { inFlightKeys.remove(key) }

        do {
            let page: RankPage = try await HongguoAPI.call(
                Request(action: "rank", cursor: cursor, content: key.content, board: key.board)
            )
            if let values = page.contents, !values.isEmpty {
                contents = values
            }
            let resolvedKey = BoardKey(
                content: page.content.nonempty ?? key.content,
                board: page.board.nonempty ?? key.board
            )
            if selectedContent.isEmpty && !resolvedKey.content.isEmpty {
                selectedContent = resolvedKey.content
            }
            if selectedBoard.isEmpty && !resolvedKey.board.isEmpty {
                selectedBoard = resolvedKey.board
            }

            var updated = boards[resolvedKey] ?? (resolvedKey == key ? state : BoardState())
            let incoming = page.items ?? []
            if reset {
                updated.items = incoming
            } else {
                var seen = Set(updated.items.map(\.id))
                for item in incoming where seen.insert(item.id).inserted {
                    updated.items.append(item)
                }
            }
            updated.cursor = (page.hasMore && !page.cursor.isEmpty && page.cursor != cursor) ? page.cursor : nil
            updated.hasMore = updated.cursor != nil
            updated.loading = false
            updated.error = nil
            updated.fetchedAt = Date()
            boards[resolvedKey] = updated
            if resolvedKey != key {
                boards.removeValue(forKey: key)
            }

            // Prewarm top covers and enrich series details without blocking first paint.
            let freshItems = incoming
            Task(priority: .utility) { [weak self] in
                await self?.enrich(freshItems)
            }
            for item in incoming.prefix(6) {
                let url = item.seriesID.isEmpty ? item.avatarURL : item.coverURL
                if !url.isEmpty {
                    Task(priority: .utility) { await PosterLoader.prewarm(url) }
                }
            }
        } catch {
            guard !(error is CancellationError) else {
                var clean = boards[key] ?? state
                clean.loading = false
                boards[key] = clean
                return
            }
            var failed = boards[key] ?? state
            failed.loading = false
            failed.error = error.localizedDescription
            boards[key] = failed
        }
    }

    private func enrich(_ items: [RankItem]) async {
        var ids: [String] = []
        var seen: Set<String> = []
        for item in items {
            let id = item.seriesID
            guard !id.isEmpty, detailsBySeriesID[id] == nil,
                  !enrichingIDs.contains(id), seen.insert(id).inserted else { continue }
            ids.append(id)
        }
        guard !ids.isEmpty else { return }
        enrichingIDs.formUnion(ids)
        defer { enrichingIDs.subtract(ids) }

        for start in stride(from: 0, to: ids.count, by: 20) {
            guard !Task.isCancelled else { return }
            let chunk = Array(ids[start..<min(start + 20, ids.count)])
            guard let details: [Series] = try? await HongguoAPI.items(
                Request(action: "series_batch", seriesIDs: chunk)
            ) else { continue }
            for detail in details where !detail.id.isEmpty {
                detailsBySeriesID[detail.id] = detail
            }
        }
    }
}

struct RankingsView: View {
    @ObservedObject var store: RankingsStore
    @Environment(\.colorScheme) private var scheme
    @Environment(\.playSeries) private var playSeries

    private struct BannerPalette {
        let top: Color
        let middle: Color
        let accent: Color
        let darkTop: Color
        let darkMiddle: Color
    }

    private var boardName: String {
        store.activeBoard?.name ?? "推荐榜"
    }

    private var contentName: String {
        store.activeContent?.name ?? "全部"
    }

    private var todayLabel: String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "M月d日"
        return formatter.string(from: Date())
    }

    private var palette: BannerPalette {
        let id = store.activeBoard?.id ?? ""
        if id.contains("new_rank") {
            return BannerPalette(
                top: Color(red: 0.25, green: 0.62, blue: 0.72),
                middle: Color(red: 0.74, green: 0.87, blue: 0.88),
                accent: Color(red: 0.96, green: 0.74, blue: 0.36),
                darkTop: Color(red: 0.08, green: 0.24, blue: 0.30),
                darkMiddle: Color(red: 0.07, green: 0.14, blue: 0.18)
            )
        }
        if id.contains("hot_play") || id.contains("hot_search") {
            return BannerPalette(
                top: Color(red: 0.92, green: 0.45, blue: 0.32),
                middle: Color(red: 0.99, green: 0.86, blue: 0.78),
                accent: Color(red: 1.00, green: 0.84, blue: 0.56),
                darkTop: Color(red: 0.34, green: 0.14, blue: 0.11),
                darkMiddle: Color(red: 0.17, green: 0.09, blue: 0.09)
            )
        }
        if id.contains("subscribe") || id.contains("followed") || store.activeContent?.id == "comic_series_rank" {
            return BannerPalette(
                top: Color(red: 0.44, green: 0.47, blue: 0.86),
                middle: Color(red: 0.84, green: 0.86, blue: 0.98),
                accent: Color(red: 0.72, green: 0.88, blue: 1.00),
                darkTop: Color(red: 0.15, green: 0.16, blue: 0.34),
                darkMiddle: Color(red: 0.10, green: 0.10, blue: 0.19)
            )
        }
        if id.contains("prestige") || id.contains("must_watch") {
            return BannerPalette(
                top: Color(red: 0.78, green: 0.56, blue: 0.24),
                middle: Color(red: 0.97, green: 0.91, blue: 0.78),
                accent: Color(red: 1.00, green: 0.90, blue: 0.62),
                darkTop: Color(red: 0.29, green: 0.21, blue: 0.10),
                darkMiddle: Color(red: 0.15, green: 0.12, blue: 0.08)
            )
        }
        return BannerPalette(
            top: Color(red: 0.28, green: 0.78, blue: 0.64),
            middle: Color(red: 0.75, green: 0.94, blue: 0.88),
            accent: Color(red: 0.98, green: 0.89, blue: 0.54),
            darkTop: Color(red: 0.08, green: 0.29, blue: 0.24),
            darkMiddle: Color(red: 0.07, green: 0.15, blue: 0.14)
        )
    }

    private var sheetBackground: Color {
        scheme == .dark ? Color(white: 0.08) : .white
    }

    private var bannerBackdrop: some View {
        ZStack(alignment: .top) {
            (scheme == .dark ? palette.darkMiddle : palette.middle)
            LinearGradient(
                colors: scheme == .dark
                    ? [palette.darkTop, palette.darkMiddle]
                    : [palette.top, palette.middle],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            .frame(height: 250)
            .overlay(alignment: .topTrailing) {
                ZStack {
                    Circle()
                        .fill(palette.accent.opacity(scheme == .dark ? 0.22 : 0.42))
                        .frame(width: 170, height: 170)
                        .blur(radius: 26)
                        .offset(x: 34, y: -14)
                    RoundedRectangle(cornerRadius: 28)
                        .strokeBorder(.white.opacity(scheme == .dark ? 0.12 : 0.36), lineWidth: 10)
                        .frame(width: 148, height: 84)
                        .rotationEffect(.degrees(-22))
                        .offset(x: 18, y: 26)
                }
                .clipped()
                .allowsHitTesting(false)
            }
        }
        .ignoresSafeArea()
        .animation(.easeInOut(duration: 0.25), value: store.activeBoard?.id)
    }

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .top) {
                bannerBackdrop

                ScrollView {
                    VStack(spacing: 0) {
                        bannerHeader
                            .padding(.horizontal, 18)
                            .padding(.top, 14)
                            .padding(.bottom, 16)

                        rankingSheet(minHeight: max(500, geometry.size.height - 110))
                    }
                }
                .scrollIndicators(.hidden)
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task { await store.ensureLoaded() }
    }

    private var bannerHeader: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Text("《")
                    .font(.system(size: 26, weight: .bold))
                    .foregroundStyle(.primary.opacity(0.65))
                Text("MuYbaby \(boardName)")
                    .font(.system(size: 26, weight: .heavy))
                    .foregroundStyle(.primary)
                Text("》")
                    .font(.system(size: 26, weight: .bold))
                    .foregroundStyle(.primary.opacity(0.65))
            }
            .accessibilityAddTraits(.isHeader)

            Text("\(todayLabel)已更新 · \(contentName) · 实时榜单排行")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(.primary.opacity(0.68))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func rankingSheet(minHeight: CGFloat) -> some View {
        let state = store.currentState
        return VStack(alignment: .leading, spacing: 14) {
            // Dynamic server-returned Content tabs (全部 / 系列剧 / 漫剧 / 真人剧 / AI剧)
            if !store.contents.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 22) {
                        ForEach(store.contents) { content in
                            let selected = content.id == store.activeContent?.id
                            Button { store.selectContent(content.id) } label: {
                                Text(content.name)
                                    .font(.system(size: selected ? 17 : 16, weight: selected ? .bold : .medium))
                                    .foregroundStyle(selected ? Color.primary : .secondary)
                                    .frame(minHeight: 34)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityAddTraits(selected ? .isSelected : [])
                        }
                    }
                }
            }

            // Dynamic server-returned Board pills (推荐榜 / 热播榜 / 臻果榜 / 预约榜 / 新剧榜 ...)
            if let boards = store.activeContent?.boards, !boards.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(boards) { board in
                            let selected = board.id == store.activeBoard?.id
                            rankBoardPill(board.name, selected: selected) {
                                store.selectBoard(board.id)
                            }
                        }
                    }
                }
            }

            if let err = state.error, state.items.isEmpty {
                FailureView(message: err) { Task { await store.ensureLoaded(force: true) } }
                    .padding(.top, 28)
            } else if state.loading && state.items.isEmpty {
                VStack(spacing: 12) {
                    ProgressView()
                    Text("正在加载\(boardName)…")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 64)
            } else {
                LazyVStack(alignment: .leading, spacing: 16) {
                    ForEach(state.items) { item in
                        rankRow(item)
                    }

                    if state.hasMore {
                        HStack {
                            Spacer()
                            if state.loading {
                                ProgressView().controlSize(.small)
                            } else {
                                Text("加载更多…")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                        }
                        .padding(.vertical, 12)
                        .onAppear { Task { await store.loadMore() } }
                    } else if !state.items.isEmpty {
                        Text("已展示全部榜单")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 16)
        .padding(.bottom, 28)
        .frame(maxWidth: .infinity, minHeight: minHeight, alignment: .topLeading)
        .background(alignment: .top) {
            UnevenRoundedRectangle(topLeadingRadius: 22, topTrailingRadius: 22)
                .fill(sheetBackground)
                .padding(.bottom, -600)
        }
    }

    private func rankBoardPill(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        let activeFill = scheme == .dark
            ? HongguoStyle.coral.opacity(0.24)
            : Color(red: 1.0, green: 0.94, blue: 0.90)
        let activeInk = scheme == .dark
            ? HongguoStyle.warm
            : Color(red: 0.88, green: 0.35, blue: 0.16)
        let idleFill = Color.primary.opacity(scheme == .dark ? 0.08 : 0.05)
        return Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: selected ? .semibold : .medium))
                .foregroundStyle(selected ? activeInk : .primary.opacity(0.8))
                .padding(.horizontal, 13)
                .frame(height: 32)
                .background(selected ? activeFill : idleFill, in: RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    @ViewBuilder
    private func rankRow(_ item: RankItem) -> some View {
        let isSeries = !item.seriesID.isEmpty
        let detail = isSeries ? store.detailsBySeriesID[item.seriesID] : nil
        let targetSeries = mergedRankSeries(item: item, detail: detail)
        let coverURL = isSeries ? (detail?.coverURL.nonempty ?? item.coverURL) : item.avatarURL

        HStack(alignment: .top, spacing: 12) {
            ZStack(alignment: .topLeading) {
                Group {
                    if isSeries {
                        Button { playSeries(targetSeries) } label: {
                            PosterImage(url: coverURL, radius: 9)
                                .frame(width: 78)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("播放 \(targetSeries.title)")
                    } else if !item.userID.isEmpty {
                        NavigationLink(value: Route.person(id: item.userID, name: item.actor)) {
                            PosterImage(url: coverURL, radius: 9)
                                .frame(width: 78)
                        }
                        .buttonStyle(.plain)
                    } else {
                        PosterImage(url: coverURL, radius: 9)
                            .frame(width: 78)
                    }
                }

                if item.position > 0 {
                    rankBadge(item.position)
                }
            }

            Group {
                if isSeries {
                    NavigationLink(value: Route.series(targetSeries)) {
                        rankTextColumn(item: item, detail: detail, series: targetSeries, isSeries: true)
                    }
                    .buttonStyle(.plain)
                } else if !item.userID.isEmpty {
                    NavigationLink(value: Route.person(id: item.userID, name: item.actor)) {
                        rankTextColumn(item: item, detail: nil, series: targetSeries, isSeries: false)
                    }
                    .buttonStyle(.plain)
                } else {
                    rankTextColumn(item: item, detail: nil, series: targetSeries, isSeries: false)
                }
            }
        }
    }

    private func rankBadge(_ position: Int) -> some View {
        let fill: AnyShapeStyle
        switch position {
        case 1:
            fill = AnyShapeStyle(LinearGradient(
                colors: [Color(red: 0.98, green: 0.72, blue: 0.25), Color(red: 0.91, green: 0.50, blue: 0.14)],
                startPoint: .topLeading, endPoint: .bottomTrailing
            ))
        case 2:
            fill = AnyShapeStyle(LinearGradient(
                colors: [Color(red: 0.16, green: 0.78, blue: 0.60), Color(red: 0.10, green: 0.64, blue: 0.49)],
                startPoint: .topLeading, endPoint: .bottomTrailing
            ))
        case 3:
            fill = AnyShapeStyle(LinearGradient(
                colors: [Color(red: 0.30, green: 0.62, blue: 0.98), Color(red: 0.20, green: 0.46, blue: 0.88)],
                startPoint: .topLeading, endPoint: .bottomTrailing
            ))
        default:
            fill = AnyShapeStyle(Color.black.opacity(0.68))
        }
        return Text("\(position)")
            .font(.system(size: 12, weight: .heavy).monospacedDigit())
            .foregroundStyle(.white)
            .padding(.horizontal, position >= 10 ? 5 : 7)
            .frame(minWidth: 22, minHeight: 20)
            .background(
                fill,
                in: UnevenRoundedRectangle(topLeadingRadius: 9, bottomTrailingRadius: 8)
            )
            .allowsHitTesting(false)
    }

    private func rankTextColumn(item: RankItem, detail: Series?, series: Series, isSeries: Bool) -> some View {
        let displayTitle = isSeries ? (detail?.title.nonempty ?? item.title) : (item.actor.nonempty ?? item.title)
        let metaLine = rankMetaLine(item: item, detail: detail, isSeries: isSeries)
        let synopsis = (detail?.abstract.nonempty ?? item.intro.nonempty) ?? ""
        let chips = rankTagChips(item: item, detail: detail, series: series, isSeries: isSeries)

        return VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(displayTitle)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                Spacer(minLength: 4)
                if !item.score.isEmpty {
                    HStack(spacing: 2) {
                        Image(systemName: "flame.fill")
                            .font(.system(size: 11))
                        Text(item.score)
                            .font(.system(size: 12.5, weight: .semibold).monospacedDigit())
                    }
                    .foregroundStyle(Color(red: 0.93, green: 0.43, blue: 0.16))
                    .fixedSize()
                }
            }

            if !metaLine.isEmpty {
                Text(metaLine)
                    .font(.system(size: 12))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }

            if !synopsis.isEmpty {
                Text(synopsis)
                    .font(.system(size: 12.5))
                    .foregroundStyle(.secondary.opacity(0.9))
                    .lineLimit(2)
            }

            if !chips.isEmpty {
                HStack(spacing: 6) {
                    ForEach(chips, id: \.self) { chip in
                        Text(chip)
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(scheme == .dark ? Color(red: 0.92, green: 0.78, blue: 0.62) : Color(red: 0.63, green: 0.44, blue: 0.25))
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2.5)
                            .background(
                                scheme == .dark ? Color.white.opacity(0.08) : Color(red: 0.98, green: 0.95, blue: 0.91),
                                in: RoundedRectangle(cornerRadius: 4)
                            )
                            .lineLimit(1)
                    }
                }
                .padding(.top, 1)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 96, alignment: .topLeading)
        .contentShape(Rectangle())
    }

    private func mergedRankSeries(item: RankItem, detail: Series?) -> Series {
        var s = detail ?? item.series
        if s.id.isEmpty { s.id = item.seriesID }
        if s.title.isEmpty { s.title = item.title }
        if s.coverURL.isEmpty { s.coverURL = item.coverURL }
        if s.score.isEmpty { s.score = item.score }
        if s.episodeCount == 0 { s.episodeCount = item.episodeCount }
        return s
    }

    private func rankMetaLine(item: RankItem, detail: Series?, isSeries: Bool) -> String {
        guard isSeries else { return item.intro }
        var parts: [String] = []
        if let ct = detail?.resolvedContentType, ct > 0 {
            if ct == Series.motionComicType { parts.append("漫剧") }
            else if ct == 1 || ct == 7 || ct == 2 || ct == 1002 { parts.append("真人剧") }
        }
        if let cat = detail?.category.nonempty {
            parts.append(cat)
        }
        if let actors = detail?.actors, !actors.isEmpty {
            parts.append(actors.prefix(2).joined(separator: " · "))
        } else if !item.actor.isEmpty {
            parts.append(item.actor)
        }
        if parts.isEmpty && item.episodeCount > 0 {
            parts.append("共\(item.episodeCount)集")
        }
        return parts.joined(separator: " · ")
    }

    private func rankTagChips(item: RankItem, detail: Series?, series: Series, isSeries: Bool) -> [String] {
        guard isSeries else { return [] }
        var out: [String] = []
        if !series.status.isEmpty {
            out.append(series.status)
        } else if item.episodeCount > 0 {
            out.append("全\(item.episodeCount)集")
        }
        if let tags = detail?.tags {
            for tag in tags where !tag.isEmpty && !out.contains(tag) {
                out.append(tag)
                if out.count >= 3 { break }
            }
        }
        return out
    }
}

struct SearchScreen: View {
    @StateObject private var feed = Feed<Page<Series>>()
    @State private var input = ""
    @State private var query = ""
    @State private var filter = ""
    @State private var hot: HotSearch?
    @State private var hotError: String?
    @State private var suggestions: [String] = []
    @FocusState private var editing: Bool

    init(initial: String) {
        _input = State(initialValue: initial)
        _query = State(initialValue: initial)
    }

    private let filters = [
        Choice("全部", id: ""),
        Choice("真人剧", id: "content_type_short_play"),
        Choice("漫剧", id: "content_type_dynamic_comic"),
        Choice("AI剧", id: "content_type_ai_dynamic_comic"),
        Choice("影视剧", id: "content_type_long_video")
    ]

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 15) {
                HStack {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("搜索短剧、漫剧、演员", text: $input)
                        .submitLabel(.search).focused($editing)
                        .onSubmit { submit(input) }
                    if !input.isEmpty {
                        Button {
                            input = ""
                            query = ""
                        } label: { Image(systemName: "xmark.circle.fill") }
                            .accessibilityLabel("清空搜索")
                    }
                    Button("搜索") { submit(input) }.font(.subheadline.bold())
                        .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                .padding(.horizontal, 14)
                .frame(minHeight: 48)
                .background(.regularMaterial, in: Capsule())

                if !suggestions.isEmpty && editing {
                    ForEach(suggestions, id: \.self) { suggestion in
                        Button { submit(suggestion) } label: {
                            Label(suggestion, systemImage: "magnifyingglass")
                                .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
                        }.buttonStyle(.plain)
                    }
                } else if !query.isEmpty {
                    Choices(items: filters, selection: $filter)
                    SeriesGrid(series: feed.items)
                    FeedFooter(feed: feed, empty: "没有找到相关剧集") {
                        Task { await load(reset: !feed.hasNext) }
                    }
                } else {
                    hotContent
                }
            }.padding(18)
        }
        .scrollDismissesKeyboard(.interactively)
        .modifier(PageSurface())
        .navigationTitle("搜索")
        .navigationBarTitleDisplayMode(.inline)
        .task { if hot == nil { await loadHot() } }
        .task(id: input) { await suggest(input) }
        .task(id: [query, filter]) { if !query.isEmpty { await load(reset: true) } }
    }

    @ViewBuilder private var hotContent: some View {
        if let hotError {
            FailureView(message: hotError) { Task { await loadHot() } }
        } else if let hot {
            if let guesses = hot.guesses, !guesses.isEmpty {
                SectionHeading(title: "猜你想搜")
                ChipRow(items: guesses.map { Choice($0) }) { guess in
                    Button { submit(guess.title) } label: { Pill(title: guess.title) }.buttonStyle(.plain)
                }
            }
            ForEach(hot.boards ?? []) { board in
                SectionHeading(title: board.name)
                ForEach(Array((board.items ?? []).enumerated()), id: \.offset) { index, item in
                    if item.seriesID.isEmpty {
                        Button { submit(item.word) } label: { hotRow(item, index) }.buttonStyle(.plain)
                    } else {
                        NavigationLink(value: Route.series(Series(id: item.seriesID, title: item.word, coverURL: ""))) {
                            hotRow(item, index)
                        }.buttonStyle(.plain)
                    }
                }
            }
        } else {
            ProgressView().frame(maxWidth: .infinity).padding()
        }
    }

    private func hotRow(_ item: HotItem, _ index: Int) -> some View {
        HStack(spacing: 12) {
            Text("\(index + 1)").font(.subheadline.monospacedDigit().bold())
                .foregroundStyle(index < 3 ? HongguoStyle.coral : Color.secondary)
                .frame(minWidth: 22)
            Text(item.word).frame(maxWidth: .infinity, alignment: .leading)
            Text(item.score).font(.caption).foregroundStyle(.secondary)
        }
        .frame(minHeight: 38)
        .contentShape(Rectangle())
    }

    private func submit(_ text: String) {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        input = value
        query = value
        suggestions = []
        editing = false
    }

    private func suggest(_ text: String) async {
        suggestions = []
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty && value != query else { return }
        do {
            try await Task.sleep(for: .milliseconds(300))
            let words: [String] = try await HongguoAPI.items(Request(action: "suggest", query: value))
            if editing { suggestions = Array(uniqueWords(words).prefix(8)) }
        } catch {}
    }

    private func loadHot() async {
        hotError = nil
        do { hot = try await HongguoAPI.call(Request(action: "hot")) }
        catch { if !Task.isCancelled { hotError = error.localizedDescription } }
    }

    private func load(reset: Bool) async {
        let term = query
        let activeFilter = filter
        await feed.load(reset: reset, endOnRepeat: true) { Request(action: "search", query: term, filter: activeFilter, cursor: $0) }
    }
}

struct PersonView: View {
    let id: String
    let name: String
    @StateObject private var feed = Feed<Page<Series>>()
    @State private var person: Person?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let person {
                    HStack(spacing: 14) {
                        PosterImage(url: person.avatarURL, ratio: 1, radius: 40).frame(width: 76)
                        ScreenHeading(title: person.name.nonempty ?? name)
                    }
                    if !person.intro.isEmpty { Text(person.intro).foregroundStyle(.secondary) }
                } else if !name.isEmpty {
                    ScreenHeading(title: name)
                }
                SectionHeading(title: "作品")
                SeriesGrid(series: feed.items)
                FeedFooter(feed: feed, empty: "暂无作品") { Task { await works(reset: !feed.hasNext) } }
            }.padding(18)
        }
        .modifier(PageSurface())
        .navigationTitle("演员")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            async let fetched: Person? = try? HongguoAPI.call(Request(action: "person", userID: id))
            await works(reset: true)
            person = await fetched
        }
    }

    private func works(reset: Bool) async {
        await feed.load(reset: reset, endOnRepeat: true) { Request(action: "works", cursor: $0, userID: id) }
    }
}

struct LibraryView: View {
    var onOpenBrowse: () -> Void = {}

    @EnvironmentObject private var library: WatchLibrary
    @Environment(\.colorScheme) private var scheme
    @Environment(\.playSeries) private var playSeries
    @AppStorage("appearance") private var appearance = "system"

    @State private var tab: MineTab = .history
    @State private var historyFilter: HistoryFilter = .all
    @State private var favoriteContentFilter: ContentFilter = .all
    @State private var reservationFilter: ReservationFilter = .all
    @State private var editTarget: BatchEditTarget?
    @State private var showingLogin = false
    @State private var showingAccount = false
    @State private var copiedID = false

    private enum MineTab: String, CaseIterable {
        case history = "历史"
        case favorites = "收藏"
        case reservations = "预约"
    }

    private enum HistoryFilter: String, CaseIterable {
        case all = "全部"
        case finished = "已看完"
        case unfinished = "未看完"
    }

    private enum ContentFilter: String, CaseIterable {
        case all = "全部"
        case live = "真人剧"
        case comic = "漫剧"

        func matches(_ series: Series) -> Bool {
            switch self {
            case .all: return true
            case .comic: return series.resolvedContentType == Series.motionComicType
            case .live: return series.resolvedContentType != Series.motionComicType
            }
        }
    }

    private enum ReservationFilter: String, CaseIterable {
        case all = "全部"
        case upcoming = "待上线"
        case online = "已上线"
    }

    enum BatchEditTarget: String, Identifiable {
        case history
        case favorites
        var id: String { rawValue }
        var title: String { self == .history ? "全部历史" : "全部收藏" }
    }

    private var accountNumber: String? {
        guard let account = library.account else { return nil }
        return account.bizUserID.nonempty ?? account.userID.nonempty
    }

    private var filteredHistory: [WatchLibrary.Entry] {
        switch historyFilter {
        case .all:
            return library.recent
        case .finished:
            return library.recent.filter(Self.isEntryFinished)
        case .unfinished:
            return library.recent.filter { !Self.isEntryFinished($0) }
        }
    }

    private var filteredFavorites: [WatchLibrary.Entry] {
        switch favoriteContentFilter {
        case .all:
            return library.favorites
        default:
            return library.favorites.filter { favoriteContentFilter.matches($0.series) }
        }
    }

    private var filteredReservations: [CloudReservationItem] {
        switch reservationFilter {
        case .all:
            return library.reservations
        case .upcoming:
            return library.reservations.filter { !$0.online }
        case .online:
            return library.reservations.filter(\.online)
        }
    }

    private var canEditCurrentTab: Bool {
        switch tab {
        case .history: return !library.recent.isEmpty
        case .favorites: return !library.favorites.isEmpty
        case .reservations: return false
        }
    }

    private var sheetBackground: Color {
        scheme == .dark ? Color(white: 0.08) : .white
    }

    private var cardSurface: Color {
        scheme == .dark ? Color(white: 0.14) : .white
    }

    private var headerSurface: Color {
        scheme == .dark ? Color(white: 0.05) : Color(red: 0.96, green: 0.965, blue: 0.975)
    }

    private var headerBackdrop: some View {
        ZStack(alignment: .top) {
            headerSurface
            ZStack {
                RadialGradient(
                    colors: scheme == .dark
                        ? [Color(red: 0.14, green: 0.34, blue: 0.34).opacity(0.45), .clear]
                        : [Color(red: 0.72, green: 0.92, blue: 0.93).opacity(0.62), .clear],
                    center: UnitPoint(x: 0.92, y: 0.06),
                    startRadius: 10,
                    endRadius: 240
                )
                RadialGradient(
                    colors: scheme == .dark
                        ? [Color(red: 0.34, green: 0.21, blue: 0.14).opacity(0.36), .clear]
                        : [Color(red: 1.00, green: 0.88, blue: 0.78).opacity(0.62), .clear],
                    center: UnitPoint(x: 0.56, y: 0.16),
                    startRadius: 10,
                    endRadius: 210
                )
            }
            .frame(height: 260)
        }
        .ignoresSafeArea()
    }

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .top) {
                headerBackdrop

                ScrollView {
                    VStack(spacing: 0) {
                        profileHeader
                            .padding(.horizontal, 18)
                            .padding(.top, 52)
                            .padding(.bottom, 18)

                        contentSheet(minHeight: max(460, geometry.size.height - 170))
                    }
                }
                .scrollIndicators(.hidden)

                topUtilityBar
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .fullScreenCover(isPresented: $showingLogin) {
            HongguoLoginSheet().environmentObject(library)
        }
        .sheet(isPresented: $showingAccount) {
            AccountDetailSheet().environmentObject(library)
        }
        .fullScreenCover(item: $editTarget) { target in
            MineBatchEditView(target: target).environmentObject(library)
        }
    }

    private var topUtilityBar: some View {
        HStack(spacing: 6) {
            Spacer()
            Button {
                appearance = scheme == .dark ? "light" : "dark"
            } label: {
                Image(systemName: scheme == .dark ? "sun.max" : "moon")
                    .font(.system(size: 19, weight: .medium))
                    .frame(width: 40, height: 40)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(scheme == .dark ? "切换到浅色模式" : "切换到深色模式")

            NavigationLink(value: Route.settings) {
                Image(systemName: "line.3.horizontal")
                    .font(.system(size: 20, weight: .medium))
                    .frame(width: 40, height: 40)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("设置")
        }
        .buttonStyle(.plain)
        .foregroundStyle(.primary)
        .padding(.horizontal, 16)
        .padding(.top, 4)
    }

    private var profileHeader: some View {
        VStack(alignment: .leading, spacing: 16) {
            if library.signedIn {
                HStack(spacing: 14) {
                    Button { showingAccount = true } label: { avatarView }

                    VStack(alignment: .leading, spacing: 5) {
                        Button { showingAccount = true } label: {
                            Text(library.account?.displayName ?? "MuYbaby 账号")
                                .font(.system(size: 22, weight: .bold))
                                .lineLimit(1)
                        }

                        if let number = accountNumber {
                            Button {
                                UIPasteboard.general.string = number
                                copiedID = true
                                Task {
                                    try? await Task.sleep(for: .seconds(1.6))
                                    copiedID = false
                                }
                            } label: {
                                HStack(spacing: 4) {
                                    Text("MuYbaby 号：\(number)")
                                    Image(systemName: copiedID ? "checkmark" : "doc.on.doc")
                                        .font(.system(size: 11))
                                    if copiedID { Text("已复制") }
                                }
                                .font(.system(size: 13))
                                .foregroundStyle(.secondary)
                            }
                        } else {
                            Text("已开启云端追剧与进度同步")
                                .font(.system(size: 13))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer(minLength: 0)
                }

                HStack(alignment: .center) {
                    HStack(spacing: 24) {
                        statItem(count: library.recent.count, title: "历史") { tab = .history }
                        statItem(count: library.favorites.count, title: "收藏") { tab = .favorites }
                        statItem(count: library.reservations.count, title: "预约") { tab = .reservations }
                    }
                    Spacer()
                    Button {
                        Task { await library.refreshCloud() }
                    } label: {
                        HStack(spacing: 5) {
                            if library.cloudSyncing {
                                ProgressView().controlSize(.mini)
                            }
                            Text(library.cloudSyncing ? "同步中…" : "云端同步")
                                .font(.system(size: 13, weight: .semibold))
                        }
                        .foregroundStyle(Color.primary)
                        .padding(.horizontal, 16)
                        .frame(height: 32)
                        .background(
                            Color.primary.opacity(scheme == .dark ? 0.14 : 0.07),
                            in: Capsule()
                        )
                    }
                    .disabled(library.cloudSyncing)
                }
            } else {
                HStack(alignment: .center, spacing: 12) {
                    VStack(alignment: .leading, spacing: 5) {
                        Text("免费短剧 尽在 MuYbaby")
                            .font(.system(size: 22, weight: .bold))
                            .foregroundStyle(.primary)
                        Text("欢迎来到 MuYbaby")
                            .font(.system(size: 14))
                            .foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 8)
                    Button {
                        showingLogin = true
                    } label: {
                        Text("立即登录")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 20)
                            .frame(height: 40)
                            .background(
                                Color(red: 0.98, green: 0.50, blue: 0.15),
                                in: RoundedRectangle(cornerRadius: 10)
                            )
                    }
                }
                .padding(.top, 4)
                .padding(.bottom, 6)
            }
        }
        .buttonStyle(.plain)
    }

    private var avatarView: some View {
        Group {
            if let avatar = library.account?.avatarURL, !avatar.isEmpty {
                PosterImage(url: avatar, ratio: 1, radius: 33)
                    .frame(width: 66, height: 66)
            } else {
                ZStack {
                    Circle().fill(cardSurface)
                    Image(systemName: "person.fill")
                        .font(.system(size: 28, weight: .medium))
                        .foregroundStyle(HongguoStyle.coral)
                }
                .frame(width: 66, height: 66)
            }
        }
        .overlay(Circle().strokeBorder(.white.opacity(scheme == .dark ? 0.16 : 0.85), lineWidth: 2))
        .shadow(color: .black.opacity(0.06), radius: 6, y: 2)
    }

    private func statItem(count: Int, title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 2) {
                Text("\(count)")
                    .font(.system(size: 18, weight: .bold).monospacedDigit())
                    .foregroundStyle(.primary)
                Text(title)
                    .font(.system(size: 12))
                    .foregroundStyle(.secondary)
            }
            .contentShape(Rectangle())
        }
    }

    private func contentSheet(minHeight: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            if let err = library.cloudError, library.signedIn {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
                    Text(err).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                    Spacer()
                    Button("重试") { Task { await library.refreshCloud() } }
                        .font(.caption.weight(.semibold))
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(Color.orange.opacity(0.10), in: RoundedRectangle(cornerRadius: 12))
            }

            HStack(spacing: 24) {
                ForEach(MineTab.allCases, id: \.self) { item in
                    Button { tab = item } label: {
                        Text(item.rawValue)
                            .font(.system(size: 17, weight: tab == item ? .bold : .medium))
                            .foregroundStyle(tab == item ? Color.primary : .secondary)
                            .frame(minHeight: 36)
                            .contentShape(Rectangle())
                    }
                    .accessibilityAddTraits(tab == item ? .isSelected : [])
                }
                Spacer()
            }
            .buttonStyle(.plain)

            subFilterBar

            switch tab {
            case .history:
                historyGrid
            case .favorites:
                favoritesGrid
            case .reservations:
                reservationsGrid
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 16)
        .padding(.bottom, 28)
        .frame(maxWidth: .infinity, minHeight: minHeight, alignment: .topLeading)
        .background(alignment: .top) {
            UnevenRoundedRectangle(topLeadingRadius: 22, topTrailingRadius: 22)
                .fill(sheetBackground)
                .padding(.bottom, -600)
        }
    }

    private var subFilterBar: some View {
        HStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    switch tab {
                    case .history:
                        ForEach(HistoryFilter.allCases, id: \.self) { item in
                            mineFilterPill(item.rawValue, selected: historyFilter == item) {
                                historyFilter = item
                            }
                        }
                    case .favorites:
                        ForEach(ContentFilter.allCases, id: \.self) { item in
                            mineFilterPill(item.rawValue, selected: favoriteContentFilter == item) {
                                favoriteContentFilter = item
                            }
                        }
                    case .reservations:
                        ForEach(ReservationFilter.allCases, id: \.self) { item in
                            mineFilterPill(item.rawValue, selected: reservationFilter == item) {
                                reservationFilter = item
                            }
                        }
                    }
                }
            }

            if tab == .history || tab == .favorites {
                Button {
                    editTarget = tab == .history ? .history : .favorites
                } label: {
                    Text("编辑")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(canEditCurrentTab ? Color.primary : Color.secondary.opacity(0.45))
                        .padding(.horizontal, 6)
                        .frame(minHeight: 32)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(!canEditCurrentTab)
            }
        }
    }

    private func mineFilterPill(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        let activeFill = scheme == .dark
            ? HongguoStyle.coral.opacity(0.24)
            : Color(red: 1.0, green: 0.94, blue: 0.90)
        let activeInk = scheme == .dark
            ? HongguoStyle.warm
            : Color(red: 0.88, green: 0.35, blue: 0.16)
        let idleFill = Color.primary.opacity(scheme == .dark ? 0.08 : 0.05)
        return Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: selected ? .semibold : .medium))
                .foregroundStyle(selected ? activeInk : .secondary)
                .padding(.horizontal, 13)
                .frame(height: 30)
                .background(selected ? activeFill : idleFill, in: RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var gridColumns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: 10, alignment: .top), count: 3)
    }

    @ViewBuilder
    private var historyGrid: some View {
        let items = filteredHistory
        if items.isEmpty {
            mineEmptyState(message: "暂无浏览历史", buttonTitle: "找短剧", action: onOpenBrowse)
        } else {
            LazyVGrid(columns: gridColumns, spacing: 16) {
                ForEach(items) { entry in
                    minePosterCard(
                        series: entry.series,
                        subtitle: Self.progressText(for: entry),
                        badge: Self.contentBadge(for: entry.series),
                        playable: true,
                        onRemove: { library.removeHistory(entry.series) },
                        removeLabel: "移除记录"
                    )
                }
            }
        }
    }

    @ViewBuilder
    private var favoritesGrid: some View {
        let items = filteredFavorites
        if items.isEmpty {
            mineEmptyState(message: "暂无收藏剧集", buttonTitle: "找短剧", action: onOpenBrowse)
        } else {
            LazyVGrid(columns: gridColumns, spacing: 16) {
                ForEach(items) { entry in
                    minePosterCard(
                        series: entry.series,
                        subtitle: Self.progressText(for: entry),
                        badge: Self.contentBadge(for: entry.series),
                        playable: true,
                        onPlay: { playSeries(library.resumeTarget(for: entry.series)) },
                        onRemove: { library.toggle(entry.series) },
                        removeLabel: "取消收藏"
                    )
                }
            }
        }
    }

    @ViewBuilder
    private var reservationsGrid: some View {
        if !library.signedIn && library.reservations.isEmpty {
            mineEmptyState(message: "登录后查看云端预约", buttonTitle: "立即登录") {
                showingLogin = true
            }
        } else {
            let items = filteredReservations
            if items.isEmpty {
                mineEmptyState(message: "暂无预约剧集", buttonTitle: "找短剧", action: onOpenBrowse)
            } else {
                LazyVGrid(columns: gridColumns, spacing: 16) {
                    ForEach(items) { item in
                        minePosterCard(
                            series: item.series,
                            subtitle: item.releaseSummary,
                            badge: item.online ? "已上线" : "待上线",
                            playable: item.playable && item.online,
                            onRemove: { Task { await library.deleteReservation(item) } },
                            removeLabel: "移除预约"
                        )
                    }
                }
            }
        }
    }

    private func mineEmptyState(message: String, buttonTitle: String, action: @escaping () -> Void) -> some View {
        VStack(spacing: 16) {
            Text(message)
                .font(.system(size: 14))
                .foregroundStyle(.secondary)
            Button(action: action) {
                Text(buttonTitle)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.primary)
                    .padding(.horizontal, 28)
                    .frame(height: 38)
                    .background(Color.primary.opacity(scheme == .dark ? 0.12 : 0.055), in: RoundedRectangle(cornerRadius: 10))
            }
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 90)
        .padding(.bottom, 40)
    }

    private func minePosterCard(
        series: Series,
        subtitle: String,
        badge: String?,
        playable: Bool,
        onPlay: (() -> Void)? = nil,
        onRemove: (() -> Void)?,
        removeLabel: String?
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .topTrailing) {
                Group {
                    if playable {
                        Button { (onPlay ?? { playSeries(series) })() } label: {
                            PosterImage(url: series.coverURL, radius: 10)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("播放 \(series.title)")
                    } else if !series.id.hasPrefix("reservation:") {
                        NavigationLink(value: Route.series(series)) {
                            PosterImage(url: series.coverURL, radius: 10)
                        }
                        .buttonStyle(.plain)
                    } else {
                        PosterImage(url: series.coverURL, radius: 10)
                    }
                }

                if let badge, !badge.isEmpty {
                    Text(badge)
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(.black.opacity(0.54), in: RoundedRectangle(cornerRadius: 4))
                        .padding(6)
                        .allowsHitTesting(false)
                }
            }

            Group {
                if !series.id.hasPrefix("reservation:") {
                    NavigationLink(value: Route.series(series)) {
                        Text(series.title)
                            .font(.system(size: 14, weight: .semibold))
                            .lineLimit(1)
                    }
                    .buttonStyle(.plain)
                } else {
                    Text(series.title)
                        .font(.system(size: 14, weight: .semibold))
                        .lineLimit(1)
                }
            }

            if !subtitle.isEmpty {
                Text(subtitle)
                    .font(.system(size: 12).monospacedDigit())
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contextMenu {
            if let onRemove, let removeLabel {
                Button(removeLabel, systemImage: tab == .favorites ? "heart.slash" : "trash", role: .destructive, action: onRemove)
            }
        }
    }

    static func isEntryFinished(_ entry: WatchLibrary.Entry) -> Bool {
        guard let ep = entry.episodeIndex, entry.series.episodeCount > 0, ep >= entry.series.episodeCount else {
            return false
        }
        // Only count as 已看完 once the final episode has been played through (#745).
        if entry.finished == true {
            return true
        }
        if let epID = entry.episodeID {
            if entry.completedEpisodes.contains(epID) {
                return true
            }
            if let duration = entry.duration, duration > 0,
               let pos = entry.positions[epID], pos >= duration - 5 {
                return true
            }
        }
        return false
    }

    static func contentBadge(for series: Series) -> String? {
        if series.resolvedContentType == Series.motionComicType { return "漫剧" }
        return nil
    }

    static func progressText(for entry: WatchLibrary.Entry) -> String {
        if let ep = entry.episodeIndex, ep > 0 {
            let total = entry.series.episodeCount
            if total > 0 {
                if entry.series.releaseStatus == 3 {
                    return "\(ep)集/更新至\(total)集"
                }
                return "\(ep)集/\(total)集"
            }
            return "看到第\(ep)集"
        }
        return entry.series.status
    }
}

private struct MineBatchEditView: View {
    let target: LibraryView.BatchEditTarget

    @EnvironmentObject private var library: WatchLibrary
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme
    @State private var selectedIDs: Set<String> = []

    private let accentOrange = Color(red: 0.96, green: 0.42, blue: 0.16)
    private let columns = Array(repeating: GridItem(.flexible(), spacing: 10, alignment: .top), count: 3)

    private var entries: [WatchLibrary.Entry] {
        target == .history ? library.recent : library.favorites
    }

    private var allSelected: Bool {
        !entries.isEmpty && selectedIDs.count == entries.count
    }

    var body: some View {
        VStack(spacing: 0) {
            // Top bar: 全选 | 全部历史 + 已选择 N 个 | 完成
            ZStack {
                VStack(spacing: 2) {
                    Text(target.title)
                        .font(.system(size: 17, weight: .semibold))
                    Text("已选择 \(selectedIDs.count) 个")
                        .font(.system(size: 12).monospacedDigit())
                        .foregroundStyle(.secondary)
                }

                HStack {
                    Button {
                        if allSelected {
                            selectedIDs.removeAll()
                        } else {
                            selectedIDs = Set(entries.map(\.id))
                        }
                        UISelectionFeedbackGenerator().selectionChanged()
                    } label: {
                        Text(allSelected ? "取消全选" : "全选")
                            .font(.system(size: 16))
                            .foregroundStyle(entries.isEmpty ? Color.secondary.opacity(0.4) : Color.primary)
                            .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .disabled(entries.isEmpty)

                    Spacer()

                    Button {
                        dismiss()
                    } label: {
                        Text("完成")
                            .font(.system(size: 16))
                            .foregroundStyle(.primary)
                            .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                            .contentShape(Rectangle())
                    }
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)

            if entries.isEmpty {
                Spacer()
                Text(target == .history ? "暂无浏览历史" : "暂无收藏剧集")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Spacer()
            } else {
                ScrollView {
                    LazyVGrid(columns: columns, spacing: 16) {
                        ForEach(entries) { entry in
                            let selected = selectedIDs.contains(entry.id)
                            Button {
                                if selected {
                                    selectedIDs.remove(entry.id)
                                } else {
                                    selectedIDs.insert(entry.id)
                                }
                                UISelectionFeedbackGenerator().selectionChanged()
                            } label: {
                                editPosterCard(entry: entry, selected: selected)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                    .padding(.bottom, 20)
                }
            }

            // Bottom delete bar
            VStack(spacing: 0) {
                Divider()
                Button {
                    let ids = selectedIDs
                    selectedIDs.removeAll()
                    if target == .history {
                        library.removeHistories(ids)
                    } else {
                        library.removeFavorites(ids)
                    }
                    if entries.isEmpty { dismiss() }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "trash")
                            .font(.system(size: 17, weight: .medium))
                        Text("删除")
                            .font(.system(size: 16, weight: .medium))
                    }
                    .foregroundStyle(selectedIDs.isEmpty ? accentOrange.opacity(0.28) : accentOrange)
                    .frame(maxWidth: .infinity)
                    .frame(height: 52)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(selectedIDs.isEmpty)
            }
            .background(scheme == .dark ? Color(white: 0.08) : .white)
        }
        .background((scheme == .dark ? Color(white: 0.06) : .white).ignoresSafeArea())
    }

    private func editPosterCard(entry: WatchLibrary.Entry, selected: Bool) -> some View {
        let subtitle = LibraryView.progressText(for: entry)
        let badge = LibraryView.contentBadge(for: entry.series)
        return VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .topTrailing) {
                PosterImage(url: entry.series.coverURL, radius: 10)
                    .overlay(alignment: .bottomTrailing) {
                        Group {
                            if selected {
                                ZStack {
                                    Circle().fill(accentOrange)
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 11, weight: .bold))
                                        .foregroundStyle(.white)
                                }
                                .frame(width: 22, height: 22)
                            } else {
                                Image(systemName: "checkmark")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(.white.opacity(0.9))
                                    .shadow(color: .black.opacity(0.65), radius: 2)
                                    .frame(width: 22, height: 22)
                            }
                        }
                        .padding(7)
                    }

                if let badge, !badge.isEmpty {
                    Text(badge)
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(.black.opacity(0.54), in: RoundedRectangle(cornerRadius: 4))
                        .padding(6)
                }
            }

            Text(entry.series.title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(.primary)
                .lineLimit(1)

            if !subtitle.isEmpty {
                Text(subtitle)
                    .font(.system(size: 12).monospacedDigit())
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct SettingsView: View {
    @EnvironmentObject private var library: WatchLibrary
    @AppStorage("appearance") private var appearance = "system"
    @AppStorage("quality") private var quality = "auto"
    @AppStorage("autoplay") private var autoplay = true
    @AppStorage("autoplayNextSeason") private var autoplayNextSeason = true
    @AppStorage("danmaku") private var danmaku = true
    @State private var showingLogin = false
    @State private var confirmLogout = false
    @State private var accountMessage: String?
    @State private var resetting = false
    @State private var resetResult: String?

    var body: some View {
        Form {
            Section {
                if library.signedIn {
                    HStack(spacing: 12) {
                        if let avatar = library.account?.avatarURL, !avatar.isEmpty {
                            PosterImage(url: avatar, ratio: 1, radius: 20).frame(width: 40, height: 40)
                        } else {
                            Image(systemName: "person.crop.circle.fill")
                                .font(.title)
                                .foregroundStyle(HongguoStyle.coral)
                        }
                        VStack(alignment: .leading, spacing: 3) {
                            Text(library.account?.displayName ?? "MuYbaby 账号").font(.subheadline.weight(.semibold))
                            Text(library.cloudSummary).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    Button {
                        Task { await library.refreshCloud() }
                    } label: {
                        HStack {
                            Text("刷新云端数据")
                            Spacer()
                            if library.cloudSyncing { ProgressView().controlSize(.small) }
                        }
                    }
                    .disabled(library.cloudSyncing)
                    Button("退出 MuYbaby 账号", role: .destructive) { confirmLogout = true }
                } else {
                    Button {
                        showingLogin = true
                    } label: {
                        Label("登录 MuYbaby 账号", systemImage: "person.crop.circle.badge.plus")
                    }
                }
                if let msg = accountMessage ?? library.cloudError {
                    Text(msg).font(.footnote).foregroundStyle(.secondary)
                }
            } header: {
                Text("MuYbaby 账号")
            } footer: {
                Text("支持手机号短信网页登录与扫码登录，同步云端追剧、观看进度与预约。")
            }
            Section("显示") {
                Picker("外观", selection: $appearance) {
                    Text("跟随系统").tag("system")
                    Text("浅色").tag("light")
                    Text("深色").tag("dark")
                }
            }
            Section {
                Picker("默认画质", selection: $quality) {
                    Text("智能").tag("auto")
                    Text("1080p").tag("1080p")
                    Text("720p").tag("720p")
                    Text("480p").tag("480p")
                }
                Toggle("自动连播", isOn: $autoplay)
                Toggle("自动连播下一季", isOn: $autoplayNextSeason)
                    .disabled(!autoplay)
                Toggle("显示弹幕", isOn: $danmaku)
            } header: {
                Text("播放")
            } footer: {
                Text("多季短剧播完本季最后一集时，自动连播下一季第 1 集（刷剧时不切换）。")
            }
            Section("MuYbaby") {
                Button("重置匿名设备", role: .destructive) { resetting = true }
                if let resetResult { Text(resetResult).font(.footnote).foregroundStyle(.secondary) }
            }
        }
        .navigationTitle("设置")
        .fullScreenCover(isPresented: $showingLogin) {
            HongguoLoginSheet().environmentObject(library)
        }
        .confirmationDialog("退出 MuYbaby 账号", isPresented: $confirmLogout, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) {
                Task {
                    if let err = await library.logout() {
                        accountMessage = "退出失败：\(err)"
                    } else {
                        accountMessage = "已退出 MuYbaby 账号"
                    }
                }
            }
        }
        .confirmationDialog("重置匿名设备", isPresented: $resetting, titleVisibility: .visible) {
            Button("重置", role: .destructive) {
                Task {
                    do {
                        let _: Bool = try await HongguoAPI.call(Request(action: "reset"))
                        resetResult = "匿名设备已重置"
                    } catch {
                        resetResult = error.localizedDescription
                    }
                }
            }
        }
    }
}

extension String {
    var nonempty: String? { isEmpty ? nil : self }
}

private func uniqueWords(_ values: [String]) -> [String] {
    var seen: Set<String> = []
    return values.filter { seen.insert($0).inserted }
}

/// Player-owned chrome puts this content into a bottom drawer or a right rail;
/// the panel never changes the presentation or the playback session itself.
struct PlayerEpisodePanel: View {
    let selection: PlayerSelection
    let current: Episode
    let landscape: Bool
    let onChoose: (Episode) -> Void
    let onClose: () -> Void
    let onDetails: () -> Void
    let onOpenSeries: (Series) -> Void

    @EnvironmentObject private var library: WatchLibrary
    @State private var tab = PanelTab.episodes
    @State private var group = 0
    @State private var seasons: [Season] = []
    @State private var fetchingSeasons = false
    @State private var seasonsFailed = false
    @State private var seasonsRetry = 0

    private enum PanelTab: String, CaseIterable {
        case introduction = "简介"
        case episodes = "选集"
        case series = "系列剧"
    }

    private let groupSize = 30
    private let mint = Color(red: 0.34, green: 0.93, blue: 0.82)
    private let mintInk = Color(red: 0.00, green: 0.53, blue: 0.45)
    private var ink: Color { landscape ? .white : Color(white: 0.10) }
    private var subdued: Color { landscape ? Color(white: 0.68) : Color(white: 0.42) }
    private var base: Color { landscape ? Color(white: 0.086) : .white }
    private var series: Series { selection.series }
    private var saved: WatchLibrary.Entry? { library.entry(for: series) }
    private var currentSeason: Season? { seasons.first { $0.id == series.id || $0.current } }
    private var groupCount: Int { (selection.episodes.count + groupSize - 1) / groupSize }
    private var clampedGroup: Int { min(max(0, group), max(0, groupCount - 1)) }
    private var activeBatch: ArraySlice<Episode> {
        selection.episodes.dropFirst(clampedGroup * groupSize).prefix(groupSize)
    }

    var body: some View {
        Group {
            if landscape {
                VStack(spacing: 6) {
                    landscapeHeader
                    if groupCount > 1 { rangeRow }
                    ScrollView { episodeGrid }
                        .scrollIndicators(.hidden)
                }
                .padding(.horizontal, 14)
                .padding(.bottom, 10)
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    Button(action: onClose) {
                        Capsule().fill(Color(white: 0.88)).frame(width: 36, height: 4)
                            .frame(width: 64, height: 24)
                            .frame(maxWidth: .infinity)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("关闭选集")
                    portraitHeader
                    tabs
                    switch tab {
                    case .episodes:
                        if !seasons.isEmpty { seasonsRow }
                        if groupCount > 1 { rangeRow }
                        ScrollView { episodeGrid }.scrollIndicators(.hidden)
                    case .introduction:
                        ScrollView { introduction }.scrollIndicators(.hidden)
                    case .series:
                        ScrollView { seriesList }.scrollIndicators(.hidden)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 10)
            }
        }
        .foregroundStyle(ink)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(base)
        .accessibilityAction(.escape, onClose)
        .onChange(of: current.id, initial: true) {
            if let offset = selection.episodes.firstIndex(where: { $0.id == current.id }) {
                group = offset / groupSize
            }
        }
        .task(id: landscape ? nil : "\(series.id):\(seasonsRetry)") {
            guard !landscape else { return }
            await loadSeasons()
        }
    }

    private var landscapeHeader: some View {
        ZStack(alignment: .leading) {
            Text("选集").font(.system(size: 17, weight: .semibold))
                .frame(maxWidth: .infinity)
                .accessibilityAddTraits(.isHeader)
            Button(action: onClose) {
                Image(systemName: "xmark").font(.system(size: 17, weight: .medium))
                    .frame(width: 44, height: 44, alignment: .leading)
                    .padding(.leading, 4)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("关闭选集")
        }
        .frame(minHeight: 44)
    }

    private var portraitHeader: some View {
        HStack(spacing: 11) {
            Button(action: onDetails) {
                HStack(spacing: 11) {
                    PosterImage(url: series.coverURL, radius: 6).frame(width: 46)
                    VStack(alignment: .leading, spacing: 7) {
                        HStack(spacing: 4) {
                            Text(series.title).font(.system(size: 16, weight: .semibold)).lineLimit(1)
                            Image(systemName: "chevron.right").font(.system(size: 9, weight: .semibold))
                        }
                        metadata
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("查看剧集详情")
            let favorite = saved?.favorite == true
            Button {
                library.toggle(series)
            } label: {
                Text(favorite ? "已收藏" : "收藏")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Color(white: 0.10))
                    .frame(minWidth: 72, minHeight: 44)
                    .background {
                        RoundedRectangle(cornerRadius: 9).fill(favorite ? mint.opacity(0.30) : mint)
                            .padding(.vertical, 7)
                    }
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(favorite ? "取消收藏" : "收藏")
            .accessibilityAddTraits(favorite ? .isSelected : [])
        }
        .padding(.bottom, 2)
    }

    private var metadata: some View {
        HStack(spacing: 4) {
            if let label = currentSeason?.label.nonempty {
                Text(label).foregroundStyle(Color(red: 0.66, green: 0.40, blue: 0.15))
            }
            let count = max(series.episodeCount, selection.episodes.count)
            if !series.status.isEmpty {
                Text(series.status)
            } else if count > 0 {
                Text("共\(count)集")
            }
        }
        .font(.caption)
        .foregroundStyle(subdued)
        .lineLimit(1)
    }

    private var tabs: some View {
        HStack(spacing: 22) {
            ForEach(PanelTab.allCases, id: \.self) { item in
                Button {
                    tab = item
                } label: {
                    Text(item.rawValue)
                        .font(.system(size: 16, weight: tab == item ? .semibold : .regular))
                        .foregroundStyle(tab == item ? ink : subdued)
                        .frame(minWidth: 33, minHeight: 38, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(tab == item ? .isSelected : [])
            }
        }
    }

    private var seasonsRow: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                ForEach(seasons) { season in
                    let isCurrent = season.current || season.id == series.id
                    Button {
                        if !isCurrent { onOpenSeries(season.series) }
                    } label: {
                        Text(season.label.nonempty ?? season.title)
                            .font(.system(size: 14, weight: isCurrent ? .semibold : .regular))
                            .lineLimit(1)
                            .padding(.horizontal, 11)
                            .frame(minHeight: 34)
                            .foregroundStyle(isCurrent ? mintInk : ink)
                            .background(isCurrent ? mint.opacity(0.25) : .clear, in: RoundedRectangle(cornerRadius: 6))
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isCurrent ? .isSelected : [])
                }
            }
        }
        .scrollIndicators(.hidden)
    }

    private var rangeRow: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal) {
                HStack(spacing: landscape ? 14 : 24) {
                    ForEach(0..<groupCount, id: \.self) { batch in
                        Button {
                            group = batch
                        } label: {
                            Text(rangeTitle(for: batch))
                                .font(.system(size: 13, weight: clampedGroup == batch ? .semibold : .regular))
                                .monospacedDigit()
                                .foregroundStyle(clampedGroup == batch ? ink : subdued)
                                .frame(minHeight: 32)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .id(batch)
                        .accessibilityAddTraits(clampedGroup == batch ? .isSelected : [])
                    }
                }
            }
            .scrollIndicators(.hidden)
            .onChange(of: clampedGroup, initial: true) { proxy.scrollTo(clampedGroup, anchor: .center) }
        }
    }

    private func rangeTitle(for batch: Int) -> String {
        let start = batch * groupSize
        let end = min(start + groupSize, selection.episodes.count) - 1
        let episodes = selection.episodes
        let first = episodes[start].index
        let last = episodes[end].index
        return "\(first > 0 ? first : start + 1)–\(last > 0 ? last : end + 1)"
    }

    private var episodeGrid: some View {
        let spacing: CGFloat = landscape ? 11 : 8
        let columns = Array(repeating: GridItem(.flexible(minimum: 0), spacing: spacing),
                            count: landscape ? 4 : 6)
        return Group {
            if selection.episodes.isEmpty {
                Text("暂无可播放的剧集").font(.subheadline).foregroundStyle(subdued)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                LazyVGrid(columns: columns, spacing: spacing) {
                    ForEach(activeBatch) { episode in
                        episodeCell(episode)
                    }
                }
            }
        }
        .padding(.bottom, 8)
    }

    private func episodeCell(_ episode: Episode) -> some View {
        let selected = episode.id == current.id
        let watched = saved?.positions[episode.id] != nil
        let tint = landscape ? mint : mintInk
        let surface = landscape ? Color(white: 0.15) : Color(white: 0.956)
        return Button { onChoose(episode) } label: {
            Text(episode.index > 0 ? "\(episode.index)" : episode.title)
                .font(.system(size: 14, weight: selected ? .semibold : .regular))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .foregroundStyle(selected ? tint : watched ? subdued : ink)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .aspectRatio(1, contentMode: .fit)
                .background(selected ? mint.opacity(landscape ? 0.105 : 0.25) : surface,
                            in: RoundedRectangle(cornerRadius: 9))
                .overlay(alignment: .topTrailing) {
                    if selected {
                        HStack(alignment: .center, spacing: 1.5) {
                            Capsule().frame(width: 1.5, height: 4)
                            Capsule().frame(width: 1.5, height: 8)
                            Capsule().frame(width: 1.5, height: 5.5)
                        }
                        .foregroundStyle(tint)
                        .padding(7)
                        .accessibilityHidden(true)
                    }
                }
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(episode.label)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var introduction: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(series.abstract.nonempty ?? "暂无剧情简介")
                .font(.subheadline)
                .foregroundStyle(series.abstract.isEmpty ? subdued : ink)
                .fixedSize(horizontal: false, vertical: true)
            Button(action: onDetails) {
                Label("剧集详情", systemImage: "arrow.up.right")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(mintInk)
                    .frame(minHeight: 44)
            }
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var seriesList: some View {
        VStack(alignment: .leading, spacing: 8) {
            if fetchingSeasons && seasons.isEmpty {
                ProgressView().frame(maxWidth: .infinity)
                    .accessibilityLabel("正在加载系列剧")
            } else if seasonsFailed && seasons.isEmpty {
                Button("加载失败，点此重试") { seasonsRetry += 1 }
                    .font(.subheadline).foregroundStyle(mintInk).frame(minHeight: 44)
            } else if seasons.isEmpty {
                Text("暂无其他系列剧").font(.subheadline).foregroundStyle(subdued)
            }
            ForEach(seasons) { season in
                let isCurrent = season.current || season.id == series.id
                Button {
                    if !isCurrent { onOpenSeries(season.series) }
                } label: {
                    HStack(spacing: 10) {
                        PosterImage(url: season.coverURL, radius: 5).frame(width: 32)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(season.title.nonempty ?? season.label).font(.subheadline.weight(.medium))
                            let detail = [season.label.nonempty, season.series.status.nonempty].compactMap { $0 }
                            if !detail.isEmpty {
                                Text(detail.joined(separator: " · ")).font(.caption).foregroundStyle(subdued)
                            }
                        }
                        Spacer()
                        if isCurrent {
                            Text("当前").font(.caption.weight(.semibold)).foregroundStyle(mintInk)
                        } else {
                            Image(systemName: "chevron.right").font(.caption2.weight(.semibold))
                        }
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isCurrent ? .isSelected : [])
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func loadSeasons() async {
        guard seasons.isEmpty else { return }
        fetchingSeasons = true
        seasonsFailed = false
        defer { fetchingSeasons = false }
        do {
            let loaded: [Season] = try await HongguoAPI.items(Request(action: "seasons", seriesID: series.id))
            try Task.checkCancellation()
            var known: Set<String> = []
            seasons = loaded.filter { !$0.id.isEmpty && known.insert($0.id).inserted }
        } catch {
            if !Task.isCancelled { seasonsFailed = true }
        }
    }
}
