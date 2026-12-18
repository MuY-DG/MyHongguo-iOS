# MyHongguo for iPhone

MyHongguo 是独立的 iPhone 应用，最低支持 iOS 17。它用 SwiftUI 保留桌面版双星引力场的暖红真人剧、靛紫漫剧和 3:4 海报，用分栏导航、分组选集和底部面板适配触屏。

发现、榜单、分类、上新、搜索、剧集详情、评论及账号云端同步复用仓库的 Go 红果客户端。播放由 AVPlayer 和本机回环媒体代理提供，包含画质与 0.75×–3× 倍速选择、上下滑动切集、自动连播、弹幕和断点续播。可在「我的」或「设置」通过红果官网手机号/短信网页登录或扫码登录，自动同步云端收藏、观看历史（按剧集排队防丢进度）和预约；未登录时收藏、观看历史与匿名设备资料保存在本机。

首页刷剧支持「全部」「真人剧」「漫剧」分流并按 `ContentType` 严格隔离，优先随机推荐未看剧集，默认上下滑换剧；底部全站统一采用系统液态玻璃标签栏。首页拖动进度条时会隐藏标题、操作区与「观看完整剧情」，进度条放大并展示居中时间与预览画面，避免误触下方按钮与标签栏；后台提前解析并缓存下一部实际视频的第一帧，在同一部剧内自动续播下一集。右上角可进入搜索，右侧可收藏和分享，首页和播放器不请求评论或剧评。点「观看完整剧情」从当前集进入独立播放器，点剧名打开详情；切季只换选集，点具体剧集才开始播放。重复冷启动会先展示本地保存的已验证剧集信息，再在后台准备新推荐，播放链接始终重新获取。原「双星引力场」、搜索、账号管理和设置都在「我的」。

独立播放器的选集和「更多」使用竖屏底部面板、横屏右侧抽屉，点露出的视频区域收起，不会切换播放状态。详情页按剧集选用渐变配色，从左缘右滑可以返回。「更多」提供倍速、画质、弹幕、清屏和定时关闭；投屏和画中画取决于系统和设备支持。当前版本没有离线下载。

## SideStore 安装与自动更新

最低支持 **iOS 17.0**，无需越狱、无需付费开发者账号、也无需在电脑安装 Xcode，直接通过 **SideStore** 订阅安装并自动接收更新（首次安装前需在 iPhone 打开「设置 → 隐私与安全性 → 开发者模式」，安装后在「设置 → 通用 → VPN 与设备管理」信任证书）：

1. **添加 SideStore 订阅源**（打开 SideStore → Sources → 右上角 `+`）：
   - **国内镜像加速源（推荐，开启 SideStore 本地 VPN 免代理直连）**：
     ```text
     https://gh-proxy.com/https://raw.githubusercontent.com/MuY-DG/MyHongguo-iOS/sidestore-source/apps-cn.json
     ```
   - **GitHub 官方直连源（海外 / 代理环境）**：
     ```text
     https://raw.githubusercontent.com/MuY-DG/MyHongguo-iOS/sidestore-source/apps.json
     ```
2. 添加后点开 **MyHongguo** 即可安装；后续每次云端发版，SideStore 会自动显示更新按钮。
3. 也可直接前往 [GitHub Releases](https://github.com/MuY-DG/MyHongguo-iOS/releases/latest)（发布页同步展示上述两个订阅源与 `.ipa` 的国内镜像/官方直链）手动下载 `.ipa` 导入 SideStore。

## 开发、云端编译与发布流程

本项目采用 **「本地仅开发与 Go 单测，远端 GitHub Actions 统一编译与发版」** 流程，本地不再安装 Xcode，也不再进行本地 iOS 编译或 USB 真机安装。

### 1. 本地开发与验证（仅需 Go 1.27.3+）

保留完整仓库目录结构（远端构建 Go Bridge 时从仓库根目录读取依赖）。修改完 Go Bridge 或 Swift 代码后，在本地运行 Go 单元测试并推送到 `origin/mobile/myhongguo`：

```sh
go test -count=1 ./ios/MyHongguo/Bridge/... ./internal/hg/...
go test -count=1 -run 'TestProxy|TestLoopback' ./internal/media
git push origin mobile/myhongguo
```

### 2. 远端编译与发布（`.github/workflows/build-ios-ipa.yml`）

远端 macOS runner 自动完成 Go Bridge 测试、编译未签名 `iphoneos` Release `.ipa`、发布 GitHub Release（页面自动展示国内镜像源与官方直连源）并更新独立分支 `sidestore-source` 上的 `apps.json` 与 `apps-cn.json`（不污染 `mobile/myhongguo` 分支）：

- **仅验证编译，不发版（适合纯基线对齐或试编）**：
  ```sh
  gh workflow run build-ios-ipa.yml -f publish_release=false
  ```
- **编译并发布新版（更新 Release 页面 + 推送 SideStore 更新）**：
  - 在 GitHub 仓库 **Actions → Build iOS IPA → Run workflow** 点击运行（默认勾选 `publish_release`）；或执行：
    ```sh
    gh workflow run build-ios-ipa.yml -f publish_release=true
    ```
  - 或推送 `ios-v*` 标签自动发版：
    ```sh
    git tag ios-v0.3.1 && git push origin ios-v0.3.1
    ```

### 3. 国内镜像 10 秒快速换源（`.github/workflows/refresh-cn-mirror.yml`）

若公共镜像站限流或更换域名，无需重编 `.ipa`：

1. 在仓库 **Settings → Secrets and variables → Actions → Variables** 修改 `CN_MIRROR_PREFIX`（默认 `https://gh-proxy.com/`），再运行 **Actions → Refresh SideStore CN Mirror**；或命令行两行完成：
   ```sh
   gh variable set CN_MIRROR_PREFIX --body "https://新镜像域名/"
   gh workflow run refresh-cn-mirror.yml
   ```
2. 工作流会在约 10 秒内同步刷新 `sidestore-source` 分支的 `apps-cn.json` 与最新 GitHub Release 页面上的加速链接；最后在手机 SideStore 中更新订阅源前缀即可。

> 移动端双端总览见 [mobile/README.md](../../mobile/README.md)，上游差异对比与同步发版规范见 [mobile/UPSTREAM_SYNC.md](../../mobile/UPSTREAM_SYNC.md)。

## 播放与交互说明

播放支持服务提供的单路视频及其备用地址，也能将独立音视频分轨通过本机 HLS 交给 AVPlayer。从首页进入全屏时，视频居中等比填充整个屏幕，画面过宽或过高时会裁掉一小部分。独立播放器保留适应屏幕的观看方式。全屏控件短暂出现后自动隐藏；竖屏保留 iPhone 原生状态栏，单点画面暂停或继续。横屏单点呼出控件，双点切换播放状态，中央图标也可点击。两种方向都支持横拖预览目标时间。长按画面两侧临时 2×：横屏拖到同侧底部提示即锁定，竖屏在原来一侧上滑约 28 点，提示「松手锁定倍速」后松手即可；再次长按或使用倍速控件可解除。回环 HTTP 仅对播放器使用的 `127.0.0.1` 添加 ATS 例外。[Apple App Transport Security](https://developer.apple.com/documentation/bundleresources/information-property-list/nsapptransportsecurity/nsexceptiondomains)
