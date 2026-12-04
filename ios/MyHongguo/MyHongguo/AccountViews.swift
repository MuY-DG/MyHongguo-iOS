import CryptoKit
import SwiftUI
import UIKit
import WebKit

private let hongguoWebLoginDomain = "hongguoduanju.com"
private let hongguoWebLoginURL = URL(string: "https://hongguoduanju.com/")!
private let hongguoDesktopUserAgent =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

private let hongguoSessionCookieNames: Set<String> = [
    "sessionid", "sessionid_ss", "sid_tt", "sid_guard",
    "sid_ucp_v1", "ssid_ucp_v1", "tt_sessionid"
]

private let hongguoAllowedLoginHostSuffixes = [
    "hongguoduanju.com",
    "snssdk.com",
    "bytedance.com",
    "bytegoofy.com",
    "bytetos.com",
    "douyin.com",
    "fqnovel.com",
    "zjcdn.com"
]

struct HongguoLoginSheet: View {
    @EnvironmentObject private var library: WatchLibrary
    @Environment(\.dismiss) private var dismiss
    @State private var mode: LoginMode = .web

    private enum LoginMode: String, CaseIterable {
        case web = "手机号 / 网页登录"
        case qr = "扫码登录"
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Picker("登录方式", selection: $mode) {
                    ForEach(LoginMode.allCases, id: \.self) { item in
                        Text(item.rawValue).tag(item)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 4)

                switch mode {
                case .web:
                    WebLoginPane { account in
                        library.completeLogin(with: account)
                        dismiss()
                    }
                case .qr:
                    QRLoginPane { account in
                        library.completeLogin(with: account)
                        dismiss()
                    }
                }
            }
            .navigationTitle("登录红果短剧")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }
}

private struct WebLoginPane: View {
    let onSuccess: (HongguoAccount) -> Void

    @State private var reloadToken = UUID()
    @State private var status = "请在官网页面完成手机号或验证码登录"
    @State private var errorMessage: String?
    @State private var verifying = false
    @State private var failedFingerprint: String?
    @StateObject private var bridge = WebCookieBridge()

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                if verifying {
                    ProgressView().controlSize(.small)
                }
                Text(errorMessage ?? status)
                    .font(.footnote)
                    .foregroundStyle(errorMessage != nil ? Color.red : .secondary)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button("刷新") {
                    errorMessage = nil
                    failedFingerprint = nil
                    status = "正在重新加载官网登录页…"
                    reloadToken = UUID()
                }
                .font(.footnote.weight(.semibold))
                .disabled(verifying)
            }
            .padding(.horizontal, 16)

            OfficialLoginWebView(
                bridge: bridge,
                onStatus: { text in
                    if !verifying { status = text }
                },
                onError: { err in
                    if !verifying { errorMessage = err }
                }
            )
            .id(reloadToken)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Color.primary.opacity(0.08)))
            .padding(.horizontal, 12)
            .padding(.bottom, 12)
        }
        .task(id: reloadToken) {
            await pollCookies()
        }
    }

    private func pollCookies() async {
        while !Task.isCancelled {
            do {
                try await Task.sleep(for: .milliseconds(700))
            } catch {
                return
            }
            guard !verifying else { continue }
            guard let found = await bridge.sessionCookies() else { continue }
            if found.fingerprint == failedFingerprint { continue }

            verifying = true
            errorMessage = nil
            status = "检测到登录态，正在校验账号数据…"
            do {
                let account: HongguoAccount = try await HongguoAPI.call(
                    Request(action: "web_login_complete", cookies: found.cookies)
                )
                guard !Task.isCancelled else { return }
                verifying = false
                onSuccess(account)
                return
            } catch {
                guard !Task.isCancelled else { return }
                verifying = false
                failedFingerprint = found.fingerprint
                errorMessage = "账号校验失败：\(error.localizedDescription)"
                status = "请刷新后重新登录"
            }
        }
    }
}

@MainActor
private final class WebCookieBridge: ObservableObject {
    weak var webView: WKWebView?

    struct CapturedCookies {
        let cookies: [String: String]
        let fingerprint: String
    }

    func sessionCookies() async -> CapturedCookies? {
        guard let store = webView?.configuration.websiteDataStore.httpCookieStore else { return nil }
        let all = await store.allCookies()
        let now = Date()
        var matched: [String: String] = [:]
        for cookie in all {
            let host = cookie.domain.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
            guard host == hongguoWebLoginDomain || host.hasSuffix("." + hongguoWebLoginDomain) else { continue }
            if let expires = cookie.expiresDate, expires <= now { continue }
            if !cookie.value.isEmpty, matched[cookie.name] == nil {
                matched[cookie.name] = cookie.value
            }
        }
        let sessionPairs = matched.keys.sorted()
            .filter { hongguoSessionCookieNames.contains($0) }
            .map { "\($0)=\(matched[$0] ?? "")" }
        guard !sessionPairs.isEmpty else { return nil }
        let digest = SHA256.hash(data: Data(sessionPairs.joined(separator: ";").utf8))
        let fingerprint = digest.map { String(format: "%02x", $0) }.joined()
        return CapturedCookies(cookies: matched, fingerprint: fingerprint)
    }
}

private struct OfficialLoginWebView: UIViewRepresentable {
    let bridge: WebCookieBridge
    let onStatus: (String) -> Void
    let onError: (String?) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onStatus: onStatus, onError: onError)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        // Non-persistent store ensures each login starts cleanly with no stale session cookies.
        config.websiteDataStore = .nonPersistent()
        config.defaultWebpagePreferences.preferredContentMode = .desktop
        config.defaultWebpagePreferences.allowsContentJavaScript = true

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.customUserAgent = hongguoDesktopUserAgent
        webView.navigationDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true
        bridge.webView = webView
        webView.load(URLRequest(url: hongguoWebLoginURL))
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        bridge.webView = uiView
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.stopLoading()
        uiView.navigationDelegate = nil
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        let onStatus: (String) -> Void
        let onError: (String?) -> Void

        init(onStatus: @escaping (String) -> Void, onError: @escaping (String?) -> Void) {
            self.onStatus = onStatus
            self.onError = onError
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let url = navigationAction.request.url else {
                decisionHandler(.cancel)
                return
            }
            if url.scheme == "about" || url.scheme == "blob" || url.scheme == "data" {
                decisionHandler(.allow)
                return
            }
            guard url.scheme == "https", let host = url.host?.lowercased(), Self.isAllowedHost(host) else {
                if navigationAction.targetFrame?.isMainFrame == true {
                    onError("请使用红果官网提供的手机号或验证码方式登录")
                }
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            onError(nil)
            onStatus("正在加载红果官网…")
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            onError(nil)
            onStatus("请在官网页面完成登录")
            guard let url = webView.url, url.scheme == "https",
                  let host = url.host?.lowercased(),
                  host == hongguoWebLoginDomain || host == "www." + hongguoWebLoginDomain else { return }
            // Mirrors upstream hgOpenOfficialLoginModal (#102).
            let script = """
            (function() {
              if (location.origin !== "https://hongguoduanju.com" && location.origin !== "https://www.hongguoduanju.com") return;
              if (window.__mygoHongguoLoginOpened || document.querySelector('[role="dialog"]')) return;
              const btn = Array.from(document.querySelectorAll('button')).find((b) =>
                b.textContent && b.textContent.trim() === '登录' && String(b.className || '').includes('pc-entry')
              );
              if (!btn) return;
              window.__mygoHongguoLoginOpened = true;
              btn.click();
            })();
            """
            webView.evaluateJavaScript(script, completionHandler: nil)
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            let nsError = error as NSError
            if nsError.code == NSURLErrorCancelled { return }
            onError("官网登录页加载失败：\(error.localizedDescription)")
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            let nsError = error as NSError
            if nsError.code == NSURLErrorCancelled { return }
            onError("官网登录页打不开：\(error.localizedDescription)")
        }

        private static func isAllowedHost(_ host: String) -> Bool {
            hongguoAllowedLoginHostSuffixes.contains { host == $0 || host.hasSuffix("." + $0) }
        }
    }
}

private struct QRLoginPane: View {
    let onSuccess: (HongguoAccount) -> Void

    @State private var attemptID: String?
    @State private var qrImage: UIImage?
    @State private var status = "正在生成二维码…"
    @State private var expired = false
    @State private var loading = false
    @State private var errorMessage: String?
    @State private var reloadToken = UUID()

    var body: some View {
        VStack(spacing: 18) {
            Text("登录后同步手机上的追剧、观看进度和预约")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .padding(.top, 8)

            ZStack {
                RoundedRectangle(cornerRadius: 18)
                    .fill(.white)
                    .frame(width: 224, height: 224)
                    .shadow(color: .black.opacity(0.08), radius: 12, y: 4)
                    .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(Color.primary.opacity(0.08)))

                if loading && qrImage == nil {
                    ProgressView("正在生成二维码…")
                        .font(.caption)
                } else if let qrImage {
                    Image(uiImage: qrImage)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 196, height: 196)
                    if expired {
                        ZStack {
                            RoundedRectangle(cornerRadius: 18).fill(.black.opacity(0.76))
                            VStack(spacing: 10) {
                                Text(errorMessage ?? "二维码已过期")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .multilineTextAlignment(.center)
                                Button("刷新二维码") { reloadToken = UUID() }
                                    .buttonStyle(.borderedProminent)
                            }
                            .padding(14)
                        }
                        .frame(width: 224, height: 224)
                    }
                } else if let errorMessage {
                    VStack(spacing: 10) {
                        Text(errorMessage)
                            .font(.caption)
                            .foregroundStyle(.red)
                            .multilineTextAlignment(.center)
                        Button("重新获取") { reloadToken = UUID() }
                            .buttonStyle(.bordered)
                    }
                    .padding(16)
                    .frame(width: 224, height: 224)
                }
            }

            Text(status)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(expired ? Color.orange : .secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 24)

            Button("刷新二维码") { reloadToken = UUID() }
                .buttonStyle(.bordered)
                .disabled(loading)

            Spacer()
        }
        .frame(maxWidth: .infinity)
        .task(id: reloadToken) {
            await runQRFlow()
        }
        .onDisappear {
            if let id = attemptID {
                Task { _ = try? await HongguoAPI.call(Request(action: "qr_cancel", attemptID: id)) as Bool }
            }
        }
    }

    private func runQRFlow() async {
        if let previous = attemptID {
            attemptID = nil
            _ = try? await HongguoAPI.call(Request(action: "qr_cancel", attemptID: previous)) as Bool
        }
        loading = true
        expired = false
        errorMessage = nil
        qrImage = nil
        status = "正在生成二维码…"

        let code: QRCodeDTO
        do {
            code = try await HongguoAPI.call(Request(action: "qr_generate"))
        } catch {
            guard !Task.isCancelled else { return }
            loading = false
            errorMessage = error.localizedDescription
            status = "生成二维码失败"
            return
        }
        guard !Task.isCancelled else { return }
        loading = false
        attemptID = code.attemptID
        if let data = Data(base64Encoded: code.imageBase64) {
            qrImage = UIImage(data: data)
        }
        status = "请使用手机红果短剧 App 扫码登录"

        while !Task.isCancelled {
            do {
                try await Task.sleep(for: .seconds(2))
            } catch {
                return
            }
            guard let id = attemptID else { return }
            let poll: QRPollDTO
            do {
                poll = try await HongguoAPI.call(Request(action: "qr_poll", attemptID: id))
            } catch {
                guard !Task.isCancelled else { return }
                expired = true
                errorMessage = error.localizedDescription
                status = "二维码状态检查失败"
                return
            }
            guard !Task.isCancelled else { return }
            switch poll.status {
            case "waiting":
                status = "请使用手机红果短剧 App 扫码登录"
            case "scanned":
                status = "已扫码，请在手机红果 App 上确认登录"
            case "refreshed":
                if let raw = poll.imageBase64, let data = Data(base64Encoded: raw) {
                    qrImage = UIImage(data: data)
                }
                status = "二维码已刷新，请扫码登录"
            case "expired":
                expired = true
                errorMessage = "二维码已过期"
                status = "请刷新二维码重试"
                return
            case "cancelled":
                expired = true
                errorMessage = "已取消扫码登录"
                status = "请刷新二维码重试"
                return
            case "confirmed":
                status = "正在校验账号数据…"
                do {
                    let account: HongguoAccount = try await HongguoAPI.call(
                        Request(action: "qr_complete", attemptID: id)
                    )
                    guard !Task.isCancelled else { return }
                    attemptID = nil
                    onSuccess(account)
                    return
                } catch {
                    guard !Task.isCancelled else { return }
                    expired = true
                    errorMessage = error.localizedDescription
                    status = "账号校验失败"
                    return
                }
            default:
                break
            }
        }
    }
}

struct AccountDetailSheet: View {
    @EnvironmentObject private var library: WatchLibrary
    @Environment(\.dismiss) private var dismiss
    @State private var confirmLogout = false
    @State private var logoutError: String?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack(spacing: 14) {
                        if let avatar = library.account?.avatarURL, !avatar.isEmpty {
                            PosterImage(url: avatar, ratio: 1, radius: 28).frame(width: 56, height: 56)
                        } else {
                            Image(systemName: "person.crop.circle.fill")
                                .font(.system(size: 48))
                                .foregroundStyle(HongguoStyle.coral)
                        }
                        VStack(alignment: .leading, spacing: 4) {
                            Text(library.account?.displayName ?? "红果账号")
                                .font(.headline)
                            Text(library.cloudSummary)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.vertical, 4)

                    if let err = logoutError ?? library.cloudError {
                        Text(err)
                            .font(.footnote)
                            .foregroundStyle(.orange)
                    }
                }

                Section {
                    Button {
                        Task { await library.refreshCloud() }
                    } label: {
                        HStack {
                            Label("刷新云端数据", systemImage: "arrow.triangle.2.circlepath")
                            Spacer()
                            if library.cloudSyncing { ProgressView().controlSize(.small) }
                        }
                    }
                    .disabled(library.cloudSyncing)

                    Button("退出登录", role: .destructive) {
                        confirmLogout = true
                    }
                }
            }
            .navigationTitle("红果账号")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .confirmationDialog("退出红果账号", isPresented: $confirmLogout, titleVisibility: .visible) {
                Button("退出登录", role: .destructive) {
                    Task {
                        let err = await library.logout()
                        if let err {
                            logoutError = err
                        } else {
                            dismiss()
                        }
                    }
                }
            } message: {
                Text("本地观看记录与追剧会保留，仅断开云端同步。")
            }
        }
    }
}
