# PixivReader

<p align="center">
  <strong>Android · Windows · Linux</strong><br>
  用 Material 3 浏览 Pixiv 插画、漫画与小说
</p>

**[English](./README-en.md) | 简体中文**

**[下载 Android APK](https://github.com/nichijoux/Pixiv-Reader-MD3/releases/latest) · [查看全部发行包](https://github.com/nichijoux/Pixiv-Reader-MD3/releases) · [桌面版安装与构建](./multiplatform/README.md) · [在线预览](https://nichijoux.github.io/Pixiv-Reader-MD3/)**

在手机上从排行榜找到喜欢的画师，把漫画下载到本地，或从上次读到的段落继续看小说。平板和桌面共用 Compose 宽屏布局，打开作品时可以把列表留在左侧。

| 平台 | 选择安装包 | 使用提示 |
| --- | --- | --- |
| Android 8.0+ | 大多数手机和平板选文件名以 `-arm64-v8a.apk` 结尾的安装包 | 支持后台下载、系统分享和桌面小组件 |
| Windows x64 测试版 | EXE、MSI 或便携 ZIP | 完整解压 ZIP 后运行 `PixivReader.exe` |
| Linux x64 测试版 | Ubuntu 24.04 选 DEB，便携版选 TAR.GZ | 在图形会话中启动，保留执行权限 |

桌面包尚未正式签名，部分版本仅提供 APK。桌面端可在登录页选择「网络设置 → 离线使用」，按 **Ctrl+O** 打开本地 EPUB、TXT 或 Markdown。Linux 的真实账号登录与写入仍待验证。

> ⚠️ 本项目为**非官方**第三方客户端，与 Pixiv Inc. 无关。所有插画、漫画、小说作品版权归原作者或 Pixiv 所有。使用本应用产生的账号风险（如 Pixiv 对第三方客户端的风控、OAuth 登录限制等）由使用者自行承担，请遵守 Pixiv 服务条款。

## 界面预览

以下三张 1280 × 800 原图来自项目的 Compose 自动化测试，使用离线示例数据。点击图片可查看原尺寸。

**Android 16 平板 · 左侧浏览作品，右侧查看详情和悬浮操作栏**

[![Android 16 平板双栏详情](docs/assets/screens/android-detail-actions.png)](docs/assets/screens/android-detail-actions.png)

| Windows · 侧栏导航与首页推荐 | Linux · 阅读器设置 |
| --- | --- |
| [![Windows 首页](docs/assets/screens/windows-home-rail.png)](docs/assets/screens/windows-home-rail.png) | [![Linux 阅读器](docs/assets/screens/linux-reader-settings.png)](docs/assets/screens/linux-reader-settings.png) |

[TabletScreenUiTest](app/src/androidTest/java/com/pixiv/reader/app/TabletScreenUiTest.kt) 在 Android 16 模拟器捕获平板节点。[WindowFlowTest](multiplatform/desktopApp/src/test/kotlin/com/pixiv/reader/desktop/WindowFlowTest.kt) 分别在 Windows 和 WSL Ubuntu 使用 ImageComposeScene 离屏渲染，Linux 使用 Skiko 软件渲染。

### Android 手机

<p align="center">
  <img src="docs/assets/screens/phone-home.png" width="180" alt="首页推荐流">
  <img src="docs/assets/screens/phone-ranking.png" width="180" alt="漫画排行榜">
  <img src="docs/assets/screens/phone-discover.png" width="180" alt="发现页">
  <img src="docs/assets/screens/phone-illust.png" width="180" alt="插画详情页">
  <img src="docs/assets/screens/phone-reader.png" width="180" alt="小说阅读器">
</p>

## 功能

以下介绍 Android 版。桌面测试版的快捷键、支持范围和已知限制见[桌面说明](./multiplatform/README.md)。

- **插画 / 漫画**：瀑布流浏览（支持竖屏/横屏自定义列数与纯图紧凑卡片）、分级缩略图与原图画质设置、作品详情（Hero 封面过渡、列表内左右横滑切图、收藏用户列表与底部「二段上滑」原比例相关作品瀑布流）、全屏查看器（捏合缩放、单指下拉关闭、音量键翻页、页码缩略图预览）、ugoira 动态插画播放与导出（**MP4 视频 / ZIP 帧包**）、漫画系列详情、画师主页相似画师推荐、排行榜（日 / 周 / 月 / 男性向 / 女性向 / 新人 / R-18 滑动切段 + 触底分页）。
- **小说**：在线阅读（进度记忆、仿真/滑动/滚动翻页、四套独立配色、双页布局、简繁转换与首页「继续阅读」）、小说默认显示语言筛选（全部 / 仅中文 / 仅日语）、小说排行榜、从小说页打开本地 **TXT / EPUB / Markdown**，重选同一文件可续读；已下载小说也可从「继续阅读」离线打开、阅读器正文可按段翻译并切换双语对照或纯译文（确认后使用已选翻译服务，不改变原文进度）、导出（**TXT / EPUB / Markdown / PDF / DOCX**）。
- **发现 / 生态**：插画 / 小说 / 用户检索、常用搜索保存与热门标签、**SauceNAO 以图搜源**（本地选图与系统相册分享直达）、pixivision 特辑、画师榜 / AI 榜 / 年代榜 / 壁纸榜；**FANBOX**（原生主页/帖子 + WebView 回退）与 **pixiv COMIC**（原生更新/排行/搜索与免费章节阅读）；私信跳转系统浏览器。
- **追更**：小说 / 漫画系列追更、系列详情页、追更管理（小说 / 漫画分段 + 行内取消）。
- **评论**：文本评论 + 文字表情 + pixiv 贴纸（stamp），悬浮双胶囊输入与表情面板，支持垃圾/引流评论过滤与自定义正则规则，可删除自己的评论。
- **账号与网络**：支持**多账号保存与一键切换**（切换时自动隔离缓存并中止旧账号下载）、**OAuth PKCE / Refresh Token 登录**；「我的 → 网络」支持默认网络、**手动代理（HTTP / SOCKS）**、**图床镜像域名**及三站点一键连接测试。
- **历史 / 稍后再看 / 屏蔽与隐私**：浏览历史与搜索历史；全局「安全模式（隐藏 R-18）」与「过滤 AI 生成作品」开关；统一卡片长按菜单（加入稍后再看、屏蔽作品、按标签屏蔽、收藏设置、原图下载与分享）；应用锁（生物识别/锁屏密码）与后台隐私保护。
- **下载与备份**：插画 / 分页 / 小说导出、已下载插画与多页漫画可直接离线查看并记住页码、插画按画师分目录与自定义命名模板、用户作品批量下载及收藏夹/搜索结果多选批量下载，WorkManager 后台任务、下载管理状态筛选与检索、系统进度通知与 **Android 16 实况胶囊（Live Updates）**、失败重试；支持本地 **JSON 备份导入/导出**（不含登录态）。
- **收藏 / 关注 / 书签**：默认私密收藏开关、卡片红心长按收藏编辑器（公开 / 私密与标签编辑），用户主页支持长按私密关注。
- **个性化与桌面**：Material 3 Expressive 动效、深色模式 + 动态取色 + 彩色风格开关、双样式自动隐藏底栏（贴边栏 / 悬浮胶囊，支持指示器跟手滑动与半途预览）、应用内 **简体中文 / 繁体中文 / English / 日本語** 语言切换、跟随系统或自定义字号缩放；桌面小组件数据源配置、**定时自动换壁纸**与桌面长按快捷方式。
- **平板与分屏**　宽窗下搜索、收藏、历史和稍后再看保留列表并在右侧打开作品。缩窄后仍显示当前详情，返回可回到原列表。设置分类与内容并排显示。小说阅读器的目录浮在正文上方，开合时保持正文宽度和阅读位置。分页与仿真模式会按窗口宽度和字号自动退回单页。
- **其他**：按账号隔离的首页信息流快照（冷启动秒开、断网可离线浏览）、应用内更新检查（支持**正式版 / 预发布版**更新通道）与流式下载 APK 自动安装、跨版本更新摘要与[离线更新历史](./changelogs/README.md)、实景聚光灯引导、`pixiv://` 深链与系统分享直达。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Kotlin 2.4 |
| UI | Jetpack Compose、Compose Multiplatform（Material 3 Expressive） |
| 架构 | 单 Activity + Compose Navigation（类型安全路由），MVVM |
| DI | Hilt |
| 数据 | Room（v10）、DataStore（启动偏好与 JSON 备份快照）、MMKV（多账号会话） |
| 网络 | Retrofit / OkHttp / Gson（`lib:pixivapi` 为 vendor 的 pixiv API 封装模块） |
| 后台 | WorkManager（下载、导出、定时换壁纸、小组件刷新） |
| 解析 | jsoup、PDFBox（PDF 导出）、Kotlin 简繁转换（BYVoid/OpenCC 官方词典） |
| 图片 / 交互 | Coil（自动 Referer 与镜像重写）、Telephoto（相册级缩放）、Reveal（实景聚光灯引导） |

各功能模块独立声明依赖，禁止相互引用。Android 的 `core/data`、`core/detail`、`core/download` 分别负责业务仓库、详情状态和下载调度，`core/novel` 负责文档解析，`core/datastore` 管理偏好与备份。`core/ui`、`core/comment` 和 `core/ranking` 把共享界面接到 Android 的状态、图片加载和原生输入。`app` 装配导航、应用锁、桌面小组件与自动壁纸。

Android 和桌面工程直接编译同一套[七个共享模块](./multiplatform/README.md#三端共用的源码)。`models`、`labels` 提供模型与多语言文案，`interaction` 管理跨页写操作和草稿，`components` 提供主题、自适应导航、卡片和弹窗。`browseui`、`libraryui`、`readerui` 分别承载浏览、个人中心与设置、阅读器等业务界面。Android 保留原有 Activity、ViewModel、账号、存储与后台任务。

## 构建

- **环境要求**：Android 8.0（API 26）及以上；JDK 21；Gradle 9.7.1（wrapper）。
- 命令行构建（Windows，无 Android Studio）：

```powershell
# 设置 JDK（按本机路径修改）
$env:JAVA_HOME = "C:\Users\<user>\.jdks\jbr-21.0.11"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

# 快速编译（推荐验证手段）
.\gradlew.bat checkModuleDependencies :app:compileDebugKotlin --console=plain

# 构建 arm64-v8a 和 x86_64 的 Debug APK
.\gradlew.bat :app:assembleDebug --console=plain

# 单独构建 armeabi-v7a 的 Debug APK
.\gradlew.bat :app:assembleDebug -Pv7aOnly=true --console=plain

# Android 单测及共享模块宿主测试
.\gradlew.bat testDebugUnitTest :core:models:testAndroidHostTest :core:interaction:testAndroidHostTest :core:components:testAndroidHostTest `
    :core:browseui:testAndroidHostTest :core:libraryui:testAndroidHostTest :core:readerui:testAndroidHostTest --console=plain

# 源码检查和 Android Lint
python -B scripts/check_android_sources.py
python -B scripts/check_android_compat.py
python -B scripts/check_multiplatform_sources.py
.\gradlew.bat lintDebug --continue --max-workers=3

# 使用测试设备或模拟器验证界面、导航和 Room 迁移
.\gradlew.bat :app:connectedDebugAndroidTest :core:database:connectedDebugAndroidTest `
    :feature:discover:connectedDebugAndroidTest :feature:reader:connectedDebugAndroidTest :feature:user:connectedDebugAndroidTest
```

`build-logic` 中的约定插件统一配置 Android 库、Compose、Hilt 和功能模块。拉取请求会运行质量检查，并校验 `core/database/schemas` 中的 Room 结构快照。

## 发布

推送下列版本标签后，[发布工作流](.github/workflows/release-apk.yml) 会并行构建 Android、Windows 和 Linux。三端检查全部通过后，同一个 GitHub Release 会提供 8 个包、更新历史 `history.json` 和校验清单 `SHA256SUMS.txt`。普通分支推送和手动桌面检查不会发布版本。

| 平台 | 下载文件 |
|---|---|
| Android | `arm64-v8a`、`armeabi-v7a`、`x86_64` 三种 APK，按设备架构选择 |
| Windows x64 | EXE 或 MSI 安装包，另有 ZIP 便携包 |
| Linux x64 | DEB 安装包或 TAR.GZ 便携包，已在 Ubuntu 24.04 验证 |

| tag 示例 | 发布类型 |
|---|---|
| `v0.6.5` | 正式版，设为 Latest |
| `v0.6.5-alpha.1` | Alpha 预发布版 |
| `v0.6.5-beta.1` | Beta 预发布版 |
| `v0.6.5-rc.1` | RC 预发布版 |

预发布版会标记为 **Pre-release**，可在 GitHub Releases 下载测试；应用内更新默认检查正式版，也可在「关于与更新」切换为预发布版通道。tag 格式为 `vX.Y.Z` 或 `vX.Y.Z-alpha.N` / `-beta.N` / `-rc.N`，主版本号范围为 0–209，次版本号与修订号为 0–99，预发布序号 `N` 为 1–99，均不允许多余的前导零；计算出的 `versionCode` 还须不超过 Android 上限 2,100,000,000。

发版前只编写根目录 `CHANGELOG.md`：正式版汇总上一个正式版以来的最终变化，预发布版仅写上个 tag 以来的增量。运行归档脚本（Python 3，标准库）生成 `changelogs/<tag>.md`、可选起始版本的 [历史目录](./changelogs/README.md) 和 `history.json`。将它们与本版说明一并提交后再打 tag。例如：

```bash
TAG=vX.Y.Z-beta.N  # 替换为实际的新 tag
python scripts/archive_changelog.py "$TAG"
python scripts/archive_changelog.py "$TAG" --check
# 提交本版代码、CHANGELOG.md 和 changelogs/，再执行：
git tag "$TAG"
git push origin "refs/tags/$TAG"
```

日常 Android 构建无需 Python，也不请求网络来收集日志。发布工作流在构建前核对归档，确保每个 APK 中的 `assets/history.json` 与 Release 附件相同。更新提示下载失败时仍可查看本版说明；旧客户端可点正文中的历史链接直接查看该 tag 的目录，无需等待网站部署。

后续测试递增为 `v0.6.5-beta.2`，验证完成后推送 `v0.6.5` 发布正式版。APK 的 `versionName` 保留预发布后缀，`versionCode` 使用 `(X × 10000 + Y × 100 + Z) × 1000 + S`，其中 Alpha/Beta/RC 的 `S` 分别为 `N` / `100 + N` / `200 + N`，正式版为 `999`，支持从旧正式版依次覆盖安装到后续预发布版与同版本正式版。

发布工作流执行两次 `:app:assembleRelease`，两次使用相同的版本号和签名配置。

| 构建参数 | 目标 ABI | MMKV | APK 输出目录 |
|---|---|---|---|
| 默认 | `arm64-v8a`、`x86_64` | 2.x | `app/build/outputs/apk/` |
| `-Pv7aOnly=true` | `armeabi-v7a` | 1.3.x LTS | `app/build/v7a/outputs/apk/` |

MMKV 2.x 只提供 64 位原生库。发布前，工作流核对三个 APK 的版本、更新历史、简繁规则与许可、`libmmkv.so` 和原生库架构，并检查 APK 的 ZIP 对齐和所有 64 位原生库的 16 KB ELF 加载段对齐。

正式版与预发布版共用仓库 Secrets 中的 `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`。未配置签名时生成的 APK 无法直接安装。

## 简繁词典

阅读器和小说导出共用 `core:novel` 的 Kotlin 转换器。它按 [BYVoid/OpenCC](https://github.com/BYVoid/OpenCC) 的 `s2t`、`t2s` 默认命令行配置处理兼容字、最长词组和单字。应用按需读取仓库内的词典索引，无需 JNI、运行时联网或手工维护补充词表。

升级词典时，核对[官方发布包](https://github.com/BYVoid/OpenCC/releases)，更新 [sync_opencc.py](scripts/sync_opencc.py) 中的版本和 SHA-256，运行 `python scripts/sync_opencc.py` 并一同提交生成的 `.bin`。运行 `python scripts/sync_opencc.py --check` 可复核索引。两条命令都支持用 `--archive` 指定已下载的官方资源 ZIP。

## 致谢 / Attribution

- OpenCC 词典由 Carbo Kuo 和项目贡献者维护，遵循 [Apache-2.0](core/novel/src/main/resources/opencc/LICENSE.txt)。
- 受 **[Pixiv-Shaft](https://github.com/CeuiLiSA/Pixiv-Shaft)（GPL-2.0）** 及 pixiv 客户端生态启发，部分 API 封装/登录思路源自/参考该生态。
- 第三方依赖各自遵循其许可证：`lib:pixivapi`（vendor 的 pixiv API 封装，上游源码）、`pixiv-login`、Room、MMKV、Coil、PDFBox 等。

## License

本项目遵循 **GPL-2.0**（见 [LICENSE](./LICENSE)）。
第三方依赖各自遵循其许可证，发布前请核实 `lib:pixivapi`（vendor 的 pixiv API 封装）与 `pixiv-login` 的条款。

---

*本项目仅供学习交流。请尊重作者与 Pixiv 的权益，勿用于商业用途。*
