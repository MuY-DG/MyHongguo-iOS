import SwiftUI

struct BrowseView: View {
    @State private var section = "推荐"
    private let sections = ["推荐", "真人剧", "漫剧", "分类", "上新"].map { Choice($0) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    ScreenHeading(title: "发现")
                    NavigationLink(value: Route.search(query: "")) {
                        Image(systemName: "magnifyingglass")
                            .frame(width: 44, height: 44)
                            .background(.regularMaterial, in: Circle())
                            .accessibilityLabel("搜索")
                    }.buttonStyle(.plain)
                }
                Choices(items: sections, selection: $section)
                switch section {
                case "分类": CategoryFeed()
                case "上新": ReleaseFeed()
                default: DiscoveryFeed(channel: section).id(section)
                }
            }
            .padding(18)
        }
        .modifier(PageSurface())
        .toolbar(.hidden, for: .navigationBar)
    }
}

private struct DiscoveryFeed: View {
    let channel: String
    @StateObject private var feed = Feed<Page<Series>>()

    var body: some View {
        SeriesGrid(series: feed.items)
        FeedFooter(feed: feed) { Task { await load(reset: !feed.hasNext) } }
        Color.clear.frame(height: 0)
            .task { if feed.page == nil { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        await feed.load(reset: reset) { Request(action: "discover", channel: channel, cursor: $0) }
    }
}

private struct CategoryFeed: View {
    @StateObject private var feed = Feed<Page<Series>>()
    @State private var rows: [FilterRow] = []
    @State private var selected: [String: String] = [:]
    @State private var panelError: String?
    @State private var ready = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if let panelError {
                FailureView(message: panelError) { Task { await filters() } }
            } else if !ready {
                ProgressView().frame(maxWidth: .infinity).padding()
            }
            ForEach(rows) { row in
                VStack(alignment: .leading, spacing: 2) {
                    Text(row.name).font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                    ChipRow(items: row.options ?? []) { option in
                        Button { selected[row.id] = option.value } label: {
                            Pill(title: option.name, selected: (selected[row.id] ?? "") == option.value)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            if ready {
                SeriesGrid(series: feed.items)
                FeedFooter(feed: feed) { Task { await load(reset: !feed.hasNext) } }
            }
        }
        .task { if !ready { await filters() } }
        .task(id: ready ? selected : nil) { if ready { await load(reset: true) } }
    }

    private func filters() async {
        panelError = nil
        do {
            rows = try await HongguoAPI.items(Request(action: "filters"))
            for row in rows {
                selected[row.id] = row.options?.first(where: \.selected)?.value
            }
            ready = true
        } catch {
            if !Task.isCancelled { panelError = error.localizedDescription }
        }
    }

    private func load(reset: Bool) async {
        let filters = selected
        await feed.load(reset: reset) {
            Request(action: "category", channel: filters["genre"], cursor: $0, selected: filters)
        }
    }
}

private struct ReleaseFeed: View {
    @StateObject private var feed = Feed<ReleasePage>()
    @State private var days: [ReleaseDay] = []
    @State private var date = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 13) {
            if !days.isEmpty {
                ChipRow(items: days) { day in
                    Button { date = day.id } label: {
                        Pill(title: day.label, selected: date.isEmpty ? day.selected : date == day.id)
                    }.buttonStyle(.plain)
                }
            }
            SeriesGrid(series: feed.items)
            FeedFooter(feed: feed, empty: "当天暂无剧集") { Task { await load(reset: !feed.hasNext) } }
        }
        .task(id: date) { await load(reset: true) }
    }

    private func load(reset: Bool) async {
        let activeDate = date
        await feed.load(reset: reset) { Request(action: "new", cursor: $0, date: activeDate) }
        if !Task.isCancelled, let values = feed.page?.days, !values.isEmpty { days = values }
    }
}

struct RankingsView: View {
    @StateObject private var feed = Feed<RankPage>()
    @State private var contents: [RankContent] = []
    @State private var selection = RankSelection()

    private struct RankSelection: Hashable {
        var content = ""
        var board = ""
    }

    private var current: RankContent? {
        let id = selection.content.isEmpty ? feed.page?.content : selection.content
        return contents.first(where: { $0.id == id }) ?? contents.first(where: \.selected) ?? contents.first
    }

    private var currentBoard: String? {
        if !selection.board.isEmpty { return selection.board }
        return feed.page?.board.nonempty ?? current?.boards?.first(where: \.selected)?.id ?? current?.boards?.first?.id
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 13) {
                ScreenHeading(title: "榜单")
                if !contents.isEmpty {
                    ChipRow(items: contents) { content in
                        Button {
                            if content.id != current?.id { selection = RankSelection(content: content.id) }
                        } label: {
                            Pill(title: content.name, selected: content.id == current?.id)
                        }.buttonStyle(.plain)
                    }
                }
                if let content = current, let boards = content.boards, !boards.isEmpty {
                    ChipRow(items: boards) { board in
                        Button { selection = RankSelection(content: content.id, board: board.id) } label: {
                            Pill(title: board.name, selected: board.id == currentBoard)
                        }.buttonStyle(.plain)
                    }
                }
                ForEach(feed.items) { item in
                    if !item.seriesID.isEmpty {
                        row(item)
                    } else if !item.userID.isEmpty {
                        NavigationLink(value: Route.person(id: item.userID, name: item.actor)) {
                            row(item)
                        }.buttonStyle(.plain)
                    } else {
                        row(item)
                    }
                }
                FeedFooter(feed: feed) { Task { await load(reset: !feed.hasNext) } }
            }
            .padding(18)
        }
        .modifier(PageSurface())
        .toolbar(.hidden, for: .navigationBar)
        .task(id: selection) { await load(reset: true) }
        .refreshable { await load(reset: true) }
    }

    private func load(reset: Bool) async {
        let active = selection
        let content = !reset ? current?.id ?? active.content : active.content
        let board = !reset ? currentBoard ?? active.board : active.board
        await feed.load(reset: reset) { Request(action: "rank", cursor: $0, content: content, board: board) }
        if !Task.isCancelled, let values = feed.page?.contents, !values.isEmpty { contents = values }
    }

    private func row(_ item: RankItem) -> some View {
        HStack(spacing: 10) {
            Text(item.position > 0 ? "\(item.position)" : "·")
                .font(.title2.monospacedDigit().weight(.heavy))
                .foregroundStyle((1...3).contains(item.position) ? HongguoStyle.coral : Color.secondary)
                .frame(minWidth: 28)
            SeriesRow(
                series: item.seriesID.isEmpty
                    ? Series(id: item.userID, title: item.actor.nonempty ?? item.title, coverURL: item.avatarURL)
                    : item.series,
                subtitle: [item.score, item.seriesID.isEmpty ? item.intro : item.actor]
                    .filter { !$0.isEmpty }.joined(separator: " · "),
                opensSeries: !item.seriesID.isEmpty
            )
        }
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
        await feed.load(reset: reset) { Request(action: "search", query: term, filter: activeFilter, cursor: $0) }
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
        await feed.load(reset: reset) { Request(action: "works", cursor: $0, userID: id) }
    }
}

struct LibraryView: View {
    @EnvironmentObject private var library: WatchLibrary
    @State private var mode: String?
    @State private var showingLogin = false
    @State private var showingAccount = false

    private var tabs: [Choice] {
        var names = ["我的追剧", "最近观看"]
        if library.signedIn || !library.reservations.isEmpty {
            names.append("我的预约")
        }
        return names.map { Choice($0) }
    }

    private var current: String {
        if let mode, tabs.contains(where: { $0.id == mode }) { return mode }
        return library.favorites.isEmpty ? "最近观看" : "我的追剧"
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                libraryHeader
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
                Choices(items: tabs, selection: Binding(get: { current }, set: { mode = $0 }))
                if current == "我的预约" {
                    let items = library.reservations
                    if items.isEmpty {
                        EmptyState(title: "还没有预约剧集", icon: "bell")
                    }
                    ForEach(items) { item in
                        SeriesRow(
                            series: item.series,
                            subtitle: [item.releaseSummary, item.series.status].filter { !$0.isEmpty }.joined(separator: " · "),
                            opensSeries: item.playable
                        )
                    }
                } else {
                    let entries = current == "我的追剧" ? library.favorites : library.recent
                    if entries.isEmpty {
                        EmptyState(title: current == "我的追剧" ? "还没有追剧" : "暂无观看记录",
                                   icon: current == "我的追剧" ? "heart" : "clock")
                    }
                    ForEach(entries) { entry in
                        let progress = entry.episodeIndex.map { "看到第 \($0) 集" } ?? entry.series.status
                        let subtitle = entry.inCloud && library.signedIn
                            ? [progress, "云端"].filter { !$0.isEmpty }.joined(separator: " · ")
                            : progress
                        SeriesRow(series: entry.series, subtitle: subtitle)
                            .contextMenu {
                                if current == "我的追剧" {
                                    Button("取消追剧", systemImage: "heart.slash", role: .destructive) { library.toggle(entry.series) }
                                } else {
                                    Button("移除本地记录", systemImage: "trash", role: .destructive) { library.removeHistory(entry.series) }
                                }
                            }
                    }
                }
            }.padding(18)
        }
        .modifier(PageSurface())
        .toolbar(.hidden, for: .navigationBar)
        .refreshable {
            if library.signedIn { await library.refreshCloud() }
        }
        .sheet(isPresented: $showingLogin) {
            HongguoLoginSheet().environmentObject(library)
        }
        .sheet(isPresented: $showingAccount) {
            AccountDetailSheet().environmentObject(library)
        }
    }

    private var libraryHeader: some View {
        VStack(alignment: .leading, spacing: 11) {
            HStack(spacing: 8) {
                Image("Brand").resizable().scaledToFit().frame(width: 29, height: 29)
                    .accessibilityHidden(true)
                Text("MyHongguo").font(.system(.subheadline, design: .rounded, weight: .heavy))
                Spacer()
                accountButton
                NavigationLink(value: Route.settings) {
                    Image(systemName: "gearshape").font(.title3)
                        .frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .accessibilityLabel("设置")
            }
            ScreenHeading(title: "追剧")
            NavigationLink(value: Route.search(query: "")) {
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass").font(.callout.bold())
                    Text("搜索短剧、漫剧、演员").font(.subheadline)
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.bold())
                }
                .foregroundStyle(.secondary)
                .padding(.horizontal, 16)
                .frame(minHeight: 48)
                .background(.regularMaterial, in: Capsule())
                .overlay(Capsule().strokeBorder(Color.primary.opacity(0.075)))
            }
            NavigationLink {
                DiscoveryArchiveView()
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "circle.hexagongrid").foregroundStyle(HongguoStyle.coral)
                    Text("双星引力场").font(.subheadline.weight(.semibold))
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                }
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(Color.primary.opacity(0.055), in: RoundedRectangle(cornerRadius: 12))
            }
        }
        .buttonStyle(.plain)
    }

    private var accountButton: some View {
        Button {
            if library.signedIn {
                showingAccount = true
            } else {
                showingLogin = true
            }
        } label: {
            HStack(spacing: 6) {
                if library.signedIn, let avatar = library.account?.avatarURL, !avatar.isEmpty {
                    PosterImage(url: avatar, ratio: 1, radius: 11).frame(width: 22, height: 22)
                } else {
                    Image(systemName: library.signedIn ? "person.crop.circle.fill" : "person.crop.circle")
                        .font(.subheadline)
                        .foregroundStyle(library.signedIn ? HongguoStyle.coral : .primary)
                }
                Text(library.signedIn ? (library.account?.displayName ?? "红果账号") : "登录")
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
                    .frame(maxWidth: 96, alignment: .leading)
                if library.cloudSyncing {
                    ProgressView().controlSize(.mini)
                }
            }
            .padding(.horizontal, 10)
            .frame(minHeight: 34)
            .background(Color.primary.opacity(0.065), in: Capsule())
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(library.signedIn ? "红果账号：\(library.account?.displayName ?? "已登录")" : "登录红果账号")
    }
}

struct SettingsView: View {
    @EnvironmentObject private var library: WatchLibrary
    @AppStorage("appearance") private var appearance = "system"
    @AppStorage("quality") private var quality = "auto"
    @AppStorage("autoplay") private var autoplay = true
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
                            Text(library.account?.displayName ?? "红果账号").font(.subheadline.weight(.semibold))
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
                    Button("退出红果账号", role: .destructive) { confirmLogout = true }
                } else {
                    Button {
                        showingLogin = true
                    } label: {
                        Label("登录红果账号", systemImage: "person.crop.circle.badge.plus")
                    }
                }
                if let msg = accountMessage ?? library.cloudError {
                    Text(msg).font(.footnote).foregroundStyle(.secondary)
                }
            } header: {
                Text("红果账号")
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
            Section("播放") {
                Picker("默认画质", selection: $quality) {
                    Text("智能").tag("auto")
                    Text("1080p").tag("1080p")
                    Text("720p").tag("720p")
                    Text("480p").tag("480p")
                }
                Toggle("自动连播", isOn: $autoplay)
                Toggle("显示弹幕", isOn: $danmaku)
            }
            Section("红果短剧") {
                Button("重置匿名设备", role: .destructive) { resetting = true }
                if let resetResult { Text(resetResult).font(.footnote).foregroundStyle(.secondary) }
            }
        }
        .navigationTitle("设置")
        .sheet(isPresented: $showingLogin) {
            HongguoLoginSheet().environmentObject(library)
        }
        .confirmationDialog("退出红果账号", isPresented: $confirmLogout, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) {
                Task {
                    if let err = await library.logout() {
                        accountMessage = "退出失败：\(err)"
                    } else {
                        accountMessage = "已退出红果账号"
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
