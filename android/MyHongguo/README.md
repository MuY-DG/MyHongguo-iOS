# MuYbaby for Android（独立手机版）

`android/MyHongguo/` 是基于共享 Go 核心 [mobile/hgbridge](../../mobile/hgbridge/service.go) 构建的独立安卓手机端应用（应用展示名为 **MuYbaby**，包名 `dev.margbug.myhongguo`，最低支持 Android 7.0 / API 24，目标 API 35，满足 Android 15+ 16 KB 页对齐）。

> **开发与构建原则**：本地仅修改代码与运行 Go 单元测试，**无需在本地安装 Android Studio、Android SDK 或 NDK**；所有 JNI `.so` 编译、Gradle 单元测试、APK 签名打包与 `android-v*` Release 发布统一在 GitHub Actions（`ubuntu-latest`）远端完成。

---

## 1. 架构与核心特性

- **共享 Go 核心 + 极薄 JNI 桥接**：
  - [android/MyHongguo/bridge/main.go](bridge/main.go) 通过 `c-shared` 编译为 `libhgbridge.so`（启用 `//go:debug x509usefallbackroots=1`、`x509roots/fallback` 与 `-Wl,-z,max-page-size=16384,--pack-dyn-relocs=android`），使用 UTF-8 `jbyteArray` 交互规避 JNI Modified UTF-8 Emoji 截断。
  - [network_security_config.xml](app/src/main/res/xml/network_security_config.xml) 全局禁用明文 HTTP，仅对本机回环 `127.0.0.1` 放行 Go 媒体代理流。
- **UI 与交互完全对标 iOS 端**：
  - **四栏导航**：首页（全部 / 真人剧 / 漫剧分流随机刷剧）、剧场（推荐 / 真人剧 / 漫剧 / 分类筛选 / 上新）、榜单、我的（历史 / 收藏 / 预约 / 云端同步 / 设置）。
  - **竖屏交互与进度条防误触**：竖屏（含首页刷剧与独立播放器）禁止视频中间区域左右拖动调节进度；全部进度条均禁止轻点即跳转，仅支持按住水平拖动超过阈值后寻址。
  - **横屏播放页**：居中无底色纯白大号圆角播停图标（呼出控件或暂停时显示）；左侧亮度与右侧音量小方块按钮，点击或在横屏左/右 `30%` 区域直接上下拖动时展示竖直大圆角毛玻璃胶囊调节条（静默调节窗口亮度与媒体音量，不弹系统音量 HUD），中间 `40%` 保留上下滑切集。
  - **完整播放与账号能力**：Media3 (ExoPlayer) 播放、弹幕绘制与设置、0.75×–3× 倍速、长按两侧 2×、清晰度切换、定时关闭、选集、自动连播下一集/下一季、断点续播、二维码扫码登录与 WebView 手机号/网页登录。

---

## 2. 远端编译验证与发布（`.github/workflows/build-android-apk.yml`）

推送 `mobile/myhongguo` 分支后，使用 `gh` CLI 触发远端 `ubuntu-latest` 工作流：

```sh
# 1. 本地验证共享 Go 核心
go test -count=1 ./mobile/hgbridge/... ./internal/hg/...

# 2. 推送并触发远端仅编译验证（不发布 Release）
git push origin mobile/myhongguo
gh workflow run build-android-apk.yml --ref mobile/myhongguo -f publish_release=false
gh run watch

# 3. 远端编译并发布 android-v* Release（页面自动附带国内镜像直链 + GitHub 官方直链）
gh workflow run build-android-apk.yml --ref mobile/myhongguo -f publish_release=true

# 4. 或通过推送 android-v* Tag 自动发版
git tag android-v0.3.23 && git push origin android-v0.3.23
```

---

## 3. 一次性配置永久签名 Keystore（GitHub Secrets）

未配置签名 Secrets 时，工作流会自动编译可安装的 **Debug APK**（同时验证 Release 混淆编译）用于功能验证；若希望产出永久有效、可覆盖升级的**正式签名 Release APK**，只需一次性生成 keystore 并写入仓库 Secrets（切勿提交 `.jks` / `.keystore` 文件到 Git）：

```sh
# 1. 生成 PKCS12 签名证书（有效期 30 年，按提示输入并牢记口令）
keytool -genkeypair -v \
  -keystore muybaby-release.keystore \
  -storetype PKCS12 \
  -alias muybaby \
  -keyalg RSA -keysize 2048 -validity 10950 \
  -dname "CN=MuYbaby, OU=Mobile, O=MuYbaby, L=CN, ST=CN, C=CN"

# 2. 将证书（Base64）与凭据写入 GitHub 仓库 Secrets
base64 -i muybaby-release.keystore | tr -d '\n' | gh secret set ANDROID_KEYSTORE_BASE64
gh secret set ANDROID_KEYSTORE_PASSWORD
gh secret set ANDROID_KEY_ALIAS --body "muybaby"
gh secret set ANDROID_KEY_PASSWORD

# 3. 将 muybaby-release.keystore 妥善备份到密码管理器或离线加密盘后，删除工作区内的临时文件
```

配置完成后，再次运行 `build-android-apk.yml` 即可自动产出正式签名 Release APK（`MuYbaby-<version>-b<build>-arm64-v8a.apk`），且与 `ios-v*` Release 和 `sidestore-source` 分支完全隔离互不干扰。
