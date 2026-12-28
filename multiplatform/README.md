# PixivReader 桌面测试版

目标平台为 Windows x64 和 Ubuntu 24.04 LTS x86-64。桌面端使用同一套 Compose 界面，沿用已有的平板主题、卡片、导航栏、分栏、阅读器和四种语言。Android 应用仍由仓库根工程单独构建，三端安装包在同一个 GitHub Release 发布。

## 先运行

| 系统 | 应用包 | 使用方式 |
| --- | --- | --- |
| Windows | `PixivReader-<版本>-windows-x64.zip` | 完整解压后运行 `PixivReader\PixivReader.exe`，保留旁边的 `app` 和 `runtime` 目录 |
| Windows | `PixivReader-<版本>.msi` 或同名 `.exe` | 两者任选其一，面向当前用户安装。安装程序和便携目录里的启动器是两个不同文件 |
| Ubuntu | `pixiv-reader_<版本>_amd64.deb` | 通过软件安装器打开，或执行 `sudo apt install ./pixiv-reader_1.1.1_amd64.deb`，从应用菜单或 `/opt/pixiv-reader/bin/PixivReader` 启动 |
| Linux | `PixivReader-<版本>-linux-x64.tar.gz` | 使用 `tar -xzf` 解压，在图形会话运行 `./PixivReader/bin/PixivReader`。保留可执行权限和 `lib` 目录 |

包内带有 Java 运行时。Ubuntu 建议安装 `xdg-utils libsecret-tools gnome-keyring` 并解锁桌面密钥环。包内带有拉丁及中日韩界面字体，额外安装 `fonts-noto-cjk` 可为阅读器和系统对话框提供更多字体。其他发行版、CPU 架构及纯 Wayland 会话需各自验证。WSL 图形会话默认使用软件渲染。若 Linux 图形驱动不兼容，可以尝试在本次启动前设置 `SKIKO_RENDER_API=SOFTWARE_FAST`。

**首次试用** 首次启动显示平板端的“免责声明与使用须知”。阅读并确认后，在外观向导中选择语言和主题。在登录页选择“网络设置 → 离线使用”，按 `Ctrl+O` 打开 TXT、Markdown、HTML、EPUB、DOCX 或 PixivReader 文档。返回后，在“小说”或“下载管理”里继续本地阅读。游客和已登录账号各自保存进度。

**登录** 建议先把程序放到固定路径，再从登录页的“网络设置”中选择“允许浏览器返回应用”。Windows 写当前用户的 `pixiv://` 协议命令，Linux 通过 `xdg-mime` 设置用户级处理程序。Windows 用户移动程序后，如果原先注册的 PixivReader 启动器已不存在，下次登录时会自动更新路径。仍可用的安装和其他应用的协议关联会保留。选择登录后在系统浏览器完成 Pixiv 授权。浏览器没有唤回应用时，可以回到同一客户端的“网络设置”选择“粘贴登录回调链接”。同一次请求只接受一次回调，十分钟后需重新发起。请勿把回调、令牌或 Cookie 发给他人或附在问题报告中。

**试用状态** 桌面包未做正式代码签名。Windows、Linux 和 Android 应用显示相同的标签版本。Windows 桌面端已通过 Edge 实测登录和首页推荐。Linux 的真实账号授权、令牌到期后的刷新和真实账号写入操作仍待单独验收。

## 交互

| 操作 | 入口 |
| --- | --- |
| 导航 | 窗口宽度小于 600dp 时显示底栏，达到 600dp 后使用侧栏。840dp 为大屏分档，列表与详情另按可用净宽判断。设置页在宽屏显示分类和内容双栏 |
| 搜索和跳转 | `Ctrl+K` 打开命令面板，可按关键字搜索、解析作品链接或跳转到历史、收藏、稍后再看、下载和通知 |
| 返回 | `Esc` 或 `Alt+←` 逐层退出弹层、评论、详情和子页面 |
| 设置 | `Ctrl+,` 打开设置。支持跟随系统、简体中文、繁体中文、英语、日语，可设置字号、主题、内容过滤、图像质量、代理、镜像及导出目录 |
| 看图 | 方向键、Page Up/Down 或滑动切页。滚轮、双击、`+` 和 `-` 缩放，放大后拖动，`0` 还原。动图可用空格暂停或播放 |
| 阅读 | `Ctrl+F` 查找，左右方向键或 Page Up/Down 翻页，空格下一页，Home/End 到首尾。支持滚动、分页、仿真翻页、目录、双页、简繁转换 |
| 下载 | “我的 → 下载管理”可重试、取消、打开或移除记录。已下载的原图在应用内逐页查看，支持的小说文档进入阅读器。PDF、视频等交给系统程序 |

## 数据和功能边界

- Windows 数据目录为 `%LOCALAPPDATA%\PixivReader`。Linux 使用 `$XDG_DATA_HOME/pixiv-reader`，默认 `~/.local/share/pixiv-reader`。便携包与安装版共用同一系统用户的数据目录。关闭应用后再复制或备份目录。
- Windows 使用当前用户的 DPAPI，Linux 使用 Secret Service。凭据库不可用时会提示仅在本次进程保存会话。安装器不会导入手机登录态。站点 Cookie 按账号和站点分开，搜图使用单独请求，选图、确认后才会向 SauceNAO 上传。
- `accounts/<uid>/library.db` 保存账号自己的历史、快照、偏好、阅读进度和任务。游客 UID 为 0。设备级 `device.db` 保存代理、镜像等网络参数及首次外观选择。首次确认版本单独记录在 `disclaimer-version`，可在“我的”中重新查阅声明。桌面 SQLite 独立维护版本，v1 到 v2 增加阅读百分比、封面、系列和章节。Android 仍使用原有 Room v10。
- “下载与存储”可导入、导出兼容 Android 的 JSON v1。合并历史和在线进度按时间戳处理。文件不包含登录凭据、本地路径、下载文件或整套桌面状态。移除任务保留已导出的文件。仅清除在线进度时保留本地阅读位置。
- 默认导出到用户主目录下的 `Pictures/PixivReader`。支持单页、整部、系列与分册任务，原图断点续传、动图 ZIP/GIF/MP4 和小说 PIXIV/TXT/MD/EPUB/DOCX/PDF。关闭窗口后停止执行，下一次启动相应账号时恢复未完成的队列。文档内引用的远程插图仍可能需要网络。
- 推荐、排行、搜索、关注、收藏、评论、用户页、追更、通知和引导均有桌面入口。FANBOX 以只读浏览为主，pixiv COMIC 可读免费章节由官方网页打开，受限章节只作提示，私信也交给浏览器。查看更新记录使用应用内置的版本说明，检查更新打开项目发布页。
- 作品简介与阅读器共用平板翻译控件。外部翻译按照用户选择的引擎处理文本，自定义服务的密钥不随数据备份导出。系统支持时可在“我的”中启用自动壁纸，仅在应用运行时生效。系统动态配色、应用锁、防截屏、桌面小组件、音量键翻页和 APK 更新仍由 Android 提供。

## 从源码构建

以下命令在仓库根目录运行。使用 JDK 21 和仓库的 Gradle Wrapper。首次运行需解析 Google Maven、Maven Central、Gradle 插件仓库与项目已有的 JitPack 依赖。原生包请在对应系统构建。独立桌面构建不需要配置 Android 签名或安装 Android SDK。

### Windows PowerShell

```powershell
.\gradlew.bat -p multiplatform :desktopApp:run
.\gradlew.bat -p multiplatform checkModuleDependencies check :desktopApp:packagePortable :desktopApp:packageMsi :desktopApp:packageExe
```

### Ubuntu

```bash
sudo apt install fakeroot xdg-utils fonts-noto-cjk libsecret-tools gnome-keyring
bash gradlew -p multiplatform :desktopApp:run
bash gradlew -p multiplatform checkModuleDependencies check :desktopApp:packagePortable :desktopApp:packageDeb
```

从 Windows 直接在 WSL 打开旧工作树时，若 `bash -n gradlew` 报 CRLF 换行错误，可在同一仓库根目录执行 `java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain -p multiplatform :desktopApp:run`。该入口读取相同的 Wrapper 配置，也接受上面的检查和打包任务。全新检出由 `.gitattributes` 固定 Unix 脚本的换行。

没有显示器的测试机需安装 `xvfb xauth`，在涉及图形的命令前添加 `xvfb-run -a`。输出位于 `multiplatform/desktopApp/build/compose/binaries/main/` 的 `app`、`portable`、`msi`、`exe`、`deb` 目录。默认版本取自 [版本目录](../gradle/libs.versions.toml) 的 `pixivReader`。可用 `"-PdesktopVersion=1.0.1"` 单独覆盖桌面版本进行升级演练。Windows 的 `upgradeUuid` 保持稳定。

### 复验

双端共用输入、旧版差异及回读条件见[行为基线](checks/BASELINE.md)。

```bash
python3 -B scripts/check_multiplatform_sources.py
python3 -B -m unittest discover -s multiplatform/checks
bash gradlew -p multiplatform checkModuleDependencies check
bash gradlew -p multiplatform -PandroidTarget=true -PverifyPortable=true \
  :core:models:compileCommonMainKotlinMetadata :core:interaction:compileCommonMainKotlinMetadata :core:labels:compileCommonMainKotlinMetadata \
  :core:components:compileCommonMainKotlinMetadata :core:browseui:compileCommonMainKotlinMetadata \
  :core:libraryui:compileCommonMainKotlinMetadata :core:readerui:compileCommonMainKotlinMetadata \
  :sharedApp:assembleAndroidMain :core:models:testAndroidHostTest :core:interaction:testAndroidHostTest :core:components:testAndroidHostTest \
  :core:browseui:testAndroidHostTest :core:libraryui:testAndroidHostTest :core:readerui:testAndroidHostTest \
  :core:design:testAndroidHostTest :core:domain:compileKotlinJs :core:interaction:compileKotlinJs
```

最后一条命令需要 Android SDK Platform 37。它验证七个模块的共享元数据、独立工程的 Android 目标和宿主测试。JS 仅用于检查 `models`、`interaction` 和 `domain` 的可移植性，当前未生成浏览器应用。给 `:desktopApp:test` 加 `-PliveImage=true` 可额外访问 Pixiv 的公开默认头像。常规测试用固定数据，不使用真实用户账号，界面截图输出到 `multiplatform/desktopApp/build/reports/previews/`。

运行已打包的启动器并附加 `--smoke-test` 会使用临时目录检查数据库初始化和窗口显示，随后退出。检查时可以移除子进程的 JAVA_HOME，并将其 PATH 限制到系统目录。Windows 的 `WindowsHostCheck` 使用临时配置验证凭据与跨进程回调，常规本地运行不会写协议注册表。Linux 的 `LinuxHostCheck` 仅适用于隔离的 HOME、桌面总线和密钥环。具体命令见 [桌面检查流程](../.github/workflows/desktop-checks.yml)。

`UpgradeHostCheck` 用于演练安装包的跨版本数据兼容。测试机以 `pixiv-upgrade-` 开头的全新临时目录作为 `PIXIV_READER_TEST_HOME`，同时将该测试进程的 `LOCALAPPDATA` 或 `XDG_DATA_HOME` 指向它。在测试类路径中使用对应包的应用 JAR 和 `desktopApp/build/classes/kotlin/test`，依次以 `seed`、`upgrade`、`reinstall` 调用 `com.pixiv.reader.desktop.UpgradeHostCheck`。三步核对历史、稍后再看、任务、字体、在线与本地进度，并验证不同 UID 之间的隔离。

### 离线性能对照

在同一台 x64 机器上固定 JDK 21 和 Python 3，分别构建基线和候选版本。每次构建后单独运行一次，避免并行构建、其他基准或调试器干扰。Windows 在仓库根目录执行以下命令，Ubuntu 对应使用 `bash gradlew` 和 `python3`。

```powershell
.\gradlew.bat -p multiplatform --offline :desktopApp:createDistributable
python -B multiplatform/checks/desktop_perf.py --rounds 5
```

[测量脚本](checks/desktop_perf.py) 从应用镜像加载 JAR，使用测试入口、一次性目录和合成数据，不启动系统安装版。默认串行跑 11 个场景，可用 `--cases cache-10000 waterfall series` 选测。每轮每个场景启动新 JVM，在同一进程中再跑热样本。冷样本保留预置历史，系统文件缓存不清空。参数为 G1、128–768 MiB 堆、4 个可见处理器、1280 × 800 离屏画布、100% 缩放和简体中文。

默认在六张缩略图加载完成且再渲染 12 帧后开始滚动。用 `--cases waterfall --fixed-scroll` 额外等到首屏可点击满一秒，在更接近的起始时刻复核滚动帧耗时。输出包含实际起滚时间及起滚和第 50 帧时完成的加载次数。

结果保存在 `multiplatform/desktopApp/build/reports/performance/`，每行一个 JSON 样本。控制台显示各轮中位数及最小到最大值。耗时单位为毫秒，P95 取每轮排序后第 ⌈0.95 × N⌉ 项。比较同平台同场景同冷热状态，收益应超过基线波动，并通过功能回归。

| 场景 | 输入及读数 |
| --- | --- |
| 预览 | 100、1,000、10,000 条记录分别覆盖 48 次。另测 10,000 条接近 256 MiB 时新增 48 次。取 `writeMs` 和持锁期间从关闭到恢复 JDBC 自动提交的 `lockedMs`，后者不含排队。 |
| 下载 | 10、100、1,000 条各含一个在途任务。记录 96 次写块和发布进度的 `publishMs`，前 48 帧逐次核对百分比，后 48 次边滚动边更新，另含 12 帧松手过渡（`movingP95`）。 |
| 媒体 | 36 张瀑布流图，4,096 × 3,072 原图滚轮缩放，24 帧动图循环三次，48 章图文 DOCX 经队列导出。校验帧序、章序、插图及 ZIP 各条目内容，忽略压缩时间戳。 |
| 窗口 | `readyMs` 冷样本从 JVM 启动算到首张卡片可点击，热样本从重建场景算起。`sixMs` 为之后等到六次缩略图加载完成的时间。`frameP95` 只计算 Compose 离屏渲染，不含人为帧间隔、GPU 合成或屏幕刷新。 |
| 内存 | 每 10 毫秒采样进程工作集或 RSS 和已用堆。`peakMiB` 取阶段采样最大值，`highMiB` 在退页后读取系统报告的进程累计峰值。WSL 实测 `VmHWM` 偶尔低于先前采到的 `VmRSS`，两列独立保留，跨版本比较用同一列。`leftMiB` 为离开页面 1 秒后，`gcMiB` 在随后请求 GC 约 350 毫秒后读取。账号与窗口仍存活。 |

#### Compose 重组对照

沿用上面的应用镜像，串行运行两次。每次对照指定新报告名，或省略 `--name` 使用时间戳。

```powershell
$env:SKIKO_RENDER_API = "SOFTWARE_FAST"
python -B multiplatform/checks/desktop_perf.py --compose trace --rounds 5 --name before-trace
python -B multiplatform/checks/desktop_perf.py --compose timing --rounds 5 --name before-timing
```

| 可选的 `--cases` | 固定操作 |
| --- | --- |
| `skeleton hidden removed` | 瀑布流骨架预热 15 帧。可见、切到空白标签但保活、切走并移除三组各采样 30 帧。切走后先等待 60 帧。 |
| `animation` | 按元数据顺序播放 24 张图，跳过首轮，采集再发布 48 张图期间的渲染。 |
| `downloads-100 downloads-1000` | 首个任务显示 0% 后等待 45 帧，跟踪静止列表连续 48 次更新。计时另保留滚动、写入发布和完成校验。 |
| `selection cards` | 40 项中切换首个 ID 10 次，分别使用文本行和含作者、系列、标签的小说卡片布局，封面留空。 |
| `comments reply draft` | 24 条评论，分别更新第一条译文、其回复的译文或向草稿追加字符，每组 10 次，每次渲染 2 帧并检查内容。 |
| `zoom pill` | 4 组放大和复原共 64 次滚轮。双选项分页保持在第 0 页，偏移从 0.02 递增至 0.40。 |

`trace` 只输出计数。每个函数的 `first.` 是它首次出现的渲染批次内的进入次数，`repeat.` 是操作窗口内所有实例的总次数。`repeat.changes` 是整个场景的 Recomposer 变更批次数。仅多选额外用 SideEffect 记录行内容提交 `rowCommits`。重命名函数后需同步更新 `ComposeTrace` 的目标，缺少首帧会报错。

下载场景同时核对队列实时进度、界面百分比和最终文件。进度与列表分离后，`repeat.DownloadProgress` 应记录 48 次更新，`DownloadScreen`、`IllustCardLayout` 和 `DownloadCardOverlays` 在静止窗口内应保持不变。对照旧提交时，旧版没有独立的 `DownloadProgress` 计数。骨架和动图在绘制时读取状态，需配合 `TabletRenderTest` 的脉冲、透明像素和尺寸检查，以及 `FramePlaybackTest` 的帧序和预算检查。

`timing` 不安装跟踪器。按 `case`、`phase` 分组对比 `frameMs`、`frameP95` 和 `peakMiB`。组件场景的退出读数在关闭场景后采集。动图每图 40 毫秒，渲染轮询约 16 毫秒一次，`frameN` 可能大于换图次数。离屏耗时和函数计数都不能换算成设备帧率。

### 平板布局对照

`TabletScreenUiTest` 在 Android 上调用实际页面，`WindowFlowTest` 在桌面上通过客户端路由进入相同场景。两端读取同一份离线样例和预览矢量图。使用 1280 × 800 的内容区检查首页、作品分栏、登录和首次使用流程，卡片用 760 × 480。先在同一平台比较改动前后的 PNG 和 TSV，再跨平台核对文字、换行和分栏。固定主题、语言、字号和逻辑宽度，排除系统栏与窗口装饰。按压动画和系统字体栅格化可能产生局部色差。

Android 测试还会切换 390、599、600 和 840dp 宽度，检查底栏样式、侧栏、选中页和底部留白。桌面样例覆盖窄窗、多选、评论、翻译、下载、阅读和错误重试。`TabletCardUiTest` 与 `TabletCardRenderTest` 分别验证移动端和桌面端卡片。

`TabletGeometry` 用 Android 16 平板模拟器的坐标检查宽度、首行基线、换行与简介缩进。需要重新核对时，用测试设备执行下面的命令，在应用测试进程退出前后均可从可调试应用的缓存读取 PNG 和 TSV。该用例只输出内置样例。

```bash
bash gradlew :app:assembleDebug :app:assembleDebugAndroidTest
# 仅在隔离的 x86-64 模拟器中运行
adb -e install -r app/build/outputs/apk/debug/app-x86_64-debug.apk
adb -e install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -e shell am instrument -w -e tabletScreens true \
  -e class com.pixiv.reader.app.TabletCardUiTest,com.pixiv.reader.app.TabletScreenUiTest \
  com.pixiv.reader.test/androidx.test.runner.AndroidJUnitRunner
adb -e exec-out run-as com.pixiv.reader cat cache/home.png > tablet-home.png
bash gradlew -p multiplatform :desktopApp:test --tests '*WindowFlowTest' --tests '*Tablet*Test'
```

## 三端共用的源码

[Android 根工程](../settings.gradle.kts)和[独立跨平台工程](settings.gradle.kts)直接编译 `multiplatform/core` 下的七个模块。手机和宽窗布局都由同一套组件实现。图中实线指向界面依赖，虚线表示宿主调用的平台能力。

```mermaid
flowchart TB
    subgraph Android["Android 专用"]
        A["app 和各 feature<br/>Activity、导航、ViewModel"] --> U["core:ui<br/>图片与状态适配"]
        U --> C["core:common"]
        A -.-> N["Hilt、Room、MMKV、WorkManager<br/>WebView、系统栏、原生输入"]
    end
    subgraph Desktop["Windows 与 Linux 桌面宿主"]
        D["desktopApp<br/>窗口与系统集成"] --> S["sharedApp 与各 feature<br/>返回栈、页面状态、快捷键"]
        S --> T["core:design<br/>字体、图片和平台操作"]
        T --> B["core:domain"]
        D -.-> W["Windows 专用<br/>DPAPI、协议注册、MSI / EXE"]
        D -.-> L["Linux 专用<br/>Secret Service、GIO、DEB"]
    end
    subgraph Shared["三端共用的 Kotlin Multiplatform 源码"]
        P["core:browseui · 浏览与详情<br/>core:libraryui · 账号、设置与下载<br/>core:readerui · 阅读器"]
        P --> K["core:components · 主题、导航、卡片、弹窗与交互"]
        K --> M["core:models · 模型与规则"]
        I["core:interaction · 写入与草稿"] --> M
        K --> R["core:labels · 四语资源"]
    end
    A --> P
    S --> P
    U --> K
    U --> I
    T --> K
    T --> I
    C --> M
    B --> M
```

| 共享模块 | 主要内容 |
| --- | --- |
| [models](core/models/src/commonMain/kotlin) | 窗口分级、过滤与搜索条件、翻译配置、小说文档、卡片与下载模型。保留旧快照使用的包名和字段 |
| [interaction](core/interaction/src/commonMain/kotlin) | 请求与会话归属、乐观回滚、收藏编辑、批量重试和评论线程 |
| [labels](core/labels/build.gradle.kts) | 读取四套 Android 字符串，生成 Compose 资源与 Android 原生资源 ID 的映射 |
| [components](core/components/src/commonMain/kotlin) | 主题、动效、手机底栏、平板侧栏、列表与详情分栏、卡片、网格、分页、对话框、通知和通用手势 |
| [browseui](core/browseui/src/commonMain/kotlin) | 首页、排行、搜索、关注、收藏、评论、用户资料、作品详情、系列、看图、FANBOX 与 COMIC 页面 |
| [libraryui](core/libraryui/src/commonMain/kotlin) | 首次启动、声明、登录、外观引导、个人中心、设置、屏蔽、存储和下载界面 |
| [readerui](core/readerui/src/commonMain/kotlin) | 章节布局、滚动、分页、仿真翻页、正文手势、目录、搜索、翻译、阅读位置和设置面板 |

`interaction` 只依赖 `models` 和协程。三个业务界面模块各自只依赖 `:core:components` 这一项目模块。通用组件只依赖 `:core:models` 和 `:core:labels`。两个工程从[同一份模块登记](../gradle/shared-core.settings.gradle.kts)读取七个共享模块及允许的项目依赖，各自通过 `checkModuleDependencies` 检查依赖方向和循环。根工程将七个共享模块的产物写入 `build/android-<模块名>`，跨平台工程使用各模块自己的 `build/`。

### 添加或修改界面

1. 在对应模块的 `src/commonMain` 中实现布局、交互和可复用的界面状态。多个业务模块共用的控件放进 `components`。例如 `BookmarkPages` 管理收藏分页和多选工具栏，宿主负责查询数据与提交批量操作。
2. 两端的路由把状态、回调和插槽交给同一份界面。Android 继续使用 Hilt、ViewModel、Coil、原生表情输入和 WebView。桌面端保留鼠标、键盘、窗口、文件选择和解码。Android 手机在 600dp 以下使用贴边或悬浮底栏，600dp 起显示侧栏，840dp 起进入宽屏分级。分栏还会检查当前内容的可用宽度。
3. 需要平台实现时，在 `commonMain` 定义接口或 `expect`，由 [androidMain](core/components/src/androidMain/kotlin) 和 [desktopMain](core/components/src/desktopMain/kotlin) 实现。两端都能使用的 JVM 代码放在已接入的 `src/jvmShared`，例如日期转换、HTML 简介解析和常用搜索编解码。新增非 JVM 目标时需要为这些能力提供实现。
4. 共享文案继续编辑原模块的 `values`、`values-en`、`values-zh-rTW`、`values-ja`。共享界面使用 `localizedString` 读取 `Res.string`。Android 通过当前组合树的资源读取局部语言，桌面引导的语言预览也只影响当前界面。运行[复验命令](#复验)和[离线样例](#平板布局对照)，对照文案与布局。

## 桌面模块与后续平台

| 模块 | 职责和移植边界 |
| --- | --- |
| `:core:domain` | 作品、查询、分页、会话和平台能力契约。只依赖可移植类型，复用 Android 原有过滤与文件名规则 |
| `:core:novel` | 从 `:core:models` 复用文档模型，桌面 JVM 直接编译原 `core/novel` 的解析器与测试，使用同一套 OpenCC 词典 |
| `:core:design` | 将桌面图片加载、字体、通知与反向搜图操作接入共享组件 |
| `:feature:browse`、`:feature:library`、`:feature:reader` | 浏览交互、个人中心与设置、本地和在线阅读。功能模块互不依赖 |
| `:sharedApp` | 标签页、返回栈、命令面板、跨页面跳转与详情槽位，接收宿主提供的 `AppServices` |
| `:lib:pixivapi`、`:core:network` | 前者指向 [独立 JVM 适配目录](../lib/pixivapi/desktop)，复用原有 API、模型与拦截器。后者提供会话、站点、专用图片请求与平台凭据实现 |
| `:core:data`、`:core:download` | JDBC 数据库、备份兼容、持久队列、媒体处理与文档导出，当前实现面向 JVM |
| `:desktopApp` | 组合根、窗口、单实例、协议、文件选择、剪贴板、图像解码与安装包 |

在仓库根目录执行 `python -B scripts/check_multiplatform_sources.py --inventory`，可查看共享源码、测试样例和资源同步任务的归属。桌面 `:core:network` 直接编译根目录 `core/common`、`core/data`、`core/network` 的 `src/jvmShared/kotlin`，桌面应用直接编译 `feature/user` 对应目录的离线日志读取器。Android 仍从各自原模块编译相同文件。共用测试放入对应的 `src/jvmSharedTest/kotlin`，迁移文件时同步更新[路径检查](../scripts/check_multiplatform_sources.py)并分别运行两套测试。

保留三项 Gradle 同步。登录库从 AAR 提取 JVM 字节码，桌面外观向导复用 Android 矢量图，平板截图测试只取场景与测量样例。生成目录由 Gradle 管理。

[tabletLabels](core/labels/build.gradle.kts) 合并四种语言的源文案。仅桌面新增的入口写入 [desktopLabels](core/labels/src/desktopLabels) 各语言的 `desktop.xml`，确因平台不同的操作提示写入 `platform.xml`。源码检查覆盖缺失、重名、格式参数、平台依赖和重复界面源码。桌面端使用 Android 开源项目的 [Roboto](https://android.googlesource.com/platform/external/roboto-fonts/+/refs/heads/main/) 和 [Noto Sans CJK](https://android.googlesource.com/platform/external/noto-fonts/+/refs/heads/main/notosanscjk/) 字体，原始文件和许可见 [fonts](desktopApp/src/main/resources/fonts/NOTICE.txt)。

添加平台时，先在 [独立构建](build.gradle.kts) 为共享模块增加目标，验证 `core:domain`、文本解析和公共 UI。随后由新宿主提供账号、存储、图片、下载、文件及系统集成，按账号代次创建和释放服务。其他 JVM 桌面系统可以先复用桌面模块，再适配钥匙串、协议、路径与打包。原生或浏览器目标需要另行实现依赖 JDBC、AAR、Swing 和文件系统的部分。公共页面不判断操作系统名称。

## Android 保护与放行

根工程仅为七个共享模块配置 Android 目标。原 `:app` 保留入口、版本规则、签名、Room 迁移、MMKV、多账号逻辑和 WorkManager 路径。`-PandroidTarget=true` 只用于独立跨平台工程验证，正常构建 APK 无需启用。

- 在仓库根目录运行[Android 构建与测试](../README.md#构建)，包括源码检查、模块依赖、编译、Android 单测、共享模块宿主测试和 Lint。两次 Release 构建完成后，运行 `python -B scripts/check_android_compat.py --release`。该检查核对应用 ID、持久化 Worker 全名、常用搜索和翻译设置的类名、字段与枚举名，标签发布也会执行。
- [Android 检查](../.github/workflows/android-checks.yml) 包含 16 KB 系统镜像上的数据库、网络切换、阅读器、应用、发现页和个人页测试。覆盖演练和未签名 APK 校验只在手动启动时运行。升级脚本限于没有个人数据的全新 CI 模拟器。
- 手动运行 [Desktop checks](../.github/workflows/desktop-checks.yml) 可下载桌面测试附件。推送[版本标签](../README.md#发布)时，[发布工作流](../.github/workflows/release-apk.yml) 会复用这些构建和启动检查，确认三端所有包齐全后再发布。
- 标签构建用 `desktopVersion` 指定应用版本和便携包版本。Windows 安装器的内部版本 `windowsPackageVersion` 为 `X.Y.(Z × 300 + S)`，Alpha、Beta、RC 的 `S` 分别为 `N`、`100 + N`、`200 + N`，正式版为 `300`。DEB 内部将预发布分隔符 `-` 换为 `~`，保证同版本的预发布包排在正式版之前。Release 附件名保留标签中的版本号。
- 涉及账号、数据或后台任务的改动，单独验证原版写入、升级读取、恢复版回读。使用测试账号数据和隔离目录，保持每份数据只有一个写入入口。
