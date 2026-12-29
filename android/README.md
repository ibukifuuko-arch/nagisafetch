# NagisaFetch for Android

Material Design 3 Android client for NagisaFetch. The app is a native Java + Android Views project; it does not bundle character artwork or dialogue. Users can provide their own portrait and local scene dialogue.

## Current release

- version `0.5.2` / versionCode `9`
- package `cool.ibukifuuko.nagisafetch`
- min SDK 26, compile/target SDK 35
- JDK 17, Gradle 8.10.2, Material Components 1.12.0
- dynamic foreground refresh for memory, battery, storage, uptime, thermal state and CPU data when available
- optional user-selected ordinary, Shizuku or Root read-only sampling with automatic foreground reconnect for previously authorized sessions
- MD3 settings sheets, four color themes, light/dark/system appearance, portrait and scene-dialogue customization


## Versioning and release line

This Android client has its own release line. The current CLI release in the repository root is `1.1.3`, while this app is `0.5.2`; those numbers intentionally do not match.

- CLI release: `1.1.3`
- Android release: `0.5.2`
- recommended Android tag: `android-v0.5.2`
- recommended Android release title: `NagisaFetch for Android 0.5.2`

Do not publish the Android APK as `v1.1.3`, because that name belongs to the CLI line. This separation keeps PyPI packages, command-line changelogs, Android APKs and future Android releases independently understandable.

## Build

Open this directory in Android Studio, sync the project, and run the `app` configuration. A local ARM64 Debian build can use the existing Maple Code environment with JDK 17 and Android SDK 35. Do not distribute debug-signed APKs as production releases.

The Root sampler is opt-in, foreground-only, and limited to fixed read-only paths. First-time authorization remains an explicit user action.
