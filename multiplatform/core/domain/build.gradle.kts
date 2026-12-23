import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

// 使用独立目录，避免安卓插件把同目录中未选中的安卓源码也加入编译。
val sharedRules = tasks.register<Sync>("sharedRules") {
    from(rootProject.file("../core/common/src/main/java")) {
        include("**/WallpaperPool.kt", "**/StorageBreakdownData.kt", "**/LoadState.kt", "**/ComicDisplay.kt", "**/AppModes.kt", "**/AppLanguageCode.kt", "**/NovelCardModel.kt", "**/SeriesDetailInfo.kt", "**/AuthorInfo.kt", "**/BatchProgress.kt", "**/BatchPage.kt", "**/Adaptive.kt", "**/ContentFilterConfig.kt", "**/IllustDisplayConfig.kt",
            "**/PixivLink.kt", "**/FollowSort.kt", "**/NovelLanguageMatch.kt", "**/CommentSpamFilter.kt", "**/IllustFileNameTemplate.kt", "**/NovelFileName.kt",
            "**/NovelFileNameTemplate.kt", "**/ToggleUiState.kt")
    }
    from(rootProject.file("../core/database/src/main/java")) { include("**/entity/DownloadTypes.kt") }
    from(rootProject.file("../core/network/src/main/java")) { include("**/update/ReleaseVersions.kt", "**/search/SauceNaoMatch.kt", "**/model/InboxItem.kt", "**/fanbox/FanboxDisplay.kt", "**/session/NetworkForm.kt") }
    from(rootProject.file("../core/detail/src/main/java")) { include("**/DetailSelection.kt") }
    from(rootProject.file("../core/network/src/main/java")) {
        include("**/translate/TranslationOptions.kt")
        filter { line: String -> line.takeUnless { it == "import androidx.annotation.Keep" || it == "@Keep" } }
    }
    from(rootProject.file("../feature/discover/src/main/java")) {
        include("**/state/SearchFilters.kt", "**/state/SearchRequest.kt")
        // 桌面和 JS 不运行 Android 的 R8，保留完全相同的筛选值与匹配规则。
        filter { line: String -> line.takeUnless { it == "import androidx.annotation.Keep" || it == "@Keep" } }
    }
    into(layout.buildDirectory.dir("generated/rules"))
}
extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain {
        kotlin.srcDir(sharedRules)
        dependencies { api("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.get()}") }
    }
}
