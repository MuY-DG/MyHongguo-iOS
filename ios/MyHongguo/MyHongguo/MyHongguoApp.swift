import SwiftUI
import UIKit
import AVKit
import OSLog

final class PlayerOrientationDelegate: NSObject, UIApplicationDelegate {
    static var mask: UIInterfaceOrientationMask = .portrait
    static weak var pictureInPictureController: AVPictureInPictureController?

    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        Self.mask
    }

    static func setFullscreen(_ fullscreen: Bool) {
        mask = fullscreen ? .landscape : .portrait
        guard let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene }).first(where: { $0.keyWindow != nil }) else { return }
        var controller = scene.keyWindow?.rootViewController
        while let current = controller {
            current.setNeedsUpdateOfSupportedInterfaceOrientations()
            controller = current.presentedViewController
        }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask))
    }
}

@main
struct MyHongguoApp: App {
    @UIApplicationDelegateAdaptor(PlayerOrientationDelegate.self) private var orientationDelegate
    @StateObject private var library = WatchLibrary()
    @State private var player: PlayerSelection?
    @State private var loadingSeries: Series?
    @State private var pendingSeries: Series?
    @State private var playbackProblem: PlaybackProblem?
    @State private var tab = Tab.home
    @State private var homeFullscreen = false
    @State private var homeSpeedHolding = false
    @State private var homePath: [Route] = []
    @AppStorage("appearance") private var appearance = "system"

    private enum Tab: Hashable { case home, browse, rank, library }

    private struct PlaybackProblem {
        let series: Series
        let message: String
    }

    var body: some Scene {
        WindowGroup {
            TabView(selection: $tab) {
                NavigationStack(path: $homePath) {
                    ComicPlaybackFeed(
                        active: tab == .home && homePath.isEmpty && player == nil && loadingSeries == nil,
                        onFullscreenChange: { homeFullscreen = $0 },
                        onSpeedHoldChange: { homeSpeedHolding = $0 },
                        openPlayer: play
                    )
                    .toolbar(.hidden, for: .navigationBar)
                    .toolbar(.hidden, for: .tabBar)
                    .safeAreaInset(edge: .bottom, spacing: 0) {
                        if !homeFullscreen {
                            homeNavigation
                                .opacity(homeSpeedHolding ? 0 : 1)
                                .allowsHitTesting(!homeSpeedHolding)
                                .accessibilityHidden(homeSpeedHolding)
                        }
                    }
                    .modifier(Destinations(openPlayer: play))
                }
                .tabItem { Label("首页", systemImage: "play.rectangle") }.tag(Tab.home)
                NavigationStack { BrowseView().modifier(Destinations(openPlayer: play)) }
                    .tabItem { Label("发现", systemImage: "safari") }.tag(Tab.browse)
                NavigationStack { RankingsView().modifier(Destinations(openPlayer: play)) }
                    .tabItem { Label("榜单", systemImage: "chart.line.uptrend.xyaxis") }.tag(Tab.rank)
                NavigationStack { LibraryView().modifier(Destinations(openPlayer: play)) }
                    .tabItem { Label("追剧", systemImage: "heart") }.tag(Tab.library)
            }
            .onChange(of: tab) {
                if tab != .home {
                    homeFullscreen = false
                    homeSpeedHolding = false
                }
            }
            .tint(HongguoStyle.coral)
            .environmentObject(library)
            .environment(\.playSeries, playSeries)
            .preferredColorScheme(appearance == "dark" ? .dark : appearance == "light" ? .light : nil)
            .task { await library.restoreSession() }
            .overlay {
                if loadingSeries != nil {
                    ZStack {
                        Color.black.opacity(0.24).ignoresSafeArea()
                        VStack(spacing: 12) {
                            ProgressView("正在加载剧集")
                            Button("取消", role: .cancel) { loadingSeries = nil }
                        }
                        .padding(20)
                        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18))
                    }
                }
            }
            .task(id: loadingSeries?.id) {
                if let series = loadingSeries { await loadPlayback(for: series) }
            }
            .fullScreenCover(item: $player, onDismiss: {
                if let pendingSeries {
                    self.pendingSeries = nil
                    playSeries(pendingSeries)
                }
            }) { selection in
                PlayerScreen(selection: selection, onOpenSeries: { series in
                    pendingSeries = series
                    player = nil
                })
                .id(selection.id)
                .environmentObject(library)
            }
            .alert("无法播放", isPresented: Binding(
                get: { playbackProblem != nil },
                set: { if !$0 { playbackProblem = nil } }
            ), presenting: playbackProblem) { problem in
                Button("重试") { playSeries(problem.series) }
                Button("关闭", role: .cancel) {}
            } message: { problem in
                Text(problem.message)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)) { _ in
                if PlayerOrientationDelegate.pictureInPictureController?.isPictureInPictureActive != true {
                    HGResetMedia()
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
                if PlayerOrientationDelegate.pictureInPictureController?.isPictureInPictureActive != true {
                    HGResetMedia()
                }
            }
        }
    }

    private var homeNavigation: some View {
        HStack(spacing: 0) {
            ForEach([(Tab.home, "首页"), (.browse, "剧场"), (.rank, "榜单"), (.library, "追剧")], id: \.0) { target, label in
                Button { tab = target } label: {
                    Text(label)
                        .font(.system(size: 14, weight: target == .home ? .semibold : .medium))
                        .foregroundStyle(.white.opacity(target == .home ? 1 : 0.5))
                        .frame(maxWidth: .infinity, minHeight: 46)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(target == .home ? .isSelected : [])
            }
        }
        .background(Color(white: 0.115).ignoresSafeArea(edges: .bottom))
    }

    private func play(_ selection: PlayerSelection) { player = selection }

    private func playSeries(_ series: Series) {
        guard player == nil, loadingSeries == nil else { return }
        loadingSeries = series
    }

    private func loadPlayback(for series: Series) async {
        do {
            let episodes: [Episode] = try await HongguoAPI.items(Request(action: "episodes", seriesID: series.id))
            try Task.checkCancellation()
            guard loadingSeries?.id == series.id else { return }
            let savedEpisode = library.entry(for: series)?.episodeID
            guard let initial = episodes.first(where: { $0.id == savedEpisode }) ?? episodes.first else {
                throw HongguoError(message: series.releaseStatus == 1 ? "暂未上线" : "暂无可播放的剧集")
            }
            loadingSeries = nil
            play(PlayerSelection(series: series, episodes: episodes, initial: initial))
        } catch {
            guard !Task.isCancelled, loadingSeries?.id == series.id else { return }
            loadingSeries = nil
            playbackProblem = PlaybackProblem(series: series, message: error.localizedDescription)
        }
    }
}

private struct Destinations: ViewModifier {
    let openPlayer: (PlayerSelection) -> Void

    func body(content: Content) -> some View {
        content.navigationDestination(for: Route.self) { route in
            switch route {
            case .series(let series):
                DetailView(seed: series, openPlayer: openPlayer)
            case .person(let id, let name):
                PersonView(id: id, name: name)
            case .search(let query):
                SearchScreen(initial: query)
                    .toolbar(.visible, for: .navigationBar)
            case .settings:
                SettingsView()
            }
        }
    }
}

private struct ComicPlaybackFeed: View {
    let active: Bool
    let onFullscreenChange: (Bool) -> Void
    let onSpeedHoldChange: (Bool) -> Void
    let openPlayer: (PlayerSelection) -> Void

    @AppStorage("homeFeedScope") private var storedScope = "漫剧"
    @AppStorage("homeFeedSwipeEpisodes") private var swipeEpisodes = false

    private var scope: String {
        switch storedScope {
        case "全部", "真人剧", "漫剧": return storedScope
        case "短剧": return "真人剧"
        default: return "漫剧"
        }
    }

    var body: some View {
        FeedChannel(active: active, scope: scope, swipeEpisodes: swipeEpisodes,
                    switchScope: { storedScope = $0 },
                    toggleSwipeEpisodes: { swipeEpisodes.toggle() },
                    onFullscreenChange: onFullscreenChange, onSpeedHoldChange: onSpeedHoldChange,
                    openPlayer: openPlayer)
            .id(scope)
    }
}

struct HomeFeedTabs: View {
    let scope: String
    let swipeEpisodes: Bool
    let select: (String) -> Void
    let toggleSwipeEpisodes: () -> Void

    private let scopes = ["全部", "真人剧", "漫剧"]

    var body: some View {
        HStack(spacing: 18) {
            ForEach(scopes, id: \.self) { name in
                Button { select(name) } label: {
                    VStack(spacing: 4) {
                        Text(name).font(.system(size: 16, weight: name == scope ? .semibold : .medium))
                            .foregroundStyle(.white.opacity(name == scope ? 1 : 0.62))
                        Capsule().fill(name == scope ? .white : .clear)
                            .frame(width: 16, height: 2)
                    }
                    .frame(minWidth: 40, minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(name == scope ? .isSelected : [])
            }
        }
        .frame(maxWidth: .infinity)
        .overlay(alignment: .leading) {
            Button(action: toggleSwipeEpisodes) {
                Text(swipeEpisodes ? "换集" : "换剧")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(.white.opacity(0.92))
                    .padding(.horizontal, 10)
                    .frame(minHeight: 28)
                    .background(.white.opacity(swipeEpisodes ? 0.24 : 0.14), in: Capsule())
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("刷剧下滑：\(swipeEpisodes ? "换一集" : "换一部")")
            .accessibilityHint("轻点切换上下滑换剧或换集")
            .padding(.leading, 11)
        }
        .overlay(alignment: .trailing) {
            NavigationLink(value: Route.search(query: "")) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 21, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("搜索")
            .padding(.trailing, 11)
        }
    }
}

private struct FeedChannel: View {
    let active: Bool
    let scope: String
    let swipeEpisodes: Bool
    let switchScope: (String) -> Void
    let toggleSwipeEpisodes: () -> Void
    let onFullscreenChange: (Bool) -> Void
    let onSpeedHoldChange: (Bool) -> Void
    let openPlayer: (PlayerSelection) -> Void

    @StateObject private var feed: ComicFeed
    @State private var request = ComicFeed.Move(direction: 1)
    @State private var feedFullscreen = false
    @AppStorage("quality") private var feedQuality = "auto"
    @EnvironmentObject private var library: WatchLibrary
    @Environment(\.playSeries) private var openSeries

    init(active: Bool, scope: String, swipeEpisodes: Bool,
         switchScope: @escaping (String) -> Void,
         toggleSwipeEpisodes: @escaping () -> Void,
         onFullscreenChange: @escaping (Bool) -> Void, onSpeedHoldChange: @escaping (Bool) -> Void,
         openPlayer: @escaping (PlayerSelection) -> Void) {
        self.active = active
        self.scope = scope
        self.swipeEpisodes = swipeEpisodes
        self.switchScope = switchScope
        self.toggleSwipeEpisodes = toggleSwipeEpisodes
        self.onFullscreenChange = onFullscreenChange
        self.onSpeedHoldChange = onSpeedHoldChange
        self.openPlayer = openPlayer
        _feed = StateObject(wrappedValue: ComicFeed(scope: scope))
    }

    private var loadingNoun: String { scope == "全部" ? "短剧" : scope }

    var body: some View {
        ZStack(alignment: .top) {
            PlayerScreen.portraitBackdrop.ignoresSafeArea()
            ZStack {
                if active, let selection = feed.selection {
                    PlayerScreen(
                        selection: selection,
                        onFeedSwipe: { direction in
                            await feed.prepare(direction, scope: scope, isWatched: { library.hasWatched($0) })
                        },
                        onFeedCommit: { next, direction in
                            feed.commit(next, direction: direction)
                        },
                        onFullscreenChange: {
                            feedFullscreen = $0
                            onFullscreenChange($0)
                        },
                        onOpenFullStory: openPlayer,
                        onOpenSeries: openSeries,
                        neighboringSelection: { feed.neighbor($0) },
                        onSpeedHoldChange: onSpeedHoldChange,
                        feedSwipeEpisodes: swipeEpisodes
                    )
                } else if active, let error = feed.error {
                    FailureView(message: error) { request = ComicFeed.Move(direction: 1, refresh: true) }
                        .padding(24)
                } else if active {
                    VStack(spacing: 12) {
                        ProgressView().tint(.white)
                        Text("正在为你随机挑选\(loadingNoun)").font(.subheadline).foregroundStyle(.secondary)
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()
            if active && !feedFullscreen {
                HomeFeedTabs(scope: scope, swipeEpisodes: swipeEpisodes,
                             select: switchScope, toggleSwipeEpisodes: toggleSwipeEpisodes)
                if feed.selection != nil, let error = feed.error {
                    Button {
                        request = ComicFeed.Move(direction: request.direction, refresh: true)
                    } label: {
                        Label(error + " · 重试", systemImage: "arrow.clockwise")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12).frame(minHeight: 40)
                            .background(.black.opacity(0.8), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 49)
                }
            }
        }
        .ignoresSafeArea(.container, edges: feedFullscreen ? .all : [])
        .foregroundStyle(.white)
        .environment(\.colorScheme, .dark)
        .task(id: active ? request.id : nil) {
            guard active else { return }
            await feed.move(request, scope: scope, isWatched: { library.hasWatched($0) })
        }
        .task(id: active ? feed.selection?.id : nil) {
            guard active, feed.selection != nil else { return }
            await feed.prime(scope: scope, isWatched: { library.hasWatched($0) })
        }
        .task(id: frameKey(feed.neighbor(-1))) {
            await warmFirstFrame(feed.neighbor(-1))
        }
        .task(id: frameKey(feed.neighbor(1))) {
            await warmFirstFrame(feed.neighbor(1))
        }
        .onChange(of: active) {
            if !active {
                feed.cancelPriming()
                onSpeedHoldChange(false)
            }
        }
        .onDisappear {
            feed.cancelPriming()
            onSpeedHoldChange(false)
        }
    }

    private func frameKey(_ selection: PlayerSelection?) -> String? {
        guard active, let selection else { return nil }
        return "\(selection.initial.id):\(feedQuality)"
    }

    private func warmFirstFrame(_ selection: PlayerSelection?) async {
        guard active, let selection else { return }
        await EpisodeFirstFrames.shared.warm(selection.initial, quality: feedQuality)
    }
}

@MainActor
private final class ComicFeed: ObservableObject {
    struct Move {
        let id = UUID()
        let direction: Int
        var refresh = false
    }

    @Published private(set) var selection: PlayerSelection?
    @Published private(set) var loading = false
    @Published private(set) var error: String?
    @Published private var preparedNext: PlayerSelection?

    private struct CachedEpisode: Codable {
        let id: String
        let index: Int
        let title: String
        let duration: Int64
        var contentType: Int? = nil

        init(_ episode: Episode) {
            id = episode.id
            index = episode.index
            title = episode.title
            duration = episode.duration
            contentType = episode.contentType
        }

        var episode: Episode { Episode(id: id, index: index, title: title, duration: duration, contentType: contentType) }
    }

    // Persist only catalog/episode metadata, never access tokens or playable URLs.
    private struct CachedSelection: Codable {
        let stored: Date
        let series: Series
        let episodes: [CachedEpisode]
    }

    private struct ChannelPageState {
        var cursor = ""
        var cursors: Set<String> = []
        var exhausted = false
    }

    private struct LookupTimeout: Error {}
    private enum Outcome: Sendable {
        case playable(Series, [Episode])
        case empty(Series)
        case failed(Series, any Error)
        case cancelled
    }
    private struct Batch {
        var next: PlayerSelection?
        var processed: Set<String> = []
        var transient: [Series] = []
        var lastError: Error?
    }

    nonisolated private static let logger = Logger(subsystem: "dev.margbug.myhongguo", category: "FeedStartup")
    private static let maxCacheAge: TimeInterval = 18 * 60 * 60
    private static let maxCacheBytes = 512 * 1024
    private static let maxCachedEpisodes = 2_500
    private static let minFreshBuffer = 6
    private let defaults: UserDefaults
    private let cacheKey: String
    private var history: [PlayerSelection] = []
    private var index = -1
    private var freshQueue: [Series] = []
    private var watchedQueue: [Series] = []
    private var catalogIDs: Set<String> = []
    private var shownIDs: Set<String> = []
    private var channels: [String: ChannelPageState] = [:]
    private var channelTurn = 0
    private var activeRun: UUID?
    private var nextTask: Task<PlayerSelection?, Error>?
    private var nextTaskID: UUID?
    private var moveID: UUID?

    init(scope: String, defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let suffix: String
        switch scope {
        case "漫剧": suffix = "comic"
        case "真人剧": suffix = "live"
        default: suffix = "all"
        }
        cacheKey = "feed.startup.v2." + suffix
        guard let bytes = defaults.data(forKey: cacheKey),
              bytes.count <= Self.maxCacheBytes,
              let cached = try? JSONDecoder().decode(CachedSelection.self, from: bytes),
              (0..<Self.maxCacheAge).contains(Date().timeIntervalSince(cached.stored)),
              !cached.series.id.isEmpty, cached.series.releaseStatus != 1,
              cached.series.matchesFeedScope(scope),
              !cached.episodes.isEmpty, cached.episodes.count <= Self.maxCachedEpisodes else {
            Self.logger.debug("Feed cold start metadata cache miss")
            return
        }

        var seen: Set<String> = []
        let episodes = cached.episodes.map(\.episode).filter { !$0.id.isEmpty && seen.insert($0.id).inserted }
        guard let first = episodes.first else { return }
        let restored = PlayerSelection(series: cached.series, episodes: episodes, initial: first)
        selection = restored
        history = [restored]
        index = 0
        shownIDs = [restored.series.id]
        catalogIDs = [restored.series.id]
        Self.logger.debug("Feed cold start metadata cache hit with \(episodes.count, privacy: .public) episodes")
    }

    private func discoverChannels(for scope: String) -> [String] {
        switch scope {
        case "漫剧": return ["漫剧"]
        case "真人剧": return ["真人剧"]
        default: return ["推荐", "真人剧", "漫剧"]
        }
    }

    private func cache(_ item: PlayerSelection) {
        guard item.episodes.count <= Self.maxCachedEpisodes else { return }
        var catalogSeries = item.series
        catalogSeries.coverURL = ""
        let record = CachedSelection(stored: Date(), series: catalogSeries, episodes: item.episodes.map(CachedEpisode.init))
        if let data = try? JSONEncoder().encode(record), data.count <= Self.maxCacheBytes {
            defaults.set(data, forKey: cacheKey)
        }
    }

    private func pastOrFuture(_ direction: Int) -> PlayerSelection? {
        let target = index + (direction < 0 ? -1 : 1)
        return history.indices.contains(target) ? history[target] : nil
    }

    func neighbor(_ direction: Int) -> PlayerSelection? {
        if direction < 0 { return pastOrFuture(-1) }
        return pastOrFuture(1) ?? preparedNext
    }

    func prime(scope: String, isWatched: @escaping (String) -> Bool) async {
        guard !Task.isCancelled, !history.indices.contains(index + 1) else { return }
        _ = try? await loadNext(scope: scope, isWatched: isWatched)
    }

    func cancelPriming() {
        nextTask?.cancel()
        nextTask = nil
        nextTaskID = nil
        activeRun = nil
        moveID = nil
        loading = false
    }

    func prepare(_ direction: Int, scope: String, isWatched: @escaping (String) -> Bool) async -> PlayerSelection? {
        guard !Task.isCancelled else { return nil }
        error = nil
        if direction < 0 {
            return pastOrFuture(-1)
        }
        if let neighbor = neighbor(direction) { return neighbor }
        let noun = scope == "全部" ? "短剧" : scope
        do {
            let next = try await loadNext(scope: scope, isWatched: isWatched)
            guard !Task.isCancelled else { return nil }
            if next == nil { error = "暂时没有更多可播放的\(noun)" }
            return next
        } catch is CancellationError {
            return nil
        } catch is LookupTimeout {
            if !Task.isCancelled { self.error = "\(noun)推荐响应较慢，请重试" }
            return nil
        } catch {
            if !Task.isCancelled { self.error = "加载\(noun)失败" }
            return nil
        }
    }

    func commit(_ next: PlayerSelection, direction: Int) {
        error = nil
        if let existing = history.firstIndex(where: { $0.id == next.id }) {
            index = existing
        } else {
            shownIDs.insert(next.series.id)
            if direction < 0 && !history.isEmpty {
                history.insert(next, at: 0)
                index = 0
            } else {
                history.append(next)
                index = history.count - 1
            }
        }
        if preparedNext?.id == next.id { preparedNext = nil }
        selection = next
    }

    func move(_ request: Move, scope: String, isWatched: @escaping (String) -> Bool) async {
        guard !Task.isCancelled, selection == nil || request.refresh, !loading else { return }
        let id = UUID()
        moveID = id
        loading = true
        defer {
            if moveID == id {
                moveID = nil
                loading = false
            }
        }
        if request.refresh {
            resetCatalog(keepingCurrent: true)
        }
        guard let next = await prepare(request.direction, scope: scope, isWatched: isWatched), !Task.isCancelled,
              moveID == id else { return }
        commit(next, direction: request.direction)
    }

    private func resetCatalog(keepingCurrent: Bool) {
        channels.removeAll()
        channelTurn = 0
        if keepingCurrent, let cur = selection?.series.id {
            shownIDs = [cur]
        } else {
            shownIDs.removeAll()
        }
        catalogIDs = shownIDs
            .union(freshQueue.map(\.id))
            .union(watchedQueue.map(\.id))
    }

    private func loadNext(scope: String, isWatched: @escaping (String) -> Bool) async throws -> PlayerSelection? {
        if let preparedNext { return preparedNext }
        if let nextTask { return try await nextTask.value }
        let id = UUID()
        nextTaskID = id
        activeRun = id
        let cold = selection == nil
        let began = ContinuousClock.now
        let task = Task<PlayerSelection?, Error> { @MainActor in
            var selected = false
            defer {
                let ms = Self.elapsed(from: began)
                Self.logger.debug("Feed lookup cold=\(cold, privacy: .public) selected=\(selected, privacy: .public) total_ms=\(ms, privacy: .public)")
                if self.nextTaskID == id {
                    self.nextTask = nil
                    self.nextTaskID = nil
                    self.activeRun = nil
                }
            }
            let item = try await self.findPlayable(run: id, scope: scope, cold: cold, isWatched: isWatched)
            guard let item else { return nil }
            try Task.checkCancellation()
            guard self.activeRun == id else { throw CancellationError() }
            self.preparedNext = item
            self.cache(item)
            selected = true
            return item
        }
        nextTask = task
        return try await task.value
    }

    private func nextChannelToFetch(in list: [String]) -> String? {
        for offset in 0..<list.count {
            let idx = (channelTurn + offset) % list.count
            let name = list[idx]
            if channels[name]?.exhausted != true {
                channelTurn = (idx + 1) % list.count
                return name
            }
        }
        return nil
    }

    private func findPlayable(run: UUID, scope: String, cold: Bool, isWatched: (String) -> Bool) async throws -> PlayerSelection? {
        let coldDeadline = cold ? ContinuousClock.now.advanced(by: .seconds(12)) : nil
        func remaining(_ perRequest: Duration) throws -> Duration {
            guard let coldDeadline else { return perRequest }
            let budget = ContinuousClock.now.duration(to: coldDeadline)
            guard budget > .zero else { throw LookupTimeout() }
            return min(budget, perRequest)
        }

        let channelList = discoverChannels(for: scope)
        let apiScope = scope == "全部" ? "" : scope
        var pages = 0
        var candidates = 0
        var recycled = false
        var lastError: Error?
        var transient: [Series] = []
        let limit = cold ? 6 : 12
        defer {
            if activeRun == run {
                for item in transient {
                    if isWatched(item.id) { watchedQueue.append(item) }
                    else { freshQueue.append(item) }
                }
            }
        }

        while candidates < limit {
            try Task.checkCancellation()
            guard activeRun == run else { throw CancellationError() }

            // Re-classify any fresh items that were watched since being queued.
            if !freshQueue.isEmpty {
                let newlyWatched = freshQueue.filter { isWatched($0.id) }
                if !newlyWatched.isEmpty {
                    freshQueue.removeAll { isWatched($0.id) }
                    watchedQueue.append(contentsOf: newlyWatched)
                }
            }

            let needMore = freshQueue.isEmpty || (!cold && freshQueue.count < Self.minFreshBuffer && watchedQueue.isEmpty)
            if needMore, let ch = nextChannelToFetch(in: channelList), pages < (cold ? 4 : 6) {
                pages += 1
                var state = channels[ch] ?? ChannelPageState()
                let currentCursor = state.cursor
                let request = Request(action: "feed_discover", channel: ch, scope: apiScope, cursor: currentCursor)
                let began = ContinuousClock.now
                let page: Page<Series>
                do {
                    page = try await Self.bounded(remaining(.seconds(8))) { try await HongguoAPI.call(request) }
                    Self.logger.debug("Feed discover(\(ch, privacy: .public)) items=\(page.items?.count ?? 0, privacy: .public) ms=\(Self.elapsed(from: began), privacy: .public)")
                } catch {
                    Self.logger.debug("Feed discover(\(ch, privacy: .public)) failed ms=\(Self.elapsed(from: began), privacy: .public)")
                    if channelList.count == 1 || (freshQueue.isEmpty && watchedQueue.isEmpty) {
                        throw error
                    }
                    state.exhausted = true
                    channels[ch] = state
                    lastError = error
                    continue
                }
                try Task.checkCancellation()
                guard activeRun == run else { throw CancellationError() }

                for series in (page.items ?? []).shuffled()
                    where !series.id.isEmpty && !series.title.isEmpty && series.releaseStatus != 1 && series.matchesFeedScope(scope) {
                    if !shownIDs.contains(series.id), catalogIDs.insert(series.id).inserted {
                        if isWatched(series.id) {
                            watchedQueue.append(series)
                        } else {
                            freshQueue.append(series)
                        }
                    }
                }
                let nextCursor = page.cursor
                if page.hasMore && !nextCursor.isEmpty && nextCursor != currentCursor && state.cursors.insert(nextCursor).inserted {
                    state.cursor = nextCursor
                } else {
                    state.exhausted = true
                }
                channels[ch] = state
                if freshQueue.isEmpty && watchedQueue.isEmpty { continue }
            }

            // Prefer unseen dramas first, then fall back to watched, then recycle shown dramas.
            let batchSize = min(cold ? 2 : 1, limit - candidates)
            let picked: [Series]
            if !freshQueue.isEmpty {
                picked = Array(freshQueue.prefix(batchSize))
            } else if !watchedQueue.isEmpty {
                picked = Array(watchedQueue.prefix(batchSize))
            } else if !recycled && shownIDs.count > 1 {
                recycled = true
                resetCatalog(keepingCurrent: true)
                continue
            } else {
                break
            }

            candidates += picked.count
            let batch = await Self.firstPlayable(picked, scope: scope, timeout: try remaining(.seconds(cold ? 5 : 8)))
            try Task.checkCancellation()
            guard activeRun == run else { throw CancellationError() }
            freshQueue.removeAll { batch.processed.contains($0.id) }
            watchedQueue.removeAll { batch.processed.contains($0.id) }
            transient.append(contentsOf: batch.transient)
            if let item = batch.next { return item }
            lastError = batch.lastError ?? lastError
        }
        if let lastError { throw lastError }
        return nil
    }

    nonisolated private static func firstPlayable(_ candidates: [Series], scope: String, timeout: Duration) async -> Batch {
        await withTaskGroup(of: Outcome.self) { tasks in
            for series in candidates {
                tasks.addTask {
                    let began = ContinuousClock.now
                    do {
                        let episodes: [Episode] = try await bounded(timeout) {
                            try await HongguoAPI.items(Request(action: "episodes", seriesID: series.id))
                        }
                        try Task.checkCancellation()
                        logger.debug("Feed episodes items=\(episodes.count, privacy: .public) ms=\(elapsed(from: began), privacy: .public)")
                        var ids: Set<String> = []
                        let usable = episodes.filter { !$0.id.isEmpty && ids.insert($0.id).inserted }
                        guard !usable.isEmpty else { return .empty(series) }
                        var verified = series
                        if verified.resolvedContentType == 0,
                           let epType = usable.first(where: { $0.resolvedContentType > 0 })?.resolvedContentType {
                            verified.contentType = epType
                        }
                        if !verified.matchesFeedScope(scope) {
                            return .empty(series)
                        }
                        return .playable(verified, usable)
                    } catch {
                        if Task.isCancelled { return .cancelled }
                        logger.debug("Feed episodes failed ms=\(elapsed(from: began), privacy: .public)")
                        return .failed(series, error)
                    }
                }
            }
            var batch = Batch()
            while let outcome = await tasks.next() {
                switch outcome {
                case .playable(let series, let episodes):
                    guard let first = episodes.first else { continue }
                    batch.processed.insert(series.id)
                    batch.next = PlayerSelection(series: series, episodes: episodes, initial: first)
                    tasks.cancelAll()
                    return batch
                case .empty(let series):
                    batch.processed.insert(series.id)
                case .failed(let series, let error):
                    batch.processed.insert(series.id)
                    batch.transient.append(series)
                    batch.lastError = error
                case .cancelled:
                    break
                }
            }
            return batch
        }
    }

    nonisolated private static func bounded<T: Sendable>(
        _ timeout: Duration, operation: @escaping @Sendable () async throws -> T
    ) async throws -> T {
        try await withThrowingTaskGroup(of: T.self) { tasks in
            tasks.addTask(operation: operation)
            tasks.addTask {
                try await Task.sleep(for: timeout)
                throw LookupTimeout()
            }
            defer { tasks.cancelAll() }
            guard let result = try await tasks.next() else { throw CancellationError() }
            return result
        }
    }

    nonisolated private static func elapsed(from start: ContinuousClock.Instant) -> Int64 {
        let elapsed = start.duration(to: .now).components
        return elapsed.seconds * 1_000 + elapsed.attoseconds / 1_000_000_000_000_000
    }

}

struct DiscoveryArchiveView: View {
    @StateObject private var live = Feed<Page<Series>>()
    @StateObject private var comic = Feed<Page<Series>>()
    @EnvironmentObject private var library: WatchLibrary
    @State private var mode = "双星"
    @State private var liveOffset = 0
    @State private var comicOffset = 0

    private let modes = ["双星", "真人剧", "漫剧"].map { Choice($0) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 19) {
                ScreenHeading(title: "双星引力场")
                Choices(items: modes, selection: $mode)
                if let entry = library.recent.first {
                    VStack(alignment: .leading, spacing: 8) {
                        SectionHeading(title: "继续观看")
                        SeriesRow(series: entry.series, subtitle: "看到第 \(entry.episodeIndex ?? 1) 集")
                    }
                }
                if mode != "漫剧" {
                    wing(title: "真人剧", comicTheme: false, feed: live, offset: $liveOffset)
                }
                if mode != "真人剧" {
                    wing(title: "漫剧", comicTheme: true, feed: comic, offset: $comicOffset)
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 10)
            .padding(.bottom, 22)
        }
        .modifier(PageSurface())
        .toolbar(.visible, for: .navigationBar)
        .navigationTitle("双星引力场")
        .navigationBarTitleDisplayMode(.inline)
        .task { if live.page == nil && comic.page == nil { await refresh() } }
        .refreshable { await refresh() }
    }

    private func refresh() async {
        liveOffset = 0
        comicOffset = 0
        async let a: Void = live.load(reset: true) { Request(action: "discover", channel: "真人剧", cursor: $0) }
        async let b: Void = comic.load(reset: true) { Request(action: "discover", channel: "漫剧", cursor: $0) }
        _ = await (a, b)
    }

    private func wing(title: String, comicTheme: Bool, feed: Feed<Page<Series>>, offset: Binding<Int>) -> some View {
        let tint = comicTheme ? HongguoStyle.violet : HongguoStyle.coral
        let ink: Color = comicTheme ? .white : Color(red: 0.24, green: 0.12, blue: 0.12)
        let fill = comicTheme
            ? [Color(red: 0.19, green: 0.14, blue: 0.33), Color(red: 0.07, green: 0.05, blue: 0.13)]
            : [Color(red: 1, green: 0.94, blue: 0.91), Color(red: 1, green: 0.86, blue: 0.81)]
        let cards = Array(feed.items.dropFirst(offset.wrappedValue).prefix(2))
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Circle().fill(tint).frame(width: 7, height: 7).accessibilityHidden(true)
                Text(title).font(.title3.bold()).accessibilityAddTraits(.isHeader)
                Spacer()
                Button {
                    Task {
                        let nextOffset = offset.wrappedValue + 2
                        if nextOffset >= feed.items.count && feed.hasNext {
                            await feed.load(reset: false) { Request(action: "discover", channel: title, cursor: $0) }
                        }
                        offset.wrappedValue = nextOffset < feed.items.count ? nextOffset : 0
                    }
                } label: {
                    Label("换一批", systemImage: "arrow.clockwise")
                        .font(.caption.weight(.semibold)).padding(.horizontal, 8).frame(minHeight: 44)
                }
                .buttonStyle(.plain)
                .disabled(feed.loading || (feed.items.count <= 2 && !feed.hasNext))
            }
            if cards.isEmpty {
                FeedFooter(feed: feed) {
                    Task { await feed.load(reset: true) { Request(action: "discover", channel: title, cursor: $0) } }
                }
                .frame(minHeight: 140)
            } else {
                HStack(alignment: .top, spacing: 10) {
                    ForEach(cards) { series in
                        SeriesPlaybackCover(series: series)
                            .overlay(alignment: .bottomLeading) {
                                VStack(alignment: .leading, spacing: 3) {
                                    NavigationLink(value: Route.series(series)) {
                                        Text(series.title).font(.subheadline.bold()).lineLimit(2)
                                    }
                                    .buttonStyle(.plain)
                                    if !series.status.isEmpty {
                                        Text(series.status).font(.caption2).foregroundStyle(.white.opacity(0.85))
                                            .allowsHitTesting(false)
                                    }
                                }
                                .foregroundStyle(.white)
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background {
                                    LinearGradient(colors: [.clear, .black.opacity(0.94)],
                                                   startPoint: .top, endPoint: .bottom).allowsHitTesting(false)
                                }
                            }
                            .clipShape(RoundedRectangle(cornerRadius: 13))
                    }
                    if cards.count == 1 { Color.clear.frame(maxWidth: .infinity) }
                }
            }
        }
        .padding(.horizontal, 13)
        .padding(.bottom, 13)
        .foregroundStyle(ink)
        .background {
            RoundedRectangle(cornerRadius: 24)
                .fill(LinearGradient(colors: fill, startPoint: .topLeading, endPoint: .bottomTrailing))
                .overlay(alignment: .topTrailing) {
                    Ellipse().strokeBorder(tint.opacity(0.21), lineWidth: 1)
                        .frame(width: 182, height: 82).rotationEffect(.degrees(-29)).offset(x: 32, y: -20)
                }
                .clipShape(RoundedRectangle(cornerRadius: 24))
        }
        .environment(\.colorScheme, comicTheme ? .dark : .light)
    }
}
