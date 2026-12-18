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
    @Environment(\.colorScheme) private var scheme
    @State private var showingWebLogin = false

    private let accentOrange = Color(red: 0.98, green: 0.50, blue: 0.15)

    var body: some View {
        ZStack {
            loginBackdrop

            VStack(alignment: .leading, spacing: 0) {
                // Top-left back chevron
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundStyle(.primary)
                            .frame(width: 44, height: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("返回")
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.top, 4)

                // Bold left-aligned title (matching reference)
                VStack(alignment: .leading, spacing: 4) {
                    Text("登录")
                    Text("发现更多精彩短剧")
                }
                .font(.system(size: 30, weight: .bold))
                .foregroundStyle(.primary)
                .padding(.horizontal, 32)
                .padding(.top, 20)

                // Default QR code login card
                QRLoginPane { account in
                    library.completeLogin(with: account)
                    dismiss()
                }
                .padding(.top, 26)

                Spacer(minLength: 12)

                // Alternative login option: Phone / Web login icon button
                VStack(spacing: 8) {
                    Button {
                        showingWebLogin = true
                    } label: {
                        VStack(spacing: 8) {
                            ZStack {
                                Circle()
                                    .fill(scheme == .dark ? Color(white: 0.16) : .white)
                                    .shadow(color: .black.opacity(scheme == .dark ? 0.25 : 0.06), radius: 8, y: 3)
                                Image(systemName: "iphone")
                                    .font(.system(size: 22, weight: .medium))
                                    .foregroundStyle(.primary)
                            }
                            .frame(width: 52, height: 52)
                            Text("手机号 / 网页登录")
                                .font(.system(size: 12))
                                .foregroundStyle(.secondary)
                        }
                    }
                    .buttonStyle(.plain)
                }
                .frame(maxWidth: .infinity)
                .padding(.bottom, 22)

                // Bottom sync capability footer (matching reference)
                VStack(alignment: .leading, spacing: 9) {
                    Divider()
                        .padding(.bottom, 4)
                    Text("登录后将自动开启以下同步")
                        .font(.system(size: 13))
                        .foregroundStyle(.secondary)
                    syncBullet("同步云端观看历史与收藏追剧")
                    syncBullet("多端断点续播与待上线剧集预约")
                }
                .padding(.horizontal, 30)
                .padding(.bottom, 24)
            }
        }
        .sheet(isPresented: $showingWebLogin) {
            WebLoginSheet { account in
                showingWebLogin = false
                library.completeLogin(with: account)
                dismiss()
            }
        }
    }

    private var loginBackdrop: some View {
        ZStack {
            (scheme == .dark ? Color(white: 0.07) : Color(red: 0.99, green: 0.99, blue: 0.985))
            RadialGradient(
                colors: scheme == .dark
                    ? [Color(red: 0.10, green: 0.36, blue: 0.33).opacity(0.45), .clear]
                    : [Color(red: 0.56, green: 0.90, blue: 0.84).opacity(0.55), .clear],
                center: UnitPoint(x: 0.14, y: 0.26),
                startRadius: 10,
                endRadius: 270
            )
            RadialGradient(
                colors: scheme == .dark
                    ? [Color(red: 0.38, green: 0.24, blue: 0.14).opacity(0.32), .clear]
                    : [Color(red: 1.00, green: 0.87, blue: 0.76).opacity(0.52), .clear],
                center: UnitPoint(x: 0.72, y: 0.06),
                startRadius: 10,
                endRadius: 240
            )
        }
        .ignoresSafeArea()
    }

    private func syncBullet(_ text: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 14))
                .foregroundStyle(accentOrange)
            Text(text)
                .font(.system(size: 13))
                .foregroundStyle(.secondary)
        }
    }
}

private struct WebLoginSheet: View {
    let onSuccess: (HongguoAccount) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var reloadToken = UUID()
    @State private var status = "正在加载 MuYbaby 登录页…"
    @State private var errorMessage: String?
    @State private var verifying = false
    @State private var failedFingerprint: String?
    @StateObject private var bridge = WebCookieBridge()

    var body: some View {
        NavigationStack {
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
                    Button("打开登录框") {
                        bridge.triggerLoginModal()
                    }
                    .font(.footnote.weight(.semibold))
                    .disabled(verifying)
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
                .padding(.top, 4)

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
                .padding(.horizontal, 10)
                .padding(.bottom, 10)
            }
            .navigationTitle("手机号 / 网页登录")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("返回") { dismiss() }
                }
            }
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

    func triggerLoginModal() {
        webView?.evaluateJavaScript(Self.openLoginModalScript, completionHandler: nil)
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

    // Forces a desktop layout viewport on iPhone so hongguoduanju.com mounts its
    // PC login button, clicks it automatically once hydrated, and fits the
    // resulting login modal cleanly to the phone screen.
    static let desktopViewportScript = """
    (function() {
      if (location.origin !== "https://hongguoduanju.com" && location.origin !== "https://www.hongguoduanju.com") return;
      function setViewport(content) {
        let meta = document.querySelector('meta[name="viewport"]');
        if (!meta) {
          meta = document.createElement('meta');
          meta.name = 'viewport';
          document.head && document.head.appendChild(meta);
        }
        if (meta) meta.setAttribute('content', content);
      }
      setViewport('width=1180, initial-scale=0.33, minimum-scale=0.25, maximum-scale=2.5, user-scalable=yes');

      function ensureDialogScrollableStyle() {
        if (document.getElementById('myhg-dialog-scroll')) return;
        const style = document.createElement('style');
        style.id = 'myhg-dialog-scroll';
        style.textContent = '[role="dialog"]{overflow-x:hidden!important;overflow-y:auto!important;overscroll-behavior:contain;-webkit-overflow-scrolling:touch}';
        document.head && document.head.appendChild(style);
      }
      ensureDialogScrollableStyle();

      function styleLoginDialog(dlg) {
        if (!dlg || dlg.dataset.myhgStyled) return;
        dlg.dataset.myhgStyled = '1';
        setViewport('width=device-width, initial-scale=1.0, maximum-scale=2.0, user-scalable=yes');
        let style = document.getElementById('myhg-login-fit');
        if (!style) {
          style = document.createElement('style');
          style.id = 'myhg-login-fit';
          style.textContent = `
            [role="dialog"], .web-login-dialog, [class*="login-modal"], [class*="passport"] {
              max-width: 96vw !important;
              box-sizing: border-box !important;
            }
            [role="dialog"] * {
              max-width: 100% !important;
              box-sizing: border-box !important;
            }
          `;
          document.head && document.head.appendChild(style);
        }
      }

      let tries = 0;
      const timer = setInterval(function() {
        tries += 1;
        const dlg = document.querySelector('[role="dialog"]');
        if (dlg) {
          styleLoginDialog(dlg);
          clearInterval(timer);
          return;
        }
        const buttons = Array.from(document.querySelectorAll('button, a, div[role="button"]'));
        const btn = buttons.find((b) => {
          const txt = (b.textContent || '').trim();
          return txt === '登录' && String(b.className || '').includes('pc-entry');
        }) || buttons.find((b) => (b.textContent || '').trim() === '登录');
        if (btn && !window.__mygoHongguoLoginOpened) {
          window.__mygoHongguoLoginOpened = true;
          btn.click();
        }
        if (tries >= 20) clearInterval(timer);
      }, 400);
    })();
    """

    static let openLoginModalScript = """
    (function() {
      window.__mygoHongguoLoginOpened = false;
      const dlg = document.querySelector('[role="dialog"]');
      if (dlg) {
        dlg.scrollIntoView({ block: 'center', inline: 'center' });
        return;
      }
      const buttons = Array.from(document.querySelectorAll('button, a, div[role="button"]'));
      const btn = buttons.find((b) => (b.textContent || '').trim() === '登录');
      if (btn) btn.click();
    })();
    """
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
        config.websiteDataStore = .nonPersistent()
        config.defaultWebpagePreferences.preferredContentMode = .desktop
        config.defaultWebpagePreferences.allowsContentJavaScript = true

        let controller = WKUserContentController()
        controller.addUserScript(WKUserScript(
            source: WebCookieBridge.desktopViewportScript,
            injectionTime: .atDocumentEnd,
            forMainFrameOnly: true
        ))
        config.userContentController = controller

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.customUserAgent = hongguoDesktopUserAgent
        webView.navigationDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true
        webView.scrollView.bouncesZoom = true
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
                    onError("请使用页面提供的手机号或验证码方式登录")
                }
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            onError(nil)
            onStatus("正在加载登录页…")
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            onError(nil)
            onStatus("请在官网页面完成手机号或验证码登录")
            guard let url = webView.url, url.scheme == "https",
                  let host = url.host?.lowercased(),
                  host == hongguoWebLoginDomain || host == "www." + hongguoWebLoginDomain else { return }
            webView.evaluateJavaScript(WebCookieBridge.desktopViewportScript, completionHandler: nil)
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
    @State private var status = "正在生成登录二维码…"
    @State private var expired = false
    @State private var loading = false
    @State private var errorMessage: String?
    @State private var reloadToken = UUID()

    private let accentOrange = Color(red: 0.98, green: 0.50, blue: 0.15)

    var body: some View {
        VStack(spacing: 16) {
            ZStack {
                RoundedRectangle(cornerRadius: 22)
                    .fill(.white)
                    .frame(width: 224, height: 224)
                    .shadow(color: .black.opacity(0.08), radius: 18, y: 6)

                if loading && qrImage == nil {
                    ProgressView("正在生成二维码…")
                        .font(.caption)
                } else if let qrImage {
                    Image(uiImage: qrImage)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 194, height: 194)
                    if expired {
                        ZStack {
                            RoundedRectangle(cornerRadius: 22).fill(.black.opacity(0.76))
                            VStack(spacing: 10) {
                                Text(errorMessage ?? "二维码已过期")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .multilineTextAlignment(.center)
                                Button("刷新二维码") { reloadToken = UUID() }
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 18)
                                    .frame(height: 36)
                                    .background(accentOrange, in: Capsule())
                                    .buttonStyle(.plain)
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
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(expired ? Color.orange : .secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)

            Button {
                reloadToken = UUID()
            } label: {
                Label("刷新二维码", systemImage: "arrow.clockwise")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.primary)
                    .padding(.horizontal, 18)
                    .frame(height: 34)
                    .background(Color.primary.opacity(0.065), in: Capsule())
            }
            .buttonStyle(.plain)
            .disabled(loading)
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
        status = "正在生成登录二维码…"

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
        status = "请使用手机端扫码登录"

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
                status = "请使用手机端扫码登录"
            case "scanned":
                status = "已扫码，请在手机端确认登录"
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
                            Text(library.account?.displayName ?? "MuYbaby 账号")
                                .font(.headline)
                            Text(library.cloudSummary)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.vertical, 4)

                    if library.reportCooldownSec > 0 {
                        Text("进度上报冷却中（约 \(library.reportCooldownSec) 秒后恢复）")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }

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
            .navigationTitle("MuYbaby 账号")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .confirmationDialog("退出 MuYbaby 账号", isPresented: $confirmLogout, titleVisibility: .visible) {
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
