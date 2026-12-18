import AVFoundation
import AVKit
import MediaPlayer
import SwiftUI
import UIKit

private final class PlayerLifetime: ObservableObject {
    let player = AVPlayer()
    var timeObserver: Any?
    var itemObserver: NSKeyValueObservation?
    var lease: PlaybackLease?

    deinit {
        player.pause()
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        itemObserver = nil
        player.replaceCurrentItem(with: nil)
        lease = nil
    }
}

struct PlayerScreen: View {
    private let incomingSelection: PlayerSelection
    @State private var selection: PlayerSelection
    private let onFeedSwipe: ((Int) async -> PlayerSelection?)?
    private let onFeedCommit: ((PlayerSelection, Int) -> Void)?
    private let onFullscreenChange: ((Bool) -> Void)?
    private let onOpenFullStory: ((PlayerSelection) -> Void)?
    private let onOpenSeries: ((Series) -> Void)?
    private let neighboringSelection: ((Int) -> PlayerSelection?)?
    private let onSpeedHoldChange: ((Bool) -> Void)?
    private let onScrubbingChange: ((Bool) -> Void)?
    private let feedSwipeEpisodes: Bool
    private let isActive: Bool

    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @EnvironmentObject private var library: WatchLibrary
    @AppStorage("quality") private var defaultQuality = "auto"
    @AppStorage("autoplay") private var autoplay = true
    @AppStorage("autoplayNextSeason") private var autoplayNextSeason = true
    @AppStorage("danmaku") private var showDanmaku = true

    @StateObject private var lifetime = PlayerLifetime()
    private var player: AVPlayer { lifetime.player }
    @State private var episode: Episode
    @State private var qualityOverride: String?
    @State private var speed: Float = 1
    @State private var speedHold: SpeedHold?
    @State private var speedLocked = false
    @State private var speedLockFlash: SpeedHold?
    @State private var speedLockTask: Task<Void, Never>?
    @State private var lease: PlaybackLease?
    @State private var loadedKey: LoadID?
    @State private var prefetched: Prefetched?
    @State private var inFlightPrefetch: InFlightPrefetch?
    @State private var timeObserver: Any?
    @State private var itemObserver: NSKeyValueObservation?
    @State private var position: Double = 0
    @State private var duration: Double = 0
    @State private var lastSaved: Double = 0
    @State private var activeEpisode: Episode?
    @GestureState private var dragging = false
    @State private var gesture: PlaybackGesture?
    @State private var dragPosition: Double?
    @State private var barScrubLastX: CGFloat?
    @State private var feedBarScrubbing = false
    @State private var portraitBarScrubbing = false
    @State private var landscapeBarScrubbing = false
    @State private var scrubThumbnail: CGImage?
    @State private var scrubPreviewTask: Task<Void, Never>?
    @State private var lastScrubBucket = -1
    @State private var portraitProgressFrame = CGRect.null
    @State private var landscapeProgressFrame = CGRect.null
    @State private var pageOffset: CGFloat = 0
    @State private var previewDirection = 0
    @State private var pagingTo: Episode?
    @State private var feedTurnTask: Task<Void, Never>?
    @State private var feedTurnID: UUID?
    @State private var feedTurnTarget: PlayerSelection?
    @State private var feedDraggedAt: Date?
    @State private var feedback: Feedback?
    @State private var feedbackTask: Task<Void, Never>?
    @State private var landscapePlaybackFlash = false
    @State private var landscapePlaybackTask: Task<Void, Never>?
    @State private var fullscreen = false
    @State private var fullscreenLandscape = false
    @State private var fullscreenControlsVisible = false
    @State private var fullscreenControlsTask: Task<Void, Never>?
    @State private var clean = false
    @State private var videoRatio: CGFloat = 9.0 / 16
    @State private var displayedItem: AVPlayerItem?
    @ObservedObject private var firstFrames = EpisodeFirstFrames.shared
    @State private var foreground = true
    @State private var suspended = false
    @State private var canRecover = true
    @State private var loading = true
    @State private var autoAdvancing = false
    @State private var showSpinner = false
    @State private var backgroundedAt: Date?
    @State private var leaseProxyGen: UInt64 = 0
    @State private var proxyResetDuringBackground = false
    @State private var wantsPlayback = true
    @State private var ready = false
    @State private var streaming = false
    @State private var failure: String?
    @State private var attempt = 0
    @State private var panel: Panel?
    @GestureState private var drawerDrag: CGFloat = 0
    @State private var controlsLocked = false
    @State private var landscapeAdjustment: LandscapeAdjustment?
    @State private var landscapeAdjustmentTask: Task<Void, Never>?
    @State private var adjustmentDragging = false
    @State private var landscapeBrightness: Double = 0.5
    @StateObject private var systemVolume = SystemVolumeController()
    private enum LandscapeAdjustment: Equatable { case brightness, volume }
    @State private var showingDetails = false
    @State private var pendingRelated: Series?
    @State private var pendingSeason: PlayerSelection?
    @State private var pendingStoryEpisode: Episode?
    @State private var seasons: [Season] = []
    @State private var seasonsSeriesID = ""
    @State private var followCounts: [String: Int64] = [:]
    @State private var nextSeasonTask: Task<Void, Never>?
    @State private var startFromBeginning = false
    @State private var portraitPause = false
    @State private var sleepTask: Task<Void, Never>?
    @State private var sleepMinutes: Int?
    @State private var pictureInPicture: AVPictureInPictureController?
    @AppStorage("danmakuSize") private var danmakuSize = "标准"
    @AppStorage("danmakuLanes") private var danmakuLanes = 4
    @AppStorage("danmakuOpacity") private var danmakuOpacity = 1.0
    @State private var danmakuStart: Double = 0
    @State private var danmakuEpisode: String?
    @State private var danmakuTotal = 0
    @State private var danmakuTask: Task<Void, Never>?
    @StateObject private var bullets = Feed<DanmakuPage>()

    private enum Panel: String, Identifiable {
        case episodes, danmaku, speed, quality, options, danmakuSettings, fontSize, sleep
        var id: String { rawValue }
    }

    private enum PlaybackGesture {
        case episodes
        case back
        case seek(Double)
        case brightness(CGFloat)
        case volume(Float)
    }

    private struct SpeedHold {
        let start: CGPoint
        let target: CGRect
        let landscape: Bool
        var overLockTarget = false
    }

    private enum Feedback {
        case level(String, Float)
        case seek(Double)
        case playback(Bool)
        case message(String)
    }

    static let portraitBackdrop = Color(red: 0.09, green: 0.10, blue: 0.105)
    private var backdrop: Color { Self.portraitBackdrop }
    private let mint = Color(red: 0.02, green: 0.75, blue: 0.64)
    private var episodeTitle: String { episode.index > 0 ? "第\(episode.index)集" : episode.title }
    private let speeds: [Float] = [3, 2.5, 2, 1.75, 1.5, 1.25, 1, 0.75]
    private let heldSpeed: Float = 2
    private let qualities = ["auto", "360p", "480p", "540p", "720p", "1080p"]

    private struct PageLabels {
        let series: Series
        let episode: Episode
        let total: Int
        let elapsed: Double
        let duration: Double

        var episodeStatus: String {
            series.releaseStatus == 3 ? "更新至\(total)集" : "全\(total)集"
        }
        var episodeTitle: String { episode.index > 0 ? "第\(episode.index)集" : episode.title }
    }

    private func pageLabels(_ upcoming: PlayerSelection? = nil, episode next: Episode? = nil) -> PageLabels {
        let source = upcoming ?? selection
        let item = next ?? upcoming?.initial ?? episode
        let preview = upcoming != nil || next != nil
        let elapsed = preview ? library.entry(for: source.series)?.positions[item.id] ?? 0 : dragPosition ?? position
        return PageLabels(series: source.series, episode: item,
                          total: max(source.series.episodeCount, source.episodes.count),
                          elapsed: elapsed, duration: preview ? item.seconds : duration)
    }

    private struct LoadID: Hashable {
        let episode: String
        let quality: String
        let attempt: Int
    }

    private struct Prefetched {
        let episode: String
        let quality: String
        let lease: PlaybackLease
        let time = Date()
    }

    private struct InFlightPrefetch {
        let episode: String
        let quality: String
        let task: Task<PlaybackLease?, Never>
    }

    init(selection: PlayerSelection, onFeedSwipe: ((Int) async -> PlayerSelection?)? = nil,
         onFeedCommit: ((PlayerSelection, Int) -> Void)? = nil,
         onFullscreenChange: ((Bool) -> Void)? = nil,
         onOpenFullStory: ((PlayerSelection) -> Void)? = nil,
         onOpenSeries: ((Series) -> Void)? = nil,
         neighboringSelection: ((Int) -> PlayerSelection?)? = nil,
         onSpeedHoldChange: ((Bool) -> Void)? = nil,
         onScrubbingChange: ((Bool) -> Void)? = nil,
         feedSwipeEpisodes: Bool = false,
         isActive: Bool = true) {
        self.incomingSelection = selection
        _selection = State(initialValue: selection)
        self.onFeedSwipe = onFeedSwipe
        self.onFeedCommit = onFeedCommit
        self.onFullscreenChange = onFullscreenChange
        self.onOpenFullStory = onOpenFullStory
        self.onOpenSeries = onOpenSeries
        self.neighboringSelection = neighboringSelection
        self.onSpeedHoldChange = onSpeedHoldChange
        self.onScrubbingChange = onScrubbingChange
        self.feedSwipeEpisodes = feedSwipeEpisodes
        self.isActive = isActive
        _episode = State(initialValue: selection.initial)
    }

    private var isFeed: Bool { onFeedSwipe != nil }
    private var isFeedScrubbing: Bool { isFeed && !fullscreen && (feedBarScrubbing || dragPosition != nil) }
    private var fillsHomeFullscreen: Bool { isFeed && fullscreen && drawer == nil }
    private var acceptsFeedTap: Bool {
        !isFeed || (!dragging && !feedBarScrubbing && dragPosition == nil && gesture == nil && feedTurnID == nil && pageOffset == 0 &&
            (feedDraggedAt.map { Date().timeIntervalSince($0) > 0.20 } ?? true))
    }
    private var drawer: Panel? {
        guard let panel, panel == .episodes || panel == .options else { return nil }
        return panel
    }

    private var presentedSheet: Binding<Panel?> {
        Binding(get: { drawer == nil ? panel : nil }, set: { value in
            if drawer == nil { panel = value }
        })
    }

    private var quality: String { qualityOverride ?? defaultQuality }
    private var effectiveSpeed: Float { speedHold != nil || speedLocked ? heldSpeed : speed }
    private var loadID: LoadID { LoadID(episode: episode.id, quality: quality, attempt: attempt) }
    private var danmakuEnd: Double { bullets.items.map(\.seconds).max() ?? danmakuStart }
    private var selectedIndex: Int { selection.episodes.firstIndex(of: episode) ?? 0 }

    private var previousEpisode: Episode? { neighbor(-1) }
    private var nextEpisode: Episode? { neighbor(1) }

    private func neighbor(_ step: Int) -> Episode? {
        let index = selectedIndex + step
        return selection.episodes.indices.contains(index) ? selection.episodes[index] : nil
    }

    private var prefetchID: LoadID? {
        guard isActive, !suspended, foreground, ready, let nextEpisode else { return nil }
        return LoadID(episode: nextEpisode.id, quality: quality, attempt: 0)
    }

    private var spinnerPhase: Int {
        guard isActive, foreground, failure == nil, pagingTo == nil, pageOffset == 0, drawer == nil else {
            return 0
        }
        if loading {
            if autoAdvancing { return 3 }
            return displayedItem == nil ? 1 : 2
        }
        let showsCenter = ready && !loading &&
            (fullscreenLandscape ? (!wantsPlayback || landscapePlaybackFlash || fullscreenControlsVisible) : portraitPause) &&
            gesture == nil && feedback == nil && speedHold == nil && panel == nil
        if ready && wantsPlayback && !streaming && !showsCenter {
            return 2
        }
        return 0
    }

    private var playerCanvasWithTasks: some View {
        GeometryReader { geometry in
            GeometryReader { viewport in
                playbackCanvas(size: viewport.size, insets: geometry.safeAreaInsets)
            }
            .ignoresSafeArea()
        }
        .preferredColorScheme(.dark)
        .tint(HongguoStyle.warm)
        .statusBarHidden(isActive && fullscreenLandscape)
        .task(id: suspended ? nil : loadID) {
            if !suspended { await loadEpisode() }
        }
        .task(id: isFeed ? "" : selection.series.id) {
            if !isFeed { await loadSeasons(for: selection.series.id) }
        }
        .task(id: selection.series.id) {
            await loadFollowCount(for: selection.series)
        }
        .task(id: prefetchID) { await prefetch() }
        .task(id: spinnerPhase) {
            if spinnerPhase == 0 {
                showSpinner = false
                return
            }
            if showSpinner { return }
            let delayMs = spinnerPhase == 3 ? 2_000 : (spinnerPhase == 1 ? 220 : 450)
            do { try await Task.sleep(for: .milliseconds(delayMs)) } catch { return }
            guard !Task.isCancelled, spinnerPhase != 0 else { return }
            showSpinner = true
        }
        .task(id: isActive && ready && !suspended ? loadID : nil) {
            guard isActive, ready, !suspended, let lease else { return }
            let current = episode
            let quality = quality
            await firstFrames.warm(current, quality: quality, lease: lease)
        }
        .task(id: isActive && ready && !suspended && (!isFeed || feedSwipeEpisodes) ? previousEpisode?.id : nil) {
            if isActive, ready, !suspended, (!isFeed || feedSwipeEpisodes), let previousEpisode {
                await firstFrames.warm(previousEpisode, quality: quality)
            }
        }
        .onChange(of: incomingSelection.id) {
            adoptSelection(incomingSelection)
        }
        .onChange(of: isActive) {
            updateActiveState()
        }
        .onChange(of: speedHold != nil) {
            onSpeedHoldChange?(speedHold != nil)
        }
        .onChange(of: isFeedScrubbing) {
            onScrubbingChange?(isFeedScrubbing)
            if !isFeedScrubbing { clearScrubThumbnail() }
        }
        .onAppear(perform: handleAppear)
        .onDisappear(perform: handleDisappear)
        .onChange(of: scenePhase, initial: true) { updateScenePhase() }
        .onChange(of: panel) {
            if panel == nil { scheduleFullscreenControlsHide() }
            else { fullscreenControlsTask?.cancel() }
        }
        .onChange(of: dragging) { _, active in
            guard !active else { return }
            // A system-cancelled drag may reset the gesture state without onEnded.
            Task { @MainActor in
                if !dragging, gesture != nil { cancelDrag() }
            }
        }
        .onChange(of: showDanmaku) {
            if showDanmaku { refreshDanmaku(at: position) }
        }
    }

    private func handlePlaybackEnded(_ note: Notification) {
        guard !suspended, pagingTo == nil, feedTurnID == nil,
              note.object as? AVPlayerItem === player.currentItem else { return }
        if let activeEpisode {
            library.record(selection.series, activeEpisode, seconds: 0, duration: duration, force: true, finished: true)
        }
        ready = false
        if (isFeed || autoplay), let nextEpisode {
            switchTo(nextEpisode, autoAdvance: true)
            return
        }
        if !isFeed && autoplay && autoplayNextSeason {
            attemptNextSeason(from: selection.series.id)
            return
        }
        finishPlayback(message: (!isFeed && autoplay) ? "全剧播放完毕" : nil)
    }

    private func loadFollowCount(for series: Series) async {
        let id = series.id
        guard !id.isEmpty else { return }
        if series.resolvedFollowCount > 0 {
            followCounts[id] = series.resolvedFollowCount
            return
        }
        guard followCounts[id] == nil else { return }
        guard let detail: Series = try? await HongguoAPI.call(Request(action: "series", seriesID: id)),
              !Task.isCancelled else { return }
        if detail.resolvedFollowCount > 0 {
            followCounts[id] = detail.resolvedFollowCount
        }
    }

    private func formattedFollowCount(for series: Series) -> String? {
        let count = max(series.resolvedFollowCount, followCounts[series.id] ?? 0)
        return Series.formatCompactCount(count)
    }

    private func loadSeasons(for seriesID: String) async {
        guard !seriesID.isEmpty, seasonsSeriesID != seriesID else { return }
        if !seasons.contains(where: { $0.id == seriesID }) {
            seasons = []
        }
        guard let values: [Season] = try? await HongguoAPI.items(Request(action: "seasons", seriesID: seriesID)) else {
            return
        }
        guard !Task.isCancelled, selection.series.id == seriesID else { return }
        seasons = values
        seasonsSeriesID = seriesID
        library.rememberSeasons(values)
    }

    private func attemptNextSeason(from originSeriesID: String) {
        cancelNextSeason()
        if seasonsSeriesID == originSeriesID {
            resolveNextSeason(in: seasons, originSeriesID: originSeriesID)
            return
        }
        speedHold = nil
        player.pause()
        loading = true
        nextSeasonTask = Task { @MainActor in
            let fetched: [Season] = (try? await HongguoAPI.items(Request(action: "seasons", seriesID: originSeriesID))) ?? []
            guard !Task.isCancelled, !suspended, !showingDetails, selection.series.id == originSeriesID else { return }
            nextSeasonTask = nil
            seasons = fetched
            seasonsSeriesID = originSeriesID
            library.rememberSeasons(fetched)
            resolveNextSeason(in: fetched, originSeriesID: originSeriesID)
        }
    }

    private func resolveNextSeason(in list: [Season], originSeriesID: String) {
        guard let target = Season.next(after: originSeriesID, in: list) else {
            finishPlayback(message: "全剧播放完毕")
            return
        }
        let label = target.season.displayLabel(index: target.index)
        if target.season.isUpcoming {
            finishPlayback(message: "本季播放完毕，\(label)暂未上线")
            return
        }
        advanceToNextSeason(target.season, label: label, originSeriesID: originSeriesID)
    }

    private func advanceToNextSeason(_ next: Season, label: String, originSeriesID: String) {
        cancelNextSeason()
        speedHold = nil
        player.pause()
        loading = true
        nextSeasonTask = Task { @MainActor in
            do {
                async let seriesTask: Series? = try? await HongguoAPI.call(Request(action: "series", seriesID: next.id))
                let episodes: [Episode] = try await HongguoAPI.items(Request(action: "episodes", seriesID: next.id))
                let fetchedSeries = await seriesTask
                guard !Task.isCancelled, !suspended, !showingDetails, selection.series.id == originSeriesID else { return }
                nextSeasonTask = nil
                guard let first = episodes.first else {
                    finishPlayback(message: "本季播放完毕，\(label)暂无可播放剧集")
                    return
                }
                let targetSeries = (fetchedSeries?.id.isEmpty == false ? fetchedSeries : nil) ?? next.series
                adoptSelection(PlayerSelection(series: targetSeries, episodes: episodes, initial: first), fromStart: true)
                showMessage("已自动连播下一季：\(label)")
            } catch {
                guard !Task.isCancelled, selection.series.id == originSeriesID else { return }
                nextSeasonTask = nil
                finishPlayback(message: "自动连播下一季失败")
            }
        }
    }

    private func finishPlayback(message: String?) {
        cancelNextSeason()
        speedHold = nil
        loading = false
        wantsPlayback = false
        player.pause()
        player.seek(to: .zero)
        position = 0
        lastSaved = 0
        ready = true
        portraitPause = true
        danmakuStart = 0
        if showDanmaku { refreshDanmaku(at: 0) }
        if let message { showMessage(message) }
    }

    private func cancelNextSeason() {
        nextSeasonTask?.cancel()
        nextSeasonTask = nil
    }

    var body: some View {
        playerCanvasWithTasks
            .onReceive(player.publisher(for: \.timeControlStatus).receive(on: DispatchQueue.main)) {
                streaming = $0 == .playing
            }
            .onReceive(NotificationCenter.default.publisher(for: AVPlayerItem.didPlayToEndTimeNotification)
                .receive(on: DispatchQueue.main), perform: handlePlaybackEnded)
            .onReceive(NotificationCenter.default.publisher(for: AVPlayerItem.failedToPlayToEndTimeNotification)
                .receive(on: DispatchQueue.main)) { note in
                    guard note.object as? AVPlayerItem === player.currentItem else { return }
                    playbackFailed()
            }
            .onReceive(NotificationCenter.default.publisher(for: AVPlayerItem.playbackStalledNotification)
                .receive(on: DispatchQueue.main)) { note in
                    guard isActive, foreground, proxyResetDuringBackground,
                          note.object as? AVPlayerItem === player.currentItem else { return }
                    proxyResetDuringBackground = false
                    save(useLastPosition: true)
                    reload(allowRecovery: true)
            }
        .fullScreenCover(isPresented: $showingDetails, onDismiss: {
            if let chosen = pendingSeason {
                pendingSeason = nil
                if isFeed {
                    save()
                    player.pause()
                    onOpenFullStory?(chosen)
                } else {
                    adoptSelection(chosen)
                }
            } else if let chosen = pendingStoryEpisode {
                pendingStoryEpisode = nil
                openFullStory(at: chosen)
            } else if let related = pendingRelated {
                pendingRelated = nil
                onOpenSeries?(related)
            } else {
                playIfNeeded()
            }
        }) {
            PlaybackSeriesDetail(selection: selection, current: episode, onSelect: { chosen in
                if isFeed {
                    pendingStoryEpisode = chosen
                    showingDetails = false
                } else {
                    if chosen.id != episode.id { switchTo(chosen) }
                    wantsPlayback = true
                    portraitPause = false
                    showingDetails = false
                }
            }, onOpenSeries: { related in
                pendingRelated = related
                showingDetails = false
            }, onPlaySeason: { chosen in
                pendingSeason = chosen
                showingDetails = false
            })
            .environmentObject(library)
        }
        .sheet(item: presentedSheet) { current in
            switch current {
            case .speed:
                playerSheet("倍速") {
                    ForEach(speeds, id: \.self) { rate in
                        Button {
                            setSpeed(rate)
                            panel = nil
                        } label: {
                            HStack {
                                Text(rate == 1 ? "1×（默认）" : speedLabel(rate))
                                Spacer()
                                if effectiveSpeed == rate { Image(systemName: "checkmark") }
                            }
                            .foregroundStyle(effectiveSpeed == rate ? HongguoStyle.warm : .primary)
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(effectiveSpeed == rate ? .isSelected : [])
                    }
                }
            case .quality:
                playerSheet("清晰度") {
                    ForEach(qualities, id: \.self) { value in
                        Button {
                            setQuality(value)
                            panel = nil
                        } label: {
                            HStack {
                                Text(qualityLabel(value))
                                Spacer()
                                if quality == value { Image(systemName: "checkmark") }
                            }
                            .foregroundStyle(quality == value ? HongguoStyle.warm : .primary)
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(quality == value ? .isSelected : [])
                    }
                }
            case .episodes, .options:
                EmptyView()
            case .danmakuSettings:
                playerSheet("弹幕设置") {
                    Stepper("屏幕行数：\(danmakuLanes)", value: $danmakuLanes, in: 1...5)
                    LabeledContent("透明度") {
                        Slider(value: $danmakuOpacity, in: 0.3...1)
                    }
                }
            case .fontSize:
                playerSheet("字体大小") {
                    settingsChoices(["小", "标准", "大"], selected: danmakuSize, label: { $0 }) { value in
                        danmakuSize = value
                        panel = nil
                    }
                }
            case .sleep:
                playerSheet("定时关闭") {
                    settingsChoices([0, 15, 30, 60], selected: sleepMinutes ?? 0,
                                    label: { $0 == 0 ? "关闭" : "\($0) 分钟" }) { minutes in
                        startSleepTimer(minutes)
                        panel = nil
                    }
                }
            case .danmaku:
                playerSheet("弹幕") {
                    Toggle("在画面中显示弹幕", isOn: $showDanmaku)
                    if danmakuTotal > 0 {
                        Text("共 \(danmakuTotal) 条 · 已获取 \(bullets.items.count) 条")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(bullets.items) { item in
                        Button {
                            panel = nil
                            seek(to: item.seconds)
                        } label: {
                            HStack(alignment: .top, spacing: 12) {
                                Text(clock(item.seconds)).font(.caption.monospacedDigit())
                                    .foregroundStyle(HongguoStyle.warm)
                                Text(item.text).frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .frame(minHeight: 38)
                        }.buttonStyle(.plain)
                    }
                    if bullets.loading {
                        ProgressView().frame(maxWidth: .infinity).padding()
                    } else if let error = bullets.error {
                        FailureView(message: error) {
                            if bullets.hasNext { loadMoreDanmaku() } else { refreshDanmaku(at: position) }
                        }
                    } else if bullets.items.isEmpty && bullets.page != nil {
                        VStack(spacing: 10) {
                            Text(bullets.hasNext || danmakuTotal > 0 ? "暂未获取到可显示的弹幕" : "本集暂无弹幕")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                            if bullets.hasNext {
                                Button("加载更多弹幕") { loadMoreDanmaku() }
                                    .buttonStyle(.bordered)
                            } else {
                                Button("重新加载") { refreshDanmaku(at: position) }
                                    .buttonStyle(.bordered)
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 16)
                    } else if bullets.hasNext {
                        Button("加载更多") { loadMoreDanmaku() }
                            .buttonStyle(.bordered)
                            .frame(maxWidth: .infinity)
                            .padding(.top, 4)
                    } else if !bullets.items.isEmpty {
                        Text("没有更多了")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                }
                .task { if danmakuEpisode == nil { refreshDanmaku(at: position) } }
            }
        }
    }

    private func playbackCanvas(size: CGSize, insets: EdgeInsets) -> some View {
        let landscape = size.width > size.height
        let showsCenterPlayback = ready && failure == nil && !loading &&
            (landscape ? (!wantsPlayback || landscapePlaybackFlash || fullscreenControlsVisible) : portraitPause) && gesture == nil && feedback == nil &&
            speedHold == nil && pagingTo == nil && pageOffset == 0 && panel == nil
        let waitingFrameAspect = !ready ? firstFrame(for: episode).map { CGFloat($0.width) / CGFloat($0.height) } : nil
        let rect = videoRect(in: size, insets: insets, landscape: landscape, aspect: waitingFrameAspect)
        let activeDrawer = drawer
        return ZStack {
            landscape ? Color.black : backdrop
            if previewDirection != 0 {
                let episodeTarget = (!isFeed || feedSwipeEpisodes) ? (pagingTo ?? neighbor(previewDirection)) : nil
                let upcoming = (isFeed && episodeTarget == nil) ? (feedTurnTarget ?? neighboringSelection?(previewDirection)) : nil
                let target = episodeTarget ?? upcoming?.initial
                if let target {
                    let labels = pageLabels(upcoming, episode: target)
                    let travel = pageOffset + CGFloat(previewDirection) * size.height
                    previewPage(labels, size: size, insets: insets, landscape: landscape, travel: travel)
                        .offset(y: travel)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }

            ZStack {
                landscape ? Color.black : backdrop
                mediaPage(rect: rect)
            }
            .frame(width: size.width, height: size.height)
            .offset(y: pageOffset)
            .allowsHitTesting(false)

            if !landscape, !fullscreen, activeDrawer == nil, showDanmaku,
               !reduceMotion, !bullets.items.isEmpty, danmakuEpisode == episode.id, ready {
                DanmakuOverlay(player: player, items: bullets.items.sorted { $0.at < $1.at },
                               playing: streaming && isActive, lanes: danmakuLanes, fontSize: danmakuFont, top: 0)
                    .opacity(danmakuOpacity)
                    .frame(width: size.width, height: max(0, size.height - insets.top - 190))
                    .clipped()
                    .position(x: size.width / 2, y: (size.height + insets.top - 66) / 2)
                    .offset(y: pageOffset)
                    .allowsHitTesting(false).accessibilityHidden(true)
            }

            gestureSurface(size: size, insets: insets, videoRect: rect)
                .allowsHitTesting(activeDrawer == nil)
                .accessibilityHidden(activeDrawer != nil)

            if speedHold == nil && activeDrawer == nil {
                pageFooter(pageLabels(), size: size, insets: insets, rect: rect,
                           landscape: landscape, preview: false)
                    .mask { footerMask(travel: pageOffset, insets: insets, landscape: landscape) }
                    .offset(y: pageOffset)
                    .allowsHitTesting(pageOffset == 0 && feedTurnID == nil && pagingTo == nil)

                if fullscreen && landscape {
                    landscapeFixedControls(size: size, insets: insets)
                } else if fullscreen {
                    portraitFullscreenHeader(insets: insets)
                } else if !isFeed {
                    VStack {
                        playbackHeader(landscape: landscape)
                        Spacer(minLength: 0)
                    }
                    .padding(.top, insets.top + 3)
                    .padding(.leading, insets.leading + 10)
                    .padding(.trailing, insets.trailing + 4)
                }
            }

            if pagingTo == nil && pageOffset == 0 && activeDrawer == nil {
                if let failure {
                    FailureView(message: failure, retry: retry)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
                        .frame(maxWidth: 320)
                        .padding(.horizontal, 24)
                } else if showSpinner {
                    ProgressView().tint(.white).allowsHitTesting(false)
                        .accessibilityLabel("正在缓冲")
                }
            }

            if let feedback {
                feedbackView(feedback, landscape: landscape)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }

            if showsCenterPlayback && activeDrawer == nil && (!landscape || !controlsLocked) {
                centerPlaybackButton(landscape: landscape)
                    .position(x: rect.midX, y: rect.midY)
                    .transition(.opacity)
            }

            if activeDrawer == nil { speedOverlay(size: size, insets: insets) }

            if isActive && fullscreenLandscape {
                HiddenSystemVolumeHost(controller: systemVolume)
                    .frame(width: 1, height: 1)
                    .opacity(0.01)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }

            if let activeDrawer {
                drawerLayer(activeDrawer, size: size, insets: insets, landscape: landscape)
                    .transition(reduceMotion ? .opacity : .move(edge: landscape ? .trailing : .bottom))
                    .zIndex(5)
            }
        }
        .frame(width: size.width, height: size.height)
        .animation(reduceMotion ? nil : .smooth(duration: 0.27), value: activeDrawer)
        .coordinateSpace(name: "player")
        .simultaneousGesture(
            DragGesture(minimumDistance: 12, coordinateSpace: .named("player"))
                .updating($dragging) { _, state, _ in state = true }
                .onChanged { updateDrag($0, size: size, insets: insets) }
                .onEnded { finishDrag($0, size: size) }
        )
        .clipped()
    }

    private func videoRect(in size: CGSize, insets: EdgeInsets, landscape: Bool,
                           aspect: CGFloat? = nil) -> CGRect {
        let videoRatio = aspect ?? self.videoRatio
        if let drawer {
            if !landscape {
                let bottom = size.height * (drawer == .episodes ? 0.365 : 0.30)
                let top = insets.top + 2
                let availableHeight = max(40, bottom - top)
                let maxWidth = size.width * (drawer == .episodes ? 1.0 : 0.89)
                let width = min(maxWidth, availableHeight * videoRatio)
                let height = width / videoRatio
                return CGRect(x: (size.width - width) / 2, y: max(top, bottom - height),
                              width: width, height: height)
            }
            if drawer == .episodes {
                let left = max(0, insets.leading)
                let availableWidth = max(80, size.width - drawerWidth(size, kind: drawer) - left - 8)
                let height = min(size.height - 12, availableWidth / videoRatio)
                let width = height * videoRatio
                return CGRect(x: left + (availableWidth - width) / 2, y: (size.height - height) / 2,
                              width: width, height: height)
            }
        }
        if fillsHomeFullscreen {
            return CGRect(origin: .zero, size: size)
        }
        let width = min(size.width, size.height * videoRatio)
        let height = width / videoRatio
        let center = landscape || fullscreen || videoRatio < 1 ? size.height / 2 : size.height * 0.448
        return CGRect(x: (size.width - width) / 2, y: max(0, center - height / 2), width: width, height: height)
    }

    private var hasDisplayedVideo: Bool {
        ready && displayedItem != nil && displayedItem === player.currentItem
    }

    private func mediaPage(rect: CGRect) -> some View {
        let hasVideo = hasDisplayedVideo
        let key = loadID
        return ZStack {
            fullscreenLandscape ? Color.black : backdrop
            VideoSurface(player: player, fillsFrame: fillsHomeFullscreen, onLayer: { layer in
                guard !isFeed, AVPictureInPictureController.isPictureInPictureSupported() else { return }
                pictureInPicture = AVPictureInPictureController(playerLayer: layer)
                PlayerOrientationDelegate.pictureInPictureController = pictureInPicture
            }) { item in
                guard key == loadID, item === player.currentItem else { return }
                displayedItem = item
            }
            .id(key)

            if !hasVideo, let first = firstFrame(for: episode) {
                firstFrameImage(first, rect: rect)
            }

            if showDanmaku && fullscreen && !reduceMotion && !bullets.items.isEmpty &&
                danmakuEpisode == episode.id && hasVideo {
                DanmakuOverlay(player: player, items: bullets.items.sorted { $0.at < $1.at }, playing: streaming,
                               lanes: danmakuLanes, fontSize: danmakuFont, top: 30)
                    .opacity(danmakuOpacity)
            }
        }
        .frame(width: rect.width, height: rect.height)
        .clipped()
        .position(x: rect.midX, y: rect.midY)
        .accessibilityHidden(true)
    }

    private func firstFrameImage(_ image: CGImage, rect: CGRect) -> some View {
        Image(decorative: image, scale: 1).resizable()
            .aspectRatio(contentMode: fillsHomeFullscreen ? .fill : .fit)
            .frame(width: rect.width, height: rect.height, alignment: .center)
            .clipped()
    }

    private func firstFrame(for target: Episode) -> CGImage? {
        firstFrames.image(for: target.id, quality: quality)
    }

    private func previewPage(_ labels: PageLabels, size: CGSize, insets: EdgeInsets, landscape: Bool,
                             travel: CGFloat) -> some View {
        let first = firstFrame(for: labels.episode)
        let aspect = first.map { CGFloat($0.width) / CGFloat($0.height) }
        let rect = videoRect(in: size, insets: insets, landscape: landscape, aspect: aspect)
        return ZStack {
            landscape ? Color.black : backdrop
            if let first {
                firstFrameImage(first, rect: rect)
                    .position(x: rect.midX, y: rect.midY)
            }
            pageFooter(labels, size: size, insets: insets, rect: rect, landscape: landscape, preview: true)
                .mask { footerMask(travel: travel, insets: insets, landscape: landscape) }
        }
        .frame(width: size.width, height: size.height)
    }

    private func footerMask(travel: CGFloat, insets: EdgeInsets, landscape: Bool) -> some View {
        // Keep the clip in screen coordinates while the two pages travel.
        // The outgoing/incoming buttons must pass behind, not across, the fixed header.
        let fixedHeaderBottom = landscape ? max(2, insets.top) + 58 : insets.top + 49
        return Rectangle().padding(.top, max(0, fixedHeaderBottom - travel))
    }

    @ViewBuilder
    private func pageFooter(_ labels: PageLabels, size: CGSize, insets: EdgeInsets, rect: CGRect,
                            landscape: Bool, preview: Bool) -> some View {
        if !fullscreen {
            portraitActions(size: size, insets: insets, rect: rect, labels: labels, preview: preview)
        } else if fullscreenControlsVisible && !controlsLocked {
            if landscape {
                VStack {
                    Spacer(minLength: 0)
                    landscapeFooter(labels, preview: preview)
                }
                .padding(.leading, max(insets.leading + 12, rect.minX + 14))
                .padding(.trailing, max(insets.trailing + 12, size.width - rect.maxX + 14))
                .padding(.bottom, max(insets.bottom, 9))
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(.white)
                .transition(.opacity)
            } else {
                portraitFullscreenFooter(labels, insets: insets)
            }
        }
    }

    private func landscapeFixedControls(size: CGSize, insets: EdgeInsets) -> some View {
        // Do not anchor the header to the aspect ratio of the incoming frame.
        let left = max(insets.leading + 12, size.width * 0.09 + 14)
        let right = max(insets.trailing + 12, size.width * 0.09 + 14)
        let visible = fullscreenControlsVisible && !controlsLocked
        return ZStack {
            if visible {
                VStack(spacing: 0) {
                    LandscapeStatus()
                        .frame(height: 20)
                    landscapeHeader
                    Spacer(minLength: 0)
                }
                .padding(.leading, left)
                .padding(.trailing, right)
                .padding(.top, max(2, insets.top))
                .transition(.opacity)
            }
            if visible || controlsLocked || landscapeAdjustment != nil {
                HStack(alignment: .center, spacing: 10) {
                    if !controlsLocked && landscapeAdjustment == .brightness {
                        landscapeVerticalCapsule(.brightness)
                            .transition(.opacity.combined(with: .scale(scale: 0.94)))
                    } else if visible {
                        landscapeLevelButton(.brightness)
                    }
                    Spacer()
                    if !controlsLocked && landscapeAdjustment == .volume {
                        landscapeVerticalCapsule(.volume)
                            .transition(.opacity.combined(with: .scale(scale: 0.94)))
                    } else if visible || controlsLocked {
                        VStack(spacing: 8) {
                            Button {
                                controlsLocked.toggle()
                                clearLandscapeAdjustment()
                                if controlsLocked { setFullscreenControlsVisible(false) }
                                else { setFullscreenControlsVisible(true) }
                            } label: {
                                Image(systemName: controlsLocked ? "lock" : "lock.open")
                                    .font(.system(size: 16, weight: .medium))
                                    .frame(width: 38, height: 38)
                                    .background(.black.opacity(0.38), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .frame(width: 44, height: 44)
                                    .contentShape(Rectangle())
                            }
                            .accessibilityLabel(controlsLocked ? "解锁屏幕" : "锁定屏幕")
                            if visible { landscapeLevelButton(.volume) }
                        }
                    }
                }
                .buttonStyle(.plain)
                .padding(.leading, left)
                .padding(.trailing, right)
                .animation(reduceMotion ? nil : .easeInOut(duration: 0.18), value: landscapeAdjustment)
            }
        }
        .font(.system(size: 14, weight: .medium))
        .foregroundStyle(.white)
    }

    private var landscapeHeader: some View {
        HStack(spacing: 8) {
            Button { setFullscreen(false) } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 19, weight: .semibold))
                    .frame(width: 32, height: 38)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("退出全屏")
            Text("\(selection.series.title) · \(episodeTitle)")
                .font(.system(size: 17, weight: .semibold))
                .lineLimit(1)
            Spacer(minLength: 6)
            ShareLink(item: "\(selection.series.title) · \(episodeTitle)") {
                Image(systemName: "square.and.arrow.up")
                    .font(.system(size: 18))
                    .frame(width: 36, height: 38)
            }
            .accessibilityLabel("分享剧集")
            Button { panel = .options } label: {
                Image(systemName: "ellipsis")
                    .rotationEffect(.degrees(90))
                    .font(.system(size: 18, weight: .semibold))
                    .frame(width: 33, height: 38)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("更多播放设置")
        }
        .buttonStyle(.plain)
        .shadow(color: .black.opacity(0.85), radius: 4)
    }

    private func landscapeFooter(_ labels: PageLabels, preview: Bool) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Button { panel = .episodes } label: {
                Label("观看完整剧情", systemImage: "chevron.right")
                    .labelStyle(TrailingPlaybackIcon())
                    .padding(.horizontal, 13)
                    .frame(height: 36)
                    .background(.black.opacity(0.38), in: RoundedRectangle(cornerRadius: 8))
            }
            .accessibilityLabel("观看完整剧情")
            HStack(spacing: 8) {
                Text(clock(labels.elapsed, showHours: true))
                if preview {
                    progressLine(labels, tint: .white.opacity(0.86))
                        .frame(height: 24)
                } else {
                    landscapeProgress
                }
                Text(clock(labels.duration, showHours: true))
            }
            .font(.system(size: 12, weight: .medium).monospacedDigit())
            .shadow(color: .black.opacity(0.75), radius: 3)
            HStack(spacing: 8) {
                let saved = library.entry(for: labels.series)?.favorite == true
                let favBase = saved ? "已收藏" : "收藏"
                let favLabel = formattedFollowCount(for: labels.series).map { "\(favBase) \($0)" } ?? favBase
                landscapeCompactAction(favLabel, icon: "star.fill", selected: saved) {
                    library.toggle(labels.series)
                    scheduleFullscreenControlsHide()
                }
                landscapeCompactAction(showDanmaku ? "关闭弹幕" : "开启弹幕",
                                       icon: "captions.bubble", selected: showDanmaku) {
                    showDanmaku.toggle()
                    scheduleFullscreenControlsHide()
                }
                Button { panel = .danmaku } label: {
                    Text("查看弹幕")
                        .font(.system(size: 13, weight: .medium))
                        .padding(.horizontal, 12)
                        .frame(height: 30)
                        .background(.black.opacity(0.38), in: RoundedRectangle(cornerRadius: 8))
                }
                Spacer(minLength: 0)
                speedButton
                Button { panel = .quality } label: { landscapeTextControl(qualityLabel(quality).uppercased()) }
                    .accessibilityLabel("清晰度")
                Button { panel = .episodes } label: { landscapeTextControl("选集") }
            }
        }
        .buttonStyle(.plain)
        .shadow(color: .black.opacity(0.6), radius: 4)
    }

    private var landscapeProgress: some View {
        GeometryReader { geometry in
            let width = geometry.size.width
            let fraction = duration > 0 ? max(0, min(1, (dragPosition ?? position) / duration)) : 0
            let trackHeight: CGFloat = landscapeBarScrubbing ? 4 : 2
            let thumbSize: CGFloat = landscapeBarScrubbing ? 11 : 5
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.32)).frame(height: trackHeight)
                Capsule().fill(.white.opacity(0.88)).frame(width: width * fraction, height: trackHeight)
                Circle().fill(.white).frame(width: thumbSize, height: thumbSize)
                    .offset(x: max(0, min(width - thumbSize, width * fraction - thumbSize / 2)))
            }
            .frame(height: geometry.size.height)
            .contentShape(Rectangle())
            .highPriorityGesture(DragGesture(minimumDistance: 8)
                .onChanged { value in
                    guard ready, duration > 0, width > 0 else { return }
                    if !landscapeBarScrubbing {
                        guard abs(value.translation.width) >= 8,
                              abs(value.translation.width) >= abs(value.translation.height) else { return }
                        landscapeBarScrubbing = true
                        fullscreenControlsTask?.cancel()
                        _ = beginRelativeBarScrub(at: value.location.x)
                        UISelectionFeedbackGenerator().selectionChanged()
                    } else {
                        fullscreenControlsTask?.cancel()
                        _ = advanceRelativeBarScrub(to: value.location.x, width: width)
                    }
                }
                .onEnded { value in
                    if landscapeBarScrubbing {
                        if ready, duration > 0, width > 0 {
                            let target = advanceRelativeBarScrub(to: value.location.x, width: width)
                            seek(to: target)
                        } else if let target = dragPosition {
                            seek(to: target)
                        }
                        scheduleFullscreenControlsHide()
                    }
                    landscapeBarScrubbing = false
                    dragPosition = nil
                    barScrubLastX = nil
                })
            .onTapGesture {
                // Swallow tap on progress track so tapping never seeks.
            }
        }
        .frame(height: 28)
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("player")) } action: {
            landscapeProgressFrame = $0
        }
        .accessibilityLabel("播放进度")
        .accessibilityValue(clock(dragPosition ?? position))
        .accessibilityAdjustableAction { direction in
            if direction == .increment { seek(to: position + 10) }
            else if direction == .decrement { seek(to: position - 10) }
        }
    }

    private func landscapeTextControl(_ title: String) -> some View {
        Text(title).font(.system(size: 14, weight: .semibold))
            .frame(minWidth: 42, minHeight: 38).contentShape(Rectangle())
    }

    private func landscapeCompactAction(_ title: String, icon: String, detail: String? = nil,
                                        selected: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(alignment: .bottom, spacing: 2) {
                Image(systemName: icon).font(.system(size: 19, weight: .medium))
                    .foregroundStyle(selected ? mint : .white)
                if let detail { Text(detail).font(.system(size: 10)) }
            }
            .frame(minWidth: 35, minHeight: 42)
            .contentShape(Rectangle())
        }
        .accessibilityLabel(title)
    }

    private func landscapeLevelButton(_ kind: LandscapeAdjustment) -> some View {
        Button {
            toggleLandscapeAdjustment(kind)
        } label: {
            Image(systemName: kind == .brightness ? "sun.max" : "speaker.wave.2")
                .font(.system(size: 16, weight: .medium))
                .frame(width: 38, height: 38)
                .background(.black.opacity(0.38), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel(kind == .brightness ? "亮度" : "音量")
    }

    private func toggleLandscapeAdjustment(_ kind: LandscapeAdjustment) {
        if landscapeAdjustment == kind {
            clearLandscapeAdjustment()
            scheduleFullscreenControlsHide()
            return
        }
        if kind == .brightness {
            landscapeBrightness = Double(UIScreen.mainForPlayback?.brightness ?? CGFloat(landscapeBrightness))
        } else {
            systemVolume.refresh()
        }
        fullscreenControlsTask?.cancel()
        landscapeAdjustment = kind
        scheduleLandscapeAdjustmentHide(delay: .milliseconds(2600))
    }

    private func clearLandscapeAdjustment() {
        landscapeAdjustmentTask?.cancel()
        landscapeAdjustmentTask = nil
        adjustmentDragging = false
        landscapeAdjustment = nil
    }

    private func scheduleLandscapeAdjustmentHide(delay: Duration = .milliseconds(1400)) {
        landscapeAdjustmentTask?.cancel()
        landscapeAdjustmentTask = Task { @MainActor in
            do { try await Task.sleep(for: delay) } catch { return }
            guard !Task.isCancelled, !adjustmentDragging else { return }
            if case .brightness = gesture { return }
            if case .volume = gesture { return }
            withAnimation(reduceMotion ? nil : .easeOut(duration: 0.22)) {
                landscapeAdjustment = nil
            }
            if fullscreenControlsVisible {
                scheduleFullscreenControlsHide()
            }
        }
    }

    private func landscapeVerticalCapsule(_ kind: LandscapeAdjustment) -> some View {
        let value = kind == .brightness ? landscapeBrightness : Double(systemVolume.volume)
        let iconName: String = {
            if kind == .brightness {
                return value < 0.25 ? "sun.min.fill" : "sun.max.fill"
            }
            if value <= 0.001 { return "speaker.slash.fill" }
            if value < 0.35 { return "speaker.wave.1.fill" }
            if value < 0.70 { return "speaker.wave.2.fill" }
            return "speaker.wave.3.fill"
        }()
        return LandscapeVerticalCapsuleSlider(
            value: value,
            iconName: iconName,
            label: kind == .brightness ? "亮度" : "音量",
            onBegin: {
                adjustmentDragging = true
                landscapeAdjustmentTask?.cancel()
                fullscreenControlsTask?.cancel()
            },
            onChange: { updated in
                if kind == .brightness {
                    landscapeBrightness = updated
                    UIScreen.mainForPlayback?.brightness = CGFloat(updated)
                } else {
                    player.volume = 1
                    systemVolume.setVolume(Float(updated))
                }
            },
            onEnd: {
                adjustmentDragging = false
                scheduleLandscapeAdjustmentHide(delay: .milliseconds(1400))
            }
        )
    }

    private func portraitFullscreenHeader(insets: EdgeInsets) -> some View {
        VStack(spacing: 0) {
            playbackHeader(landscape: false)
                .padding(.top, insets.top + 3)
                .padding(.bottom, 12)
                .background(alignment: .top) {
                    LinearGradient(colors: [.black.opacity(0.82), .clear],
                                   startPoint: .top, endPoint: .bottom)
                        .padding(.horizontal, -(max(insets.leading, insets.trailing) + 18))
                        .allowsHitTesting(false)
                }
                .offset(y: fullscreenControlsVisible || reduceMotion ? 0 : -(insets.top + 72))
            Spacer(minLength: 0)
        }
        .padding(.leading, insets.leading + 14)
        .padding(.trailing, insets.trailing + 14)
        .opacity(fullscreenControlsVisible ? 1 : 0)
        .allowsHitTesting(fullscreenControlsVisible)
        .accessibilityHidden(!fullscreenControlsVisible)
    }

    private func portraitFullscreenFooter(_ labels: PageLabels, insets: EdgeInsets) -> some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            VStack(spacing: 9) {
                episodeActions(labels)
                portraitProgressBar(labels, preview: false)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("player")) } action: {
                        portraitProgressFrame = $0
                    }
                fullscreenPlaybackRow(labels, landscape: false)
            }
            .padding(.bottom, insets.bottom + 4)
            .padding(.top, 10)
            .background(alignment: .bottom) {
                LinearGradient(colors: [.clear, .black.opacity(0.82)],
                               startPoint: .top, endPoint: .bottom)
                    .padding(.horizontal, -(max(insets.leading, insets.trailing) + 18))
                    .allowsHitTesting(false)
            }
        }
        .padding(.leading, insets.leading + 14)
        .padding(.trailing, insets.trailing + 14)
        .transition(reduceMotion ? .opacity : .offset(y: insets.bottom + 120).combined(with: .opacity))
    }

    private func fullscreenPlaybackRow(_ labels: PageLabels, landscape: Bool) -> some View {
        HStack(spacing: landscape ? 14 : 8) {
            Button {
                togglePlayback(landscape: landscape)
                scheduleFullscreenControlsHide()
            } label: {
                Image(systemName: wantsPlayback ? "pause.fill" : "play.fill")
                    .font(.system(size: 17, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(wantsPlayback ? "暂停" : "播放")
            timeReadout(labels, landscape: landscape)
            Spacer(minLength: 0)
            Button {
                panel = .quality
            } label: {
                Text(qualityLabel(quality).uppercased())
                    .font(.subheadline.weight(.semibold))
                    .frame(minWidth: 48, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("清晰度")
            .accessibilityValue(qualityLabel(quality))
            speedButton
            if !landscape {
                Button {
                    panel = .episodes
                } label: {
                    Text("选集")
                        .font(.subheadline.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
            }
        }
        .buttonStyle(.plain)
        .shadow(color: .black.opacity(0.8), radius: 5)
    }

    private func timeReadout(_ labels: PageLabels, landscape: Bool) -> some View {
        let elapsed = clock(labels.elapsed, showHours: landscape)
        let total = clock(labels.duration, showHours: landscape)
        return Text("\(elapsed) / \(total)")
            .font(.subheadline.monospacedDigit().weight(.semibold))
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .accessibilityLabel("播放进度")
            .accessibilityValue("\(elapsed)，总长 \(total)")
    }

    private func playbackHeader(landscape: Bool) -> some View {
        HStack(spacing: 8) {
            if !isFeed || fullscreen {
                Button {
                    if fullscreen {
                        setFullscreen(false)
                    } else {
                        leavePlayback()
                    }
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 20, weight: .semibold))
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel(fullscreen ? "退出全屏" : "退出播放")
            }

            if landscape || !fullscreen {
                Text(landscape ? "\(selection.series.title) · \(episode.label)" : episodeTitle)
                    .font(.system(size: 17, weight: .semibold)).lineLimit(1)
            }
            Spacer(minLength: 4)
            if landscape {
                LandscapeStatus()
            } else if !fullscreen {
                speedButton
            }
            Button { panel = .options } label: {
                Image(systemName: "ellipsis")
                    .rotationEffect(landscape ? .zero : .degrees(90))
                    .font(.system(size: 18, weight: .medium))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("更多播放设置")
        }
        .buttonStyle(.plain)
        .shadow(color: .black.opacity(0.8), radius: 5)
    }

    private var speedButton: some View {
        Button {
            if speedLocked {
                unlockSpeed()
                scheduleFullscreenControlsHide()
            } else {
                panel = .speed
            }
        } label: {
            HStack(spacing: 5) {
                if !fullscreen { Image(systemName: "timer").font(.system(size: 16, weight: .regular)) }
                Text(effectiveSpeed == 1 ? "倍速" : speedLabel(effectiveSpeed))
                    .font(.system(size: 14, weight: .medium))
            }
                .padding(.horizontal, 6)
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel(speedLocked ? "解除倍速锁定" : "倍速")
        .accessibilityValue(speedLabel(effectiveSpeed))
        .accessibilityHint(speedLocked ? "轻点恢复原倍速" : "选择播放速度")
    }

    private func portraitActions(size: CGSize, insets: EdgeInsets, rect: CGRect,
                                 labels: PageLabels, preview: Bool) -> some View {
        let showsWideEntry = rect.width > rect.height && !clean
        let scrubbing = isFeedScrubbing && !preview
        return ZStack(alignment: .bottom) {
            if showsWideEntry {
                Button { setFullscreen(true) } label: {
                    Label("全屏观看", systemImage: "rectangle.on.rectangle")
                        .font(.system(size: 12, weight: .medium))
                        .padding(.horizontal, 11)
                        .frame(height: 28)
                        .background(.white.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
                .allowsHitTesting(!scrubbing)
                .position(x: size.width / 2, y: min(rect.maxY + 32, size.height - insets.bottom - 185))
            }

            if isFeed {
                VStack(spacing: 4) {
                    ZStack(alignment: .bottom) {
                        VStack(spacing: 6) {
                            HStack(alignment: .bottom, spacing: 9) {
                                if !clean { episodeActions(labels) }
                                if !clean { playbackRail(labels).padding(.trailing, 11) }
                            }
                            Button {
                                guard acceptsFeedTap else { return }
                                openFullStory(at: episode)
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: "play.rectangle.fill").font(.system(size: 12))
                                    Text("观看完整剧情·\(labels.episodeStatus)")
                                        .font(.system(size: 14, weight: .semibold)).lineLimit(1)
                                    Spacer()
                                }
                                .padding(.horizontal, 14)
                                .frame(minHeight: 38)
                                .background(.white.opacity(0.10), in: RoundedRectangle(cornerRadius: 10))
                                .padding(.horizontal, 12)
                                .contentShape(Rectangle())
                            }
                        }
                        .opacity(scrubbing ? 0 : 1)
                        .allowsHitTesting(!scrubbing)
                        .accessibilityHidden(scrubbing)

                        if scrubbing {
                            VStack(spacing: 12) {
                                if let thumb = scrubThumbnail {
                                    Image(decorative: thumb, scale: 1)
                                        .resizable()
                                        .aspectRatio(contentMode: .fill)
                                        .frame(width: 148, height: 84)
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 8)
                                                .strokeBorder(.white.opacity(0.72), lineWidth: 1)
                                        )
                                        .shadow(color: .black.opacity(0.45), radius: 8, y: 3)
                                }
                                HStack(spacing: 4) {
                                    Text(clock(labels.elapsed))
                                        .foregroundStyle(.white)
                                        .font(.system(size: 20, weight: .semibold).monospacedDigit())
                                    Text("/")
                                        .foregroundStyle(.white.opacity(0.42))
                                        .font(.system(size: 17, weight: .medium))
                                    Text(clock(labels.duration))
                                        .foregroundStyle(.white.opacity(0.50))
                                        .font(.system(size: 17, weight: .medium).monospacedDigit())
                                }
                                .shadow(color: .black.opacity(0.65), radius: 4)
                            }
                            .padding(.bottom, 12)
                            .allowsHitTesting(false)
                            .transition(.opacity)
                        }
                    }

                    feedProgressBar(labels, preview: preview, scrubbing: scrubbing)
                        .padding(.horizontal, 14)
                        .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("player")) } action: {
                            if !preview { portraitProgressFrame = $0 }
                        }
                }
                .buttonStyle(.plain)
                .padding(.bottom, insets.bottom + 8)
                .animation(reduceMotion ? nil : .easeOut(duration: 0.16), value: scrubbing)
            } else {
                VStack(spacing: 12) {
                    HStack(alignment: .bottom, spacing: 9) {
                        if !clean { episodeActions(labels) }
                        if !clean { playbackRail(labels) }
                    }
                    portraitProgressBar(labels, preview: preview)
                        .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("player")) } action: {
                            if !preview { portraitProgressFrame = $0 }
                        }
                    HStack(spacing: 8) {
                        Button {
                            panel = .episodes
                        } label: {
                            HStack(spacing: 5) {
                                Text("选集 · \(labels.episodeStatus) · 免费观看")
                                    .font(.system(size: 14, weight: .semibold)).lineLimit(1)
                                Spacer()
                                Image(systemName: "chevron.up").font(.system(size: 12, weight: .medium))
                            }
                            .padding(.horizontal, 14)
                            .frame(minHeight: 40)
                            .background(.white.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                            .contentShape(Rectangle())
                        }
                        Button {
                            if showsWideEntry { clean.toggle() }
                            else { setFullscreen(true) }
                        } label: {
                            Image(systemName: showsWideEntry ? "viewfinder" : "arrow.up.left.and.arrow.down.right")
                                .font(.system(size: 18, weight: .regular))
                                .frame(width: 38, height: 40)
                                .contentShape(Rectangle())
                        }
                        .accessibilityLabel(showsWideEntry ? (clean ? "退出清屏" : "清屏播放") : "全屏观看")
                    }
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .padding(.bottom, insets.bottom + 1)
            }
        }
        .frame(width: size.width, height: size.height, alignment: .bottom)
    }

    private func feedProgressBar(_ labels: PageLabels, preview: Bool, scrubbing: Bool) -> some View {
        let elapsed = labels.elapsed
        let total = labels.duration
        return GeometryReader { geometry in
            let width = geometry.size.width
            let fraction = total > 0 ? max(0, min(1, elapsed / total)) : 0
            let trackHeight: CGFloat = scrubbing ? 11 : 3
            let corner: CGFloat = scrubbing ? 5.5 : 1.5
            let thumbWidth: CGFloat = scrubbing ? 6 : 6
            let thumbHeight: CGFloat = scrubbing ? 18 : 6
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: corner)
                    .fill(.white.opacity(scrubbing ? 0.22 : 0.24))
                    .frame(height: trackHeight)
                RoundedRectangle(cornerRadius: corner)
                    .fill(scrubbing ? .white.opacity(0.68) : mint)
                    .frame(width: max(0, width * fraction), height: trackHeight)
                if scrubbing || fraction > 0 {
                    Capsule()
                        .fill(.white)
                        .frame(width: thumbWidth, height: thumbHeight)
                        .shadow(color: .black.opacity(scrubbing ? 0.35 : 0), radius: 2)
                        .offset(x: max(0, min(width - thumbWidth, width * fraction - thumbWidth / 2)))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .highPriorityGesture(
                DragGesture(minimumDistance: 8)
                    .onChanged { value in
                        guard !preview, ready, duration > 0, width > 0 else { return }
                        let target: Double
                        if !feedBarScrubbing {
                            guard abs(value.translation.width) >= 8,
                                  abs(value.translation.width) >= abs(value.translation.height) else { return }
                            feedBarScrubbing = true
                            target = beginRelativeBarScrub(at: value.location.x)
                            UISelectionFeedbackGenerator().selectionChanged()
                        } else {
                            target = advanceRelativeBarScrub(to: value.location.x, width: width)
                        }
                        requestScrubThumbnail(at: target)
                    }
                    .onEnded { value in
                        guard !preview else { return }
                        if feedBarScrubbing {
                            feedDraggedAt = Date()
                            if ready, duration > 0, width > 0 {
                                let target = advanceRelativeBarScrub(to: value.location.x, width: width)
                                seek(to: target)
                            } else if let target = dragPosition {
                                seek(to: target)
                            }
                        }
                        feedBarScrubbing = false
                        dragPosition = nil
                        barScrubLastX = nil
                        clearScrubThumbnail()
                    }
            )
            .onTapGesture {
                // Swallow tap on progress track so tapping never seeks or pauses.
            }
            .animation(reduceMotion ? nil : .spring(duration: 0.18), value: scrubbing)
        }
        .frame(height: 34)
        .accessibilityElement()
        .accessibilityLabel("播放进度")
        .accessibilityValue("\(clock(elapsed)) / \(clock(total))")
        .accessibilityAdjustableAction { direction in
            if direction == .increment { seek(to: position + 10) }
            else if direction == .decrement { seek(to: position - 10) }
        }
    }

    private func portraitProgressBar(_ labels: PageLabels, preview: Bool) -> some View {
        let elapsed = labels.elapsed
        let total = labels.duration
        let scrubbing = portraitBarScrubbing && !preview
        return GeometryReader { geometry in
            let width = geometry.size.width
            let fraction = total > 0 ? max(0, min(1, elapsed / total)) : 0
            let trackHeight: CGFloat = scrubbing ? 6 : 3
            let thumbSize: CGFloat = scrubbing ? 12 : 5
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.24)).frame(height: trackHeight)
                Capsule().fill(scrubbing ? .white.opacity(0.85) : mint)
                    .frame(width: max(0, width * fraction), height: trackHeight)
                if scrubbing || fraction > 0 {
                    Circle().fill(.white).frame(width: thumbSize, height: thumbSize)
                        .shadow(color: .black.opacity(scrubbing ? 0.35 : 0), radius: 2)
                        .offset(x: max(0, min(width - thumbSize, width * fraction - thumbSize / 2)))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .highPriorityGesture(
                DragGesture(minimumDistance: 8)
                    .onChanged { value in
                        guard !preview, ready, duration > 0, width > 0 else { return }
                        let target: Double
                        if !portraitBarScrubbing {
                            guard abs(value.translation.width) >= 8,
                                  abs(value.translation.width) >= abs(value.translation.height) else { return }
                            portraitBarScrubbing = true
                            if fullscreen { fullscreenControlsTask?.cancel() }
                            target = beginRelativeBarScrub(at: value.location.x)
                            UISelectionFeedbackGenerator().selectionChanged()
                        } else {
                            if fullscreen { fullscreenControlsTask?.cancel() }
                            target = advanceRelativeBarScrub(to: value.location.x, width: width)
                        }
                        showFeedback(.seek(target))
                    }
                    .onEnded { value in
                        guard !preview else { return }
                        if portraitBarScrubbing {
                            if ready, duration > 0, width > 0 {
                                let target = advanceRelativeBarScrub(to: value.location.x, width: width)
                                seek(to: target)
                            } else if let target = dragPosition {
                                seek(to: target)
                            }
                            if fullscreen { scheduleFullscreenControlsHide() }
                        }
                        portraitBarScrubbing = false
                        dragPosition = nil
                        barScrubLastX = nil
                        dismissFeedback()
                    }
            )
            .onTapGesture {
                // Swallow tap on progress track so tapping never seeks or pauses.
            }
            .animation(reduceMotion ? nil : .spring(duration: 0.16), value: scrubbing)
        }
        .frame(height: 26)
        .accessibilityElement()
        .accessibilityLabel("播放进度")
        .accessibilityValue("\(clock(elapsed)) / \(clock(total))")
        .accessibilityAdjustableAction { direction in
            if direction == .increment { seek(to: position + 10) }
            else if direction == .decrement { seek(to: position - 10) }
        }
    }

    private func beginRelativeBarScrub(at locationX: CGFloat) -> Double {
        barScrubLastX = locationX
        let start = min(duration, max(0, position))
        dragPosition = start
        return start
    }

    private func advanceRelativeBarScrub(to locationX: CGFloat, width: CGFloat) -> Double {
        let base = dragPosition ?? min(duration, max(0, position))
        guard duration > 0, width > 0 else { return base }
        let deltaX = barScrubLastX.map { locationX - $0 } ?? 0
        barScrubLastX = locationX
        let target = min(duration, max(0, base + Double(deltaX / width) * duration))
        dragPosition = target
        return target
    }

    private func requestScrubThumbnail(at seconds: Double) {
        let bucket = Int((seconds * 2).rounded())
        guard bucket != lastScrubBucket, let asset = player.currentItem?.asset else { return }
        lastScrubBucket = bucket
        scrubPreviewTask?.cancel()
        let time = CMTime(seconds: max(0, seconds), preferredTimescale: 600)
        scrubPreviewTask = Task.detached(priority: .userInitiated) {
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSize(width: 320, height: 180)
            let tolerance = CMTime(seconds: 0.5, preferredTimescale: 600)
            generator.requestedTimeToleranceBefore = tolerance
            generator.requestedTimeToleranceAfter = tolerance
            let image = try? await generator.image(at: time).image
            guard !Task.isCancelled, let image else { return }
            await MainActor.run {
                if self.isFeedScrubbing {
                    self.scrubThumbnail = image
                }
            }
        }
    }

    private func clearScrubThumbnail() {
        scrubPreviewTask?.cancel()
        scrubPreviewTask = nil
        scrubThumbnail = nil
        lastScrubBucket = -1
    }

    private func episodeActions(_ labels: PageLabels) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            Button { if acceptsFeedTap { showDanmaku.toggle() } } label: {
                Image(systemName: showDanmaku ? "text.bubble" : "text.bubble.fill")
                    .font(.system(size: 15, weight: .medium))
                    .frame(width: 30, height: 30)
                    .background(.white.opacity(0.065), in: RoundedRectangle(cornerRadius: 8))
            }
            .accessibilityLabel(showDanmaku ? "关闭弹幕" : "开启弹幕")
            Button(action: showDetails) {
                HStack(spacing: 6) {
                    if !isFeed && !labels.series.category.isEmpty {
                        Text(labels.series.category).font(.system(size: 11, weight: .semibold))
                            .padding(.horizontal, 4).padding(.vertical, 3)
                            .background(Color(red: 0.94, green: 0.35, blue: 0.25), in: RoundedRectangle(cornerRadius: 4))
                    }
                    Text(labels.series.title).font(.system(size: 16, weight: .semibold)).lineLimit(1)
                    Image(systemName: "chevron.right").font(.system(size: 10, weight: .medium))
                }
                .frame(minHeight: 27, alignment: .leading)
                .contentShape(Rectangle())
            }
            .accessibilityHint("打开剧集详情")
            .accessibilityIdentifier("story-title")
            if isFeed, let tags = labels.series.tags, !tags.isEmpty {
                HStack(spacing: 5) {
                    ForEach(Array(Set(tags)).sorted().prefix(5), id: \.self) { tag in
                        Text(tag).font(.system(size: 10, weight: .medium)).lineLimit(1)
                            .foregroundStyle(.white.opacity(0.72))
                            .padding(.horizontal, 5).padding(.vertical, 3)
                            .background(.white.opacity(0.11), in: RoundedRectangle(cornerRadius: 3))
                    }
                }
            }
            if !labels.series.abstract.isEmpty {
                Button(action: showDetails) {
                    Text(labels.series.abstract)
                        .font(.system(size: 13)).lineLimit(1)
                        .foregroundStyle(.white.opacity(0.68))
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, isFeed ? 12 : 0)
        .padding(.bottom, isFeed ? 7 : 2)
        .buttonStyle(.plain)
    }

    private func playbackRail(_ labels: PageLabels) -> some View {
        let favorite = library.entry(for: labels.series)?.favorite == true
        let countText = formattedFollowCount(for: labels.series)
        let favTitle = countText ?? (favorite ? "已收藏" : "收藏")
        let favSpoken = countText.map { "\(favorite ? "已收藏" : "收藏")，\($0)人追剧" } ?? (favorite ? "已收藏" : "收藏")
        return VStack(spacing: 11) {
            actionButton(favTitle, icon: "star.fill",
                         highlighted: favorite, spoken: favSpoken) { library.toggle(labels.series) }
            ShareLink(item: "\(labels.series.title) · \(labels.episodeTitle)") {
                actionLabel("分享", icon: "arrowshape.turn.up.right.fill")
            }
            .accessibilityLabel("分享剧集")
        }
        .frame(width: 48)
        .buttonStyle(.plain)
    }

    private func actionLabel(_ title: String, icon: String, highlighted: Bool = false) -> some View {
        VStack(spacing: 4) {
            Image(systemName: icon)
                .font(.system(size: 28, weight: .regular))
                .foregroundStyle(highlighted ? mint : .white)
            Text(title).font(.system(size: 11, weight: .medium).monospacedDigit())
                .foregroundStyle(.white.opacity(0.72)).lineLimit(1).minimumScaleFactor(0.75)
        }
        .frame(width: 48, height: 51)
        .contentShape(Rectangle())
    }

    private func actionButton(_ title: String, icon: String, highlighted: Bool = false,
                              spoken: String? = nil, action: @escaping () -> Void) -> some View {
        Button { if acceptsFeedTap { action() } } label: {
            actionLabel(title, icon: icon, highlighted: highlighted)
        }
            .accessibilityLabel(spoken ?? title)
    }

    private func progressLine(_ labels: PageLabels, tint: Color? = nil) -> some View {
        let elapsed = labels.elapsed
        let duration = labels.duration
        return GeometryReader { geometry in
            let fraction = duration > 0 ? max(0, min(1, elapsed / duration)) : 0
            Capsule().fill(.white.opacity(0.24))
                .overlay(alignment: .leading) {
                    ZStack(alignment: .leading) {
                        Capsule().fill(tint ?? mint).frame(width: geometry.size.width * fraction, height: 3)
                        if fraction > 0 {
                            Circle().fill(.white).frame(width: 5, height: 5)
                                .offset(x: max(0, min(geometry.size.width - 5, geometry.size.width * fraction - 2.5)))
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
        }
        .frame(height: 3)
        .allowsHitTesting(false)
        .accessibilityElement()
        .accessibilityLabel("播放进度")
        .accessibilityValue("\(clock(elapsed)) / \(clock(duration))")
    }

    private var danmakuFont: CGFloat { danmakuSize == "大" ? 19 : danmakuSize == "小" ? 12 : 15 }

    private func drawerWidth(_ size: CGSize, kind: Panel) -> CGFloat {
        min(size.width * 0.50, max(kind == .episodes ? 218 : 300,
                                  size.width * (kind == .episodes ? 0.29 : 0.445)))
    }

    private func drawerLayer(_ kind: Panel, size: CGSize, insets: EdgeInsets, landscape: Bool) -> some View {
        let width = landscape ? drawerWidth(size, kind: kind) : size.width
        let height = landscape ? size.height : size.height * (kind == .episodes ? 0.60 : 0.70)
        let content = Group {
            if kind == .episodes {
                PlayerEpisodePanel(selection: selection, current: episode, landscape: landscape,
                                   onChoose: { chosen in
                    panel = nil
                    if chosen.id != episode.id { switchTo(chosen) }
                }, onClose: { panel = nil }, onDetails: {
                    panel = nil
                    if fullscreenLandscape { setFullscreen(false) }
                    showDetails()
                }, onOpenSeries: { series in
                    panel = nil
                    if fullscreen { setFullscreen(false) }
                    save()
                    onOpenSeries?(series)
                })
            } else {
                playbackOptions(landscape: landscape)
            }
        }
        .frame(width: width, height: height)
        .background {
            if landscape && kind == .options {
                Rectangle().fill(.ultraThinMaterial).overlay(.black.opacity(0.53))
            } else {
                (landscape ? Color(white: 0.09) : kind == .episodes ? .white : Color(white: 0.97))
            }
        }
        .clipShape(UnevenRoundedRectangle(topLeadingRadius: landscape ? 26 : 17,
                         bottomLeadingRadius: landscape ? 26 : 0,
                         bottomTrailingRadius: 0, topTrailingRadius: landscape ? 0 : 17))
        .offset(y: !landscape ? drawerDrag : 0)
        .simultaneousGesture(DragGesture(minimumDistance: 12)
            .updating($drawerDrag) { value, state, _ in
                guard !landscape, value.startLocation.y < 28, value.translation.height > 0,
                      abs(value.translation.width) < value.translation.height else { return }
                state = value.translation.height
            }
            .onEnded { value in
                guard !landscape, value.startLocation.y < 28, value.translation.height > 35,
                      abs(value.translation.width) < value.translation.height else { return }
                panel = nil
            }
        )
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape) { panel = nil }

        return ZStack(alignment: landscape ? .trailing : .bottom) {
            Button { panel = nil } label: {
                Color.clear.contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(kind == .episodes ? "收起选集" : "收起更多设置")
            .frame(width: landscape ? size.width - width : size.width,
                   height: landscape ? size.height : size.height - height)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: landscape ? .leading : .top)
            content
        }
        .frame(width: size.width, height: size.height)
    }

    private func playbackOptions(landscape: Bool) -> some View {
        VStack(spacing: 0) {
            if landscape {
                Text("更多").font(.system(size: 17, weight: .semibold))
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .overlay(alignment: .leading) {
                        Button { panel = nil } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 16, weight: .semibold))
                                .frame(width: 48, height: 46)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("关闭更多设置")
                    }
            } else {
                Capsule().fill(Color(white: 0.86)).frame(width: 34, height: 4)
                    .padding(.top, 7).padding(.bottom, 12)
            }
            ScrollView {
                VStack(spacing: landscape ? 10 : 12) {
                    VStack(spacing: 0) {
                        optionSelections(landscape: landscape)
                        if !landscape {
                            optionRow(clean ? "退出清屏" : "清屏播放", icon: "viewfinder", arrow: false) {
                                clean.toggle()
                                panel = nil
                            }
                        }
                        Toggle(isOn: $showDanmaku) { optionLabel("弹幕", icon: "captions.bubble") }
                            .tint(mint).frame(minHeight: 50)
                        optionRow("弹幕设置", icon: "slider.horizontal.3") { panel = .danmakuSettings }
                        if !landscape {
                            optionRow("字体大小", icon: "textformat.size", value: danmakuSize) { panel = .fontSize }
                        }
                    }
                    .padding(.horizontal, landscape ? 12 : 14)
                    .background(landscape ? .white.opacity(0.08) : .white, in: RoundedRectangle(cornerRadius: 11))
                    if landscape {
                        VStack(spacing: 0) {
                            optionRow(clean ? "退出清屏" : "清屏播放", icon: "viewfinder", arrow: false) {
                                clean.toggle()
                                panel = nil
                                if clean { setFullscreenControlsVisible(false) }
                            }
                            optionRow("定时关闭", icon: "alarm", value: sleepMinutes.map { "\($0) 分钟" }) { panel = .sleep }
                        }
                        .padding(.horizontal, 12)
                        .background(.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 11))
                    } else {
                        VStack(spacing: 0) {
                            HStack {
                                optionLabel("投屏", icon: "tv")
                                Spacer()
                                AppleRoutePicker().frame(width: 44, height: 44)
                            }
                            .frame(minHeight: 50)
                            optionRow("定时关闭", icon: "alarm", value: sleepMinutes.map { "\($0) 分钟" }) { panel = .sleep }
                            if !isFeed { pipToggle }
                        }
                        .padding(.horizontal, 14)
                        .background(.white, in: RoundedRectangle(cornerRadius: 11))
                    }
                }
                .padding(.horizontal, landscape ? 18 : 19)
                .padding(.top, landscape ? 4 : 1)
                .padding(.bottom, 12)
            }
            .scrollIndicators(.hidden)
        }
        .foregroundStyle(landscape ? .white : .black)
        .environment(\.colorScheme, landscape ? .dark : .light)
    }

    private func optionSelections(landscape: Bool) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 6) {
                optionLabel("倍速", icon: "timer").frame(width: landscape ? 78 : 93, alignment: .leading)
                menuChoices(Array(speeds.reversed()), selected: effectiveSpeed, dark: landscape,
                            name: { speedLabel($0).replacingOccurrences(of: "×", with: "x") }, select: setSpeed)
            }
            .frame(minHeight: 50)
            HStack(spacing: 6) {
                let displayQualities = qualities.filter { $0 != "auto" }
                optionLabel("清晰度", icon: "rectangle.badge.checkmark").frame(width: landscape ? 78 : 93, alignment: .leading)
                menuChoices(displayQualities, selected: quality, dark: landscape,
                            name: { $0.uppercased() }, select: setQuality)
                    .accessibilityValue(quality == "auto" ? "当前智能清晰度" : quality.uppercased())
                    .contextMenu { Button("智能清晰度") { setQuality("auto") } }
            }
            .frame(minHeight: 50)
        }
    }

    private var pipToggle: some View {
        Toggle(isOn: Binding(get: { pictureInPicture?.isPictureInPictureActive == true }, set: { enabled in
            let controller = pictureInPicture
            panel = nil
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(350))
                if enabled { controller?.startPictureInPicture() }
                else { controller?.stopPictureInPicture() }
            }
        })) { optionLabel("小窗模式", icon: "pip") }
            .disabled(pictureInPicture?.isPictureInPicturePossible != true)
            .tint(mint).frame(minHeight: 50)
    }

    private func optionLabel(_ name: String, icon: String) -> some View {
        Label {
            Text(name).font(.system(size: 14, weight: .semibold)).lineLimit(1)
        } icon: {
            Image(systemName: icon).font(.system(size: 18, weight: .regular)).frame(width: 20)
        }
    }

    private func optionRow(_ name: String, icon: String, value: String? = nil, arrow: Bool = true,
                           action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                optionLabel(name, icon: icon)
                Spacer()
                if let value { Text(value).font(.system(size: 12)).foregroundStyle(.gray) }
                if arrow { Image(systemName: "chevron.right").font(.system(size: 10)).foregroundStyle(.gray) }
            }
            .frame(minHeight: 51)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func menuChoices<Value: Hashable>(_ values: [Value], selected: Value, dark: Bool,
                                              name: @escaping (Value) -> String, select: @escaping (Value) -> Void) -> some View {
        HStack(spacing: 0) {
            ForEach(values, id: \.self) { value in
                let active = value == selected
                Button { select(value) } label: {
                    Text(name(value))
                        .font(.system(size: 12, weight: active ? .semibold : .regular))
                        .lineLimit(1).minimumScaleFactor(0.65)
                        .foregroundStyle(active ? .black : dark ? .white.opacity(0.52) : .gray)
                        .frame(maxWidth: .infinity, minHeight: 28)
                        .background(active ? .white : .clear, in: RoundedRectangle(cornerRadius: 6))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(3)
        .background(dark ? .white.opacity(0.08) : Color(white: 0.956), in: RoundedRectangle(cornerRadius: 8))
    }

    private func settingsChoices<Value: Hashable>(_ values: [Value], selected: Value,
                                                   label: @escaping (Value) -> String,
                                                   select: @escaping (Value) -> Void) -> some View {
        HStack(spacing: 4) {
            ForEach(values, id: \.self) { value in
                let isSelected = selected == value
                let weight: Font.Weight = isSelected ? .bold : .medium
                let fill = isSelected ? Color.primary.opacity(0.12) : Color.clear
                Button { select(value) } label: {
                    Text(label(value)).font(.caption.weight(weight))
                        .lineLimit(1).minimumScaleFactor(0.7)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(fill, in: RoundedRectangle(cornerRadius: 8))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
    }

    private func gestureSurface(size: CGSize, insets: EdgeInsets, videoRect: CGRect) -> some View {
        let landscape = size.width > size.height
        let surface = SpeedHoldSurface { point in
            let side = min(190, max(54, size.width * (landscape ? 0.23 : 0.25)))
            let leftEdge = landscape ? max(side, videoRect.minX + 45) : side
            let rightEdge = landscape ? max(side, size.width - videoRect.maxX + 45) : side
            return ready && wantsPlayback && foreground && !controlsLocked && panel == nil &&
                gesture == nil && !feedBarScrubbing && !portraitBarScrubbing && !landscapeBarScrubbing &&
                !adjustmentDragging && dragPosition == nil &&
                pagingTo == nil && feedTurnID == nil && pageOffset == 0 &&
                !(!landscape && portraitProgressFrame.insetBy(dx: -16, dy: -20).contains(point)) &&
                (point.x < max(leftEdge, insets.leading + 24) ||
                 point.x > size.width - max(rightEdge, insets.trailing + 24))
        } onPress: { state, point in
            let target = speedTarget(size: size, insets: insets, videoRect: videoRect,
                                     landscape: landscape, left: point.x <= size.width / 2)
            updateSpeedHold(state, at: point, target: target, landscape: landscape)
        }
        .contentShape(Rectangle())

        return Group {
            if landscape {
                surface.gesture(
                    TapGesture(count: 2).exclusively(before: TapGesture())
                        .onEnded { tap in
                            guard gesture == nil, speedHold == nil, panel == nil, !controlsLocked else { return }
                            if landscapeAdjustment != nil {
                                clearLandscapeAdjustment()
                                scheduleFullscreenControlsHide()
                                return
                            }
                            switch tap {
                            case .first: togglePlayback(landscape: true)
                            case .second:
                                if fullscreen { setFullscreenControlsVisible(!fullscreenControlsVisible) }
                            }
                        }
                )
            } else {
                surface.onTapGesture {
                    guard gesture == nil, speedHold == nil, panel == nil else { return }
                    togglePlayback(landscape: false)
                }
            }
        }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("视频画面")
            .accessibilityActions {
                if fullscreen {
                    Button(fullscreenControlsVisible ? "隐藏播放控件" : "显示播放控件") {
                        setFullscreenControlsVisible(!fullscreenControlsVisible)
                    }
                }
                if speedLocked { Button("解除倍速锁定", action: unlockSpeed) }
            }
            .accessibilityAction(named: Text(wantsPlayback ? "暂停" : "播放")) {
                togglePlayback(landscape: landscape)
            }
            .accessibilityAction(named: Text("快进 10 秒")) { seek(to: position + 10) }
            .accessibilityAction(named: Text("后退 10 秒")) { seek(to: position - 10) }
            .accessibilityAction(named: Text(isFeed ? "下一部剧" : "下一集")) {
                if isFeed { turnFeed(1, height: size.height) }
                else if let nextEpisode { switchTo(nextEpisode) }
            }
            .accessibilityAction(named: Text(isFeed ? "上一部剧" : "上一集")) {
                if isFeed { turnFeed(-1, height: size.height) }
                else if let previousEpisode { switchTo(previousEpisode) }
            }
    }

    private func speedTarget(size: CGSize, insets: EdgeInsets, videoRect: CGRect,
                             landscape: Bool, left: Bool) -> CGRect {
        if landscape {
            let width: CGFloat = 145
            let height: CGFloat = 44
            let leftInset = max(insets.leading, videoRect.minX) + 18
            let rightInset = max(insets.trailing, size.width - videoRect.maxX) + 18
            let x = left ? min(leftInset, size.width / 2 - width - 8) :
                max(size.width / 2 + 8, size.width - rightInset - width)
            return CGRect(x: x, y: size.height - max(20, insets.bottom + 3) - height,
                          width: width, height: height)
        }
        let width: CGFloat = 140
        let height: CGFloat = 40
        return CGRect(x: (size.width - width) / 2, y: size.height * 0.813 - height / 2,
                      width: width, height: height)
    }

    @ViewBuilder
    private func speedOverlay(size: CGSize, insets: EdgeInsets) -> some View {
        // Home reserves its tab strip while hidden, so keep the entire hint
        // inside the clipped feed above that reserved space.
        let safeEdge = size.height - insets.bottom
        let textY = min(size.height * 0.936, safeEdge - (isFeed && !fullscreen ? 28 : 14))
        let progressY = min(size.height * 0.894, textY - 23)
        if let hold = speedHold {
            ZStack {
                if hold.landscape {
                    landscapeSpeedHint(locked: speedLocked)
                        .frame(width: hold.target.width, height: hold.target.height)
                        .position(x: hold.target.midX, y: hold.target.midY)
                } else {
                    portraitLockHint(armed: hold.overLockTarget)
                        .frame(width: hold.target.width, height: hold.target.height)
                        .position(x: hold.target.midX, y: hold.target.midY)
                    speedProgress
                        .frame(width: max(0, size.width - 32), height: 6)
                        .position(x: size.width / 2, y: progressY)
                    HStack(spacing: 5) {
                        SpeedPulse(size: 9, animated: !reduceMotion)
                            .padding(.trailing, 10)
                        Text("2.0").foregroundStyle(mint)
                        Text("倍速快进中").foregroundStyle(.white)
                    }
                    .font(.system(size: 16, weight: .semibold))
                    .position(x: size.width / 2, y: textY)
                }
            }
            .frame(width: size.width, height: size.height)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        } else if let flash = speedLockFlash, speedLocked {
            Button(action: unlockSpeed) {
                if flash.landscape {
                    landscapeSpeedHint(locked: true)
                        .frame(width: flash.target.width, height: flash.target.height)
                } else {
                    Label("已锁定倍速", systemImage: "lock.fill")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(.black)
                        .frame(width: flash.target.width, height: flash.target.height)
                        .background(.white.opacity(0.76), in: Capsule())
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("解除倍速锁定")
            .accessibilityHint("恢复长按前的播放速度")
            .position(x: flash.target.midX, y: flash.target.midY)
            .transition(.opacity)
        }
    }

    private func landscapeSpeedHint(locked: Bool) -> some View {
        HStack(spacing: 5) {
            if locked {
                Image(systemName: "lock.fill").font(.system(size: 11, weight: .medium))
                    .padding(.trailing, 4)
            } else {
                SpeedPulse(size: 9, animated: !reduceMotion)
                    .padding(.trailing, 4)
            }
            Text("2倍速").foregroundStyle(mint)
            Text(locked ? "已锁定" : "快进中")
        }
        .font(.system(size: 14, weight: .semibold))
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background {
            RoundedRectangle(cornerRadius: 8)
                .fill(.ultraThinMaterial)
                .overlay {
                    RoundedRectangle(cornerRadius: 8).fill(.white.opacity(locked ? 0.25 : 0.10))
                }
        }
    }

    private func portraitLockHint(armed: Bool) -> some View {
        Label(armed ? "松手锁定倍速" : "上滑锁定倍速",
              systemImage: armed ? "lock.open" : "chevron.up.2")
            .font(.system(size: 14, weight: .medium))
            .foregroundStyle(armed ? .black : .white)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(armed ? .white.opacity(0.73) : .black.opacity(0.48), in: Capsule())
    }

    private var speedProgress: some View {
        GeometryReader { geometry in
            let fraction = duration > 0 ? max(0, min(1, position / duration)) : 0
            let width = geometry.size.width
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.22)).frame(height: 2)
                Capsule().fill(.white.opacity(0.47)).frame(width: width * fraction, height: 2)
                Circle().fill(.white).frame(width: 4, height: 4)
                    .offset(x: max(0, min(width - 4, width * fraction - 2)))
            }
            .frame(height: geometry.size.height)
        }
    }

    private func updateSpeedHold(_ state: UIGestureRecognizer.State, at point: CGPoint,
                                 target: CGRect, landscape: Bool) {
        switch state {
        case .began:
            guard gesture == nil, speedHold == nil, ready, wantsPlayback, foreground else { return }
            if speedLocked {
                unlockSpeed()
                return
            }
            speedHold = SpeedHold(start: point, target: target, landscape: landscape)
            if fullscreen { setFullscreenControlsVisible(false) }
            playIfNeeded()
        case .changed, .ended:
            guard var hold = speedHold else { return }
            let distance = hypot(point.x - hold.start.x, point.y - hold.start.y)
            let hit = hold.target.insetBy(dx: -12, dy: -8).contains(point)
            // The portrait pill is feedback, not a drop target. Thumb travel
            // up either side is enough; hysteresis keeps the cue from flickering.
            let upwardTravel = hold.start.y - point.y
            let armed = hold.landscape ? (distance >= 18 && hit) :
                upwardTravel >= (hold.overLockTarget ? 14 : 28)
            if hold.landscape && armed && !speedLocked {
                speedLocked = true
                UIImpactFeedbackGenerator(style: .light).impactOccurred()
            }
            if state == .ended {
                if !hold.landscape { speedLocked = armed }
                speedHold = nil
                if speedLocked { flashSpeedLock(hold) }
                else { playIfNeeded() }
            } else if hold.overLockTarget != armed {
                hold.overLockTarget = armed
                speedHold = hold
                if armed && !hold.landscape { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
            }
        case .cancelled, .failed:
            if speedHold != nil {
                speedHold = nil
                playIfNeeded()
            }
        default:
            break
        }
    }

    private func flashSpeedLock(_ hold: SpeedHold) {
        speedLockTask?.cancel()
        speedLockFlash = hold
        speedLockTask = Task { @MainActor in
            do { try await Task.sleep(for: .milliseconds(950)) } catch { return }
            withAnimation(reduceMotion ? nil : .easeOut(duration: 0.16)) { speedLockFlash = nil }
        }
    }

    private func updateDrag(_ drag: DragGesture.Value, size: CGSize, insets: EdgeInsets) {
        guard pagingTo == nil, feedTurnID == nil, foreground, speedHold == nil, panel == nil,
              !controlsLocked, !adjustmentDragging, !showingDetails else { return }
        if gesture == nil && landscapeAdjustment != nil { return }
        let x = drag.translation.width
        let y = drag.translation.height
        let landscape = size.width > size.height
        if landscape, fullscreenControlsVisible,
           (landscapeBarScrubbing || landscapeProgressFrame.contains(drag.startLocation)) { return }
        if !landscape && (feedBarScrubbing || portraitBarScrubbing || portraitProgressFrame.insetBy(dx: -12, dy: -16).contains(drag.startLocation)) {
            return
        }
        if gesture == nil {
            if abs(x) > abs(y) {
                if !landscape {
                    if !isFeed, !fullscreen,
                       !portraitProgressFrame.insetBy(dx: -16, dy: -24).contains(drag.startLocation) {
                        gesture = .back
                    }
                    return
                }
                guard ready, duration > 0 else { return }
                gesture = .seek(position)
                if fullscreen { setFullscreenControlsVisible(false) }
            } else {
                if landscape {
                    let sideZone = size.width * 0.30
                    if drag.startLocation.x < sideZone {
                        let current = UIScreen.mainForPlayback?.brightness ?? CGFloat(landscapeBrightness)
                        landscapeBrightness = Double(current)
                        landscapeAdjustmentTask?.cancel()
                        landscapeAdjustment = .brightness
                        gesture = .brightness(current)
                    } else if drag.startLocation.x > size.width - sideZone {
                        systemVolume.refresh()
                        landscapeAdjustmentTask?.cancel()
                        landscapeAdjustment = .volume
                        gesture = .volume(systemVolume.volume)
                    } else {
                        gesture = .episodes
                    }
                } else {
                    let edge = min(68, max(44, size.width * 0.13))
                    if isFeed && !fullscreen {
                        gesture = .episodes
                    } else if drag.startLocation.x < max(edge, insets.leading + 24),
                       let screen = UIScreen.mainForPlayback {
                        gesture = .brightness(screen.brightness)
                    } else if drag.startLocation.x > size.width - max(edge, insets.trailing + 24) {
                        systemVolume.refresh()
                        gesture = .volume(systemVolume.volume)
                    } else {
                        gesture = .episodes
                    }
                }
            }
        }
        switch gesture {
        case .back:
            break
        case .episodes:
            if fullscreen { fullscreenControlsTask?.cancel() }
            if isFeed { feedDraggedAt = Date() }
            if isFeed && !reduceMotion {
                previewDirection = y < 0 ? 1 : -1
                let readyToShow = neighboringSelection?(previewDirection) != nil
                let travel = readyToShow ? y : y * 0.22
                pageOffset = min(size.height, max(-size.height, travel))
            } else if !reduceMotion {
                let direction = y < 0 ? 1 : -1
                let hasNeighbor = neighbor(direction) != nil
                previewDirection = hasNeighbor ? direction : 0
                pageOffset = hasNeighbor ? min(size.height, max(-size.height, y)) : y * 0.16
            }
        case .seek(let start):
            let seconds = min(duration, max(0, start + x / size.width * min(duration, 120)))
            dragPosition = seconds
            showFeedback(.seek(seconds))
        case .brightness(let start):
            let level = min(1, max(0, start - y / (size.height * 0.55)))
            landscapeBrightness = Double(level)
            UIScreen.mainForPlayback?.brightness = level
            if !landscape {
                showFeedback(.level("sun.max.fill", Float(level)))
            }
        case .volume(let start):
            let level = min(1, max(0, start - Float(y / (size.height * 0.55))))
            player.volume = 1
            systemVolume.setVolume(level)
            if !landscape {
                showFeedback(.level("speaker.wave.2.fill", level))
            }
        case nil:
            break
        }
    }

    private func finishDrag(_ drag: DragGesture.Value, size: CGSize) {
        guard let gesture else { return }
        defer {
            self.gesture = nil
            dragPosition = nil
            dismissFeedback()
        }
        switch gesture {
        case .back:
            let travel = drag.translation.width
            let projected = drag.predictedEndTranslation.width
            let threshold = min(size.width * 0.20, 84)
            guard abs(travel) > abs(drag.translation.height),
                  abs(travel) >= threshold ||
                  (abs(travel) >= 32 && abs(projected) >= threshold && travel.sign == projected.sign) else { return }
            leavePlayback()
        case .seek:
            if let target = dragPosition { seek(to: target) }
        case .brightness, .volume:
            if size.width > size.height && landscapeAdjustment != nil {
                scheduleLandscapeAdjustmentHide(delay: .milliseconds(1200))
            }
        case .episodes:
            if fullscreen { scheduleFullscreenControlsHide() }
            let travel = drag.translation.height
            let projected = drag.predictedEndTranslation.height
            let threshold = min(size.height * 0.16, 105)
            let commit = abs(travel) >= threshold ||
                (abs(travel) >= 30 && abs(projected) >= threshold && travel.sign == projected.sign)
            if isFeed {
                if commit {
                    let dir = travel < 0 ? 1 : -1
                    if feedSwipeEpisodes, let target = neighbor(dir) {
                        completePageTurn(to: target, offset: travel < 0 ? -size.height : size.height)
                    } else {
                        turnFeed(dir, height: size.height)
                    }
                } else {
                    settlePage()
                }
            } else if commit, let target = travel < 0 ? nextEpisode : previousEpisode {
                completePageTurn(to: target, offset: travel < 0 ? -size.height : size.height)
            } else {
                settlePage()
            }
        default:
            break
        }
    }

    private func turnFeed(_ direction: Int, height: CGFloat) {
        guard let onFeedSwipe, let onFeedCommit, feedTurnID == nil else { return }
        let id = UUID()
        feedTurnID = id
        feedTurnTask = Task { @MainActor in
            let next = await onFeedSwipe(direction)
            guard !Task.isCancelled, feedTurnID == id else { return }
            guard let next else {
                clearFeedTurn()
                settlePage()
                return
            }
            if reduceMotion {
                clearFeedTurn()
                adoptSelection(next)
                onFeedCommit(next, direction)
                return
            }
            feedTurnTarget = next
            previewDirection = direction
            // Only the drag layer animates. The parent swaps the page after
            // the incoming video frame has reached its final position.
            let finish = -CGFloat(direction) * height
            let remaining = min(1, abs(finish - pageOffset) / max(1, height))
            withAnimation(.easeOut(duration: 0.14 + 0.16 * remaining), completionCriteria: .removed) {
                pageOffset = finish
            } completion: {
                guard feedTurnID == id else { return }
                adoptSelection(next)
                onFeedCommit(next, direction)
            }
        }
    }

    private func clearFeedTurn() {
        feedTurnTask?.cancel()
        feedTurnTask = nil
        feedTurnID = nil
        feedTurnTarget = nil
    }

    private func completePageTurn(to target: Episode, offset: CGFloat) {
        if reduceMotion {
            switchTo(target)
            return
        }
        pagingTo = target
        previewDirection = offset < 0 ? 1 : -1
        withAnimation(.smooth(duration: 0.24), completionCriteria: .logicallyComplete) {
            pageOffset = offset
        } completion: {
            guard pagingTo?.id == target.id else { return }
            switchTo(target)
        }
    }

    private func settlePage() {
        withAnimation(.smooth(duration: 0.24), completionCriteria: .logicallyComplete) {
            pageOffset = 0
        } completion: {
            if gesture == nil && pagingTo == nil && pageOffset == 0 { previewDirection = 0 }
        }
    }

    private func cancelDrag() {
        let wasLevel: Bool
        switch gesture {
        case .brightness, .volume: wasLevel = true
        default: wasLevel = false
        }
        if case .episodes = gesture, fullscreen { scheduleFullscreenControlsHide() }
        gesture = nil
        dragPosition = nil
        barScrubLastX = nil
        feedBarScrubbing = false
        portraitBarScrubbing = false
        landscapeBarScrubbing = false
        clearScrubThumbnail()
        if wasLevel && landscapeAdjustment != nil {
            scheduleLandscapeAdjustmentHide(delay: .milliseconds(900))
        }
        settlePage()
        dismissFeedback()
    }

    private func feedbackView(_ hint: Feedback, landscape: Bool) -> some View {
        Group {
            switch hint {
            case .level(let icon, let level):
                VStack(spacing: 9) {
                    Image(systemName: icon)
                    ProgressView(value: level).tint(.white).frame(width: 86)
                    Text(level.formatted(.percent.precision(.fractionLength(0))))
                        .font(.caption.monospacedDigit())
                }
            case .seek(let time):
                Text("\(clock(time, showHours: landscape)) / \(clock(duration, showHours: landscape))")
                    .font((fullscreen ? Font.title2 : .subheadline).monospacedDigit().weight(.semibold))
            case .playback(let playing):
                Image(systemName: playing ? "play.fill" : "pause.fill").font(.title2.weight(.semibold))
            case .message(let text):
                Text(text)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
            }
        }
        .padding(.horizontal, 18).padding(.vertical, 13)
        .background(.black.opacity(0.78), in: RoundedRectangle(cornerRadius: 16))
    }

    private func showFeedback(_ value: Feedback) {
        feedbackTask?.cancel()
        feedback = value
    }

    private func showMessage(_ text: String, duration: Duration = .milliseconds(2200)) {
        feedbackTask?.cancel()
        feedback = .message(text)
        feedbackTask = Task { @MainActor in
            try? await Task.sleep(for: duration)
            if !Task.isCancelled { feedback = nil }
        }
    }

    private func dismissFeedback() {
        feedbackTask?.cancel()
        feedbackTask = Task {
            try? await Task.sleep(for: .milliseconds(650))
            if !Task.isCancelled { feedback = nil }
        }
    }

    private func centerPlaybackButton(landscape: Bool) -> some View {
        Button {
            togglePlayback(landscape: landscape)
            if landscape && wantsPlayback && fullscreenControlsVisible {
                scheduleFullscreenControlsHide()
            }
        } label: {
            Image(systemName: wantsPlayback ? "pause.fill" : "play.fill")
                .font(.system(size: landscape ? 52 : 38, weight: .bold, design: .rounded))
                .foregroundStyle(.white)
                .shadow(color: .black.opacity(0.45), radius: 8, x: 0, y: 2)
                .frame(width: 84, height: 84)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(wantsPlayback ? "暂停" : "播放")
    }

    private func togglePlayback(landscape: Bool) {
        guard failure == nil, pagingTo == nil, speedHold == nil else { return }
        wantsPlayback.toggle()
        if wantsPlayback { playIfNeeded() } else { player.pause(); save() }

        if landscape {
            feedbackTask?.cancel()
            feedback = nil
            landscapePlaybackTask?.cancel()
            landscapePlaybackFlash = wantsPlayback
            if wantsPlayback {
                landscapePlaybackTask = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(850)) } catch { return }
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeOut(duration: reduceMotion ? 0 : 0.2)) {
                        landscapePlaybackFlash = false
                    }
                }
            }
        } else {
            if fullscreen { setFullscreenControlsVisible(true) }
            portraitPause = !wantsPlayback
            feedback = nil
        }
    }

    private func showDetails() {
        guard acceptsFeedTap else { return }
        if nextSeasonTask != nil { finishPlayback(message: nil) }
        save()
        player.pause()
        showingDetails = true
    }

    private func openFullStory(at chosen: Episode) {
        save()
        player.pause()
        onOpenFullStory?(PlayerSelection(series: selection.series, episodes: selection.episodes, initial: chosen))
    }

    private func startSleepTimer(_ minutes: Int) {
        sleepTask?.cancel()
        sleepMinutes = minutes > 0 ? minutes : nil
        guard minutes > 0 else { return }
        sleepTask = Task { @MainActor in
            do { try await Task.sleep(for: .seconds(60 * minutes)) } catch { return }
            guard !Task.isCancelled else { return }
            wantsPlayback = false
            portraitPause = true
            player.pause()
            save()
            sleepMinutes = nil
        }
    }

    private func unlockSpeed() {
        speedLockTask?.cancel()
        speedLockFlash = nil
        speedLocked = false
        playIfNeeded()
    }

    private func setSpeed(_ rate: Float) {
        speedLockTask?.cancel()
        speedLockFlash = nil
        speedLocked = false
        speed = rate
        playIfNeeded()
    }

    private func leavePlayback() {
        save()
        dismiss()
    }

    private func setQuality(_ value: String) {
        guard value != quality else { return }
        cancelNextSeason()
        save()
        discardItem()
        prefetched = nil
        canRecover = true
        qualityOverride = value
    }

    private func setFullscreen(_ enabled: Bool) {
        speedLockTask?.cancel()
        speedLockFlash = nil
        if !enabled {
            controlsLocked = false
            clearLandscapeAdjustment()
        }
        if speedHold != nil {
            speedHold = nil
            playIfNeeded()
        }
        fullscreen = enabled
        onFullscreenChange?(enabled)
        updateFullscreenOrientation()
        cancelDrag()
        setFullscreenControlsVisible(enabled)
    }

    private func updateFullscreenOrientation() {
        let prefersLandscape = fullscreen && videoRatio > 1
        guard prefersLandscape != fullscreenLandscape else { return }
        fullscreenLandscape = prefersLandscape
        PlayerOrientationDelegate.setFullscreen(prefersLandscape)
    }

    private func setFullscreenControlsVisible(_ visible: Bool) {
        fullscreenControlsTask?.cancel()
        withAnimation(.easeInOut(duration: reduceMotion ? 0.15 : 0.28)) {
            fullscreenControlsVisible = visible
        }
        if visible { scheduleFullscreenControlsHide() }
    }

    private func scheduleFullscreenControlsHide() {
        fullscreenControlsTask?.cancel()
        guard fullscreen, fullscreenControlsVisible, panel == nil,
              !adjustmentDragging, !landscapeBarScrubbing, !portraitBarScrubbing,
              !UIAccessibility.isVoiceOverRunning else { return }
        fullscreenControlsTask = Task { @MainActor in
            do { try await Task.sleep(for: .seconds(2.7)) } catch { return }
            guard !Task.isCancelled, fullscreen, panel == nil,
                  !adjustmentDragging, !landscapeBarScrubbing, !portraitBarScrubbing else { return }
            setFullscreenControlsVisible(false)
        }
    }

    private func playerSheet<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12, content: content).padding(16)
            }
            .modifier(PageSurface())
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { panel = nil } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func startObserving() {
        guard timeObserver == nil else { return }
        let observer = player.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 0.5, preferredTimescale: 600), queue: .main
        ) { time in
            MainActor.assumeIsolated { tick(time.seconds) }
        }
        timeObserver = observer
        lifetime.timeObserver = observer
    }

    private func handleAppear() {
        startObserving()
        if isActive {
            updateActiveState()
        }
    }

    private func handleDisappear() {
        if isFeed || showingDetails {
            pauseForHidden()
        } else {
            tearDown()
        }
    }

    private func pauseForHidden() {
        speedHold = nil
        feedBarScrubbing = false
        portraitBarScrubbing = false
        landscapeBarScrubbing = false
        clearLandscapeAdjustment()
        clearScrubThumbnail()
        onSpeedHoldChange?(false)
        onScrubbingChange?(false)
        pagingTo = nil
        clearFeedTurn()
        if nextSeasonTask != nil { finishPlayback(message: nil) }
        previewDirection = 0
        pageOffset = 0
        cancelDrag()
        showSpinner = false
        save()
        player.pause()
    }

    private func tick(_ seconds: Double) {
        guard ready, let activeEpisode, activeEpisode.id == episode.id, seconds.isFinite, seconds >= 0 else { return }
        position = seconds
        if let size = player.currentItem?.presentationSize { updateVideoRatio(size) }
        let actual = player.currentItem?.duration.seconds ?? 0
        if actual.isFinite && actual > 0 { duration = actual }
        if abs(seconds - lastSaved) >= 5 {
            save(force: false)
            lastSaved = seconds
        }
        if showDanmaku && !bullets.loading && bullets.error == nil && bullets.hasNext &&
            seconds + 12 >= danmakuEnd {
            loadMoreDanmaku()
        }
    }

    private func adoptSelection(_ next: PlayerSelection, fromStart: Bool = false) {
        guard selection.id != next.id else { return }
        // Keep the player and its action bar mounted. Only the media and
        // the labels belonging to the selected work change.
        save()
        discardItem()
        feedBarScrubbing = false
        portraitBarScrubbing = false
        landscapeBarScrubbing = false
        barScrubLastX = nil
        clearLandscapeAdjustment()
        dragPosition = nil
        clearScrubThumbnail()
        danmakuTask?.cancel()
        danmakuEpisode = nil
        danmakuTotal = 0
        bullets.clear()
        clearFeedTurn()
        cancelNextSeason()
        prefetched = nil
        inFlightPrefetch?.task.cancel()
        inFlightPrefetch = nil
        autoAdvancing = false
        unlockSpeed()
        selection = next
        startFromBeginning = fromStart
        enterEpisode(next.initial, fromStart: fromStart)
        attempt = 0
    }

    private func switchTo(_ chosen: Episode, autoAdvance: Bool = false) {
        guard chosen.id != episode.id else { return }
        cancelNextSeason()
        startFromBeginning = false
        autoAdvancing = autoAdvance
        save()
        discardItem()
        enterEpisode(chosen)
    }

    private func enterEpisode(_ chosen: Episode, fromStart: Bool = false) {
        episode = chosen
        duration = chosen.seconds
        position = fromStart ? 0 : (library.entry(for: selection.series)?.positions[chosen.id] ?? 0)
        lastSaved = position
        if let first = firstFrame(for: chosen) {
            updateVideoRatio(CGSize(width: first.width, height: first.height))
        }
        wantsPlayback = true
        portraitPause = false
        canRecover = true
        pagingTo = nil
        previewDirection = 0
        pageOffset = 0
        gesture = nil
        dragPosition = nil
        panel = nil
    }

    private func loadEpisode() async {
        guard !suspended, !Task.isCancelled else { return }
        let target = episode
        let key = loadID
        if ready, activeEpisode?.id == target.id, loadedKey == key,
           player.currentItem != nil, player.currentItem?.status != .failed {
            playIfNeeded()
            return
        }
        let start = startFromBeginning ? 0 : (library.entry(for: selection.series)?.positions[target.id] ?? 0)
        discardItem()
        duration = target.seconds
        position = start
        lastSaved = start
        dragPosition = nil
        danmakuTask?.cancel()
        danmakuEpisode = nil
        if showDanmaku || panel == .danmaku { refreshDanmaku(at: start) }

        do {
            let resource: PlaybackLease
            if let warm = prefetched, warm.episode == target.id, warm.quality == key.quality,
               Date().timeIntervalSince(warm.time) < 90 {
                resource = warm.lease
                prefetched = nil
            } else if let warmed = firstFrames.takeLease(for: target.id, quality: key.quality) {
                prefetched = nil
                resource = warmed
            } else if let inFlight = inFlightPrefetch,
                      inFlight.episode == target.id, inFlight.quality == key.quality {
                prefetched = nil
                inFlightPrefetch = nil
                let handed = await withTaskCancellationHandler {
                    await inFlight.task.value
                } onCancel: {
                    inFlight.task.cancel()
                }
                try Task.checkCancellation()
                if let handed {
                    resource = handed
                } else {
                    resource = try await HongguoAPI.play(target, quality: key.quality)
                }
            } else {
                prefetched = nil
                inFlightPrefetch?.task.cancel()
                inFlightPrefetch = nil
                resource = try await HongguoAPI.play(target, quality: key.quality)
            }
            guard !Task.isCancelled, !suspended, key == loadID else { return }
            lease = resource
            lifetime.lease = resource
            loadedKey = key
            leaseProxyGen = HGMediaGeneration()
            proxyResetDuringBackground = false
            let item = AVPlayerItem(url: resource.url)
            player.replaceCurrentItem(with: item)
            let observer = item.observe(\.status, options: [.initial, .new]) { item, _ in
                DispatchQueue.main.async {
                    guard item === player.currentItem, key == loadID, !suspended else { return }
                    if item.status == .readyToPlay && activeEpisode == nil {
                        prepare(item, episode: target, resumeAt: start)
                    } else if item.status == .failed {
                        playbackFailed()
                    }
                }
            }
            itemObserver = observer
            lifetime.itemObserver = observer
        } catch {
            guard !Task.isCancelled, !suspended, key == loadID else { return }
            failure = error.localizedDescription
            autoAdvancing = false
            loading = false
        }
    }

    private func prepare(_ item: AVPlayerItem, episode: Episode, resumeAt: Double) {
        activeEpisode = episode
        updateVideoRatio(item.presentationSize)
        let actual = item.duration.seconds
        if actual.isFinite && actual > 0 { duration = actual }
        let start = duration > 0 && resumeAt >= duration - 1 ? 0 : resumeAt
        if start <= 0 {
            didPrepare(at: 0)
            return
        }
        player.seek(to: CMTime(seconds: start, preferredTimescale: 600),
                    toleranceBefore: .zero, toleranceAfter: .zero) { finished in
            DispatchQueue.main.async {
                guard item === player.currentItem else { return }
                didPrepare(at: finished ? start : max(0, player.currentTime().seconds))
            }
        }
    }

    private func didPrepare(at seconds: Double) {
        startFromBeginning = false
        position = seconds.isFinite ? seconds : 0
        lastSaved = position
        ready = true
        autoAdvancing = false
        loading = false
        playIfNeeded()
    }

    private func updateVideoRatio(_ size: CGSize) {
        guard size.width.isFinite, size.height.isFinite, size.width > 0, size.height > 0 else { return }
        let ratio = size.width / size.height
        if abs(ratio - videoRatio) > 0.001 {
            videoRatio = ratio
            updateFullscreenOrientation()
        }
    }

    private func playIfNeeded() {
        guard isActive, foreground, !suspended, ready, wantsPlayback, !showingDetails else { return }
        let audio = AVAudioSession.sharedInstance()
        try? audio.setCategory(.playback)
        try? audio.setActive(true)
        player.playImmediately(atRate: effectiveSpeed)
    }

    private func bufferedAheadSeconds() -> Double {
        guard let item = player.currentItem else { return 0 }
        let current = max(0, player.currentTime().seconds.isFinite ? player.currentTime().seconds : position)
        var bestEnd = current
        for value in item.loadedTimeRanges {
            let range = value.timeRangeValue
            let start = range.start.seconds
            let end = start + range.duration.seconds
            if start.isFinite && end.isFinite && start <= current + 0.5 && end > bestEnd {
                bestEnd = end
            }
        }
        return max(0, bestEnd - current)
    }

    private func hasBufferedToEnd() -> Bool {
        guard duration > 0 else { return false }
        let current = max(0, player.currentTime().seconds.isFinite ? player.currentTime().seconds : position)
        return current + bufferedAheadSeconds() >= duration - 1.5
    }

    private func updateActiveState() {
        if isActive {
            guard foreground else { return }
            if lease != nil && HGMediaGeneration() != leaseProxyGen {
                prefetched = nil
                proxyResetDuringBackground = true
                if !hasBufferedToEnd() && bufferedAheadSeconds() < 4 {
                    save(useLastPosition: true)
                    reload(allowRecovery: true)
                    return
                }
            }
            if suspended {
                suspended = false
            } else if failure != nil && canRecover {
                reload()
            } else {
                playIfNeeded()
            }
        } else {
            speedHold = nil
            feedBarScrubbing = false
            portraitBarScrubbing = false
            landscapeBarScrubbing = false
            clearLandscapeAdjustment()
            clearScrubThumbnail()
            onSpeedHoldChange?(false)
            onScrubbingChange?(false)
            pagingTo = nil
            clearFeedTurn()
            previewDirection = 0
            pageOffset = 0
            cancelDrag()
            showSpinner = false
            save()
            player.pause()
        }
    }

    private func updateScenePhase() {
        foreground = scenePhase == .active
        if foreground {
            let awaySeconds = backgroundedAt.map { Date().timeIntervalSince($0) } ?? 0
            backgroundedAt = nil
            if PlayerOrientationDelegate.pictureInPictureController?.isPictureInPictureActive != true {
                _ = HGCheckMediaAlive()
            }
            let proxyChanged = lease != nil && HGMediaGeneration() != leaseProxyGen
            if proxyChanged {
                prefetched = nil
                proxyResetDuringBackground = true
            }
            guard isActive else { return }
            if suspended {
                suspended = false
            } else if failure != nil && canRecover {
                reload()
            } else if (proxyChanged || awaySeconds > 15 * 60) && !hasBufferedToEnd() &&
                        (bufferedAheadSeconds() < 4 || awaySeconds > 300) {
                save(useLastPosition: true)
                reload(allowRecovery: true)
            } else {
                playIfNeeded()
            }
        } else {
            speedHold = nil
            guard pictureInPicture?.isPictureInPictureActive != true else { return }
            player.pause()
            if scenePhase == .background {
                if backgroundedAt == nil { backgroundedAt = Date() }
                save()
                pagingTo = nil
                clearFeedTurn()
                previewDirection = 0
                pageOffset = 0
                cancelDrag()
                showSpinner = false
            }
        }
    }

    private func discardItem() {
        speedHold = nil
        player.pause()
        itemObserver = nil
        lifetime.itemObserver = nil
        player.replaceCurrentItem(with: nil)
        displayedItem = nil
        lease = nil
        lifetime.lease = nil
        loadedKey = nil
        proxyResetDuringBackground = false
        ready = false
        activeEpisode = nil
        loading = true
        failure = nil
    }

    private func playbackFailed() {
        guard !suspended else { return }
        save(useLastPosition: true)
        discardItem()
        if foreground && canRecover {
            reload()
        } else {
            loading = false
            failure = "视频播放失败，请重试"
        }
    }

    private func retry() {
        reload(allowRecovery: true)
    }

    private func reload(allowRecovery: Bool = false) {
        discardItem()
        prefetched = nil
        inFlightPrefetch?.task.cancel()
        inFlightPrefetch = nil
        autoAdvancing = false
        HGResetMedia()
        canRecover = allowRecovery
        attempt += 1
    }

    private func seek(to seconds: Double) {
        guard ready, seconds.isFinite else { return }
        let target = max(0, duration > 0 ? min(seconds, duration) : seconds)
        let item = player.currentItem
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600),
                    toleranceBefore: .zero, toleranceAfter: .zero) { finished in
            DispatchQueue.main.async {
                guard finished, item === player.currentItem else { return }
                position = target
                if showDanmaku && (target < danmakuStart || target > danmakuEnd) {
                    refreshDanmaku(at: target)
                }
                save()
            }
        }
    }

    private func save(useLastPosition: Bool = false, force: Bool = true) {
        guard ready, let activeEpisode, activeEpisode.id == episode.id else { return }
        let seconds = useLastPosition ? position : player.currentTime().seconds
        guard seconds.isFinite && seconds >= 0 else { return }
        library.record(
            selection.series,
            activeEpisode,
            seconds: duration > 0 && seconds >= duration - 1 ? 0 : seconds,
            duration: duration,
            force: force,
            finished: duration > 0 && seconds >= duration - 5
        )
    }

    private func tearDown() {
        save()
        clearFeedTurn()
        cancelNextSeason()
        pagingTo = nil
        if fullscreenLandscape { PlayerOrientationDelegate.setFullscreen(false) }
        onFullscreenChange?(false)
        onSpeedHoldChange?(false)
        onScrubbingChange?(false)
        feedBarScrubbing = false
        portraitBarScrubbing = false
        landscapeBarScrubbing = false
        barScrubLastX = nil
        clearLandscapeAdjustment()
        clearScrubThumbnail()
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        timeObserver = nil
        lifetime.timeObserver = nil
        discardItem()
        prefetched = nil
        inFlightPrefetch?.task.cancel()
        inFlightPrefetch = nil
        autoAdvancing = false
        danmakuTask?.cancel()
        danmakuEpisode = nil
        danmakuTotal = 0
        bullets.clear()
        feedbackTask?.cancel()
        landscapePlaybackTask?.cancel()
        landscapeAdjustmentTask?.cancel()
        fullscreenControlsTask?.cancel()
        speedLockTask?.cancel()
        sleepTask?.cancel()
        pictureInPicture?.stopPictureInPicture()
        pictureInPicture = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func prefetch() async {
        guard let key = prefetchID, let nextEpisode else { return }
        if let warm = prefetched, warm.episode == key.episode, warm.quality == key.quality,
           Date().timeIntervalSince(warm.time) < 90 { return }
        if let warmed = firstFrames.takeLease(for: nextEpisode.id, quality: key.quality) {
            guard !Task.isCancelled, prefetchID == key else { return }
            prefetched = Prefetched(episode: key.episode, quality: key.quality, lease: warmed)
            await firstFrames.warm(nextEpisode, quality: key.quality, lease: warmed)
            return
        }
        // Keep the play resolution in a handoff task so switching to nextEpisode
        // mid-prefetch awaits this request instead of issuing a duplicate call.
        let task: Task<PlaybackLease?, Never>
        if let existing = inFlightPrefetch,
           existing.episode == key.episode, existing.quality == key.quality {
            task = existing.task
        } else {
            inFlightPrefetch?.task.cancel()
            let target = nextEpisode
            let quality = key.quality
            task = Task { try? await HongguoAPI.play(target, quality: quality) }
            inFlightPrefetch = InFlightPrefetch(episode: key.episode, quality: key.quality, task: task)
        }
        let resource = await task.value
        if inFlightPrefetch?.episode == key.episode && inFlightPrefetch?.quality == key.quality {
            inFlightPrefetch = nil
        }
        guard let resource, !Task.isCancelled, prefetchID == key else { return }
        prefetched = Prefetched(episode: key.episode, quality: key.quality, lease: resource)
        await firstFrames.warm(nextEpisode, quality: key.quality, lease: resource)
    }

    private static func isVisibleDanmaku(_ item: Danmaku) -> Bool {
        !item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func refreshDanmaku(at seconds: Double) {
        danmakuTask?.cancel()
        let active = episode
        let start = max(0, seconds - 1)
        danmakuStart = start
        danmakuEpisode = nil
        danmakuTotal = 0
        danmakuTask = Task {
            await bullets.load(reset: true, accept: Self.isVisibleDanmaku) {
                Request(action: "danmaku", cursor: $0, seriesID: selection.series.id, episodeID: active.id,
                        startMS: Int64(start * 1000))
            }
            if let total = bullets.page?.total, total > danmakuTotal {
                danmakuTotal = total
            }
            guard !Task.isCancelled && active.id == episode.id else { return }
            danmakuEpisode = active.id
            // Auto-continue past initial empty danmaku windows up to 3 extra pages (#829).
            var emptyHops = 0
            while !Task.isCancelled && active.id == episode.id &&
                  bullets.items.isEmpty && bullets.error == nil && bullets.hasNext && emptyHops < 3 {
                emptyHops += 1
                await bullets.load(reset: false, accept: Self.isVisibleDanmaku) {
                    Request(action: "danmaku", cursor: $0, seriesID: selection.series.id, episodeID: active.id)
                }
                if let total = bullets.page?.total, total > danmakuTotal {
                    danmakuTotal = total
                }
            }
        }
    }

    private func loadMoreDanmaku() {
        guard danmakuEpisode == episode.id, !bullets.loading else { return }
        let active = episode
        danmakuTask = Task {
            await bullets.load(reset: false, accept: Self.isVisibleDanmaku) {
                Request(action: "danmaku", cursor: $0, seriesID: selection.series.id, episodeID: active.id)
            }
            if let total = bullets.page?.total, total > danmakuTotal {
                danmakuTotal = total
            }
        }
    }

    private func speedLabel(_ rate: Float) -> String { String(format: "%g×", Double(rate)) }
    private func qualityLabel(_ value: String) -> String { value == "auto" ? "智能" : value }
}

private struct TrailingPlaybackIcon: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 5) {
            configuration.title
            configuration.icon.font(.system(size: 10, weight: .semibold))
        }
    }
}

private struct LandscapeStatus: View {
    @State private var batteryLevel: Float?
    @State private var enabledMonitoring = false

    var body: some View {
        ZStack {
            TimelineView(.everyMinute) { context in
                Text(context.date, style: .time)
                    .accessibilityLabel("当前时间")
                    .accessibilityValue(context.date.formatted(date: .omitted, time: .shortened))
            }
            if let batteryLevel {
                let percentage = batteryLevel.formatted(.percent.precision(.fractionLength(0)))
                HStack(spacing: 4) {
                    Text(percentage)
                    Image(systemName: batteryIcon(batteryLevel))
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("电池电量")
                .accessibilityValue(percentage)
            }
        }
        .frame(maxWidth: .infinity)
        .font(.caption.monospacedDigit().weight(.semibold))
        .onAppear {
            let device = UIDevice.current
            enabledMonitoring = !device.isBatteryMonitoringEnabled
            if enabledMonitoring { device.isBatteryMonitoringEnabled = true }
            readBatteryLevel()
        }
        .onReceive(NotificationCenter.default.publisher(for: UIDevice.batteryLevelDidChangeNotification)) { _ in
            readBatteryLevel()
        }
        .onDisappear {
            if enabledMonitoring { UIDevice.current.isBatteryMonitoringEnabled = false }
        }
    }

    private func readBatteryLevel() {
        let value = UIDevice.current.batteryLevel
        batteryLevel = (0...1).contains(value) ? value : nil
    }

    private func batteryIcon(_ level: Float) -> String {
        switch level {
        case 0..<0.125: "battery.0percent"
        case 0.125..<0.375: "battery.25percent"
        case 0.375..<0.625: "battery.50percent"
        case 0.625..<0.875: "battery.75percent"
        default: "battery.100percent"
        }
    }
}

private struct SpeedPulse: View {
    var size: CGFloat
    var animated: Bool

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 24, paused: !animated)) { timeline in
            let step = animated ? timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 0.86) / 0.86 : 0
            HStack(spacing: 1) {
                triangle(opacity: 0.25 + 0.75 * max(0, 1 - step * 2))
                triangle(opacity: 0.25 + 0.75 * max(0, 1 - abs(step - 0.50) * 2.5))
            }
        }
        .accessibilityHidden(true)
    }

    private func triangle(opacity: Double) -> some View {
        Image(systemName: "play.fill")
            .font(.system(size: size, weight: .regular))
            .foregroundStyle(.white.opacity(opacity))
    }
}

private struct SpeedHoldSurface: UIViewRepresentable {
    let allowsPress: (CGPoint) -> Bool
    let onPress: (UIGestureRecognizer.State, CGPoint) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(surface: self) }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        let coordinator = context.coordinator
        let recognizer = UILongPressGestureRecognizer(target: coordinator, action: #selector(Coordinator.handle(_:)))
        recognizer.minimumPressDuration = 0.35
        recognizer.allowableMovement = 10
        recognizer.cancelsTouchesInView = false
        recognizer.delegate = coordinator
        view.addGestureRecognizer(recognizer)
        return view
    }

    func updateUIView(_ view: UIView, context: Context) {
        context.coordinator.surface = self
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var surface: SpeedHoldSurface

        init(surface: SpeedHoldSurface) {
            self.surface = surface
        }

        func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            surface.allowsPress(touch.location(in: recognizer.view))
        }

        func gestureRecognizer(_ recognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
            true
        }

        @objc func handle(_ recognizer: UILongPressGestureRecognizer) {
            surface.onPress(recognizer.state, recognizer.location(in: recognizer.view))
        }
    }
}

private struct VideoSurface: UIViewRepresentable {
    let player: AVPlayer
    let fillsFrame: Bool
    let onLayer: (AVPlayerLayer) -> Void
    let onDisplay: (AVPlayerItem) -> Void

    func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        view.onDisplay = onDisplay
        view.videoLayer.videoGravity = fillsFrame ? .resizeAspectFill : .resizeAspect
        view.videoLayer.player = player
        view.observeDisplay()
        DispatchQueue.main.async { [weak view] in
            if let view { onLayer(view.videoLayer) }
        }
        return view
    }

    func updateUIView(_ view: PlayerLayerView, context: Context) {
        view.onDisplay = onDisplay
        let gravity: AVLayerVideoGravity = fillsFrame ? .resizeAspectFill : .resizeAspect
        if view.videoLayer.videoGravity != gravity { view.videoLayer.videoGravity = gravity }
    }
}

private final class PlayerLayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var videoLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    var onDisplay: ((AVPlayerItem) -> Void)?
    private var displayObserver: NSKeyValueObservation?

    func observeDisplay() {
        displayObserver = videoLayer.observe(\.isReadyForDisplay, options: [.initial, .new]) { [weak self] layer, _ in
            guard layer.isReadyForDisplay, let item = layer.player?.currentItem else { return }
            DispatchQueue.main.async { self?.onDisplay?(item) }
        }
    }
}

private extension UIScreen {
    static var mainForPlayback: UIScreen? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first(where: { $0.keyWindow != nil })?.screen
    }
}

private struct AppleRoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.tintColor = .black
        view.activeTintColor = UIColor(red: 0.02, green: 0.64, blue: 0.55, alpha: 1)
        view.prioritizesVideoDevices = true
        return view
    }

    func updateUIView(_ view: AVRoutePickerView, context: Context) {}
}

private struct DanmakuOverlay: View {
    let player: AVPlayer
    let items: [Danmaku]
    let playing: Bool
    let lanes: Int
    let fontSize: CGFloat
    let top: CGFloat

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !playing)) { _ in
            let seconds = player.currentTime().seconds
            Canvas { context, size in
                guard seconds.isFinite else { return }
                var lanes: Set<Int> = []
                for index in firstIndex(after: seconds - 6)..<items.count {
                    let item = items[index]
                    let flight = seconds - item.seconds
                    if flight < 0 { break }
                    let laneCount = max(1, self.lanes)
                    let lane = index % laneCount
                    guard lanes.insert(lane).inserted else { continue }
                    let label = context.resolve(Text(item.text).font(.system(size: fontSize, weight: .semibold)).foregroundStyle(.white))
                    let width = label.measure(in: size).width
                    let x = size.width - (size.width + width) * flight / 6
                    let y = top + 10 + CGFloat(lane) * (fontSize + 16)
                    var drawing = context
                    drawing.addFilter(.shadow(color: .black, radius: 2))
                    drawing.draw(label, at: CGPoint(x: x, y: y), anchor: .leading)
                    if lanes.count == laneCount { break }
                }
            }
        }
    }

    private func firstIndex(after seconds: Double) -> Int {
        var low = 0
        var high = items.count
        while low < high {
            let mid = low + (high - low) / 2
            if items[mid].seconds <= seconds {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low
    }
}

private struct LandscapeVerticalCapsuleSlider: View {
    let value: Double
    let iconName: String
    let label: String
    let onBegin: () -> Void
    let onChange: (Double) -> Void
    let onEnd: () -> Void

    @State private var dragging = false
    private let capsuleWidth: CGFloat = 44
    private let capsuleHeight: CGFloat = 196
    private let cornerRadius: CGFloat = 14

    var body: some View {
        let clamped = max(0, min(1, value))
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        ZStack {
            shape
                .fill(.ultraThinMaterial)
                .overlay(shape.fill(.black.opacity(0.42)))

            VStack(spacing: 0) {
                Spacer(minLength: 0)
                Rectangle()
                    .fill(Color(white: 0.94).opacity(0.72))
                    .frame(height: capsuleHeight * clamped)
            }
            .clipShape(shape)

            Image(systemName: iconName)
                .font(.system(size: 19, weight: .semibold))
                .foregroundStyle(.white)
                .shadow(color: .black.opacity(0.45), radius: 3, x: 0, y: 1)
        }
        .frame(width: capsuleWidth, height: capsuleHeight)
        .clipShape(shape)
        .overlay(
            shape.strokeBorder(.white.opacity(0.18), lineWidth: 0.6)
        )
        .shadow(color: .black.opacity(0.35), radius: 10, x: 0, y: 4)
        .contentShape(shape)
        .highPriorityGesture(
            DragGesture(minimumDistance: 0)
                .onChanged { gesture in
                    if !dragging {
                        dragging = true
                        onBegin()
                    }
                    let next = 1.0 - Double(gesture.location.y / capsuleHeight)
                    onChange(max(0, min(1, next)))
                }
                .onEnded { gesture in
                    let next = 1.0 - Double(gesture.location.y / capsuleHeight)
                    onChange(max(0, min(1, next)))
                    dragging = false
                    onEnd()
                }
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(clamped.formatted(.percent.precision(.fractionLength(0))))
        .accessibilityAdjustableAction { direction in
            onBegin()
            let delta = direction == .increment ? 0.08 : -0.08
            onChange(max(0, min(1, clamped + delta)))
            onEnd()
        }
    }
}

@MainActor
private final class SystemVolumeController: NSObject, ObservableObject {
    @Published private(set) var volume: Float = AVAudioSession.sharedInstance().outputVolume

    let volumeView: MPVolumeView
    private var outputObservation: NSKeyValueObservation?

    override init() {
        volumeView = MPVolumeView(frame: CGRect(x: -1000, y: -1000, width: 1, height: 1))
        volumeView.alpha = 0.01
        volumeView.isUserInteractionEnabled = false
        volumeView.clipsToBounds = true
        super.init()
        let session = AVAudioSession.sharedInstance()
        outputObservation = session.observe(\.outputVolume, options: [.initial, .new]) { [weak self] audio, _ in
            let current = audio.outputVolume
            Task { @MainActor [weak self] in
                self?.volume = max(0, min(1, current))
            }
        }
    }

    func refresh() {
        volume = max(0, min(1, AVAudioSession.sharedInstance().outputVolume))
    }

    func setVolume(_ level: Float) {
        let clamped = max(0, min(1, level))
        volume = clamped
        if let slider = volumeSlider(in: volumeView) {
            slider.value = clamped
            slider.sendActions(for: .touchUpInside)
        }
    }

    private func volumeSlider(in root: UIView) -> UISlider? {
        for subview in root.subviews {
            if let slider = subview as? UISlider { return slider }
            if let nested = volumeSlider(in: subview) { return nested }
        }
        return nil
    }
}

private struct HiddenSystemVolumeHost: UIViewRepresentable {
    let controller: SystemVolumeController

    func makeUIView(context: Context) -> UIView {
        let container = UIView(frame: CGRect(x: 0, y: 0, width: 1, height: 1))
        container.isUserInteractionEnabled = false
        container.backgroundColor = .clear
        let volumeView = controller.volumeView
        if volumeView.superview !== container {
            volumeView.removeFromSuperview()
            volumeView.frame = CGRect(x: 0, y: 0, width: 1, height: 1)
            container.addSubview(volumeView)
        }
        return container
    }

    func updateUIView(_ uiView: UIView, context: Context) {}
}

private func clock(_ seconds: Double, showHours: Bool = false) -> String {
    guard seconds.isFinite && seconds >= 0 && seconds < Double(Int.max) else {
        return showHours ? "00:00:00" : "0:00"
    }
    let whole = Int(seconds)
    if showHours || whole >= 3_600 {
        return String(format: "%02ld:%02ld:%02ld", whole / 3_600, (whole / 60) % 60, whole % 60)
    }
    return String(format: "%ld:%02ld", whole / 60, whole % 60)
}
