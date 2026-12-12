# PixivReader

<p align="center">
  <em>非官方 Pixiv 安卓客户端</em>
</p>

**[English](./README-en.md) | 简体中文**

> 🌐 **在线发布页**：<https://nichijoux.github.io/Pixiv-Reader-MD3/> —— APK 下载、安装方法与多端界面预览。

> ⚠️ 本项目为**非官方**第三方客户端，与 Pixiv Inc. 无关。所有插画、漫画、小说作品版权归原作者或 Pixiv 所有。使用本应用产生的账号风险（如 Pixiv 对第三方客户端的风控、OAuth 登录限制等）由使用者自行承担，请遵守 Pixiv 服务条款。

## 界面预览

<p align="center">
  <img src="docs/assets/screens/phone-home.png" width="180" alt="首页推荐流">
  <img src="docs/assets/screens/phone-ranking.png" width="180" alt="漫画排行榜">
  <img src="docs/assets/screens/phone-discover.png" width="180" alt="发现页">
  <img src="docs/assets/screens/phone-illust.png" width="180" alt="插画详情页">
  <img src="docs/assets/screens/phone-reader.png" width="180" alt="小说阅读器">
  <img src="docs/assets/screens/tablet-novel.png" width="400" alt="平板端小说详情双栏">
</p>

## 功能

- **插画 / 漫画**：瀑布流浏览、作品详情（Hero 封面过渡、列表内左右横滑切图、收藏用户列表与底部「二段上滑」原比例相关作品瀑布流）、大图缩放、ugoira 动态插画播放与导出（**MP4 视频 / ZIP 帧包**）、漫画系列详情、画师主页相似画师推荐、排行榜（日 / 周 / 月 / 男性向 / 女性向 / 新人 / R-18 滑动切段 + 触底分页）。
- **小说**：在线阅读（进度记忆与首页「继续阅读」）、小说默认显示语言筛选（全部 / 仅中文 / 仅日语）、小说排行榜、本地 **TXT / EPUB / Markdown** 导入与独立进度阅读、导出（**TXT / EPUB / Markdown / PDF / DOCX**）。
- **发现 / 生态**：插画 / 小说 / 用户检索、常用搜索保存与热门标签、pixivision 特辑、画师榜 / AI 榜 / 年代榜 / 壁纸榜；**FANBOX**（原生主页/帖子 + WebView 回退）与 **pixiv COMIC**（原生更新/排行/搜索与免费章节阅读）；私信跳转系统浏览器。
- **追更**：小说 / 漫画系列追更、系列详情页、追更管理（小说 / 漫画分段 + 行内取消）。
- **评论**：文本评论 + 文字表情 + pixiv 贴纸（stamp），悬浮双胶囊输入与表情面板，可删除自己的评论。
- **历史 / 稍后再看 / 屏蔽**：浏览历史与搜索历史；全局「安全模式（隐藏 R-18）」与「过滤 AI 生成作品」开关；统一卡片长按预览菜单，支持加入稍后再看（管理页支持作品 / 小说分段与一键清空）与屏蔽作品（整卡模糊遮罩 + 屏蔽管理页）。
- **下载**：插画 / 分页 / 小说导出、插画按画师分目录与自定义命名模板、用户作品批量下载及收藏夹/搜索结果多选批量下载，WorkManager 后台任务、下载管理状态筛选与检索、系统进度通知与 **Android 16 实况胶囊（Live Updates）**、失败重试。
- **收藏 / 关注 / 书签**：收藏编辑器支持公开 / 私密与标签编辑，用户主页支持长按私密关注。
- **个性化**：Material 3 Expressive 动效、深色模式 + 动态取色 + 彩色风格开关、双样式自动隐藏底栏（贴边栏 / 悬浮胶囊，支持指示器跟手滑动与半途预览）、应用内 **简体中文 / 繁体中文 / English** 语言切换、跟随系统或自定义字号缩放。
- **其他**：首页信息流快照（冷启动秒开、断网可离线浏览）、应用内更新检查与流式下载 APK 自动安装、离线查看当前版本更新日志、实景聚光灯引导、`pixiv://` 深链与系统分享直达。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Kotlin 2.4 |
| UI | Jetpack Compose（Material 3 Expressive） |
| 架构 | 单 Activity + Compose Navigation，MVVM |
| DI | Hilt |
| 数据 | Room、DataStore、MMKV（会话 token） |
| 网络 | Retrofit / OkHttp / Gson（`lib:pixivapi` 为 vendor 的 pixiv API 封装模块） |
| 后台 | WorkManager（下载、导出） |
| 解析 | jsoup；PDFBox（PDF 导出）；Android-OpenCC（简繁转换） |
| 图片 / 交互 | Coil（自动 Referer）、Telephoto（相册级缩放）、Reveal（实景聚光灯引导） |

各 Feature 独立声明依赖，禁止相互引用。`core/data` 的业务仓库协调网络、Room 和缓存，`core/detail` 复用插画和小说详情状态，`core/download` 负责下载调度。通用分页和消息状态位于 `core/ui/state`，评论和排行组件分别位于 `core/comment` 和 `core/ranking`。

## 构建

- **环境要求**：Android 8.0（API 26）及以上；JDK 21；Gradle 9.7.1（wrapper）。
- 命令行构建（Windows，无 Android Studio）：

```powershell
# 设置 JDK（按本机路径修改）
$env:JAVA_HOME = "C:\Users\<user>\.jdks\jbr-21.0.11"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

# 快速编译（推荐验证手段）
.\gradlew.bat checkModuleDependencies :app:compileDebugKotlin --console=plain

# 构建 Debug APK
.\gradlew.bat :app:assembleDebug --console=plain

# 单测（改动涉及模块时）
.\gradlew.bat testDebugUnitTest --console=plain

# 源码检查和 Android Lint
python scripts/check_android_sources.py
.\gradlew.bat lintDebug --continue --max-workers=3

# Room 迁移测试，需连接设备或启动模拟器
.\gradlew.bat :core:database:connectedDebugAndroidTest
```

`build-logic` 中的约定插件统一配置 Android 库、Compose、Hilt 和功能模块。拉取请求会运行质量检查，并校验 `core/database/schemas` 中的 Room 结构快照。

## 发布

推送以下版本 tag 时，GitHub Actions 会自动构建并发布：

| tag 示例 | 发布类型 |
|---|---|
| `v0.6.5` | 正式版，设为 Latest |
| `v0.6.5-alpha.1` | Alpha 预发布版 |
| `v0.6.5-beta.1` | Beta 预发布版 |
| `v0.6.5-rc.1` | RC 预发布版 |

预发布版会标记为 **Pre-release**，可在 GitHub Releases 下载测试；应用内更新检查仅获取正式版。tag 格式为 `vX.Y.Z` 或 `vX.Y.Z-alpha.N` / `-beta.N` / `-rc.N`，主版本号范围为 0–209，次版本号与修订号为 0–99，预发布序号 `N` 为 1–99，均不允许多余的前导零；计算出的 `versionCode` 还须不超过 Android 上限 2,100,000,000。

先提交并推送需要测试的代码（包含 workflow 修改），再创建并推送预发布 tag，例如：

```bash
git tag v0.6.5-beta.1
git push origin v0.6.5-beta.1
```

后续测试递增为 `v0.6.5-beta.2`，验证完成后推送 `v0.6.5` 发布正式版。APK 的 `versionName` 保留预发布后缀，`versionCode` 使用 `(X × 10000 + Y × 100 + Z) × 1000 + S`，其中 Alpha/Beta/RC 的 `S` 分别为 `N` / `100 + N` / `200 + N`，正式版为 `999`，支持从旧正式版依次覆盖安装到后续预发布版与同版本正式版。

APK 按 **ABI 拆分**为 `arm64-v8a`（ARMv8）、`armeabi-v7a`（其它 ARM）与 `x86_64`（模拟器/ChromeOS）三个包。正式版与预发布版共用签名配置，需在仓库 Secrets 配置 `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`（未配置则产出未签名 APK，无法直接安装测试）。

## 致谢 / Attribution

- 受 **[Pixiv-Shaft](https://github.com/CeuiLiSA/Pixiv-Shaft)（GPL-2.0）** 及 pixiv 客户端生态启发，部分 API 封装/登录思路源自/参考该生态。
- 第三方依赖各自遵循其许可证：`lib:pixivapi`（vendor 的 pixiv API 封装，上游源码）、`pixiv-login`、Room、MMKV、Coil、PDFBox 等。

## License

本项目遵循 **GPL-2.0**（见 [LICENSE](./LICENSE)）。
第三方依赖各自遵循其许可证，发布前请核实 `lib:pixivapi`（vendor 的 pixiv API 封装）与 `pixiv-login` 的条款。

---

*本项目仅供学习交流。请尊重作者与 Pixiv 的权益，勿用于商业用途。*
