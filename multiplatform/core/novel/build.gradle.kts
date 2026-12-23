import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val documentFiles = listOf("**/NovelBlock.kt", "**/NovelDocument.kt", "**/TxtNovelParser.kt", "**/MarkdownNovelParser.kt")
val novelSources = rootProject.file("../core/novel/src/main")
val documents = tasks.register<Sync>("sharedDocuments") {
    from(novelSources.resolve("java")) { include(documentFiles) }
    into(layout.buildDirectory.dir("generated/documents"))
}
extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain {
        kotlin.srcDir(documents)
        dependencies { api(project(":core:domain")) }
    }
    sourceSets.getByName("desktopMain") {
        kotlin.srcDir(novelSources.resolve("java"))
        kotlin.exclude(documentFiles)
        resources.srcDir(novelSources.resolve("resources"))
        dependencies { implementation(libs.jsoup); implementation(libs.json) }
    }
    sourceSets.getByName("desktopTest") {
        kotlin.srcDir(rootProject.file("../core/novel/src/test/java"))
        resources.srcDir(rootProject.file("../core/novel/src/test/resources"))
        dependencies { implementation(libs.junit) }
    }
}
