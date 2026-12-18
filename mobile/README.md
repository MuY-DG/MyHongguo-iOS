# MyHongguo Mobile（iOS & Android 独立手机端）

本目录是 `mobile/myhongguo` 分支的移动端总入口，统一管理基于上游 `margbug01/MyDouyin` 红果核心（`internal/hg` + `internal/media`）构建的独立手机端应用、上游同步脚本与远端发版规范。

> **开发与构建原则**：本地仅负责代码编写、上游对比与 Go 单元测试（只需 Go 1.27.3+ 与 `gh` CLI，**无需在本地安装 Xcode、Android Studio、Android SDK 或 NDK**）；双端编译、签名打包、GitHub Release 发布与订阅源更新全部交由 **GitHub Actions** 远端完成。

---

## 1. 客户端矩阵

| 平台 | 目录 | 技术栈 | 当前状态 | 安装与更新方式 |
| :--- | :--- | :--- | :--- | :--- |
| **iOS (iPhone, iOS 17+)** | [ios/MyHongguo](../ios/MyHongguo/README.md) | SwiftUI + AVPlayer + Go Bridge (`c-archive`) | 已上线 | SideStore 订阅源（国内镜像加速 / GitHub 官方）或 Release `.ipa` |
| **Android (独立手机版)** | `android/MyHongguo/`（规划中） | Jetpack Compose + Media3 + Go Bridge (JNI `c-shared`) | 规划中 | 远端签名 Release `.apk`（国内镜像直链 / Obtainium 自动检测更新） |

---

## 2. 分支与远端结构

| 名称 | 类型 | 职责 |
| :--- | :--- | :--- |
| `upstream` | Git Remote | 指向 `https://github.com/margbug01/MyDouyin.git`（只拉不推，`pushurl = DISABLED`） |
| `origin` | Git Remote | 指向 `https://github.com/MuY-DG/MyHongguo-iOS.git`（托管 `mobile/myhongguo`、GitHub Actions、Releases 与 SideStore 源） |
| `main` | 分支 | 上游官方纯净镜像，**严禁直接提交移动端代码**，仅由 `./mobile/check-upstream.sh` 快进更新 |
| `mobile/myhongguo` | 默认开发分支 | 统一存放 iOS 与 Android 独立红果代码、共享 Go Bridge 与远端编译工作流（同步一次上游，双端共享） |
| `sidestore-source` | 自动化分支 | 专用于托管 SideStore `apps.json`、`apps-cn.json` 与 `icon.png`，与开发分支完全隔离 |

---

## 3. 核心文件与工作流导航

- **上游对比脚本**：[mobile/check-upstream.sh](check-upstream.sh)
- **开发、同步与远端发版 SOP**：[mobile/UPSTREAM_SYNC.md](UPSTREAM_SYNC.md)
- **iOS 应用说明与 SideStore 源**：[ios/MyHongguo/README.md](../ios/MyHongguo/README.md)
- **iOS 云端出包工作流**：[.github/workflows/build-ios-ipa.yml](../.github/workflows/build-ios-ipa.yml)（`ios-v*` 标签或手动触发）
- **SideStore 国内镜像 10 秒换源**：[.github/workflows/refresh-cn-mirror.yml](../.github/workflows/refresh-cn-mirror.yml)（仅更新 `apps-cn.json` 与最新 `ios-v*` Release 页面）
- **Android 云端出包工作流（规划）**：后续新建 `android/MyHongguo/` 时新增 `.github/workflows/build-android-apk.yml`（`ubuntu-latest`，`android-v*` 标签或手动触发，配合仓库 Secrets 签名 keystore 产出正式签名 Release APK 与国内镜像直链）
