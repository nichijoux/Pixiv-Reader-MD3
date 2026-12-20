# AGENTS.md

Pixiv Reader — Android (Kotlin + Jetpack Compose + Hilt + Room) 客户端。Windows 环境、命令行构建、无 Android Studio。

## 文件修改规则（重要）

- **txt/md/json/yaml/xml/csv 等文本文件禁止 shell 改写**，用 edit/write 工具。
- 代码注释用中文；命名按 `数据层 / 状态 / UI` 分包。
- 改文件前先 read；不整文件重写。
- 先查调用方，只改任务相关内容，保留用户改动。未经要求不升级依赖、不改签名配置。
- 清理时核对反射、注入、资源、测试与历史兼容入口。禁止用 `@Suppress` 掩盖问题，或为通过构建删除测试、削弱断言。
- 本文件只保留规则、关键入口和兼容约束。修改后用 `(Get-Item AGENTS.md).Length` 检查 UTF-8 字节数，控制在 16,000 字节以内。

## 构建与验证

在项目根目录使用 PowerShell 和 JDK 21。按需检查，见 `.github/workflows/android-checks.yml`。

```powershell
.\gradlew.bat checkModuleDependencies :app:compileDebugKotlin
.\gradlew.bat testDebugUnitTest
python -B scripts/check_android_sources.py
.\gradlew.bat lintDebug --continue --max-workers=3
git diff --check
```

- 单模块测试如 `.\gradlew.bat :core:ui:testDebugUnitTest`。设备测试需测试设备或模拟器，打包成功不能代替运行结果。
- 交付时说明已验证的范围、失败或未执行的检查。

## 模块架构（依赖方向硬约束）

```
app → feature/* → core（app 也可直接依赖 core）
detail → data、ui、network、database、common
data、download → network、database、common
comment → detail、ui、network、datastore、common
ranking → ui、common    ui → network、common
network → database、novel、common、lib:pixivapi
database、datastore → common → lib:pixivapi
```

- 模块以 `settings.gradle.kts` 为准。`core:novel` 供 network、小说与阅读器解析文档。**禁止 feature 互依、core 依赖 feature 和循环依赖**。共享逻辑下沉 core，`checkModuleDependencies` 已接入 `:app:check`。
- 含 ViewModel 的 feature 使用 `pixiv.android.feature`（`build-logic` 统一 Compose、Hilt、KSP、协程）。按实际使用显式声明 `implementation`，不要通过 `core:ui` 导出 network，或通过 network 导出 database、novel、common。
- `core:data` 协调首屏快照、刷新及业务数据。漫画和小说系列分开缓存。`core:detail` 通过 `DetailSelection` 隔离切换前后的请求，用各自的 UiState 发布详情快照。
- `IllustDetailPane` 在 `core:detail`，`NovelDetailPane` 在 `feature:novel`。评论经槽位注入，禁止 detail 反向依赖 comment。评论列表、回复、贴纸和输入框归 `core:comment`，草稿用 `EmoteDraftCodec` 保留表情和提及。FANBOX 只读评论留在对应 feature。
- **API 接口和模型只改 vendor `lib/pixivapi/`**。FANBOX、COMIC 专用拦截器、仓库、WebView 桥和 Hilt 装配放 `core:network`，界面放各自 feature。

## 核心机制

### 国际化、状态与分页

- 可见文案用模块 `res/values/`（简中）、`values-en/`、`values-zh-rTW/`、`values-ja/`，四套资源同步维护。源码检查脚本仅比较英文、繁中和默认键，日文另行核对。公共提示用 `core:common` 的 `core_msg_*`（导入 `R as CoreR`）。
- Compose 用 `stringResource`，禁止在 `LaunchedEffect` 内调用。`@ApplicationContext` 可能跟随系统语言。`appLanguage` 支持 system/zh/zh-TW/en/ja，切换后重建 Activity。保持 `attachBaseContext` 同步读取、资源 Locale、`PixivLang.code` 和数字格式化一致。
- 通知继承 `MessageViewModel`，通过 `UiMessage` 和 `UiMessageEffect` 传递资源 ID、参数和类型。缓冲区满时 `sendMessage` 挂起，`trySendMessage` 可丢弃。失败原因用 `loadFailureMessage`。
- `PagedState<T>` 保留 next_url 游标和 generation 防过期覆盖。`core:ranking` 按 mode 独立缓存、重试、翻页。`RankingPagedViewModel` 父类构造时不预载，首次选中才加载。`RankingList` 每页仅收集自己的 `stateFor(mode)`，切回已加载段不重复请求、不重播动画。
- 列表、排行、关注、小说及详情相关作品统一使用 `LocalContentFilter` 过滤 R18/AI，整页滤空时有界补拉。收藏和搜索多选复用 `SelectionBatchBar` 与 `IllustDownloadEnqueuer`。

### 网络、会话与系统集成

- **图片走 `PixivRepository.imageClient` / `imageCalls`**，保证 pximg Referer 和镜像重写。Coil 由 `PixivApp` 注入，优先 `PixivImage`，显示进度传 `showProgress=true`。普通 pximg 请求保留 `Referer=https://app-api.pixiv.net/`。`applyNetwork` 保存代理和镜像后即时重建客户端。探测用 `probeTargets()`，日志脱敏 Authorization、Cookie 和登录凭据。
- `SessionRepository` 管理 PKCE、Refresh Token、账号切换和登出。`MmkvSessionStore` 按 UID 隔离并兼容旧单账号。Retrofit 入队固定 `SessionSnapshot`。切换账号时中止旧账号下载并清理网页 Cookie 和会话缓存，Worker 经 `DownloadAccountGuard` 校验归属。
- FANBOX 独立使用 Cookie。COMIC 免费章节无需登录，付费章节保持锁定。保留专用请求头、站点与 CDN 区分、正文加载与单页重试。搜索按页号分页，适配 `PagedState`。
- `StartupPreferences` 负责启动读取。备份变更同步 `PreferencesBackupSnapshot`、`BackupCodec` 和 `LocalDataBackupManager`，**不导出登录态和设备路径**。设置按 `MeSettingsCategory` 分派。应用锁、防截屏、自动壁纸、桌面组件由 app 集成。
- `AppUpdateChecker` 区分正式和预发布通道，按设备 ABI 选包，流式下载后经 `FileProvider` 调起安装。

### Room 与快照

- `PixivDatabase` 当前 v10。保留 `MIGRATION_1_2` 至 `MIGRATION_9_10` 及 `DatabaseModule` 注册。改实体或字段必须升版、接续迁移、提交 `core/database/schemas` 并扩展 `DatabaseMigrationTest`。改主键需重建表并搬迁数据，列定义与实体逐列一致。
- 浏览历史、搜索历史和稍后再看用 `replaceTop` 先删旧再插以去重置顶。下载和阅读进度不能套用此模式。
- `payloadJson` 保留完整卡片快照，含作者和插画宽高。`IllustCard` 按原比例显示，历史与下载数据不得丢失尺寸。`NovelCardData` 和 `Novel.toCardData()` 直接从 `core:common` 的 `model` 包导入。**Gson 反序列化旧记录时非空字段也可能为 null**，保留字段名、混淆保护和 `.orEmpty()` 等兜底。

### 下载与阅读

- 界面层禁止直接操作 `WorkManager`。`core:detail` 通过 network 的 `IllustDownloadLauncher` / `NovelDownloadLauncher` 发起下载。调度在 `core:download`，小说导出留在 `feature:novel`。**保留 WorkManager 持久化的 Worker 全限定类名**。插画按命名模板和画师分目录偏好同步导出到 `Pictures/PixivReader/`。
- `DownloadEntryEntity` 与 `DownloadProgressEntity` 共用四列主键 `targetType + targetId + format + scopeKey`，进度外键级联删除。`novelScopeKey` 区分单本（空串）、整系列（series）和部分分册（partial）。
- `DownloadCompletionNotifier` 观察在途任务和批次，普通任务离开集合后按完整主键回查终态，批次按运行代次汇总。首次快照、恢复旧文件不重复提醒。按订阅情况分发应用内或系统通知，保留取消、直达下载页及 Android 16 实况通知。
- 在线小说由 `NovelContentLoader` 拉取解析，禁止恢复旧 `filesDir/offline` 读取。`ReaderChapterCache` 是按会话隔离的进程内 LRU。保留 `NovelExporter` 的 `.export_*` 断点及运行时使用的 `NovelDocumentCodec`。
- 本地下载用 `LocalReaderDestination` 传主键，从 Room 重开文件。阅读进度按 `novelId + sourceKey` 隔离，在线键为空，本地用 `format:scopeKey`，部分分册可附正文摘要。续读保留并校验完整 `resumeKey`，摘要不进入下载主键。
- 外部文档走 `LocalDocumentDestination`，按文档指纹记录位置。TXT/EPUB/MD 使用 `core:novel` 解析器，下载的 PDF/DOCX 走 `ACTION_VIEW`。保持进程重建后可恢复。

## 通用组件（core:ui，优先复用）

| 场景 | 统一入口与约束 |
| --- | --- |
| 顶栏、布局 | `BackTopAppBar`、`BackIconButton`、`SectionTitle`、`SectionSpacer`、`AdaptiveContentBox`（平板限宽 760dp）、`AdaptiveContentTitle` |
| 卡片、网格 | `IllustCard`、`NovelCard`、`SeriesCard`、`SeriesBookCover`、`UserAvatar`、`ProfileHeader`、`CreatorProfileCard`、`IllustWaterfallGrid`。排名徽标传 `rank` |
| 分页与排行 | `PagedFeed`、`loadMoreFooter()`、`LoadMoreItem`。排行用 `core:ranking` 的 `RankingList`、`RankingBanner`、`RankingDateFilter`。日期换算遵守 `DatePickerMillis` 的 UTC 契约 |
| 状态与骨架 | `LoadingBox`、`ErrorBox`、`EmptyBox`。复用 `skeletonPulseColor`、`SkeletonBlock` 和已有骨架，只替换 `feedPhase()` 的 LOADING 分支。阅读器及小页面用 `LoadingBox` |
| 图片与详情 | `PixivImage`、`ZoomableImage`、`UgoiraPlayer`、`UgoiraCardPlayer`、`FullscreenImageRoute`。详情与右栏共用 `IllustDetailContent` 和 `IllustDetailStrings` |
| 输入与分段 | 用 `PixivTextField`、`PillSegmentedRow` 和单行缩字的 `SegmentedButtonLabel`。禁止直接用 M3 `TextField`、`OutlinedTextField`、`SegmentedButton` |
| 设置与操作 | `SettingsCardItem`、`VerticalActionButton`、`ConfirmDialog`。`DropdownMenu` 统一 `AppShapes.large` 和 `surfaceContainerHigh` |
| 触觉与按压 | `rememberHapticCue()` / `PixivHaptics` 按语义节流。`Modifier.pressScale` 必须与点击手势共用 `MutableInteractionSource` |
| 通知 | 根 `NotificationHost` 在右上安全区统一渲染，子页复用宿主并退让。同内容去重置顶，最多 3 条，支持点击或右滑关闭 |

### 主题与动效

- `MainActivity` 应用明暗模式、动态色和字号偏好，跟随时保留系统缩放。`PixivReaderTheme` 使用 M3 Expressive，Android S+ 可用动态色。静态 Light/Dark 显式定义容器、反色与独立 secondary 色阶。
- 字体、形状和尺寸复用 `Typography`、`AppShapes`、`Spacing`、`Sizes`，业务语义色用 `MaterialTheme.extendedColors`。**所有彩色点缀经 `resolveAccent` 取色**，`LocalColorStyleEnabled` 默认关闭回退 primary，开启按明暗映射。徽标只用 `AccentIconBadge` / `AccentIconBadgeCircle`（浅色 12%、深色 18% 淡底）。`EmptyBox` 默认中性。
- 「我的」页使用 `primaryContainer` 40% → `surface` 纵向渐变、透明 Scaffold、92% 不透明度 `surfaceContainer` 分组卡。设置行图标容器 40dp、圆角 12dp，组内留白无分割线，可点行有按压缩放及 SELECT/TOGGLE 触觉。
- **阅读器四套调色板独立，仅设置面板标题可用彩色图标，正文与工具栏严禁主题色渐变或彩色底。**
- `Durations.kt` 只放通知、骨架等固定时长。过渡统一用 `MotionScheme.expressive()` 和 `Motion.kt`。Hero bounds 单独用 200ms tween，与路由 spring 解耦。
- `core:ui` 不依赖 navigation-compose。经 `LocalSharedTransitionScope` 和 `LocalNavAnimatedVisibilityScope` 提供作用域，组件内部用 `heroBoundsModifier`。`HeroSeedStore` 点击 seed、详情 consume 即删、销毁 clear 兜底。
- **同一 Hero key 由详情页单一容器持续持有**。先显示 seed 再原地切真图，禁止在 loading/content 互斥子树重复挂载。`IllustBrowseSessionStore` 一次性传递横滑上下文，`HeroSeedStore.activate` 同步更新锚点。插画、小说分别用 `illustCoverKey`、`novelCoverKey`，避免同 ID 串用。

## 导航约定

- 顶层注册在 `PixivNavGraph.kt`，子图见 `FanboxGraph.kt` / `ComicGraph.kt`，双栏槽位见 `PaneSlots.kt`。类型化路由见 `Destinations.kt`，保持 `@SerialName`、参数名、已有路径及 `SavedStateHandle` 兼容。其余用 `ROUTE_*`。
- 新全屏页须定义路由、注册并接通回调。通过 `PixivNavGraph → MainShell → feature` 下发跳转回调，顶层用 `AppNavigator.kt` 接线。栈底 `safeBack` 忽略返回，避免连点弹空。
- `activeUid <= 0L` 进入 auth，否则进入 main。切换账号重建返回栈。首次主界面用 `AppTourHost` 实景引导，完成写 DataStore，关于页支持重看。
- 仅 main 显示主导航。`AdaptiveNavScaffold` 按 600/840dp 划分 Compact、Medium、Expanded。手机支持贴边与悬浮底栏，发现页隐藏底栏，Medium+ 常驻左侧栏。保留 `BottomBarAutoHideController`、`LocalNavBarBottomPadding` 恒定净空、`NavBarSliderState` 单滑块及统一手势（跟手预览、边缘阻尼、跨项触觉、速度吸附、Oklab 插值）。详情用 `DetailActionBottomBar`。
- `MainShell` 五个 Tab 用 `KeepAliveTabContainer` 和 `TabScopedHost` 按需保活，各自管理 ViewModelStore、生命周期和 `LocalHeroMorphEnabled`。常规切换淡入淡出加轻位移，搜索 Hero 纯淡入淡出。详情与阅读器保留独立过渡。
- 跨 Tab 搜索经 `main?search={search}`、`pendingSearch` 和 `DiscoverRoute.initialQuery` 单次消费。换章用 `popUpTo<ReaderDestination> { inclusive = true }` 替换栈，`toEnd=true` 定位末尾。
- 保持 `pixiv://` 的 illust、novel、series、reader、user、downloads 及 `pixiv://account/login` 回调兼容。`ACTION_SEND` 文本用 `PixivUrlParser` 提取首个支持的链接，图片进入 `reverse_search`，搜源用 `SauceNaoClient`。

## 精简与性能原则

- **最小可行结构**。避免一次性 enum/data class、无意义拆文件和单次薄封装。相似 UI 用数据驱动，抽取重复字段和请求逻辑。
- 新增资源前查同模块、`core:common` 和 `core:ui`。品牌、协议、语言原名及 AI、xP、#tag、+N 等中性标记可内联。
- 复用 OkHttpClient、Gson、Regex，热路径禁止逐次构造或 `newBuilder().build()`。可单次完成的请求不串行分片。配置在保存时校验和规范化。
- 交付前检查 diff 和新增资源，清除冗余包装、重复分支、无用导入和文案。

## 注释规范

- 默认用命名表达意图，禁止逐行、自解释、简单 `private` / `internal` 封装注释和机械的 `@param` / `@return`。
- 只用 1～3 行中文解释代码难以表达的原因，如历史陷阱、协议与安全边界、生命周期、线程、单位、单次消费、公共 API 边界或异常。
- 修改时同步修正或删除失效注释，清理改动范围内的样板说明。

## Git

- 提交前运行 `:app:compileDebugKotlin` 与相关单测。**`git add` 和 `git commit` 分开执行**，避免争用 `index.lock`。
- 提交信息必须多行。首行用 `feat:` / `fix:` / `docs:` 等加简短中文标题（≤50 字），空一行后分点写改动摘要和验证结果。
- `CHANGELOG.md` 同时用于 GitHub Release 和包内日志。正式版 `vX.Y.Z` 先用 `git log <上一正式版tag>..HEAD` 核对完整周期，跳过 alpha/beta/rc 标签选基线，合并所有预览改动，严禁只写最近预览版差量。预发布版按上一个 tag 到 HEAD 汇总。
