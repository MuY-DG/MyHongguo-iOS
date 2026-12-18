import AVFoundation
import Combine
import CoreImage
import Foundation
import OSLog
import QuartzCore

struct HongguoError: LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

struct Request: Encodable {
    let action: String
    var query: String? = nil
    var channel: String? = nil
    var scope: String? = nil
    var filter: String? = nil
    var cursor: String? = nil
    var seriesID: String? = nil
    var seriesIDs: [String]? = nil
    var itemIDs: [String]? = nil
    var online: Bool? = nil
    var episodeID: String? = nil
    var commentID: String? = nil
    var userID: String? = nil
    var content: String? = nil
    var board: String? = nil
    var selected: [String: String]? = nil
    var date: String? = nil
    var quality: String? = nil
    var startMS: Int64? = nil
    var attemptID: String? = nil
    var cookies: [String: String]? = nil
    var add: Bool? = nil
    var title: String? = nil
    var coverURL: String? = nil
    var episodeIndex: Int? = nil
    var episodeCount: Int? = nil
    var positionMS: Int64? = nil
    var durationMS: Int64? = nil
    var bookType: Int? = nil
    var contentType: Int? = nil
}

struct HongguoAPI {
    private static let queue = DispatchQueue(label: "MyHongguo.Go", qos: .userInitiated, attributes: .concurrent)
    private static let directory = URL.applicationSupportDirectory.appending(path: "MyHongguo").path

    private struct Envelope<T: Decodable>: Decodable {
        var value: T?
        var error: String?
    }

    private final class Pending: @unchecked Sendable {
        let token = HGNewRequest()
        deinit { HGDeleteRequest(token) }
    }

    static func call<T: Decodable & Sendable>(_ request: Request) async throws -> T {
        let payload: Envelope<T> = try await send(request)
        try Task.checkCancellation()
        return try unpack(payload)
    }

    static func items<T: Decodable & Sendable>(_ request: Request) async throws -> [T] {
        let payload: Envelope<[T]> = try await send(request)
        try Task.checkCancellation()
        if let error = payload.error { throw HongguoError(message: error) }
        return payload.value ?? []
    }

    static func play(_ episode: Episode, quality: String) async throws -> PlaybackLease {
        let payload: Envelope<PlaybackLease> = try await send(
            Request(action: "play", episodeID: episode.id, quality: quality)
        )
        let lease = try unpack(payload)
        try Task.checkCancellation()
        return lease
    }

    private static func unpack<T>(_ payload: Envelope<T>) throws -> T {
        if let error = payload.error { throw HongguoError(message: error) }
        guard let value = payload.value else { throw HongguoError(message: "服务未返回数据") }
        return value
    }

    private static func send<T: Decodable>(_ request: Request) async throws -> Envelope<T> {
        try Task.checkCancellation()
        let json = String(decoding: try JSONEncoder().encode(request), as: UTF8.self)
        let pending = Pending()
        let data: Data = try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                queue.async {
                    guard let reply = HGCall(pending.token, directory, json) else {
                        continuation.resume(throwing: HongguoError(message: "无法读取服务响应"))
                        return
                    }
                    defer { HGFree(reply) }
                    continuation.resume(returning: Data(bytes: reply, count: strlen(reply)))
                }
            }
        } onCancel: {
            HGCancel(pending.token)
        }
        return try JSONDecoder().decode(Envelope<T>.self, from: data)
    }
}

final class PlaybackLease: Decodable, Sendable {
    let id: String
    let url: URL

    enum CodingKeys: String, CodingKey { case id = "ID", url = "URL" }

    deinit { HGReleaseMedia(id) }
}

/// Only decoded frames from the playback asset enter this small runtime cache.
/// Artwork and posters never substitute for an unwarmed video frame.
@MainActor
final class EpisodeFirstFrames: ObservableObject {
    static let shared = EpisodeFirstFrames()
    @Published private(set) var revision = 0

    private struct Key: Hashable {
        let episodeID: String
        let quality: String

        init(episodeID: String, quality: String) {
            self.episodeID = episodeID
            self.quality = quality.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        }
    }

    private enum CaptureMethod: String {
        case exact
        case videoOutput
    }

    private struct CapturedFrame {
        let image: CGImage
        let method: CaptureMethod
    }

    private struct FrameResult {
        let frame: CapturedFrame
        let ownLease: PlaybackLease?
    }

    private struct Flight {
        let id: UUID
        let task: Task<FrameResult?, Never>
        var waiters: Set<UUID>
    }

    private struct WarmLease {
        let lease: PlaybackLease
        let expires: Date
    }

    private let logger = Logger(subsystem: "dev.margbug.myhongguo", category: "FirstFrame")
    private let maxItems = 12
    private let maxPixels: CGFloat = 768
    private let maxFlights = 4
    private let ciContext = CIContext(options: [.cacheIntermediates: false])
    private var images: [Key: CGImage] = [:]
    private var order: [Key] = []
    private var flights: [Key: Flight] = [:]
    private var lastFailures: [Key: Date] = [:]
    private var leases: [Key: WarmLease] = [:]
    private var leaseExpiryTask: Task<Void, Never>?

    func takeLease(for episodeID: String, quality: String) -> PlaybackLease? {
        let key = Key(episodeID: episodeID, quality: quality)
        let warm = leases.removeValue(forKey: key)
        scheduleLeaseExpiry()
        guard let warm, warm.expires > Date() else { return nil }
        return warm.lease
    }

    func image(for episodeID: String, quality: String) -> CGImage? {
        images[Key(episodeID: episodeID, quality: quality)]
    }

    func warm(_ episode: Episode, quality: String, lease: PlaybackLease? = nil) async {
        guard !Task.isCancelled else { return }
        let key = Key(episodeID: episode.id, quality: quality)
        if images[key] != nil {
            touch(key)
            return
        }
        let waiter = UUID()
        let id: UUID
        let task: Task<FrameResult?, Never>

        if var existing = flights[key] {
            existing.waiters.insert(waiter)
            flights[key] = existing
            id = existing.id
            task = existing.task
        } else {
            let now = Date()
            lastFailures = lastFailures.filter { now.timeIntervalSince($0.value) < 3 }
            guard (lease != nil || lastFailures[key] == nil), flights.count < maxFlights else { return }
            id = UUID()
            task = Task(priority: .utility) { @MainActor [weak self] in
                guard let self else { return nil }
                let resource: PlaybackLease
                do {
                    if let lease {
                        resource = lease
                    } else {
                        resource = try await HongguoAPI.play(episode, quality: quality)
                    }
                } catch {
                    return nil
                }
                guard !Task.isCancelled else { return nil }
                // The bridge route is released by PlaybackLease.deinit. Keep
                // it alive through both decoders, including on cancellation.
                defer { withExtendedLifetime(resource) {} }
                guard let frame = await self.capture(from: resource.url) else { return nil }
                return FrameResult(frame: frame, ownLease: lease == nil ? resource : nil)
            }
            flights[key] = Flight(id: id, task: task, waiters: [waiter])
        }

        await withTaskCancellationHandler {
            let result = await task.value
            guard !Task.isCancelled, flights[key]?.id == id else { return }
            flights[key] = nil
            if let result {
                store(result.frame.image, for: key)
                logger.debug("Cached video frame method=\(result.frame.method.rawValue, privacy: .public) size=\(result.frame.image.width, privacy: .public)x\(result.frame.image.height, privacy: .public)")
                if let lease = result.ownLease { storeLease(lease, for: key) }
            } else {
                lastFailures[key] = Date()
            }
        } onCancel: { [weak self] in
            Task { @MainActor in self?.cancelWaiter(waiter, key: key, flightID: id) }
        }
    }

    private func cancelWaiter(_ waiter: UUID, key: Key, flightID: UUID) {
        guard var flight = flights[key], flight.id == flightID else { return }
        flight.waiters.remove(waiter)
        if flight.waiters.isEmpty {
            flight.task.cancel()
            flights[key] = nil
        } else {
            flights[key] = flight
        }
    }

    private func touch(_ key: Key) {
        order.removeAll { $0 == key }
        order.append(key)
    }

    private func store(_ image: CGImage, for key: Key) {
        images[key] = image
        touch(key)
        if order.count > maxItems { images.removeValue(forKey: order.removeFirst()) }
        revision &+= 1
    }

    private func storeLease(_ lease: PlaybackLease, for key: Key) {
        leases[key] = WarmLease(lease: lease, expires: Date().addingTimeInterval(40))
        if leases.count > 2, let oldest = leases.min(by: { $0.value.expires < $1.value.expires })?.key {
            leases.removeValue(forKey: oldest)
        }
        scheduleLeaseExpiry()
    }

    private func scheduleLeaseExpiry() {
        leaseExpiryTask?.cancel()
        let now = Date()
        leases = leases.filter { $0.value.expires > now }
        guard let expiry = leases.values.map(\.expires).min() else {
            leaseExpiryTask = nil
            return
        }
        leaseExpiryTask = Task { @MainActor [weak self] in
            do { try await Task.sleep(for: .seconds(max(0, expiry.timeIntervalSinceNow))) }
            catch { return }
            guard let self else { return }
            self.leaseExpiryTask = nil
            self.scheduleLeaseExpiry()
        }
    }

    private func capture(from url: URL) async -> CapturedFrame? {
        let asset = AVURLAsset(url: url)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: maxPixels, height: maxPixels)
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero

        let direct = await withTaskGroup(of: CGImage?.self) { tasks in
            tasks.addTask {
                await withTaskCancellationHandler {
                    try? await generator.image(at: .zero).image
                } onCancel: {
                    generator.cancelAllCGImageGeneration()
                }
            }
            tasks.addTask {
                try? await Task.sleep(for: .milliseconds(1_200))
                return nil
            }
            let first = await tasks.next() ?? nil
            tasks.cancelAll()
            return first
        }
        guard !Task.isCancelled else { return nil }
        if let direct { return CapturedFrame(image: direct, method: .exact) }

        // DASH from the loopback bridge arrives as HLS. When the image
        // generator cannot seek it, use the first buffer actually decoded by
        // AVPlayer instead of making a second artwork request.
        let item = AVPlayerItem(asset: asset)
        item.preferredForwardBufferDuration = 0.15
        let output = AVPlayerItemVideoOutput(pixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA
        ])
        item.add(output)
        let preview = AVPlayer(playerItem: item)
        preview.isMuted = true
        preview.automaticallyWaitsToMinimizeStalling = false
        preview.playImmediately(atRate: 1)
        defer {
            preview.pause()
            preview.replaceCurrentItem(with: nil)
            item.remove(output)
        }

        for _ in 0..<80 {
            guard !Task.isCancelled, item.status != .failed else { return nil }
            // Try the start first even if the initial decoded time was rounded
            // up. Otherwise copy the earliest frame the output can provide.
            let hostTime = output.itemTime(forHostTime: CACurrentMediaTime())
            let times = [CMTime.zero, hostTime, preview.currentTime()].filter { $0.isNumeric }
            for time in times where output.hasNewPixelBuffer(forItemTime: time) {
                if let pixel = output.copyPixelBuffer(forItemTime: time, itemTimeForDisplay: nil),
                   let image = shrink(pixel) {
                    return CapturedFrame(image: image, method: .videoOutput)
                }
            }
            do { try await Task.sleep(for: .milliseconds(40)) }
            catch { return nil }
        }
        return nil
    }

    private func shrink(_ buffer: CVPixelBuffer) -> CGImage? {
        let original = CIImage(cvPixelBuffer: buffer)
        let width = original.extent.width
        let height = original.extent.height
        guard width > 0, height > 0 else { return nil }
        let scale = min(1, maxPixels / max(width, height))
        let image = original.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        return ciContext.createCGImage(image, from: image.extent.integral)
    }
}
