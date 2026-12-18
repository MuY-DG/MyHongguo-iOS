import SwiftUI

struct DetailView: View {
    let seed: Series
    let openPlayer: (PlayerSelection) -> Void

    @EnvironmentObject private var library: WatchLibrary
    @State private var detail: Series?
    @State private var episodes: [Episode] = []
    @State private var seasons: [Season] = []
    @State private var recommended: [Series] = []
    @State private var problem: String?
    @State private var loading = true
    @State private var reviews = false
    @State private var reserveMessage: String?

    private var series: Series { detail ?? seed }
    private var saved: WatchLibrary.Entry? { library.entry(for: series) }
    private var resume: Episode? { episodes.first { $0.id == saved?.episodeID } }
    private var isUpcoming: Bool {
        series.releaseStatus == 1 && episodes.isEmpty && !library.hasWatched(series.id)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                overview
                if let problem {
                    FailureView(message: problem) { Task { await loadMain() } }
                }
                if loading { ProgressView().frame(maxWidth: .infinity) }
                if seasons.count > 1 { seasonLinks }
                if !episodes.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        SectionHeading(title: "选集")
                        EpisodeGrid(episodes: episodes, current: resume?.id, select: play)
                    }
                }
                Button {
                    reviews = true
                } label: {
                    Label("剧评", systemImage: "text.bubble")
                        .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
                }
                .buttonStyle(.bordered)
                if !recommended.isEmpty {
                    SectionHeading(title: "相关推荐")
                    SeriesGrid(series: recommended)
                }
            }
            .padding(18)
        }
        .modifier(PageSurface())
        .navigationTitle("剧集详情")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if detail == nil || (episodes.isEmpty && !isUpcoming) { await loadMain() }
        }
        .task {
            if seasons.isEmpty {
                let fetched: [Season] = (try? await HongguoAPI.items(Request(action: "seasons", seriesID: seed.id))) ?? []
                seasons = fetched
                library.rememberSeasons(fetched)
            }
        }
        .task {
            if recommended.isEmpty {
                recommended = (try? await HongguoAPI.items(Request(action: "related", seriesID: seed.id))) ?? []
            }
        }
        .sheet(isPresented: $reviews) { CommentsSheet(seriesID: series.id, title: "剧评") }
    }

    private var overview: some View {
        VStack(alignment: .leading, spacing: 14) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .top, spacing: 16) {
                    SeriesPlaybackCover(series: series).frame(width: 103)
                    summary.frame(minWidth: 165)
                }
                VStack(alignment: .leading, spacing: 14) {
                    SeriesPlaybackCover(series: series).frame(width: 120)
                    summary
                }
            }
            if let actors = series.actors, !actors.isEmpty {
                ChipRow(items: actors.map { Choice($0) }) { actor in
                    NavigationLink(value: Route.search(query: actor.title)) {
                        Label(actor.title, systemImage: "person")
                            .font(.caption.weight(.semibold)).padding(.horizontal, 10)
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
            }
            if !series.abstract.isEmpty {
                Text(series.abstract)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            HStack(spacing: 10) {
                if isUpcoming && library.signedIn {
                    let reserved = library.isReserved(series.id)
                    let busy = library.reservingIDs.contains(series.id)
                    Button {
                        Task {
                            reserveMessage = nil
                            do {
                                try await library.reserve(series)
                                reserveMessage = "已提交云端预约"
                            } catch {
                                reserveMessage = error.localizedDescription
                            }
                        }
                    } label: {
                        Label(reserved ? "已预约" : (busy ? "预约中…" : "预约上线"),
                              systemImage: reserved ? "bell.fill" : "bell")
                            .font(.subheadline.bold())
                            .frame(maxWidth: .infinity, minHeight: 34)
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(reserved || busy)
                } else {
                    Button {
                        if let episode = resume ?? episodes.first { play(episode) }
                    } label: {
                        Label(playTitle, systemImage: "play.fill")
                            .font(.subheadline.bold())
                            .frame(maxWidth: .infinity, minHeight: 34)
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(episodes.isEmpty)
                }
                Button {
                    library.toggle(series)
                } label: {
                    let favBase = saved?.favorite == true ? "已追剧" : "追剧"
                    let favTitle = series.formattedFollowCount.map { "\(favBase) \($0)" } ?? favBase
                    Label(favTitle,
                          systemImage: saved?.favorite == true ? "heart.fill" : "heart")
                        .font(.subheadline.bold())
                        .frame(minHeight: 34)
                }
                .buttonStyle(.bordered)
            }
            if let reserveMessage {
                Text(reserveMessage).font(.caption).foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .background(Color.primary.opacity(0.055), in: RoundedRectangle(cornerRadius: 22))
    }

    private var summary: some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(series.title).font(.title2.weight(.heavy)).accessibilityAddTraits(.isHeader)
            if !series.score.isEmpty {
                Text(series.score).font(.caption.bold()).foregroundStyle(HongguoStyle.coral)
            }
            let labels = Array(Set([series.category] + (series.tags ?? [])).subtracting([""])).sorted()
            if !series.status.isEmpty || !labels.isEmpty {
                Text(([series.status] + labels).filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var seasonLinks: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeading(title: "系列")
            ChipRow(items: seasons) { season in
                let title = season.label.nonempty ?? season.title
                if season.current || season.id == series.id {
                    Pill(title: title, selected: true)
                } else {
                    NavigationLink(value: Route.series(season.series)) { Pill(title: title) }
                        .buttonStyle(.plain)
                }
            }
        }
    }

    private var playTitle: String {
        if isUpcoming { return "暂未上线" }
        if let resume { return "续播第 \(resume.index) 集" }
        return "开始播放"
    }

    private func play(_ episode: Episode) {
        openPlayer(PlayerSelection(series: series, episodes: episodes, initial: episode))
    }

    private func loadMain() async {
        problem = nil
        loading = true
        defer { loading = false }
        async let metadata: Series = HongguoAPI.call(Request(action: "series", seriesID: seed.id))
        async let collection: [Episode] = HongguoAPI.items(Request(action: "episodes", seriesID: seed.id))
        do { detail = try await metadata } catch {
            if !Task.isCancelled { problem = error.localizedDescription }
        }
        if isUpcoming { return }
        do {
            episodes = try await collection
            if episodes.isEmpty {
                problem = library.hasWatched(series.id) ? "MuYbaby 暂未获取到这部剧的剧集列表" : "暂无可播放的剧集"
            }
        } catch {
            if !Task.isCancelled { problem = error.localizedDescription }
        }
    }
}

/// Full-screen information sheet entered from a playing series.
struct PlaybackSeriesDetail: View {
    let selection: PlayerSelection
    let current: Episode
    let onSelect: (Episode) -> Void
    var onOpenSeries: ((Series) -> Void)? = nil
    var onPlaySeason: ((PlayerSelection) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var library: WatchLibrary
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var metadata: Series?
    @State private var seasons: [Season] = []
    @State private var browsingSeason: Season?
    @State private var seasonEpisodes: SeasonEpisodes = .loading
    @State private var seasonRequest = UUID()
    @State private var related: [Series] = []
    @State private var relatedLoaded = false
    @State private var expanded = false
    @State private var showEpisodeGrid = false
    @State private var pendingEpisodeFromGrid: Episode?
    @State private var showReviews = false
    @State private var tab: Section = .basic

    private enum SeasonEpisodes {
        case loading, loaded([Episode]), failed(String)
    }

    private enum Section: String, CaseIterable {
        case basic = "基本信息", episodes = "选集", related = "猜你喜欢"
    }

    private struct Palette {
        let top: Color
        let middle: Color
        let surface: Color
        let accent: Color

        init(_ top: UInt32, _ middle: UInt32, _ surface: UInt32, _ accent: UInt32) {
            self.top = Self.color(top)
            self.middle = Self.color(middle)
            self.surface = Self.color(surface)
            self.accent = Self.color(accent)
        }

        static func color(_ rgb: UInt32) -> Color {
            Color(red: Double((rgb >> 16) & 255) / 255,
                  green: Double((rgb >> 8) & 255) / 255,
                  blue: Double(rgb & 255) / 255)
        }

        static let choices = [
            Self(0x31465D, 0x20374E, 0x152B41, 0x316095), // dusk blue
            Self(0x413450, 0x302944, 0x211E37, 0x6F4D88), // iris
            Self(0x2B4846, 0x1D3838, 0x132A2E, 0x2C665B), // pine
            Self(0x4B3445, 0x3B2838, 0x2B1C31, 0x854766), // plum
            Self(0x483C35, 0x3A2D2B, 0x2B2127, 0x885635), // warm ember
            Self(0x394251, 0x28354A, 0x192439, 0x4A5E8D)  // slate indigo
        ]

        static func forSeries(id: String, title: String) -> Self {
            // String.hashValue has a per-process seed. A stable hash keeps the same
            // series and palette together, including before remote metadata arrives.
            let key = id.isEmpty ? title : id
            let hash = key.utf8.reduce(UInt64(14_695_981_039_346_656_037)) {
                ($0 ^ UInt64($1)) &* 1_099_511_628_211
            }
            return choices[Int(hash % UInt64(choices.count))]
        }
    }

    private var palette: Palette {
        Palette.forSeries(id: selection.series.id, title: selection.series.title)
    }
    private var surface: Color { palette.surface }
    private var accent: Color { palette.accent }
    private let secondary = Palette.color(0xCFD8E2)
    private let subdued = Palette.color(0xB8C5D2)
    private var series: Series { metadata ?? selection.series }
    private var favorite: Bool { library.entry(for: series)?.favorite == true }
    private var browsedSeries: Series { browsingSeason?.series ?? series }
    private var visibleEpisodes: [Episode] {
        guard browsingSeason != nil else { return selection.episodes }
        if case let .loaded(list) = seasonEpisodes { return list }
        return []
    }
    private var playingEpisodeID: String? { browsingSeason == nil ? current.id : nil }
    private var canPlayVisibleEpisodes: Bool { browsingSeason == nil || onPlaySeason != nil }
    private var footerActionAvailable: Bool { browsingSeason == nil || !visibleEpisodes.isEmpty }

    var body: some View {
        ZStack {
            backdrop
                .ignoresSafeArea()
                .accessibilityHidden(true)
            VStack(spacing: 0) {
                chrome
                ScrollViewReader { reader in
                    ScrollView {
                        VStack(alignment: .leading, spacing: 0) {
                            hero
                                .padding(.horizontal, 17)
                                .padding(.top, 15)
                                .padding(.bottom, 24)
                            Rectangle().fill(.white.opacity(0.055))
                                .frame(height: 1)
                                .padding(.horizontal, 17)
                            tabs(reader)
                                .padding(.horizontal, 17)
                                .padding(.top, 13)
                            synopsis
                                .padding(.horizontal, 17)
                                .padding(.top, 8)
                                .id(Section.basic)
                            episodeSection
                                .padding(.top, 26)
                                .id(Section.episodes)
                            relatedSection
                                .padding(.top, 32)
                                .id(Section.related)
                        }
                        .padding(.bottom, 82)
                    }
                    .scrollIndicators(.hidden)
                }
            }
        }
        .overlay(alignment: .bottom) { bottomActions }
        .simultaneousGesture(
            DragGesture(minimumDistance: 14, coordinateSpace: .local)
                .onEnded { drag in
                    if Self.shouldDismissFromEdge(startX: drag.startLocation.x, moved: drag.translation,
                                                  predicted: drag.predictedEndTranslation) {
                        dismiss()
                    }
                }
        )
        .accessibilityAction(.escape) { dismiss() }
        .toolbar(.hidden, for: .navigationBar)
        .statusBarHidden(false)
        .preferredColorScheme(.dark)
        .task(id: selection.series.id) {
            let value: Series? = try? await HongguoAPI.call(Request(action: "series", seriesID: selection.series.id))
            if !Task.isCancelled { metadata = value }
        }
        .task(id: selection.series.id) {
            let values: [Season] = (try? await HongguoAPI.items(Request(action: "seasons", seriesID: selection.series.id))) ?? []
            if !Task.isCancelled { seasons = values }
        }
        .task(id: seasonRequest) {
            guard let browsingSeason else { return }
            await loadEpisodes(for: browsingSeason, request: seasonRequest)
        }
        .task(id: selection.series.id) {
            let values: [Series] = (try? await HongguoAPI.items(Request(action: "related", seriesID: selection.series.id))) ?? []
            if !Task.isCancelled {
                var seen = Set([selection.series.id])
                related = values.filter { seen.insert($0.id).inserted }
                relatedLoaded = true
            }
        }
        .sheet(isPresented: $showEpisodeGrid, onDismiss: {
            guard let episode = pendingEpisodeFromGrid else { return }
            pendingEpisodeFromGrid = nil
            playVisibleEpisode(episode)
        }) {
            NavigationStack {
                ScrollView {
                    EpisodeGrid(episodes: visibleEpisodes, current: playingEpisodeID) { episode in
                        pendingEpisodeFromGrid = episode
                        showEpisodeGrid = false
                    }
                    .disabled(!canPlayVisibleEpisodes)
                    .padding(16)
                }
                .navigationTitle("选集")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("完成") { showEpisodeGrid = false }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showReviews) { CommentsSheet(seriesID: series.id, title: "剧评") }
    }

    private static func shouldDismissFromEdge(startX: CGFloat, moved: CGSize, predicted: CGSize) -> Bool {
        let horizontal = moved.width
        let projected = predicted.width
        guard (0...28).contains(startX), horizontal >= 30, horizontal > abs(moved.height) * 1.35 else {
            return false
        }
        return horizontal >= 76 || (horizontal >= 35 && projected >= 108)
    }

    private var backdrop: some View {
        let colors = palette
        return LinearGradient(stops: [
            .init(color: colors.top, location: 0),
            .init(color: colors.middle, location: 0.31),
            .init(color: colors.surface, location: 0.75)
        ], startPoint: .topLeading, endPoint: .bottomTrailing)
    }

    private var chrome: some View {
        HStack(spacing: 0) {
            Button { dismiss() } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 19, weight: .medium))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("返回播放")
            Spacer()
            ShareLink(item: series.title) {
                Image(systemName: "square.and.arrow.up")
                    .font(.system(size: 18, weight: .medium))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("分享剧名")
            Menu {
                Button { library.toggle(series) } label: {
                    Label(favorite ? "取消收藏" : "收藏", systemImage: favorite ? "star.slash" : "star")
                }
                Button { showReviews = true } label: { Label("剧评", systemImage: "text.bubble") }
            } label: {
                Image(systemName: "ellipsis")
                    .rotationEffect(.degrees(90))
                    .font(.system(size: 18, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("更多操作")
        }
        .buttonStyle(.plain)
        .foregroundStyle(.white)
        .padding(.horizontal, 6)
        .padding(.bottom, 3)
    }

    private var hero: some View {
        HStack(alignment: .top, spacing: 17) {
            PosterImage(url: series.coverURL, ratio: 0.70, radius: 12)
                .frame(width: 103)
            VStack(alignment: .leading, spacing: 11) {
                Text(series.title)
                    .font(.system(size: 21, weight: .semibold))
                    .foregroundStyle(.white)
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityIdentifier("playbackDetailsTitle")
                    .lineLimit(3)
                    .fixedSize(horizontal: false, vertical: true)
                Text(series.status.nonempty ?? (selection.episodes.isEmpty ? "" : "全\(selection.episodes.count)集"))
                    .font(.system(size: 14))
                    .foregroundStyle(subdued)
                ScrollView(.horizontal) {
                    HStack(spacing: 6) {
                        if !series.score.isEmpty {
                            heroBadge(series.score, leadingIcon: "star.hexagon.fill")
                        }
                        if let followText = series.formattedFollowCount {
                            heroBadge("\(followText)追剧", leadingIcon: "heart.fill")
                        }
                        ForEach(heroTags, id: \.self) { tag in heroBadge(tag) }
                    }
                }
                .scrollIndicators(.hidden)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 2)
        }
    }

    private var heroTags: [String] {
        var seen = Set<String>()
        return Array(([series.category] + (series.tags ?? []))
            .filter { !$0.isEmpty && seen.insert($0).inserted }.prefix(4))
    }

    private func heroBadge(_ label: String, leadingIcon: String? = nil) -> some View {
        HStack(spacing: 4) {
            if let leadingIcon { Image(systemName: leadingIcon).font(.system(size: 11)) }
            Text(label).lineLimit(1)
        }
        .font(.system(size: 12, weight: .medium))
        .foregroundStyle(secondary)
        .padding(.horizontal, 7)
        .padding(.vertical, 5)
        .background(.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 4))
    }

    private func tabs(_ reader: ScrollViewProxy) -> some View {
        HStack(spacing: 24) {
            ForEach(Section.allCases, id: \.self) { section in
                Button {
                    tab = section
                    if section != .basic { scroll(to: section, reader: reader) }
                    else { scroll(to: section, reader: reader, anchor: UnitPoint(x: 0.5, y: 0.12)) }
                } label: {
                    Text(section.rawValue)
                        .font(.system(size: 16, weight: tab == section ? .semibold : .medium))
                        .foregroundStyle(tab == section ? .white : subdued)
                        .frame(minHeight: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(tab == section ? .isSelected : [])
            }
            Spacer(minLength: 0)
        }
    }

    private func scroll(to section: Section, reader: ScrollViewProxy, anchor: UnitPoint = .top) {
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.22)) { reader.scrollTo(section, anchor: anchor) }
    }

    private var synopsis: some View {
        ZStack(alignment: .bottomTrailing) {
            Text(series.abstract.nonempty ?? "暂无简介")
                .font(.system(size: 14))
                .foregroundStyle(secondary)
                .lineSpacing(4)
                .lineLimit(expanded ? nil : 2)
                .padding(.trailing, series.abstract.isEmpty || expanded ? 0 : 40)
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
            if !series.abstract.isEmpty {
                Button(expanded ? "收起" : "展开") {
                    withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) { expanded.toggle() }
                }
                .font(.system(size: 14))
                .foregroundStyle(Palette.color(0xADC7E2))
                .padding(.leading, 4)
                .padding(.top, 8)
                .background(expanded ? surface : .clear)
                .buttonStyle(.plain)
                .accessibilityValue(expanded ? "已展开" : "已折叠")
            }
        }
    }

    private var episodeSection: some View {
        VStack(alignment: .leading, spacing: 13) {
            HStack {
                Text("选集").font(.system(size: 16, weight: .semibold))
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                Button { showEpisodeGrid = true } label: {
                    HStack(spacing: 4) {
                        Text(episodesDescription)
                        Image(systemName: "chevron.right").font(.system(size: 9, weight: .semibold))
                    }
                    .font(.system(size: 12))
                    .foregroundStyle(subdued)
                    .frame(minHeight: 22)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(visibleEpisodes.isEmpty)
                .accessibilityLabel("查看全部选集，\(episodesDescription)")
            }
            .padding(.horizontal, 17)
            if !seasons.isEmpty { seasonBar }
            if browsingSeason != nil {
                switch seasonEpisodes {
                case .loading:
                    seasonFeedback("正在加载本季选集", loading: true, retry: false)
                case .failed(let message):
                    seasonFeedback(message, loading: false, retry: true)
                case .loaded(let episodes):
                    if episodes.isEmpty {
                        seasonFeedback("本季暂无可播放剧集", loading: false, retry: true)
                    } else {
                        episodeBar.id(browsedSeries.id)
                    }
                }
            } else if !visibleEpisodes.isEmpty {
                episodeBar.id(browsedSeries.id)
            }
        }
    }

    private var episodesDescription: String {
        let count = max(browsedSeries.episodeCount, visibleEpisodes.count)
        let completed = browsedSeries.releaseStatus == 4 || browsedSeries.status.contains("已完结")
        let caption = count > 0 ? "共\(count)集" : browsedSeries.status
        return [completed ? "已完结" : "", caption].filter { !$0.isEmpty }.joined(separator: " ")
    }

    private var seasonBar: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 9) {
                ForEach(seasons) { season in
                    let isSelected = browsingSeason.map { $0.id == season.id } ?? isOriginalSeason(season)
                    let title = season.label.nonempty ?? season.title
                    Button {
                        browseSeason(season)
                    } label: {
                        Text(title)
                            .font(.system(size: 14, weight: isSelected ? .semibold : .regular))
                            .foregroundStyle(isSelected ? .white : subdued)
                            .padding(.horizontal, 9)
                            .frame(minHeight: 30)
                            .background(isSelected ? accent : .clear, in: RoundedRectangle(cornerRadius: 8))
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .padding(.horizontal, 17)
        }
        .scrollIndicators(.hidden)
    }

    private func isOriginalSeason(_ season: Season) -> Bool {
        season.id == selection.series.id ||
            (season.current && !seasons.contains { $0.id == selection.series.id })
    }

    private func browseSeason(_ season: Season) {
        if isOriginalSeason(season) {
            cancelSeasonBrowse()
        } else if season.id != browsingSeason?.id {
            seasonEpisodes = .loading
            browsingSeason = season
            seasonRequest = UUID()
        }
    }

    private func cancelSeasonBrowse() {
        guard browsingSeason != nil else { return }
        browsingSeason = nil
        seasonEpisodes = .loading
        seasonRequest = UUID()
    }

    private func retrySeasonBrowse() {
        guard browsingSeason != nil else { return }
        seasonEpisodes = .loading
        seasonRequest = UUID()
    }

    private func loadEpisodes(for season: Season, request: UUID) async {
        do {
            let episodes: [Episode] = try await HongguoAPI.items(Request(action: "episodes", seriesID: season.id))
            guard !Task.isCancelled, seasonRequest == request, browsingSeason?.id == season.id else { return }
            seasonEpisodes = .loaded(episodes)
        } catch {
            guard !Task.isCancelled, seasonRequest == request, browsingSeason?.id == season.id else { return }
            seasonEpisodes = .failed("本季选集加载失败")
        }
    }

    private func seasonFeedback(_ message: String, loading: Bool, retry: Bool) -> some View {
        HStack(spacing: 8) {
            if loading {
                ProgressView().accessibilityHidden(true)
            }
            Text(message)
                .font(.subheadline)
                .foregroundStyle(secondary)
            Spacer(minLength: 0)
            if retry {
                Button("重试", action: retrySeasonBrowse)
                    .foregroundStyle(.white)
                    .frame(minWidth: 44, minHeight: 44)
            }
            Button("取消", action: cancelSeasonBrowse)
                .foregroundStyle(subdued)
                .frame(minWidth: 44, minHeight: 44)
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 17)
        .frame(minHeight: 54)
    }

    private func playVisibleEpisode(_ episode: Episode) {
        if let browsingSeason {
            let list = visibleEpisodes
            guard let confirmed = list.first(where: { $0.id == episode.id }) else { return }
            onPlaySeason?(PlayerSelection(series: browsingSeason.series, episodes: list, initial: confirmed))
        } else {
            onSelect(episode)
        }
    }

    private var episodeBar: some View {
        ScrollViewReader { reader in
            ScrollView(.horizontal) {
                LazyHStack(spacing: 8) {
                    ForEach(visibleEpisodes) { episode in
                        let isCurrent = playingEpisodeID == episode.id
                        Button { playVisibleEpisode(episode) } label: {
                            Text(episode.index > 0 ? String(episode.index) : episode.title)
                                .font(.system(size: 14, weight: .semibold))
                                .lineLimit(1)
                                .frame(width: 54, height: 54)
                                .background(isCurrent ? accent : .white.opacity(0.085), in: RoundedRectangle(cornerRadius: 8))
                                .overlay(alignment: .topTrailing) {
                                    if isCurrent {
                                        Image(systemName: "waveform")
                                            .font(.system(size: 10, weight: .bold))
                                            .padding(6)
                                            .accessibilityHidden(true)
                                    }
                                }
                        }
                        .buttonStyle(.plain)
                        .disabled(!canPlayVisibleEpisodes)
                        .accessibilityLabel(episode.label)
                        .accessibilityAddTraits(isCurrent ? .isSelected : [])
                        .id(episode.id)
                    }
                }
                .padding(.horizontal, 17)
            }
            .scrollIndicators(.hidden)
            .onAppear {
                if let playingEpisodeID,
                   let index = visibleEpisodes.firstIndex(where: { $0.id == playingEpisodeID }), index >= 5 {
                    reader.scrollTo(playingEpisodeID, anchor: .center)
                }
            }
        }
    }

    private var relatedSection: some View {
        VStack(alignment: .leading, spacing: 15) {
            Text("猜你喜欢")
                .font(.system(size: 16, weight: .semibold))
                .accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 4)
            if related.isEmpty {
                if relatedLoaded {
                    Text("暂无相关剧集")
                        .font(.system(size: 14))
                        .foregroundStyle(subdued)
                        .padding(.horizontal, 4)
                } else {
                    ProgressView()
                        .frame(maxWidth: .infinity, minHeight: 57)
                        .accessibilityLabel("正在加载推荐")
                }
            } else {
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 15) {
                    ForEach(related) { suggestion in
                        Button { onOpenSeries?(suggestion) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                PosterImage(url: suggestion.coverURL, ratio: 0.84, radius: 8)
                                Text(suggestion.title)
                                    .font(.system(size: 13, weight: .medium))
                                    .lineLimit(2)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(onOpenSeries == nil)
                    }
                }
            }
        }
        .padding(.horizontal, 13)
    }

    private var bottomActions: some View {
        HStack(spacing: 16) {
            Button { library.toggle(series) } label: {
                Label(favorite ? "已收藏" : "收藏", systemImage: favorite ? "star.fill" : "star")
                    .font(.system(size: 15, weight: .semibold))
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .foregroundStyle(surface)
                    .background(.white, in: RoundedRectangle(cornerRadius: 13))
            }
            .accessibilityHint(favorite ? "轻点取消收藏" : "将此剧加入收藏")
            Button {
                if browsingSeason == nil {
                    onSelect(current)
                } else if !visibleEpisodes.isEmpty {
                    showEpisodeGrid = true
                }
            } label: {
                Label(browsingSeason == nil ? "继续播放" : "选择剧集",
                      systemImage: browsingSeason == nil ? "play.fill" : "list.bullet")
                    .font(.system(size: 15, weight: .semibold))
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .foregroundStyle(.white)
                    .background(accent, in: RoundedRectangle(cornerRadius: 13))
                    .opacity(footerActionAvailable ? 1 : 0.5)
            }
            .disabled(!footerActionAvailable)
            .accessibilityIdentifier("playbackDetailsFooterAction")
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 17)
        .padding(.top, 17)
        .padding(.bottom, 8)
        .background(alignment: .bottom) {
            LinearGradient(stops: [
                .init(color: .clear, location: 0),
                .init(color: surface.opacity(0.85), location: 0.54),
                .init(color: surface, location: 1)
            ], startPoint: .top, endPoint: .bottom)
            .ignoresSafeArea(edges: .bottom)
            .allowsHitTesting(false)
        }
    }
}

struct EpisodeGrid: View {
    let episodes: [Episode]
    let current: String?
    let select: (Episode) -> Void
    @State private var group = 0

    private let groupSize = 30

    var body: some View {
        let batch = min(group, max(0, (episodes.count - 1) / groupSize))
        let start = batch * groupSize
        VStack(alignment: .leading, spacing: 11) {
            if episodes.count > groupSize {
                ChipRow(items: groups) { item in
                    Button { group = Int(item.id) ?? 0 } label: {
                        Pill(title: item.title, selected: item.id == String(batch))
                    }
                    .buttonStyle(.plain)
                }
            }
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 65), spacing: 8)], spacing: 8) {
                ForEach(episodes.dropFirst(start).prefix(groupSize)) { episode in
                    Button {
                        select(episode)
                    } label: {
                        Text(episode.label)
                            .font(.subheadline.weight(.semibold))
                            .lineLimit(2)
                            .frame(maxWidth: .infinity, minHeight: 47)
                            .foregroundStyle(current == episode.id ? .white : Color.primary)
                            .background(current == episode.id ? HongguoStyle.coral : Color.primary.opacity(0.075),
                                        in: RoundedRectangle(cornerRadius: 10))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(current == episode.id ? .isSelected : [])
                }
            }
        }
        .onChange(of: current, initial: true) {
            if let index = episodes.firstIndex(where: { $0.id == current }) { group = index / groupSize }
        }
    }

    private var groups: [Choice] {
        stride(from: 0, to: episodes.count, by: groupSize).map { start in
            let first = episodes[start].index
            let last = episodes[min(start + groupSize, episodes.count) - 1].index
            return Choice("\(first)–\(last)", id: String(start / groupSize))
        }
    }
}

struct CommentsSheet: View {
    let seriesID: String
    var episodeID: String? = nil
    let title: String
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            CommentFeed(seriesID: seriesID, episodeID: episodeID)
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } }
                }
        }
        .presentationDetents([.medium, .large])
    }
}

private struct CommentPage: CursorPage {
    let items: [Comment]?
    let cursor: String
    let hasMore: Bool
    let score: String
    let scoreCount: Int
    let total: Int

    enum CodingKeys: String, CodingKey {
        case items = "Items", cursor = "Cursor", hasMore = "HasMore", score = "Score"
        case scoreCount = "ScoreCount", total = "Total"
    }
}

private struct CommentFeed: View {
    let seriesID: String
    let episodeID: String?
    var commentID: String? = nil

    @StateObject private var feed = Feed<CommentPage>()
    @State private var summary: CommentPage?

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let summary, !summary.score.isEmpty || summary.total > 0 {
                    HStack {
                        if !summary.score.isEmpty {
                            Label(summary.score, systemImage: "star.fill").foregroundStyle(HongguoStyle.coral)
                        }
                        if summary.scoreCount > 0 {
                            Text("\(summary.scoreCount) 人评分").foregroundStyle(.secondary)
                        }
                        Spacer()
                        if summary.total > 0 {
                            Text("\(summary.total) 条").foregroundStyle(.secondary)
                        }
                    }
                    .font(.subheadline.bold())
                }
                ForEach(feed.items) { comment in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(comment.author.nonempty ?? "匿名观众").font(.subheadline.bold())
                            if !comment.score.isEmpty {
                                Text("\(comment.score) 分").font(.caption.bold()).foregroundStyle(HongguoStyle.coral)
                            }
                        }
                        if !comment.replyTo.isEmpty {
                            Text("回复 \(comment.replyTo)").font(.caption).foregroundStyle(.secondary)
                        }
                        Text(comment.text).font(.subheadline).textSelection(.enabled)
                        if comment.replyCount > 0 && commentID == nil {
                            NavigationLink {
                                CommentFeed(seriesID: seriesID, episodeID: episodeID, commentID: comment.id)
                                    .navigationTitle("回复")
                            } label: {
                                Label("\(comment.replyCount) 条回复", systemImage: "bubble.left")
                                    .font(.caption.bold()).frame(minHeight: 36)
                            }
                        }
                    }
                    .padding(13)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 15))
                }
                FeedFooter(feed: feed, empty: commentID == nil ? "暂无评论" : "暂无回复") {
                    Task { await load(reset: !feed.hasNext) }
                }
            }
            .padding(16)
        }
        .modifier(PageSurface())
        .task { if feed.page == nil { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        let action = commentID != nil ? "replies" : (episodeID == nil ? "reviews" : "comments")
        await feed.load(reset: reset) {
            Request(action: action, cursor: $0, seriesID: seriesID, episodeID: episodeID, commentID: commentID)
        }
        if reset { summary = feed.page }
    }
}
