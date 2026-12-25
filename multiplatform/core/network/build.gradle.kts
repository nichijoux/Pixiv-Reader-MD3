plugins { alias(libs.plugins.kotlin.jvm) }

val desktopLinks = tasks.register<Sync>("desktopLinks") {
    from(rootProject.file("../core/data/src/main/java")) {
        include(
            "**/data/UserBlockActions.kt",
            "**/data/UserProfileMapper.kt",
            "**/data/SeriesDetailCache.kt",
            "**/data/SeriesDetailLoader.kt",
        )
    }
    from(rootProject.file("../core/network/src/main/java")) {
        include(
            "**/download/CancellableCall.kt",
            "**/update/ReleaseHistory.kt",
            "**/search/SauceNaoParser.kt",
            "**/novel/NovelMarkerLookup.kt",
            "**/session/WebSessionToken.kt",
            "**/fanbox/FanboxBodyParser.kt",
            "**/fanbox/FanboxDisplayMapper.kt",
            "**/model/ComicDisplayMapper.kt",
            "**/model/InboxMapper.kt",
            "**/translate/TranslationJvm.kt",
            "**/translate/TextTranslator.kt",
            "**/session/NetworkSettings.kt",
        )
    }
    into(layout.buildDirectory.dir("generated/links"))
}
val parserTests = tasks.register<Sync>("parserTests") {
    from(rootProject.file("../core/network/src/test/java")) {
        include(
            "**/update/ReleaseHistoryTest.kt",
            "**/search/SauceNaoParserTest.kt",
            "**/fanbox/FanboxParsingTest.kt",
            "**/translate/TextTranslatorTest.kt",
            "**/translate/TextTranslatorCancellationTest.kt",
        )
    }
    into(layout.buildDirectory.dir("generated/parserTests"))
}
kotlin {
    jvmToolchain(21)
    sourceSets.test {
        kotlin.srcDir(rootProject.file("checks/fixtures/download"))
        kotlin.srcDir(parserTests)
        kotlin.srcDir(rootProject.file("../core/network/src/jvmSharedTest/kotlin"))
        kotlin.srcDir(rootProject.file("checks/fixtures/reading"))
        kotlin.srcDir(rootProject.file("checks/fixtures/network"))
    }
    sourceSets.main {
        kotlin.srcDir(desktopLinks)
        kotlin.srcDir(rootProject.file("../core/common/src/jvmShared/kotlin"))
        kotlin.srcDir(rootProject.file("../core/network/src/jvmShared/kotlin"))
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":lib:pixivapi"))
    implementation(project(":core:novel"))
    implementation(libs.jsoup)
    compileOnly("androidx.annotation:annotation:1.9.1")
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
