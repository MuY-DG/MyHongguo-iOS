# MyHongguo 上游同步与差异排查规范

本文件定义了日常跟踪上游仓库 `https://github.com/margbug01/MyDouyin` 并选择性向 iOS 端（MyHongguo）移植红果短剧变更的标准流程。

---

## 1. 仓库与分支约定

| 项目 | 位置 / 名称 | 职责 |
| :--- | :--- | :--- |
| 本地仓库根目录 | `<仓库根目录>` | 上游与 iOS 共用同一仓库 |
| 远端上游 | `upstream`（`https://github.com/margbug01/MyDouyin.git`） | 上游官方仓库（只拉不推） |
| 个人 Fork 远端 | `origin`（`https://github.com/MuY-DG/MyHongguo-iOS.git`） | 托管 iOS 分支、GitHub Actions 云端编 IPA 与 SideStore 订阅源 |
| 上游镜像分支 | `main` | **保持与 `upstream/main` 完全一致，严禁直接提交 iOS 代码** |
| iOS 开发分支 | `ios/myhongguo` | 存放所有 iOS 端移植、Bridge 适配与 UI/体验优化 |
| iOS 工程目录 | `ios/MyHongguo/` | Xcode 工程、Swift 源码、Go Bridge 与本同步工具 |
| 差异检查脚本 | `ios/MyHongguo/check-upstream.sh` | 一键对比版本、拉取最新 `main` 并筛选红果相关差异 |

---

## 2. 「查看更新差异」标准执行流程（SOP）

当用户提出 **「查看更新差异」**（或类似“看看上游有没有更新 / 对比一下红果差异”）时，严格按以下 4 步执行：

### 第 1 步：先对比版本
检查以下三个基准点，先汇报版本是否一致：
1. 本地 `main` 当前 commit 与 Tag；
2. 远端 `upstream/main` 最新 commit 与最新 Tag；
3. 当前 `ios/myhongguo` 已合入的上游基线（`git merge-base main ios/myhongguo`）。

### 第 2 步：若版本不一致，拉取上游最新代码到 `main`
- 执行脚本：
  ```sh
  ./ios/MyHongguo/check-upstream.sh
  ```
- 脚本会自动 `git fetch --tags upstream main` 并将**本地 `main`** 快进更新到 `upstream/main`；
- **强约束**：此阶段**绝不切换当前工作分支、绝不自动 merge 或改动 `ios/myhongguo`**。
- 若只想先看版本而不拉取，可加 `--check-only`：
  ```sh
  ./ios/MyHongguo/check-upstream.sh --check-only
  ```

### 第 3 步：只筛选并告知「红果短剧（MyHongguo）」相关差异
对比 `merge-base(main, ios/myhongguo) .. main`，**忽略**与红果无关的内容（抖音 / B 站 / YouTube / TV / Windows 桌面专属等），重点审阅并按 4 级分类汇报：

1. **必须同步**：
   - `internal/hg/` 下的接口失效修复、风控/签名修复、崩溃修复；
   - `go.mod` 中 `openhongguo` SDK 的兼容性升级；
   - `internal/media/` 下的播放解码/代理安全或严重卡顿修复。
2. **建议同步**：
   - 红果搜索、分类、榜单、账号、云端同步、弹幕等体验增强与边界修复；
   - 影响 iOS 播放性能的媒体代理优化。
3. **可选同步（需确认）**：
   - 上游桌面端新增的大功能、新页面或 UI 交互调整（需结合当前 iOS 端定制 UI 决定是否移植）。
4. **无需同步**：
   - 非红果平台（抖音、B 站、YouTube 等）、桌面端快捷键/托盘/窗口管理、TV 端及非 iOS 平台构建改动（仅做一句话汇总，不展开噪音）。

### 第 4 步：等待用户确认后再执行移植更新
在收到用户明确回复（例如“同步必须和建议项”或“全部同步”）后，再执行更新流程：
1. 在 `ios/myhongguo` 分支合并上游或按需同步目标改动（注意保护 iOS 端已定制的 UI 与体验逻辑，不要被桌面改动误覆盖）；
2. 如有新能力，同步补齐 `ios/MyHongguo/Bridge` 与 Swift 端实现；
3. 运行 Go 单元测试：
   ```sh
   go test -count=1 ./ios/MyHongguo/Bridge/... ./internal/hg/...
   go test -count=1 -run 'TestProxy|TestLoopback' ./internal/media
   ```
4. iOS 编译验证与按需真机安装（保持 `project.pbxproj` 中不写死签名 Team，通过命令行传参）：
   - **纯对齐基线、无红果功能/播放/UI 行为变化时**：仅执行编译检查，**不安装到真机**；
   - **包含红果功能、播放修复或 iOS 代码改动时**：编译通过后再执行安装命令推送至已连接的 iPhone。
   ```sh
   # 编译验证（所有同步场景必跑）
   DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer xcodebuild \
     -project ios/MyHongguo/MyHongguo.xcodeproj -scheme MyHongguo \
     -configuration Debug -sdk iphoneos -destination 'id=<YOUR_DEVICE_UDID>' \
     -derivedDataPath "${TMPDIR:-/tmp}/MyHongguo-device-derived" \
     DEVELOPMENT_TEAM=<YOUR_TEAM_ID> -allowProvisioningUpdates build

   # 真机安装（仅当存在红果功能/播放/iOS 代码变化时执行）
   DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer xcrun devicectl device install app \
     --device <YOUR_DEVICE_UDID> \
     "${TMPDIR:-/tmp}/MyHongguo-device-derived/Build/Products/Debug-iphoneos/MyHongguo.app"
   ```
5. 确认 0 编译警告、测试通过后，在 `ios/myhongguo` 分支提交。

---

## 3. 脚本常用命令速查

```sh
# 1. 标准检查：对比版本 -> 有更新则自动拉取更新本地 main -> 输出红果差异清单
./ios/MyHongguo/check-upstream.sh

# 2. 只读检查：只看版本是否一致，不拉取代码
./ios/MyHongguo/check-upstream.sh --check-only

# 3. 输出红果核心代码完整 diff（internal/hg + go.mod）
./ios/MyHongguo/check-upstream.sh --patch

# 4. 指定起点对比（例如对比某个历史 Tag 到最新 main）
./ios/MyHongguo/check-upstream.sh --since v0.2.79
```

---

## 4. 云端出包与 SideStore 源维护

当本机未安装 Xcode，或在完成上游同步并推送 `ios/myhongguo` 后需要发版给手机 SideStore 更新时，直接走 GitHub Actions：

| 项目 | 位置 / 地址 | 说明 |
| :--- | :--- | :--- |
| 云端编包工作流 | `.github/workflows/build-ios-ipa.yml` | 跑 Go Bridge 单测、编译未签名 `iphoneos` Release `.ipa`、发布 GitHub Release 并更新 `sidestore-source` 分支 |
| 快速换源工作流 | `.github/workflows/refresh-cn-mirror.yml` | 仅基于 `apps.json` 重新生成国内镜像版 `apps-cn.json`（Ubuntu runner，约 10 秒，无需重编 Xcode） |
| 订阅源独立分支 | `sidestore-source` | 存放 `apps.json`、`apps-cn.json`、`icon.png`，与 `ios/myhongguo` 隔离避免自动提交冲突 |
| 镜像前缀变量 | 仓库 Variable `CN_MIRROR_PREFIX` | 默认 `https://gh-proxy.com/`，换镜像时只需修改该变量并运行 `refresh-cn-mirror.yml` |
| SideStore 国内源 | `https://gh-proxy.com/https://raw.githubusercontent.com/MuY-DG/MyHongguo-iOS/sidestore-source/apps-cn.json` | 含镜像化 `sourceURL`、`iconURL` 及所有 `downloadURL`，兼容 SideStore 本地 VPN 免代理直连 |
| SideStore 原版源 | `https://raw.githubusercontent.com/MuY-DG/MyHongguo-iOS/sidestore-source/apps.json` | GitHub 官方直连源 |

常用发布与换源命令：

```sh
# 1. 推送 iOS 分支并触发云端编译发版（同时更新两个 SideStore 源）
git push origin ios/myhongguo
gh workflow run build-ios-ipa.yml -f publish_release=true

# 2. 或通过打 Tag 自动发版
git tag ios-v0.3.1 && git push origin ios-v0.3.1

# 3. 公共镜像失效时快速切换国内镜像前缀（无需重编 IPA）
gh variable set CN_MIRROR_PREFIX --body "https://新镜像域名/"
gh workflow run refresh-cn-mirror.yml
```
