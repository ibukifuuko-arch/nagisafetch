# NagisaFetch for Android

Material Design 3 Android client for NagisaFetch. The app is a native Java + Android Views project; it does not bundle character artwork or dialogue. Users can provide their own portrait and local scene dialogue.

## Current source version

- version `0.6.0` / versionCode `10`
- package `cool.ibukifuuko.nagisafetch`
- min SDK 26, compile/target SDK 35
- JDK 17, Gradle 8.10.2, Material Components 1.12.0
- dynamic foreground refresh for memory, battery, storage, uptime, thermal state and CPU data when available
- optional user-selected ordinary, Shizuku or Root read-only sampling with automatic foreground reconnect for previously authorized sessions
- MD3 settings sheets, four color themes, light/dark/system appearance, portrait and scene-dialogue customization


## Offline SoC lookup

[The bundled catalog](app/src/main/assets/soc.json) maps platform IDs to display names without a network connection. For example, `8750` and `SM8750-AB` resolve to Snapdragon 8 Elite. A known conflicting manufacturer blocks the numeric shortcut. Shared IDs such as `MT6878` identify a family, not an exact retail suffix. Unknown chips keep their reported codes.

In **设置 → 监测与权限 → SoC 识别库**, tap **检查更新** to fetch [the public CNB catalog](https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/android/app/src/main/assets/soc.json). The optional HTTPS download needs the Internet permission; it sends no hardware readings. A newer valid catalog is cached privately, not installed as code. If the download fails, the current local table is retained. **恢复内置库** discards a downloaded update.

For contributions, add a canonical uppercase ID under `models` and any unambiguous alternative under `aliases`. Raise the positive integer `revision` for each data update. Keep `schema` at 1 and preserve the bundled IDs and aliases. Use UTF-8 JSON up to 256 KiB, without scripts or paths. Matching tests are in [SocCatalogTest.java](checks/SocCatalogTest.java).

## Versioning and release line

This Android client has its own release line. The current CLI release in the repository root is `1.1.3`, while this app is `0.6.0`; those numbers intentionally do not match.

- CLI release: `1.1.3`
- Android release: `0.6.0`
- recommended Android tag: `android-v0.6.0`
- recommended Android release title: `NagisaFetch for Android 0.6.0`

Do not publish the Android APK as `v1.1.3`, because that name belongs to the CLI line. This separation keeps PyPI packages, command-line changelogs, Android APKs and future Android releases independently understandable.

## Build

Open this directory in Android Studio, sync the project, and run the `app` configuration. A local ARM64 Debian build can use the existing Maple Code environment with JDK 17 and Android SDK 35. Do not distribute debug-signed APKs as production releases.

Root sampling is optional and uses fixed read-only paths. After selection, returning to the foreground can trigger another connection attempt. Whether an authorization dialog appears depends on the device permission manager.
