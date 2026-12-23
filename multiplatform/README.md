# PixivReader 桌面测试版

目标平台为 Windows x64 和 Ubuntu 24.04 LTS x86-64。桌面端使用同一套 Compose 界面，沿用已有的平板主题、卡片、导航栏、分栏、阅读器和四种语言。Android 应用仍由仓库根工程单独构建，三端安装包在同一个 GitHub Release 发布。

## 先运行

| 系统 | 应用包 | 使用方式 |
| --- | --- | --- |
| Windows | `PixivReader-<版本>-windows-x64.zip` | 完整解压后运行 `PixivReader\PixivReader.exe`，保留旁边的 `app` 和 `runtime` 目录 |
| Windows | `PixivReader-<版本>.msi` 或同名 `.exe` | 两者任选其一，面向当前用户安装。安装程序和便携目录里的启动器是两个不同文件 |
| Ubuntu | `pixiv-reader_<版本>_amd64.deb` | 通过软件安装器打开，或执行 `sudo apt install ./pixiv-reader_1.0.0_amd64.deb`，从应用菜单或 `/opt/pixiv-reader/bin/PixivReader` 启动 |
| Linux | `PixivReader-<版本>-linux-x64.tar.gz` | 使用 `tar -xzf` 解压，在图形会话运行 `./PixivReader/bin/PixivReader`。保留可执行权限和 `lib` 目录 |

包内带有 Java 运行时。Ubuntu 建议安装 `xdg-utils libsecret-tools gnome-keyring` 并解锁桌面密钥环。包内带有拉丁及中日韩界面字体，额外安装 `fonts-noto-cjk` 可为阅读器和系统对话框提供更多字体。其他发行版、CPU 架构及纯 Wayland 会话需各自验证。WSL 图形会话默认使用软件渲染。若 Linux 图形驱动不兼容，可以尝试在本次启动前设置 `SKIKO_RENDER_API=SOFTWARE_FAST`。

**首次试用** 首次启动显示平板端的“免责声明与使用须知”。阅读并确认后，在外观向导中选择语言和主题。在登录页选择“网络设置 → 离线使用”，按 `Ctrl+O` 打开 TXT、Markdown、HTML、EPUB、DOCX 或 PixivReader 文档。返回后，在“小说”或“下载管理”里继续本地阅读。游客和已登录账号各自保存进度。

**登录** 建议先把程序放到固定路径，再从登录页的“网络设置”中选择“允许浏览器返回应用”。Windows 写当前用户的 `pixiv://` 协议命令，Linux 通过 `xdg-mime` 设置用户级处理程序。检测到其他处理程序时会拒绝覆盖。选择登录后在系统浏览器完成 Pixiv 授权。浏览器没有唤回应用时，可以回到同一客户端的“网络设置”选择“粘贴登录回调链接”。同一次请求只接受一次回调，十分钟后需重新发起。请勿把回调、令牌或 Cookie 发给他人或附在问题报告中。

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

```bash
python3 -B scripts/check_multiplatform_sources.py
python3 -B -m unittest discover -s multiplatform/checks
bash gradlew -p multiplatform checkModuleDependencies check
bash gradlew -p multiplatform -PandroidTarget=true -PverifyPortable=true \
  :sharedApp:assembleAndroidMain :core:design:testAndroidHostTest :core:domain:compileKotlinJs
```

最后一条命令需要 Android SDK Platform 37。它编译独立共享库并检查业务契约的非 JVM 兼容性。JS 目标仅用于编译检查。给 `:desktopApp:test` 加 `-PliveImage=true` 可额外访问 Pixiv 的公开默认头像。常规测试用固定数据，不使用真实用户账号，界面截图输出到 `multiplatform/desktopApp/build/reports/previews/`。

运行已打包的启动器并附加 `--smoke-test` 会使用临时目录检查数据库初始化和窗口显示，随后退出。检查时可以移除子进程的 JAVA_HOME，并将其 PATH 限制到系统目录。Windows 的 `WindowsHostCheck` 使用临时配置验证凭据与跨进程回调，常规本地运行不会写协议注册表。Linux 的 `LinuxHostCheck` 仅适用于隔离的 HOME、桌面总线和密钥环。具体命令见 [桌面检查流程](../.github/workflows/desktop-checks.yml)。

`UpgradeHostCheck` 用于演练安装包的跨版本数据兼容。测试机以 `pixiv-upgrade-` 开头的全新临时目录作为 `PIXIV_READER_TEST_HOME`，同时将该测试进程的 `LOCALAPPDATA` 或 `XDG_DATA_HOME` 指向它。在测试类路径中使用对应包的应用 JAR 和 `desktopApp/build/classes/kotlin/test`，依次以 `seed`、`upgrade`、`reinstall` 调用 `com.pixiv.reader.desktop.UpgradeHostCheck`。三步核对历史、稍后再看、任务、字体、在线与本地进度，并验证不同 UID 之间的隔离。

### 平板布局对照

`TabletScreenUiTest` 在 Android 上调用原有页面，`WindowFlowTest` 在桌面上通过客户端路由进入相同场景。两端读取同一份离线样例和预览矢量图。使用 1280 × 800 的内容区检查首页、作品分栏、登录和首次使用流程，卡片用 760 × 480。对比时排除系统栏和窗口装饰，使用同一主题、语言、字号和逻辑宽度。不同平台的抗锯齿和系统控件仍可能不同。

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

## 架构与后续平台

| 模块 | 职责和移植边界 |
| --- | --- |
| `:core:domain` | 作品、查询、分页、会话和平台能力契约。只依赖可移植类型，复用 Android 原有过滤与文件名规则 |
| `:core:novel` | 公用文档模型、文本解析和字符锚点。HTML、压缩包与 OpenCC 的 JVM 实现留在平台侧 |
| `:core:design` | 平板主题、分栏、引导、通知、宿主字体与四语资源，复用原有 Compose 组件 |
| `:feature:browse`、`:feature:library`、`:feature:reader` | 浏览交互、个人中心与设置、本地和在线阅读。功能模块互不依赖 |
| `:sharedApp` | 标签页、返回栈、命令面板、跨页面跳转与详情槽位，接收宿主提供的 `AppServices` |
| `:lib:pixivapi`、`:core:network` | 前者指向 [独立 JVM 适配目录](../lib/pixivapi/desktop)，复用原有 API、模型与拦截器。后者提供会话、站点、专用图片请求与平台凭据实现 |
| `:core:data`、`:core:download` | JDBC 数据库、备份兼容、持久队列、媒体处理与文档导出，当前实现面向 JVM |
| `:desktopApp` | 组合根、窗口、单实例、协议、文件选择、剪贴板、图像解码与安装包 |

平板组件清单在 [tabletSources](build.gradle.kts) 中。各模块的 `tabletViews` 任务选取 Android 源文件，只映射宿主相关的导入。章节排版、主题和部分业务规则另由 `tabletReader`、`tabletTheme`、`sharedRules` 同步。新增页面时先把导航、网络和系统操作移到宿主适配层，通过状态和回调连接原组件。避免复制生成目录里的文件。

[tabletLabels](core/design/build.gradle.kts) 读取 app、core 和 feature 的简中、英文、繁中、日文 XML。只把桌面新增入口写进各语言的 `desktop.xml`，因系统能力而不同的提示放进 `platform.xml`。翻译缺失、重复的资源名、占位参数不一致以及未映射的平台导入由源码检查拦截。桌面端使用 Android 开源项目的 [Roboto](https://android.googlesource.com/platform/external/roboto-fonts/+/refs/heads/main/) 和 [Noto Sans CJK](https://android.googlesource.com/platform/external/noto-fonts/+/refs/heads/main/notosanscjk/) 字体，原始文件和许可见 [fonts](desktopApp/src/main/resources/fonts/NOTICE.txt)。

添加平台时，先在 [独立构建](build.gradle.kts) 为共享模块增加目标，验证 `core:domain`、文本解析和公共 UI。随后由新宿主提供账号、存储、图片、下载、文件及系统集成，按账号代次创建和释放服务。其他 JVM 桌面系统可以先复用桌面模块，再适配钥匙串、协议、路径与打包。原生或浏览器目标需要另行实现依赖 JDBC、AAR、Swing 和文件系统的部分。公共页面不判断操作系统名称。

## Android 保护与放行

根工程不引入桌面模块。原 `:app` 的依赖、入口、版本规则、签名、Room 迁移、MMKV、多账号逻辑和 WorkManager 路径保持独立。共用的令牌刷新、阅读进度计算和搜图解析在原包名下分文件维护。桌面构建选取这些源文件时不修改原文件。

- Android 验证仍在仓库根目录执行。运行 `python -B scripts/check_android_sources.py`、`python -B scripts/check_android_compat.py`、`gradlew checkModuleDependencies :app:compileDebugKotlin testDebugUnitTest lintDebug`。有两个 Release 构建的映射后再加 `--release` 检查 Worker 全名。
- [Android 检查](../.github/workflows/android-checks.yml) 包含 16 KB 系统镜像上的数据库、阅读器、应用、发现页和个人页测试。覆盖演练和未签名 APK 校验只在手动启动时运行。升级脚本限于没有个人数据的全新 CI 模拟器。
- 手动运行 [Desktop checks](../.github/workflows/desktop-checks.yml) 可下载桌面测试附件。推送[版本标签](../README.md#发布)时，[发布工作流](../.github/workflows/release-apk.yml) 会复用这些构建和启动检查，确认三端所有包齐全后再发布。
- 标签构建用 `desktopVersion` 指定应用版本和便携包版本。Windows 安装器的内部版本 `windowsPackageVersion` 为 `X.Y.(Z × 300 + S)`，Alpha、Beta、RC 的 `S` 分别为 `N`、`100 + N`、`200 + N`，正式版为 `300`。DEB 内部将预发布分隔符 `-` 换为 `~`，保证同版本的预发布包排在正式版之前。Release 附件名保留标签中的版本号。
- 桌面预览不触发 Android 切换。真实账号、设备性能、正式签名升级和预发布观察完成前，保留原生产入口以及所有旧实现。若未来决定接入共享首页，先在内部包单独选路，保留原数据仓库，确保只实例化一套写入逻辑，并准备同签名、更高版本号的恢复包。
