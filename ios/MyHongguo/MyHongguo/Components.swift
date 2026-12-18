import CryptoKit
import ImageIO
import SwiftUI

enum HongguoStyle {
    static let coral = Color(red: 0.81, green: 0.18, blue: 0.12)
    static let warm = Color(red: 1, green: 0.30, blue: 0.24)
    static let violet = Color(red: 0.73, green: 0.66, blue: 1)
}

struct PageSurface: ViewModifier {
    @Environment(\.colorScheme) private var scheme

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background((scheme == .dark ? Color.black : Color(red: 0.98, green: 0.97, blue: 0.96))
                .ignoresSafeArea())
    }
}

struct ScreenHeading: View {
    let title: String
    var detail: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.system(.largeTitle, design: .default, weight: .black))
            if let detail { Text(detail).font(.subheadline).foregroundStyle(.secondary) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityAddTraits(.isHeader)
    }
}

struct SectionHeading: View {
    let title: String

    var body: some View {
        Text(title)
            .font(.title3.bold())
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityAddTraits(.isHeader)
    }
}

struct Pill: View {
    let title: String
    var selected = false
    var tint: Color = HongguoStyle.coral

    var body: some View {
        Text(title)
            .font(.subheadline.weight(.semibold))
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .frame(minHeight: 44)
            .foregroundStyle(selected ? tint : Color.primary)
            .background(selected ? tint.opacity(0.14) : Color.primary.opacity(0.055), in: Capsule())
            .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct ChipRow<Items: RandomAccessCollection, Content: View>: View where Items.Element: Identifiable {
    let items: Items
    @ViewBuilder let content: (Items.Element) -> Content

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) { ForEach(items, content: content) }
        }
    }
}

struct Choice: Identifiable {
    let id: String
    let title: String

    init(_ title: String, id: String? = nil) {
        self.id = id ?? title
        self.title = title
    }
}

struct Choices: View {
    let items: [Choice]
    @Binding var selection: String

    var body: some View {
        ChipRow(items: items) { item in
            Button { selection = item.id } label: {
                Pill(title: item.title, selected: selection == item.id)
            }
            .buttonStyle(.plain)
        }
    }
}

struct FailureView: View {
    let message: String
    let retry: () -> Void

    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "exclamationmark.circle").font(.title2).foregroundStyle(.secondary)
            Text(message).font(.subheadline).multilineTextAlignment(.center)
            Button("重试", action: retry).buttonStyle(.bordered)
        }
        .frame(maxWidth: .infinity)
        .padding(20)
    }
}

struct EmptyState: View {
    let title: String
    var icon = "rectangle.on.rectangle.slash"

    var body: some View {
        ContentUnavailableView(title, systemImage: icon)
            .frame(maxWidth: .infinity)
    }
}

enum PosterLoader {
    static let cache: NSCache<NSString, CGImage> = {
        let cache = NSCache<NSString, CGImage>()
        cache.totalCostLimit = 64 * 1024 * 1024
        return cache
    }()

    private actor FlightCoordinator {
        private var tasks: [String: Task<CGImage?, Error>] = [:]

        func run(_ key: String, operation: @escaping @Sendable () async throws -> CGImage?) async throws -> CGImage? {
            if let existing = tasks[key] {
                return try await existing.value
            }
            let task = Task<CGImage?, Error> {
                try await operation()
            }
            tasks[key] = task
            defer { tasks[key] = nil }
            return try await task.value
        }
    }

    private static let flights = FlightCoordinator()
    private static let diskDirectory: URL? = {
        guard let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first else { return nil }
        let dir = caches.appending(path: "MyHongguoPosters", directoryHint: .isDirectory)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }()

    private static let volatileQueryKeys: Set<String> = [
        "x-expires", "x-signature", "rk3s", "l", "expires", "signature", "token", "policy", "x-tos-signature"
    ]

    static func cacheKey(for rawURL: String) -> String {
        guard !rawURL.isEmpty, var components = URLComponents(string: rawURL),
              components.scheme != nil, components.host != nil else {
            return rawURL
        }
        if let items = components.queryItems {
            let stable = items.filter { !volatileQueryKeys.contains($0.name.lowercased()) }
            components.queryItems = stable.isEmpty ? nil : stable
        }
        return components.string ?? rawURL
    }

    static func isSignedURLExpired(_ rawURL: String) -> Bool {
        guard !rawURL.isEmpty, let components = URLComponents(string: rawURL),
              let items = components.queryItems else { return false }
        for item in items where item.name.lowercased() == "x-expires" || item.name.lowercased() == "expires" {
            if let value = item.value, let ts = Int64(value), ts > 1_000_000_000 {
                return ts <= Int64(Date().timeIntervalSince1970) + 60
            }
        }
        return false
    }

    static func cached(_ url: String) -> CGImage? {
        guard !url.isEmpty else { return nil }
        return cache.object(forKey: cacheKey(for: url) as NSString)
    }

    static func prewarm(_ url: String) async {
        guard !url.isEmpty, !Task.isCancelled else { return }
        _ = try? await load(url)
    }

    static func load(_ url: String) async throws -> CGImage? {
        guard !url.isEmpty else { return nil }
        let key = cacheKey(for: url)
        if let hit = cache.object(forKey: key as NSString) { return hit }
        return try await flights.run(key) {
            if let hit = cache.object(forKey: key as NSString) { return hit }
            if let diskImage = loadFromDisk(key: key) {
                storeMemory(diskImage, forKey: key)
                return diskImage
            }
            let data: Data = try await HongguoAPI.call(Request(action: "image", query: url))
            guard let image = decodeThumbnail(from: data) else { return nil }
            storeMemory(image, forKey: key)
            saveToDisk(data, forKey: key)
            return image
        }
    }

    private static func storeMemory(_ image: CGImage, forKey key: String) {
        cache.setObject(image, forKey: key as NSString, cost: image.bytesPerRow * image.height)
    }

    private static func decodeThumbnail(from data: Data) -> CGImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        return CGImageSourceCreateThumbnailAtIndex(source, 0, [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 640
        ] as CFDictionary)
    }

    private static func diskPath(forKey key: String) -> URL? {
        guard let dir = diskDirectory else { return nil }
        let digest = SHA256.hash(data: Data(key.utf8))
        let name = digest.map { String(format: "%02x", $0) }.joined()
        return dir.appending(path: name)
    }

    private static func loadFromDisk(key: String) -> CGImage? {
        guard let path = diskPath(forKey: key),
              let data = try? Data(contentsOf: path, options: .mappedIfSafe) else { return nil }
        return decodeThumbnail(from: data)
    }

    private static func saveToDisk(_ data: Data, forKey key: String) {
        guard let path = diskPath(forKey: key), data.count <= 4 * 1024 * 1024 else { return }
        try? data.write(to: path, options: .atomic)
    }
}

struct PosterImage: View {
    let url: String
    var ratio: CGFloat = 3.0 / 4.0
    var radius: CGFloat = 13
    @State private var image: CGImage?
    @State private var loadedKey = ""

    var body: some View {
        let key = PosterLoader.cacheKey(for: url)
        let displayed = (loadedKey == key ? image : nil) ?? PosterLoader.cached(url)
        RoundedRectangle(cornerRadius: radius)
            .fill(Color.primary.opacity(0.075))
            .aspectRatio(ratio, contentMode: .fit)
            .overlay {
                if let displayed {
                    GeometryReader { proxy in
                        Image(decorative: displayed, scale: 1)
                            .resizable()
                            .scaledToFill()
                            .frame(width: proxy.size.width, height: proxy.size.height)
                    }
                } else {
                    Image(systemName: "film").font(.title3).foregroundStyle(.secondary)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: radius))
            .accessibilityHidden(true)
            .task(id: key) {
                guard !url.isEmpty else {
                    image = nil
                    loadedKey = ""
                    return
                }
                if let hit = PosterLoader.cached(url) {
                    if loadedKey != key || image == nil {
                        image = hit
                        loadedKey = key
                    }
                    return
                }
                if loadedKey != key {
                    image = nil
                    loadedKey = ""
                }
                guard let resolved = try? await PosterLoader.load(url), !Task.isCancelled else { return }
                image = resolved
                loadedKey = key
            }
    }
}

private struct PlaySeriesKey: EnvironmentKey {
    static let defaultValue: (Series) -> Void = { _ in }
}

extension EnvironmentValues {
    var playSeries: (Series) -> Void {
        get { self[PlaySeriesKey.self] }
        set { self[PlaySeriesKey.self] = newValue }
    }
}

struct SeriesPlaybackCover: View {
    let series: Series
    var radius: CGFloat = 13

    @Environment(\.playSeries) private var playSeries

    var body: some View {
        Button { playSeries(series) } label: {
            PosterImage(url: series.coverURL, radius: radius)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("播放 \(series.title)")
    }
}

private struct SeriesCard: View {
    let series: Series

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            SeriesPlaybackCover(series: series)
            NavigationLink(value: Route.series(series)) {
                Text(series.title)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(2)
            }
            .buttonStyle(.plain)
            if !series.status.isEmpty {
                Text(series.status).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct SeriesGrid: View {
    let series: [Series]

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 105), spacing: 12, alignment: .top)], spacing: 18) {
            ForEach(series) { SeriesCard(series: $0) }
        }
    }
}

struct SeriesRow: View {
    let series: Series
    var subtitle = ""
    var opensSeries = true

    var body: some View {
        HStack(alignment: .center, spacing: 13) {
            if opensSeries {
                SeriesPlaybackCover(series: series, radius: 9).frame(width: 58)
            } else {
                PosterImage(url: series.coverURL, radius: 9).frame(width: 58)
            }
            VStack(alignment: .leading, spacing: 5) {
                if opensSeries {
                    NavigationLink(value: Route.series(series)) { title }
                        .buttonStyle(.plain)
                } else {
                    title
                }
                if !subtitle.isEmpty {
                    Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                }
            }
            Spacer()
            Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(.secondary)
                .accessibilityHidden(true)
        }
        .padding(10)
        .background(Color.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 15))
        .contentShape(Rectangle())
    }

    private var title: some View {
        Text(series.title).font(.headline).lineLimit(2)
    }
}

@MainActor
final class Feed<P: CursorPage>: ObservableObject {
    @Published private(set) var items: [P.Item] = []
    @Published private(set) var page: P?
    @Published private(set) var loading = false
    @Published private(set) var error: String?
    private var generation = 0
    private var next: String?

    var hasNext: Bool { next != nil }

    func clear() {
        generation += 1
        items = []
        page = nil
        next = nil
        loading = false
        error = nil
    }

    func load(reset: Bool, endOnRepeat: Bool = false, accept: ((P.Item) -> Bool)? = nil, _ request: (String) -> Request) async {
        if !reset && (loading || next == nil) { return }
        if reset {
            generation += 1
            items = []
            page = nil
            next = nil
        }
        let ticket = generation
        let cursor = next ?? ""
        loading = true
        error = nil
        defer { if generation == ticket { loading = false } }
        do {
            let result: P = try await HongguoAPI.call(request(cursor))
            guard generation == ticket else { return }
            var ids = Set(items.map(\.id))
            let added = (result.items ?? []).filter { item in
                if let accept, !accept(item) { return false }
                return ids.insert(item.id).inserted
            }
            items += added
            page = result
            let hasAdvance = result.hasMore && !result.cursor.isEmpty && result.cursor != cursor
            next = hasAdvance && !(endOnRepeat && added.isEmpty) ? result.cursor : nil
        } catch {
            guard generation == ticket, !Task.isCancelled else { return }
            self.error = error.localizedDescription
        }
    }
}

struct FeedFooter<P: CursorPage>: View {
    @ObservedObject var feed: Feed<P>
    var empty = "暂无内容"
    let load: () -> Void

    var body: some View {
        if feed.loading {
            ProgressView().frame(maxWidth: .infinity).padding()
        } else if let error = feed.error {
            FailureView(message: error, retry: load)
        } else if feed.hasNext {
            Button("加载更多", action: load)
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)
                .padding(.top, 4)
        } else if feed.items.isEmpty && feed.page != nil {
            EmptyState(title: empty)
        } else if !feed.items.isEmpty {
            Text("没有更多了")
                .font(.caption)
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
        }
    }
}
