# MyHongguo 移动端开发、上游同步与远端发版规范

本文件定义了跟踪上游仓库 `https://github.com/margbug01/MyDouyin`、在 `mobile/myhongguo` 分支开发移植红果短剧双端变更（iOS / 规划中的 Android 独立手机版），以及通过 GitHub Actions 远端编译打包与发布的标准流程。

> **核心原则**：本地仅负责代码开发、上游对比与 Go 单元测试，**不再在本地安装 Xcode 或 Android SDK/NDK，也不再本地编译或 USB 真机安装**；所有 iOS / Android 编译验证、打包、GitHub Release 发布与订阅源更新统一在远端 GitHub Actions 完成。

---

## 1. 仓库与分支约定

| 项目 | 位置 / 名称 | 职责 |
| :--- | :--- | :--- |
| 本地仓库根目录 | `<仓库根目录>` | 上游与移动端共用同一仓库，本地仅需 Go 1.27.3+ 与 `gh` CLI |
| 远端上游 | `upstream`（`https://github.com/margbug01/MyDouyin.git`） | 上游官方仓库（只拉不推，`pushurl = DISABLED`） |
| 个人 Fork 远端 | `origin`（`https://github.com/MuY-DG/MyHongguo-iOS.git`） | 默认分支 `mobile/myhongguo`，负责远端编译、发布 Release 与托管 SideStore 源 |
| 上游镜像分支 | `main` | **保持与 `upstream/main` 完全一致，严禁直接提交移动端代码** |
| 移动端开发分支 | `mobile/myhongguo` | 统一存放 iOS 与 Android 独立红果端移植、Bridge 适配、UI 优化与远端工作流 |
| SideStore 源分支 | `sidestore-source` | 由 Actions 自动维护 `apps.json`、`apps-cn.json` 与 `icon.png`，与开发分支完全隔离 |
| 移动端共享目录 | `mobile/` | 双端总览、共享 Go Bridge（`mobile/hgbridge/`）、同步规范与上游差异对比脚本（`mobile/check-upstream.sh`） |
| iOS 工程目录 | `ios/MyHongguo/` | Xcode 工程（供远端 macOS runner 编译）、Swift 源码与 C Bridge 薄壳（展示名 `MuYbaby`） |
| Android 工程目录 | `android/MyHongguo/` | 独立安卓手机端工程（供远端 Ubuntu runner 编译）、Kotlin Compose + Media3 与 JNI Bridge 薄壳（展示名 `MuYbaby`） |

---

## 2. 「查看更新差异」与同步标准流程（SOP）

当用户提出 **「查看更新差异」**（或类似“看看上游有没有更新 / 对比一下红果差异”）时，严格按以下 4 步执行：

### 第 1 步：先对比版本
检查以下三个基准点，先汇报版本是否一致：
1. 本地 `main` 当前 commit 与 Tag；
2. 远端 `upstream/main` 最新 commit 与最新 Tag；
3. 当前 `mobile/myhongguo` 已合入的上游基线（`git merge-base main mobile/myhongguo`）。

### 第 2 步：若版本不一致，拉取上游最新代码到 `main`
- 执行脚本：
  ```sh
  ./mobile/check-upstream.sh
  ```
- 脚本会自动 `git fetch --tags upstream main` 并将**本地 `main`** 快进更新到 `upstream/main`；
- **强约束**：此阶段**绝不切换当前工作分支、绝不自动 merge 或改动 `mobile/myhongguo`**。
- 若只想先看版本而不拉取，可加 `--check-only`：
  ```sh
  ./mobile/check-upstream.sh --check-only
  ```

### 第 3 步：只筛选并告知「红果短剧（MyHongguo）」相关差异
对比 `merge-base(main, mobile/myhongguo) .. main`，**忽略**与红果无关的内容（抖音 / B 站 / YouTube / TV / Windows 桌面专属等），重点审阅并按 4 级分类汇报：

1. **必须同步**：
   - `internal/hg/` 下的接口失效修复、风控/签名修复、崩溃修复；
   - `go.mod` 中 `openhongguo` SDK 的兼容性升级；
   - `internal/media/` 下的播放解码/代理安全或严重卡顿修复。
2. **建议同步**：
   - 红果搜索、分类、榜单、账号、云端同步、弹幕等体验增强与边界修复；
   - 影响移动端播放性能的媒体代理优化。
3. **可选同步（需确认）**：
   - 上游桌面端或其他端新增的大功能、新页面或 UI 交互调整（需结合当前移动端定制 UI 决定是否移植）。
4. **无需同步**：
   - 非红果平台（抖音、B 站、YouTube 等）、桌面端快捷键/托盘/窗口管理、TV 端及非红果移动端构建改动（仅做一句话汇总，不展开噪音）。

### 第 4 步：等待用户确认后再执行移植、远端验证与发布
在收到用户明确回复（例如“同步必须和建议项”或“全部同步”）后，按以下顺序执行：

1. 在 `mobile/myhongguo` 分支合并上游或按需同步目标改动（注意保护 `ios/MyHongguo/` 及后续 `android/MyHongguo/` 中已定制的 UI 与体验逻辑，不要被桌面/上游改动误覆盖）；
2. 如有新能力，同步补齐 Go Bridge 与各平台前端实现（iOS Swift / 后续 Android Kotlin）；
3. 本地运行 Go 单元测试（不依赖 Xcode 或 Android SDK）：
   ```sh
   go test -count=1 ./mobile/hgbridge/... ./ios/MyHongguo/Bridge/... ./internal/hg/...
   go test -count=1 -run 'TestProxy|TestLoopback' ./internal/media
   ```
4. 确认测试通过后，在 `mobile/myhongguo` 分支提交并推送到 `origin`：
   ```sh
   git push origin mobile/myhongguo
   ```
5. 触发远端 GitHub Actions 进行各平台编译验证或正式发版：
   - **iOS 端（`build-ios-ipa.yml`，保持 `project.pbxproj` 不写死签名 Team，远端编未签名 `.ipa` 交由手机 SideStore 签名安装）**：
     - **纯对齐基线、无红果功能/播放/UI 行为变化时**：仅做远端编译验证，**不发布 Release、不推送 SideStore 更新**：
       ```sh
       gh workflow run build-ios-ipa.yml -f publish_release=false
       ```
     - **包含红果功能、播放修复或 iOS 代码改动时**：远端编译并发布新版（自动更新 GitHub Release 页面与双 SideStore 源，手机在 SideStore 内一键更新）：
       ```sh
       gh workflow run build-ios-ipa.yml -f publish_release=true
       ```
   - **Android 独立手机端（`build-android-apk.yml`，`ubuntu-latest` 编 16 KB 对齐 JNI `.so` + Gradle 单测打包）**：
     - 仅做远端编译验证（不发 Release）：
       ```sh
       gh workflow run build-android-apk.yml --ref mobile/myhongguo -f publish_release=false
       ```
     - 远端编译并发布 `android-v*` Release（有 Secrets Keystore 出正式签名 Release APK，附国内镜像与官方直链）：
       ```sh
       gh workflow run build-android-apk.yml --ref mobile/myhongguo -f publish_release=true
       ```
6. 可用 `gh run watch` 跟踪远端构建结果，确认编译 0 错误并完成发版。

---

## 3. 远端工作流与分发源维护

| 项目 | 位置 / 地址 | 说明 |
| :--- | :--- | :--- |
| iOS 云端编包工作流 | `.github/workflows/build-ios-ipa.yml` | 跑 Go Bridge 单测、编译未签名 `iphoneos` Release `.ipa`、发布 `ios-v*` Release（页面自动展示双源与双直链）并更新 `sidestore-source` 分支 |
| SideStore 快速换源工作流 | `.github/workflows/refresh-cn-mirror.yml` | 基于 `apps.json` 重新生成 `apps-cn.json`，并仅同步刷新最新 `ios-v*` Release 页面上的国内镜像链接（Ubuntu runner，约 10 秒，与后续 `android-v*` Release 互不干扰） |
| Android 云端编包工作流 | `.github/workflows/build-android-apk.yml` | Ubuntu runner 跑 `mobile/hgbridge` 测试、编 16 KB 对齐 Go JNI `.so` + Gradle 打包，发 `android-v*` Release（附国内镜像与官方直链） |
| 镜像前缀变量 | 仓库 Variable `CN_MIRROR_PREFIX` | 默认 `https://gh-proxy.com/`，换镜像时仅需改该变量并运行 `refresh-cn-mirror.yml` |
| SideStore 国内源 | `https://gh-proxy.com/https://raw.githubusercontent.com/MuY-DG/MyHongguo-iOS/sidestore-source/apps-cn.json` | 含镜像化 `sourceURL`、`iconURL` 及全部 `downloadURL`，兼容 SideStore 本地 VPN 免代理直连 |
| SideStore 官方源 | `https://raw.githubusercontent.com/MuY-DG/MyHongguo-iOS/sidestore-source/apps.json` | GitHub 官方直连源 |

---

## 4. 常用命令速查

```sh
# 1. 上游差异检查（拉取更新本地 main -> 输出红果差异清单；只读加 --check-only）
./mobile/check-upstream.sh
./mobile/check-upstream.sh --check-only
./mobile/check-upstream.sh --patch

# 2. 本地 Go 单元测试（改动后必跑）
go test -count=1 ./mobile/hgbridge/... ./ios/MyHongguo/Bridge/... ./internal/hg/...
go test -count=1 -run 'TestProxy|TestLoopback' ./internal/media

# 3. 推送移动端分支并触发远端 iOS / Android 仅编译验证（不发 Release / 不推 SideStore）
git push origin mobile/myhongguo
gh workflow run build-ios-ipa.yml --ref mobile/myhongguo -f publish_release=false
gh workflow run build-android-apk.yml --ref mobile/myhongguo -f publish_release=false

# 4. 推送并触发远端正式发版（iOS 产出 IPA + SideStore 自动更新；Android 产出 APK + 国内镜像直链）
git push origin mobile/myhongguo
gh workflow run build-ios-ipa.yml --ref mobile/myhongguo -f publish_release=true
gh workflow run build-android-apk.yml --ref mobile/myhongguo -f publish_release=true

# 5. 通过打 Tag 自动发版（iOS 用 ios-v*；Android 用 android-v*）
git tag ios-v0.3.23 && git push origin ios-v0.3.23
git tag android-v0.3.23 && git push origin android-v0.3.23

# 6. 公共镜像失效时 10 秒切换国内镜像前缀（同步更新 apps-cn.json 与最新 iOS Release 页面）
gh variable set CN_MIRROR_PREFIX --body "https://新镜像域名/"
gh workflow run refresh-cn-mirror.yml
```
