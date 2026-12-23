import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform") version libs.versions.kotlin.get() apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    id("org.jetbrains.compose") version "1.12.2" apply false
    id("com.android.kotlin.multiplatform.library") version libs.versions.agp.get() apply false
}

val shared = setOf(":core:domain", ":core:novel", ":core:design", ":feature:browse", ":feature:reader", ":feature:library", ":sharedApp")
val withAndroid = providers.gradleProperty("androidTarget").map(String::toBooleanStrict).orElse(false)
val checkModuleDependencies = tasks.register("checkModuleDependencies") {
    group = "verification"
    description = "校验共享代码及每个目标的项目依赖方向"
    doLast {
        val production = Regex("(?i).*(api|implementation|compileOnly|runtimeOnly)$")
        val edges = subprojects.associate { from ->
            from.path to from.configurations.filter {
                production.matches(it.name) && !it.name.contains("test", ignoreCase = true)
            }.flatMap { it.dependencies.withType<ProjectDependency>().map { d -> d.path } }.toSet()
        }
        val visited = mutableSetOf<String>()
        val active = mutableSetOf<String>()
        fun visit(from: String) {
            check(from !in active) { "发现循环依赖：$active → $from" }
            if (!visited.add(from)) return
            active.add(from)
            for (dest in edges.getValue(from)) {
                val allowed = when {
                    from == ":desktopApp" -> dest == ":sharedApp" || dest.startsWith(":core:")
                    from == ":sharedApp" -> dest.startsWith(":feature:") || dest.startsWith(":core:")
                    from.startsWith(":feature:") -> dest.startsWith(":core:")
                    from == ":core:domain" -> false
                    from.startsWith(":core:") -> dest.startsWith(":core:") || dest.startsWith(":lib:")
                    else -> dest.startsWith(":lib:")
                }
                check(allowed && (from !in shared || dest in shared)) { "非法依赖：$from → $dest" }
                visit(dest)
            }
            active.remove(from)
        }
        edges.keys.forEach(::visit)
    }
}

// 只映射不同宿主的 import，组件函数体直接编译 Android 平板源码。
val tabletSources = mapOf(
    ":sharedApp" to mapOf("app" to listOf("TabletCommands")),
    ":core:design" to mapOf(
        "core/ui" to listOf(
            "CommandPalette", "GestureHintCard", "NotificationStack", "ReleaseHistoryList", "ChangelogMarkdown",
            "IllustCardLayout", "NovelCardLayout", "CardActionSheet", "ListDetailLayout", "ListDetailOverlay", "AdaptiveContent", "TabletNavigationRail", "WaterfallCover", "BlockedCard",
            "PixivBottomSheet", "ReverseSearchItems", "BookmarkEditorLayout", "CreatorProfileLayout", "SeriesCardLayout", "StatusPill",
            "SegmentedPager", "CompactFilterChip", "PillSegmented", "ProfileHeaderData", "PillSelectButton", "ConfirmDialog", "PixivTextField", "SelectionBatchBar",
            "NestedScrollIsolation", "DetailTags", "AdaptiveNavigationBar", "AdaptiveScaffold", "BottomBarPanel", "ExpandableBottomPanel",
            "DetailActionBottomBar", "HeroTransition", "SeamlessCanvasMath", "ZoomableVerticalCanvas",
            "IllustPagerFrame", "IllustInfoLayout", "IllustDetailGrid", "IllustRelatedGate", "IllustDetailSkeleton",
            "VerticalActionButton", "FollowPillButton", "UserAvatar", "StatMetricItem", "TagChip", "RankColor", "BackTopAppBar",
            "FeedPhase", "PagedFeedLayout", "CreatorColumn", "HtmlCaptionText", "CaptionLayout", "CaptionTranslateLayout", "LoadMoreItem", "Skeleton", "IllustWaterfallSkeleton", "StatusViews", "ConnectivityState", "PinchCompactCardGesture",
        ),
        "core/ranking" to listOf("RankingBanner", "RankingBannerSkeleton", "RankingDateFilter", "RankingModeInfo", "RankingPager", "RankingContent", "RankingIllustSkeleton"),
    ),
    ":feature:browse" to mapOf(
        "feature/onboarding" to listOf("AppTourHost"),
        "feature/discover" to listOf(
            "ReverseSearchError", "ReverseSearchLayout", "DiscoverRankingModes", "EraHeader", "DiscoverSearchBar", "DiscoverIdleLayout", "DiscoverSuggestions", "DiscoverModels", "SearchPlan",
            "FilterOptions", "FilterSheet", "FilterPickers", "ActiveFilterChips", "SearchResultHeader", "PixivisionLayout",
        ),
        "feature/user" to listOf("HistoryTabs", "StoredWorkLayout", "UserPageLayout", "UserHeaderLayout", "UserTabs", "UserBatchDownloadLayout", "UserRestrictedLayout"),
        "feature/bookmark" to listOf("BookmarkHeader", "BookmarkTypes"),
        "feature/illust" to listOf("IllustDetailActions", "IllustQuickActions"),
        "feature/viewer" to listOf("ViewerControls", "ViewerChrome", "ViewerDragDismiss", "ViewerPull", "ViewerGestureHints"),
        "feature/follow" to listOf("FollowUserColumn"),
        "feature/home" to listOf("HomeSearchBar", "HomeHeader"),
        "feature/fanbox" to listOf("FanboxHomeLayout", "FanboxPostLayout", "FanboxContentState", "FanboxDate", "FanboxPostSkeleton"),
        "feature/comic" to listOf("ComicHomeLayout", "ComicSearchLayout", "ComicWorkLayout", "ComicWorkCard",
            "ComicHomeSkeleton", "ComicUiUtil", "ComicPageState", "ComicRankingMode"),
        "feature/notification" to listOf("NotificationLayout", "NotificationLink", "RelativeTime"),
        "feature/watchlist" to listOf("WatchlistLayout"),
        "feature/manga" to listOf("MangaTopBar", "MangaSeriesHeader", "ArtworkRankingModes"),
        "feature/novel" to listOf(
            "ContinueReadingLayout", "NovelRankingModes", "RankingLanguageMenu", "NovelDownloadLayout", "NovelExportFormat", "NovelFeedSkeleton", "NovelTopBar", "NovelHeaderLayout", "NovelBannerLayout", "NovelDetailLayout",
            "NovelSeriesHeaderLayout", "NovelSeriesListLayout", "NovelDetailSkeleton", "NovelDetailStyles", "NovelDetailToc", "NovelDetailActions",
        ),
        "core/comment" to listOf(
            "EmoteDraftCodec", "PixivEmojiTag", "CommentInput", "CommentListContent", "CommentSort",
            "CommentPagingGate", "CommentReplies", "CommentPaneHeader",
        ),
    ),
    ":feature:library" to mapOf(
        "feature/auth" to listOf("LoginLayout"),
        "feature/onboarding" to listOf("AppearanceSetupScreen", "AppearanceSamples", "DisclaimerScreen"),
        "core/data" to listOf("DownloadLinks"),
        "feature/user" to listOf(
            "DownloadTabs", "DownloadFilters", "DownloadTiles", "DownloadsLayout", "DownloadLinksLayout", "BatchDownloadBanner",
            "MeDesktopWallpaperSection", "MeChangelogDialog", "MeSystemLayout", "StorageOverview", "StorageFormatting", "IllustFileNameTemplateDialog", "NovelFileNameTemplateDialog",
            "MeTranslationSection", "MeNetworkLayout", "MeDraftFeedback", "MeContent", "MeAccountSection", "MeComponents", "MeSettingsPanes",
            "MeAppearanceSection", "MeBrowseSection", "MePrivacySection", "AboutLayout", "BlockedLayout",
        ),
    ),
    ":feature:reader" to mapOf(
        "feature/reader" to listOf("ReaderTranslationChunks", "ReaderTranslationController",
            "ReaderTranslationPanel", "ReaderTranslationLayer", "ReaderSearchPanel", "ReaderPagerContent", "SimulationPageContent",
            "RenderReaderPage", "ReaderTocSheet", "ReaderBars", "ReaderPalette", "ReaderSettingsSheet",
            "ReaderMarkerLookup", "ReaderMarkerSync", "ReaderTapZones", "ReaderGestureInput", "ReaderGestureHints"),
    ),
)

subprojects {
    group = "com.pixiv.reader"
    tasks.matching { it.name == "check" }.configureEach { dependsOn(checkModuleDependencies) }
    if (path in shared) {
        apply(plugin = "org.jetbrains.kotlin.multiplatform")
        val composeModule = path != ":core:domain" && path != ":core:novel"
        if (composeModule) {
            apply(plugin = "org.jetbrains.kotlin.plugin.compose")
            apply(plugin = "org.jetbrains.compose")
        }
        if (withAndroid.get()) apply(plugin = "com.android.kotlin.multiplatform.library")
        val modulePath = path
        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(21)
            jvm("desktop")
            if (withAndroid.get()) {
                (targets.getByName("android") as KotlinMultiplatformAndroidLibraryTarget).apply {
                    namespace = "com.pixiv.reader.multiplatform" + modulePath.replace(':', '.')
                    compileSdk = 37
                    minSdk = 26
                    if (file("src/commonTest").isDirectory) withHostTest {}
                    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
                }
            }
            if (project.path == ":core:domain" && providers.gradleProperty("verifyPortable").isPresent) js { nodejs() }
            tabletSources[modulePath]?.let { modules ->
                val views = tasks.register<Sync>("tabletViews") {
                    // Sync 默认不追踪行过滤闭包内映射的变更，增量构建须显式跟踪规则。
                    inputs.file(rootProject.buildFile).withPathSensitivity(PathSensitivity.RELATIVE)
                    filteringCharset = "UTF-8"
                    duplicatesStrategy = DuplicatesStrategy.FAIL
                    modules.forEach { (source, files) ->
                        from(rootProject.file("../$source/src/main/java")) {
                            files.forEach { include("**/$it.kt") }
                        }
                    }
                    filter { line: String ->
                        when (line) {
                            "import androidx.compose.ui.res.stringResource" ->
                                "import org.jetbrains.compose.resources.stringResource\n" +
                                    "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as R"
                            "import com.pixiv.reader.feature.notification.R as NotificationR" ->
                                "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as NotificationR"
                            "import com.pixiv.reader.feature.manga.R as MangaR" ->
                                "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as MangaR"
                            "import com.pixiv.reader.feature.bookmark.R as BookmarkR" ->
                                "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as BookmarkR"
                            "import com.pixiv.reader.feature.user.R as UserR" ->
                                "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as UserR"
                            "import com.pixiv.reader.feature.novel.R as NovelR" ->
                                "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as NovelR"
                            "import com.pixiv.reader.feature.discover.R as DiscoverR" ->
                                "import com.pixiv.reader.shared.resources.*\n" +
                                    "import com.pixiv.reader.shared.resources.Res as DiscoverR"
                            "import com.pixiv.reader.core.network.download.UgoiraExportFormat" ->
                                "import com.pixiv.reader.core.database.entity.ExportFormat as UgoiraExportFormat"
                            "import com.pixiv.api.model.Comment" -> "import com.pixiv.reader.shared.Comment"
                            "import com.pixiv.api.model.Stamp" -> "import com.pixiv.reader.shared.Sticker as Stamp"
                            "import com.pixiv.api.model.SearchGenreOption" -> "import com.pixiv.reader.shared.SearchGenreOption"
                            "import com.pixiv.api.model.SearchLangOption" -> "import com.pixiv.reader.shared.SearchLangOption"
                            "import androidx.compose.ui.window.Dialog" ->
                                "import com.pixiv.reader.shared.design.Dialog"
                            "import androidx.compose.material3.Text" ->
                                "import com.pixiv.reader.shared.design.TabletText as Text"
                            "import androidx.compose.material3.rememberModalBottomSheetState" ->
                                "import com.pixiv.reader.shared.design.rememberModalBottomSheetState"
                            "import androidx.compose.material3.ModalBottomSheet" ->
                                "import com.pixiv.reader.shared.design.ModalBottomSheet"
                            "import androidx.activity.compose.BackHandler" -> "import com.pixiv.reader.shared.design.BackHandler"
                            "import com.pixiv.reader.core.common.R as CoreR" ->
                                "import com.pixiv.reader.shared.resources.Res as CoreR"
                            "import com.pixiv.reader.core.ui.R as UiR" ->
                                "import com.pixiv.reader.shared.resources.Res as UiR"
                            "import com.pixiv.reader.core.ui.R as CoreUiR" ->
                                "import com.pixiv.reader.shared.resources.Res as CoreUiR"
                            "import com.pixiv.reader.core.comment.R",
                            "import com.pixiv.reader.core.ranking.R",
                            "import com.pixiv.reader.core.ui.R",
                            "import com.pixiv.reader.feature.onboarding.R",
                            "import com.pixiv.reader.feature.fanbox.R",
                            "import com.pixiv.reader.feature.comic.R",
                            "import com.pixiv.reader.feature.discover.R",
                            "import com.pixiv.reader.feature.follow.R",
                            "import com.pixiv.reader.feature.novel.R",
                            "import com.pixiv.reader.feature.user.R",
                            "import com.pixiv.reader.feature.reader.R" -> null
                            "import com.pixiv.reader.core.ui.component.image.PixivImage" ->
                                "import com.pixiv.reader.shared.design.PixivImage"
                            else -> line
                        }
                    }
                    filesMatching(listOf(
                        "**/onboarding/ui/Appearance*.kt", "**/input/PillSegmented.kt",
                        "**/input/FollowPillButton.kt", "**/card/IllustCardLayout.kt",
                    )) {
                        filter { line: String ->
                            line.replace("import org.jetbrains.compose.resources.stringResource",
                                "import com.pixiv.reader.shared.design.previewText as stringResource")
                        }
                    }
                    into(layout.buildDirectory.dir("generated/tabletViews"))
                }
                sourceSets.commonMain { kotlin.srcDir(views) }
            }
            sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
        }
    }
}
