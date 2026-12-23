import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val tabletReader = tasks.register<Sync>("tabletReader") {
    from(rootProject.file("../feature/reader/src/main/java")) {
        include("**/ReaderWorkspace.kt", "**/ReaderPrefsState.kt", "**/ReaderModels.kt", "**/ReaderPageMapping.kt",
            "**/ReaderPaginator.kt", "**/NovelTextSearch.kt", "**/ReaderPanel.kt", "**/PageFoldGeometry.kt",
            "**/ReaderScrollContent.kt", "**/ReaderProgress.kt", "**/ChapterLayout.kt")
    }
    into(layout.buildDirectory.dir("generated/tabletReader"))
}

val layoutTests = tasks.register<Sync>("layoutTests") {
    from(rootProject.file("../feature/reader/src/test/java")) {
        include("**/PageFoldGeometryTest.kt", "**/ReaderPageMappingTest.kt", "**/ReaderPanelTest.kt",
            "**/ReaderRenderContractTest.kt", "**/ReaderScrollItemsTest.kt", "**/ChapterLayoutTest.kt",
            "**/ReaderWorkspaceTest.kt")
    }
    into(layout.buildDirectory.dir("generated/layoutTests"))
}

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain { kotlin.srcDir(tabletReader) }
    sourceSets.getByName("desktopTest") {
        kotlin.srcDir(layoutTests)
        dependencies { implementation(libs.junit) }
    }
    sourceSets.commonMain.dependencies {
        implementation(project(":core:domain"))
        implementation(project(":core:design"))
        implementation(project(":core:novel"))
    }
}
