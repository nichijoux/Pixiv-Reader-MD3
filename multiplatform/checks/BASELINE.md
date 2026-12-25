# 双端行为基线 · 6d5dcd37

参照版本为 `6d5dcd375849c0103b5b18eed32c6c2fd70f97f2`。在 Windows x64 用 JBR 21.0.11、Gradle 9.7.1 和 Android SDK 37 复验。旧版 Android 有 877 项宿主测试通过，桌面有 420 项通过，联网头像测试按默认配置跳过。

| 核对项 | 两端入口与固定结果 |
| --- | --- |
| B02 构建与窗口 | 根工程和 `-p multiplatform` 独立构建。六个共享模块分别输出到 `build/android-*` 和各模块的 `build`。两端都跑 `AdaptiveTest`、`WorkDetailStateTest`，600 / 840 dp 切换宽度分类，窄窗恢复已选详情，关闭后回到列表。 |
| F04 分页 | `PagedState` 和 `FeedController` 用同一份 `FeedSamples`。可见 ID 4、6、7 对应原始排名 4、7、9。首屏全空最多再取三页，迟到结果不能消耗刷新后的游标，过滤条件不符不恢复。 |
| S01 搜索 | `DiscoverViewModel` 和 `DesktopCatalog` 调用同一份 `SearchApi`。离线 `SearchApiTest` 检查首请求和续页原始 URL。筛选后插画两页分别保留 2、4，小说保留 1、4。 |
| L02 备份 | `BackupCodec` 和 `DesktopLibrary` 互读 [v1 样例](fixtures/backup)。检查空值、时间冲突、720×960 和 600×800 两张卡片及在线位置 700。桌面显示 0.75 / 24 / 1，未编辑时回写 0.60 / 30 / 2。旧搜图密钥、登录态、代理和本机路径不导出。 |
| 连接切换 | `ConnectionSwitchDeviceTest` 和 `DesktopNetworkTest` 用 [同一组设置](fixtures/network)。HTTP 切 SOCKS 不切号，代理和镜像更新，非法端口不生效。桌面旧连接的写请求不自动重放。 |

## 已知差异

- [TXT 和 Markdown](fixtures/reading) 的 UTF-8 与带 BOM 输入均得到「中文 编码示例𠀀」。GB18030 经 Android `openDocument` 正常，桌面 `DesktopBooks.read` 有 12 个 U+FFFD。输入 `41 81` 在 Android 打开失败，桌面得到 `A�`。后两项是旧版缺陷样例。
- [两章导出](fixtures/export) 经 Android 格式写出器和桌面 `writeChapters` 后，TXT、Markdown 首标题分别为「第一卷 潮」和「海 & 空」，其余正文和换行一致。EPUB 首图缺失时只保留 `img_0_1.png`。DOCX 两端都用 `rId2`，图片分别为 `image1.png` 和 `image2.png`。Android 按成功图片编号传入样本，桌面按原槽位编号并流式写入。

## 复验与回退

沿用 [Android 检查](../../.github/workflows/android-checks.yml) 和 [桌面检查](../README.md#复验)。`OpenDocumentDeviceTest` 仅通过测试包私有的 FileProvider 读取临时文件。升级对照用单独的全新模拟器和 [桌面临时目录](../README.md#复验)，按旧版写入、候选版恢复、原版回读的顺序运行。回退可单独还原测试提交，保留原优化分支及参照提交。

原版生产 Kotlin 按源路径去重后共用 368 个文件，Android 独有 308 个，桌面独有 108 个。四对文件的 20 段逐行匹配共 714 行，分别为格式模板 552、内嵌图片 95、ZIP/XML 34、图片模型 33。统计含注释和空行，仅用于对照。
