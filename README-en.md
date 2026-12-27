# PixivReader

<p align="center">
  <em>An unofficial Pixiv client for Android</em>
</p>

**English | [简体中文](./README.md)**

Android, Windows and Linux use the same Compose Multiplatform screens. The [desktop preview](./multiplatform/README.md) follows the Android tablet layout. Desktop packages build independently and ship alongside the APKs on GitHub Releases. The feature list below applies to Android.

> 🌐 **Release site**: <https://nichijoux.github.io/Pixiv-Reader-MD3/> — APK downloads, setup guide and phone/tablet screenshots.

> ⚠️ This is an **unofficial** third-party client, not affiliated with Pixiv Inc. All illustrations, manga and novel works remain copyrighted by their respective creators or Pixiv. Use at your own risk regarding account security (e.g. Pixiv rate-limit/risk-control on third-party clients, OAuth login restrictions). Please comply with Pixiv's Terms of Service.

## Screenshots

<p align="center">
  <img src="docs/assets/screens/phone-home.png" width="180" alt="Home feed">
  <img src="docs/assets/screens/phone-ranking.png" width="180" alt="Manga rankings">
  <img src="docs/assets/screens/phone-discover.png" width="180" alt="Discover page">
  <img src="docs/assets/screens/phone-illust.png" width="180" alt="Illustration detail">
  <img src="docs/assets/screens/phone-reader.png" width="180" alt="Novel reader">
  <img src="docs/assets/screens/tablet-novel.png" width="400" alt="Novel detail split view on tablet">
</p>

## Features

- **Illustrations / Manga**: waterfall feed (custom portrait/landscape columns & compact image-only cards), tiered thumbnail & detail/viewer image quality settings, artwork detail (Hero cover transitions, horizontal swipe to prev/next artwork in feed, bookmarked-by users list & pull-up original-aspect related works waterfall), fullscreen viewer (pinch-to-zoom, pull-down to dismiss, volume-key paging, scrubber thumbnail preview), ugoira playback & export (**MP4 video / ZIP frame pack**), manga series details, related artists tab on profiles, rankings (day / week / month / male / female / rookie / R-18 sections with slide-to-switch + infinite pagination).
- **Novels**: online reading (progress memory, curl/slide/scroll paging, 4 independent themes, dual-page layout, Simplified/Traditional Chinese conversion & home "Continue Reading"), default display language filter (All / Chinese only / Japanese only), novel rankings, open local **TXT / EPUB / Markdown** files from the Novels tab and resume by selecting the same file; downloaded novels also appear in Continue Reading for offline access, paragraph-by-paragraph body translation with bilingual and translation-only views (uses the chosen provider after confirmation; keeps original reading progress), export (**TXT / EPUB / Markdown / PDF / DOCX**).
- **Discover / Ecosystem**: illustration / novel / user search with saved searches and trending tags, **SauceNAO reverse image search** (local picker & Android Share sheet `image/*`), pixivision features, illustrator / AI / era / wallpaper rankings; native **FANBOX** (home/posts + WebView fallback) and **pixiv COMIC** (updates/rankings/search & free chapter reader); DMs open in the system browser.
- **Watchlist**: follow novel / manga series, series detail pages, watchlist management (novel / manga sections + inline unfollow).
- **Comments**: text comments + text emoji + pixiv stamps, floating dual-capsule input & emoji panel, spam/promo comment filtering with custom keyword/regex rules; delete your own comments.
- **Accounts & Network**: **multi-account storage and one-tap switching** (with per-account cache isolation and automatic cancellation of previous account's downloads), **OAuth PKCE & Refresh Token sign-in**; in-app **Network** settings supporting Default network, **manual proxy (HTTP / SOCKS)**, **image mirror host**, and a 3-endpoint connection test.
- **History / Read Later / Mute & Privacy**: browsing & search history; global Safe Mode (hide R-18) & hide AI-generated works toggles; unified long-press card menu (add to Read Later, mute work/tag, bookmark editor, download & share); biometric/screen-lock **App Lock** and hide-in-recents privacy screen.
- **Downloads & Backup**: illustration / multi-page / novel export, offline viewing and page resume for downloaded illustrations and manga, per-artist illust folders & custom file naming templates, creator batch downloads & multi-select batch downloads in Bookmarks and Search via WorkManager, status filtering & search, system progress notifications with **Android 16 Live Updates**, and retry; local **JSON backup import/export** (excluding credentials).
- **Bookmarks / Favorites / Follows**: private-bookmark-by-default toggle, long-press heart bookmark editor (public / private & tag editing); long-press on creator profiles for private follow.
- **Personalization & Home Screen**: Material 3 Expressive motion, dark mode + dynamic color + color-accent style toggle, dual-style auto-hiding bottom bar (docked / floating capsule with finger-tracking sliding indicator & midway preview), in-app **简体中文 / 繁體中文 / English / 日本語** language switch, system-following or custom font scale; configurable home-screen widgets, **scheduled auto-wallpaper**, and app launcher shortcuts.
- **Tablets and split screen** — Search, Bookmarks, History and Read Later keep the list alongside the selected work in wide windows. Narrowing the window keeps the detail open, and Back restores the list. Settings shows categories alongside content. The novel reader overlays the chapter list without changing the text width or reading position. Paged and simulated page turns switch to a single page when the window width or font size requires it.
- **Misc**: per-account home feed snapshot (instant cold start, offline browsing), in-app update check (**Stable / Pre-release** channels) with streaming APK download & installer launch, cross-version summaries and [offline release history](./changelogs/README.md), spotlight onboarding tour, `pixiv://` deep links & Android Share sheet support.

## Tech Stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.4 |
| UI | Jetpack Compose and Compose Multiplatform (Material 3 Expressive) |
| Architecture | Single Activity + Compose Navigation (type-safe routes), MVVM |
| DI | Hilt |
| Data | Room (v10), DataStore (startup prefs & JSON backup snapshot), MMKV (multi-account sessions) |
| Network | Retrofit / OkHttp / Gson (`lib:pixivapi` is a vendored pixiv API wrapper) |
| Background | WorkManager (downloads, exports, auto-wallpaper, widget refresh) |
| Parsing | jsoup, PDFBox (PDF export), Kotlin Chinese script conversion with official BYVoid/OpenCC dictionaries |
| Images / Interaction | Coil (automatic Referer & mirror rewrite), Telephoto (gallery-grade zoom), Reveal (spotlight tour) |

Features declare their dependencies directly and cannot depend on one another. The Android modules `core/data`, `core/detail` and `core/download` manage repositories, detail state and downloads. `core/novel` parses documents. `core/datastore` manages preferences and backup snapshots. `core/ui`, `core/comment` and `core/ranking` connect the shared UI to Android state, image loading and native input. The `app` module owns navigation, App Lock, widgets and wallpaper scheduling.

The Android and desktop builds compile [seven shared modules](./multiplatform/README.md#三端共用的源码) directly. `models` and `labels` supply data and localized strings. `interaction` coordinates writes and drafts across screens. `components` contains the theme, adaptive navigation, cards and dialogs. `browseui`, `libraryui` and `readerui` contain screens for browsing, account management, settings, downloads and reading. Android retains its activity, ViewModels, accounts, storage and background work.

## Build

- **Requirements**: Android 8.0 (API 26)+; JDK 21; Gradle 9.7.1 (wrapper).
- Command-line build (Windows, no Android Studio):

```powershell
# Set JDK (adjust to your local path)
$env:JAVA_HOME = "C:\Users\<user>\.jdks\jbr-21.0.11"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

# Quick compile (recommended sanity check)
.\gradlew.bat checkModuleDependencies :app:compileDebugKotlin --console=plain

# Build Debug APKs for arm64-v8a and x86_64
.\gradlew.bat :app:assembleDebug --console=plain

# Build the armeabi-v7a Debug APK separately
.\gradlew.bat :app:assembleDebug -Pv7aOnly=true --console=plain

# Android unit tests and shared module host tests
.\gradlew.bat testDebugUnitTest :core:models:testAndroidHostTest :core:interaction:testAndroidHostTest :core:components:testAndroidHostTest `
    :core:browseui:testAndroidHostTest :core:libraryui:testAndroidHostTest :core:readerui:testAndroidHostTest --console=plain

# Source checks and Android Lint
python -B scripts/check_android_sources.py
python -B scripts/check_android_compat.py
python -B scripts/check_multiplatform_sources.py
.\gradlew.bat lintDebug --continue --max-workers=3

# UI, navigation and Room migration tests on a dedicated test device or emulator
.\gradlew.bat :app:connectedDebugAndroidTest :core:database:connectedDebugAndroidTest `
    :feature:discover:connectedDebugAndroidTest :feature:reader:connectedDebugAndroidTest :feature:user:connectedDebugAndroidTest
```

The convention plugins in `build-logic` configure Android libraries, Compose, Hilt and feature modules. Pull requests run these checks and verify the exported Room schemas in `core/database/schemas`.

## Releases

Pushing a version tag from the table below starts the [release workflow](.github/workflows/release-apk.yml). Android, Windows and Linux build in parallel. Once all checks pass, one GitHub Release includes eight packages, the release history (`history.json`) and checksums (`SHA256SUMS.txt`). Branch pushes and manual desktop checks do not publish releases.

| Platform | Downloads |
|---|---|
| Android | APKs for `arm64-v8a`, `armeabi-v7a` and `x86_64` |
| Windows x64 | EXE and MSI installers, portable ZIP |
| Linux x64 | DEB installer and portable TAR.GZ, tested on Ubuntu 24.04 |

| Example tag | Release type |
|---|---|
| `v0.6.5` | Stable release, marked Latest |
| `v0.6.5-alpha.1` | Alpha prerelease |
| `v0.6.5-beta.1` | Beta prerelease |
| `v0.6.5-rc.1` | RC prerelease |

Prereleases are marked **Pre-release** and can be downloaded from GitHub Releases for testing. In-app update checks default to stable releases and can be switched to the pre-release channel in **About & Updates**. Tags must use `vX.Y.Z` or `vX.Y.Z-alpha.N` / `-beta.N` / `-rc.N`, with a major version of 0–209, minor and patch versions of 0–99, and a prerelease number `N` of 1–99, without extra leading zeros. The calculated `versionCode` must also stay within Android's limit of 2,100,000,000.

Write only the current release notes in `CHANGELOG.md`. Stable releases cover all changes since the last stable tag; previews cover the delta since the last tag. The archiver (Python 3, standard library) produces `changelogs/<tag>.md`, a [history index](./changelogs/README.md) with starting-version links, and `history.json`. Commit them with the release notes before tagging:

```bash
TAG=vX.Y.Z-beta.N  # Replace with the actual new tag
python scripts/archive_changelog.py "$TAG"
python scripts/archive_changelog.py "$TAG" --check
# Commit the code, CHANGELOG.md and changelogs/ before continuing:
git tag "$TAG"
git push origin "refs/tags/$TAG"
```

Ordinary Android builds need neither Python nor network access to collect release notes. CI checks the archive before building and compares `assets/history.json` in each APK with the Release attachment. If the history request fails, the current release notes remain available; older clients can open the history index directly at the release tag without waiting for a website deployment.

Use `v0.6.5-beta.2` for the next test build and push `v0.6.5` when ready for a stable release. APK `versionName` retains the prerelease suffix. `versionCode` uses `(X × 10000 + Y × 100 + Z) × 1000 + S`, where `S` is `N` / `100 + N` / `200 + N` for Alpha/Beta/RC and `999` for stable releases, allowing upgrades from an older stable release through subsequent prereleases to the matching stable release.

The release workflow runs `:app:assembleRelease` twice with the same version and signing configuration.

| Build option | Target ABIs | MMKV | APK output directory |
|---|---|---|---|
| Default | `arm64-v8a`, `x86_64` | 2.x | `app/build/outputs/apk/` |
| `-Pv7aOnly=true` | `armeabi-v7a` | 1.3.x LTS | `app/build/v7a/outputs/apk/` |

MMKV 2.x only ships 64-bit native libraries. Before publishing, CI checks each APK for the expected version, release history, Chinese script rules and license, `libmmkv.so`, and native library architecture. It also checks ZIP alignment and verifies 16 KB ELF load segment alignment for all 64-bit libraries.

Stable releases and prereleases share the repository secrets `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`. Without signing credentials, the APKs are unsigned and cannot be installed directly.

## Chinese script dictionaries

The reader and novel export share a Kotlin converter in `core:novel`. It uses the default [BYVoid/OpenCC](https://github.com/BYVoid/OpenCC) CLI settings for `s2t` and `t2s`, normalizing compatibility characters and selecting the longest phrase before falling back to individual characters. It loads the bundled indexes on demand and works offline without JNI or a local list of exceptions.

To update the dictionaries, verify the [official release](https://github.com/BYVoid/OpenCC/releases), update the version and SHA-256 in [sync_opencc.py](scripts/sync_opencc.py), run `python scripts/sync_opencc.py` and commit the generated `.bin` files with the script. Run `python scripts/sync_opencc.py --check` to verify the indexes. Both commands accept `--archive` for a previously downloaded official resource ZIP.

## Attribution

- Carbo Kuo and the OpenCC contributors maintain the dictionaries under [Apache-2.0](core/novel/src/main/resources/opencc/LICENSE.txt).
- Inspired by **[Pixiv-Shaft](https://github.com/CeuiLiSA/Pixiv-Shaft) (GPL-2.0)** and the pixiv client ecosystem; parts of the API wrapper / login flow derive from or reference it.
- Third-party dependencies retain their own licenses: `lib:pixivapi` (vendored pixiv API wrapper, upstream source), `pixiv-login`, Room, MMKV, Coil, PDFBox, etc.

## License

This project is licensed under **GPL-2.0** (see [LICENSE](./LICENSE)).
Third-party dependencies retain their own licenses; please verify the terms of `lib:pixivapi` (vendored pixiv API wrapper) and `pixiv-login` before publishing.

---

*For learning purposes only. Please respect the creators and Pixiv's rights; do not use for commercial purposes.*
