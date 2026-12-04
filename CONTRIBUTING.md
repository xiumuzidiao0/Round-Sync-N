# Contributing to Round Sync N

We welcome any contribution to **Round Sync N** (`github.com/xiumuzidiao0/Round-Sync-N`), a community fork of Round Sync:

 - [Reporting a bug](#reporting-a-bug)
 - [Localizing Round Sync N](#localizing-round-sync-n)
 - [Developing](#developing)
 - [Submitting a pull request](#submitting-a-pr)
 - [Requesting a new feature](#requesting-a-new-feature)


## Reporting a bug
Before submitting a bug report, please make sure to check:

- [Search existing Round Sync N issues](https://github.com/xiumuzidiao0/Round-Sync-N/issues?q=is%3Aissue)
- [Upstream Round Sync repository](https://github.com/newhinton/Round-Sync)
- [rclone documentation](https://rclone.org/) & [rclone forum](https://forum.rclone.org/)

When filing a new bug report, please include:
 - App version (About -> App version, e.g. `2.5.6-DEBUG`)
 - Android version, device model, and screen type (phone/tablet)
 - Exact reproduction steps
 - Redacted `rclone.conf` (remove passwords, tokens, keys, secrets)
 - Relevant rclone log from `Android/data/io.github.xiumuzidiao0.roundsyncn/files/logs/log.txt` (with Settings > Logging > Log rclone errors enabled)


## Localizing Round Sync N
 - Edit [app/src/main/res/values/strings.xml](https://github.com/xiumuzidiao0/Round-Sync-N/blob/master/app/src/main/res/values/strings.xml) or the target `values-<locale>/strings.xml` file.
 - Skip any string marked with `translatable="false"`, preserve format placeholders (`%1$s`, `%1$d`), and submit a Pull Request.


## Developing
Prerequisites:
- Go **1.26+** installed and in your `PATH`
- **JDK 17** installed and in your `PATH`
- Android SDK command-line tools + NDK `25.2.9519653` (specified in `gradle.properties`)

Build & test commands:

```sh
# Run unit tests
./gradlew :app:testOssDebugUnitTest -x :rclone:buildAll

# Run Android Lint
./gradlew :app:lintOssDebug -x :rclone:buildAll

# Build debug APK
./gradlew assembleOssDebug
```


## Submitting a PR
1. Keep PRs focused with a clear description of changes and test coverage.
2. Ensure `:app:testOssDebugUnitTest` and `:app:lintOssDebug` pass cleanly before opening the PR.
3. Preserve existing GPLv3 headers and attribution notices in modified files.


## Requesting a new feature
When opening a feature request, please include:
- Whether you checked existing Round Sync N issues
- What workflow or problem you are trying to solve (e.g. Dual-Pane, protocol setup, backup/sync)
- The app version you are using
