### 2.5.8
* **New:** Image gallery swipe-to-browse with single-tap immersive fullscreen mode in `FilePreviewActivity`
* **New:** Built-in text, config & Markdown inline editor with local save and automatic remote upload-back (`rclone copyto`)
* **New:** Tap-to-preview individual files inside ZIP/JAR/APK/EPUB/CBZ archives, plus one-tap Dual-Pane ZIP extraction (to current or opposite pane) with Zip-Slip path protection
* **New:** Automatic preview cache LRU & 7-day pruning (`PreviewCacheManager`, 200 MB budget) with a Settings cache usage view and one-tap clear button
* **New:** Dual-Pane local image & video thumbnails (Glide), `DiffUtil` incremental updates, folder size statistics (`rclone size --json` / local walk), mirror-to-opposite-pane action, and a top-bar background transfer progress capsule with Cancel & throttled notifications
* **New:** Material You dynamic colors (Android 12+), Pure Black AMOLED dark theme overlay (`#000000`), and Edge-to-Edge transparent system bars across main screens
* **New:** Interactive sync task `--dry-run` preview dialog showing planned copies, deletes, moves, and errors before execution
* **New:** Remotes list cached storage quota bar (`rclone about`) and one-tap Open in Dual-Pane shortcut
* **Fix:** Propagated theme/AMOLED/dynamic-color changes immediately back to `MainActivity`, eliminated DrawerLayout double insets, fanned out concurrent quota callbacks safely, guarded Glide against destroyed Activities, and hardened cancellation/cleanup for ZIP extraction, remote previews, and `--dry-run` processes

***

### 2.5.7
* **New:** Built-in full-screen file previewer (`FilePreviewActivity`) for common formats across both single-pane and dual-pane file managers:
  * **Images** (`jpg/png/webp/gif/bmp/heic/avif`) with pinch-to-zoom, double-tap zoom, drag pan, and safe downsampling
  * **PDF** documents via native `PdfRenderer` with lazy paging and encrypted-PDF external fallback
  * **Markdown** rendered/raw toggle and **Text/Code/Log** preview with automatic UTF-8 / UTF-16 / GB18030 Chinese encoding detection, copy, and word-wrap toggle
  * **Video & Audio** built-in playback for both local files and remote HTTP streams with seamless external-player handoff
  * **ZIP / JAR / APK / EPUB** archive contents viewer
* **New:** Unsupported-format confirmation dialog offering system app chooser (with optional text preview fallback for small files) before downloading large remote files
* **Improved:** Streamlined About screen with a clean Current Maintainer card (`xiumuzidiao0`) and a consolidated Upstream Credits card
* **Fix:** Added `<external-path>` and `<root-path>` to `FileProvider` for local & SD card external handoff, and cleared read-only cache collisions before re-downloading previews

***

### 2.5.6-N (Round Sync N Community Fork)
* **New:** MT-style dual-pane file manager with swipe-range multi-select, draggable split divider, remote HTTP media streaming, lightweight text preview, and recursive folder compare
* **New:** Cross-storage quick backup creation, native Cloud-to-Cloud task editing, `--bwlimit` throttling, and DB v8 task execution statistics
* **New:** Bundled rclone v1.76.0 with OpenList, SMB LAN discovery, FTP/FTPS/SFTP key importer, and pre-save connection diagnostics
* **New:** Unified full backup archive (tasks, triggers, filters, prefs, dual-pane state, `rclone.conf`, `sftp_keys/`) with optional AES-256-GCM encryption
* **Internal:** Tablet adaptive layouts, `AppExecutors` background task migration, and updated package ID `io.github.xiumuzidiao0.roundsyncn`

***

### 1.12.0
* **New:** Support for accessing cloud files from other apps (SAF DocumentProvider)
* **New:** Support for all DocumentProviders
* **New:** Support for translations, with German as test language
* **Fix:** Crash after refreshing directory
* **Fix:** Crash when deleting remote
* **Fix:** Crash when lifecycle event occurs while creating link
* **Fix:** Crash when setting up local remote
* **Fix:** Crash when sharing file to RCX and cancelling immediately
* **Fix:** Crash when sharing file to RCX with missing permissions
* **Fix:** Crash when sharing file to RCX without name
* **Fix:** Crash when trying to access SAF content
* **Fix:** Crash when trying to authenticate an OAuth remote on devices with defective browser
* **Fix:** Crash when trying to stop failed Streaming
* **Fix:** Crash when updating local storage devices when discovering invalid or unknown devices
* **Fix:** FileNotFound being reported as SAF server error (SAFDAV)
* **Fix:** Local storage spaces not refreshing after changing storage permissions
* **Fix:** Notification for uploads/downloads showing garbage
* **Fix:** OAuth getting stuck ("Error creating remote")
* **Fix:** OneDrive configuration not working
* **Fix:** Password default length and generation algorithm
* **Fix:** Seafile DocumentsProvider access not working (SAFDAV)
* **Fix:** Slow deletions in large directories or containers
* **Fix:** Streaming getting stuck after failure
* **Fix:** Using technical name for remotes in some circumstances
* **Internal:** Appcenter error reporting has replaced Firebase
* **Internal:** Fix source build (rclone, GitHub actions)
* **Internal:** Support for rclone rcd
* **Internal:** Updated dependencies (gradle, java, rclone)

***

### 1.11.4
* **Fix:** Crash when sharing file to rcx contains garbage data, part II
* **Fix:** Crash when deleting remotes
* **Fix:** Crash when opening changelog or license on Android Lollipop. Note that Lollipop is no longer supported and will be removed in a future version. 
* **Fix:** Crash when generating link
* **Fix:** VLC not playing audio files
* **Fix:** Link, Sync and Download being displayed for local remotes
* **Fix:** RCX not working on some 64 Bit ARM devices. This might break again in a future version.

***

### 1.11.3
* **Fix:** Crash when selecting "Add Storage" on TVs and other devices
* **Fix:** Crash when sharing file to rcx contains garbage data
* **Fix:** Crash when using thumbnails
* **Fix:** Crash after granting storage permission, part II
* **Fix:** Crash when navigation gets confused
* **Fix:** Crash when creating config for meta-remotes

***

### 1.11.2
* **Fix:** Crash after granting storage permission
* **Fix:** Crash when canceling loading early
* **Fix:** Crash when importing config on device without ACTION_OPEN_DOCUMENT
* **Fix:** Crash when stream is detected as failed
* **Fix:** Crash when reading circular dependent config
* **Fix:** Crash reporting not working

***

### 1.11.1
* **Fix:** Local drives refreshing when nothing changed
* **Fix:** Local drives not cleaning up properly
* **Fix:** Renamed and generated remote names
* **Fix:** OAuth flag missing for Dropbox, Jottacloud and Mail.ru
* **Fix:** SD card SAF access errors being ignored
* **Fix:** Crash when streaming file fails
* **Fix:** Crash when having local drives enabled
* **Fix:** Crash when picking files for upload (Huawei only)

***

### 1.11.0
* **New:** Mega.nz config
* **New:** Google Photos config
* **New:** Renaming remotes
* **New:** DLNA serving
* **New:** Automatically manage alias remotes for local drives
* **New:** Show storage usage (rclone about)
* **New:** Reauthorize OAuth remotes
* **New:** Rclone 1.51.0
* **New:** Settings shortcut
* **New:** Android R support (preliminary)
* **Fix:** OneDrive configuration
* **Fix:** Streams now only start if available, otherwise fail loudly
* **Fix:** Crash when opening file
* **Internal**
   * Java 8 and Stream support
   * Rclone source build
   * Improved logging
   * InteractiveRunner Framework
   * Moved strings to external resource for translation
   
***

### 1.10.2
* **Fix:** Crash when opening file

***

### 1.10.1
* **Fix:** Thubnails not loading after device rotation
* **Fix:** Crash when importing rclone config
* **Fix:** Crash when dismissing invalid dialog
* **Fix:** Crash when streaming starting stream

***

### 1.10.0
* **New:** Proxy support (for https & http)
* **New:** Various internal refactorings
* **New:** The thumbnail size limit can now be set in the settings
* **New:** Update rclone to 1.50.2
* **Fix:** Logging settings not explaining data collection
* **Fix:** External locations listed multiple times
* **Fix:** OAuth not working on newer rclone versions
* **Fix:** Crash when streaming in background

***

### 1.9.2
* **New:** SAF DCA: faster directory lists & more
* **Fix:** Crash when upload from directory that is no longer accessible
* **Fix:** Creating a public link also toggles "wrap filenames"
* **Fix:** OAuth configurations not working

***

### 1.9.1
* **New:** Update to Rclone v1.49.5
* **Fix:** Crash in LoadingDialog
* **Fix:** Rclone serve not starting correctly
* **Fix:** Crash from robotest (#23)

***

### 1.9.0
* **New:** Update to Rclone v1.49.4
* **New:** Preview of Storage Access Layer for rclone (allows access to Storage Access Framework locations from rclone/rcloneExplorer)
* **New:** Support for creating union remotes
* **Fix:** Crash when no compatible streaming app is installed
* **Fix:** Crash on LoadingDialog
* **Fix:** Crash on Android 5.1.1 for remotes with time zones
* **Fix:** Crash in hide remotes dialog
* **Fix:** Security issue when using thumbnails (details see wiki)

***

### 1.8.2
* **New:** Update to Rclone v1.49.3
* **New:** Improved Android 10 support: Streaming now works with third party players
* **New:** Improved Android TV support: App no longer crashes on unsupported link types and will show up on your home screen if installed
* **New:** Support more external storage options when selecting files for upload
* **New:** Updated dependencies and migrated to AndroidX
* **Fix:** Crash when selecting inaccessible storage location

***

### 1.8.1 (previously released as 1.7.5-android10test)
* **Fix:** Rebuild with go1.13 for Android 10 testing

***

### 1.8.0 (previously released as v1.7.5)
* First Release with non-conflicting package name
* **New:** Update to Rclone v1.49.1
* **New:** Support for devices with x86_64 cpu and new Android W^X policy
* **New:** Import external config files automatically by placing them on external storage in ```Android/data/``````ca.pkay.rcloneexplorer.x0b``````/files/rclone.conf```
* **New:** Fix files with mime type application/octet-stream if they have a playable extension
* **Fix:** Crash when folder to large
* **Fix:** Onedrive config has been removed from ui because it is no longer compatible with rclone
