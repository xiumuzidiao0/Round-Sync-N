# Round Sync N - Rclone for Android

[![license: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://github.com/xiumuzidiao0/Round-Sync-N/blob/master/LICENSE) [![Latest Downloads](https://img.shields.io/github/downloads/xiumuzidiao0/Round-Sync-N/latest/total)](https://github.com/xiumuzidiao0/Round-Sync-N/releases) [![GitHub release](https://img.shields.io/github/v/release/xiumuzidiao0/Round-Sync-N?include_prereleases)](https://github.com/xiumuzidiao0/Round-Sync-N/releases/latest) [![Android Lint](https://github.com/xiumuzidiao0/Round-Sync-N/actions/workflows/lint.yml/badge.svg)](https://github.com/xiumuzidiao0/Round-Sync-N/actions/workflows/lint.yml)

> [!IMPORTANT]
> **Unofficial Community-Maintained Fork / 非官方独立社区维护分支**
>
> **Round Sync N** (`io.github.xiumuzidiao0.roundsyncn`) is an independent, community-maintained fork of [**Round Sync**](https://github.com/newhinton/Round-Sync) (GPLv3), maintained at [xiumuzidiao0/Round-Sync-N](https://github.com/xiumuzidiao0/Round-Sync-N). It is **not affiliated with, endorsed by, or maintained by** the upstream Round Sync author (`newhinton`).
>
> 本项目是基于 [**Round Sync**](https://github.com/newhinton/Round-Sync)（GPLv3）的独立社区维护分支，使用独立的包名、应用名称与图标，新增双栏文件管理、OpenList/SMB/FTP/SFTP 与加密完整备份等特性，请勿与上游原版混淆。

A cloud and cross-storage file manager for Android phones and tablets, powered by **rclone v1.76.0**.

## Screenshots
<table>
  <tr style="border:none">
    <td style="border:none">
      <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="360vh" />
    </td>
    <td style="border:none">
      <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="360vh" />
    </td>
    <td style="border:none">
      <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="360vh" />
    </td>
  </tr>
</table>

## Features
- **MT-Style Dual-Pane File Manager**: Side-by-side browsing across Local ↔ Local, Local ↔ Remote, and Remote A ↔ Remote B, with swipe-range multi-select, draggable split divider (`25%–75%` + double-tap reset), remote HTTP media streaming, lightweight text preview (`<= 512 KB`), recursive folder comparison, bookmarks, and quick cross-storage backup creation
- **File Management**: List, grid/list view, download, upload, move, rename, delete, checksums, and conflict handling
- **Bundled rclone v1.76.0 + Enhanced Protocols**: Prioritized OpenList, WebDAV, SMB (with LAN NetBIOS/subnet scanner & share selector), FTP, FTPS, SFTP (SAF private key / pubkey / `known_hosts` importer), plus all rclone backends and universal pre-save connection diagnostics
- **Advanced Task Sync & Automation**: Incremental copy, mirror sync, move, and resilient Bisync with Cloud-to-Cloud task editing, `--bwlimit` throttling, Wi-Fi/charging/file-change event triggers, and DB v8 task execution statistics
- **Unified Encrypted Backup & Restore**: Single-archive export/import covering tasks, triggers, filters, preferences, dual-pane bookmarks/split state, `rclone.conf`, and imported `sftp_keys/` with optional PBKDF2 + AES-256-GCM password encryption
- **Tablet & Adaptive Layouts**: Responsive navigation rail, dual-column dialogs/lists (`w600dp` / `w840dp`), and Material 3 dark theme
- **Storage Access Framework (SAF) & Intent Automation**: External storage / USB access, Virtual Content Provider, and background Intent task launching

## Installation

Grab the [latest release](https://github.com/xiumuzidiao0/Round-Sync-N/releases/latest) of the APK (`roundsyncn_v<version>-oss-<abi>-release.apk` or debug builds from CI) and install it on your Android 6.0+ device.

| CPU architecture | APK identifier |
|:---|:---:|
| ARM 32 Bit | `armeabi-v7a` |
| **ARM 64 Bit (most devices)** | `arm64-v8a` |
| Intel/AMD 32 Bit | `x86` |
| Intel/AMD 64 Bit | `x86_64` |
| Universal (all ABIs) | `roundsyncn_v<version>-oss-universal-release.apk` |

## Intents
Create a task and copy its Task ID (via the three-dot menu) to trigger it from automation apps:

| Intent          |                   Content                   |                 |
|:----------------|:-------------------------------------------:|----------------:|
| packageName     |      `io.github.xiumuzidiao0.roundsyncn`     |                 |
| className       | `ca.pkay.rcloneexplorer.Services.SyncService` |               |
| Action          |                `START_TASK`                 |                 |
| Integer Extra   |                   `task`                    |     `idOfTask`  |
| Boolean Extra   |               `notification`                | `true` or `false` |

## Libraries
- [rclone](https://github.com/rclone/rclone) — Core storage engine (bundled v1.76.0). See https://rclone.org/donate/ to support rclone.
- [Jetpack AndroidX](https://developer.android.com/license)
- [Floating Action Button SpeedDial](https://github.com/leinardi/FloatingActionButtonSpeedDial)
- [Glide](https://github.com/bumptech/glide)
- [MarkdownJ](https://github.com/myabc/markdownj)
- [Material Design Icons](https://github.com/Templarian/MaterialDesign)
- [Recyclerview Animators](https://github.com/wasabeef/recyclerview-animators)
- [Toasty](https://github.com/GrenderG/Toasty)
- Icons from [Flaticon](https://www.flaticon.com) courtesy of [Smashicons](https://www.flaticon.com/authors/smashicons) and [Freepik](https://www.flaticon.com/authors/freepik)

## Contributing
See [CONTRIBUTING.md](./CONTRIBUTING.md) and open issues or pull requests on [GitHub](https://github.com/xiumuzidiao0/Round-Sync-N).

## Developing

Prerequisites:
- Go **1.26+** installed and in your `PATH`
- **JDK 17** installed and in your `PATH`
- Android SDK + NDK `25.2.9519653` (matching `gradle.properties`)

Build & verify from CLI:

```sh
# Unit tests (without rebuilding native rclone libraries)
./gradlew :app:testOssDebugUnitTest -x :rclone:buildAll

# Android Lint
./gradlew :app:lintOssDebug -x :rclone:buildAll

# Full debug APK (rebuilds librclone.so via Go + NDK)
./gradlew assembleOssDebug
```

## License
This app is released under the terms of the [**GPLv3 license**](./LICENSE) (and preserves [`LICENSE_rcloneExplorer-1.7.4`](./LICENSE_rcloneExplorer-1.7.4)).

## Attribution & History
**Round Sync N** stands on the shoulders of the upstream open-source projects:
- [**Round Sync**](https://github.com/newhinton/Round-Sync) by **Felix Nüsse** ([newhinton](https://github.com/newhinton))
- [**RCX**](https://github.com/x0b/rcx) by **x0b** ([x0b](https://github.com/x0b))
- [**rcloneExplorer**](https://github.com/patrykcoding/rcloneExplorer) by **Patryk Kaczmarkiewicz** ([patrykcoding](https://github.com/patrykcoding))

Downstream forks must retain attribution, keep the GPLv3 license, and use a distinct app name, icon, and application ID so users are not confused with upstream releases.
