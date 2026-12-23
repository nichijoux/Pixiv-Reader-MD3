import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val tabletBehaviorTests = tasks.register<Sync>("tabletBehaviorTests") {
    from(rootProject.file("../core/comment/src/test/java")) {
        include("**/EmoteDraftCodecTest.kt", "**/CommentPagingGateTest.kt")
    }
    from(rootProject.file("../feature/discover/src/main/java")) {
        include("**/SearchDates.kt", "**/ResolveSearchPlan.kt", "**/SearchHistoryCodec.kt")
    }
    from(rootProject.file("../feature/discover/src/test/java")) {
        include("**/SearchPlanTest.kt", "**/SearchFilterSortTest.kt", "**/FilterOptionsTest.kt")
    }
    from(rootProject.file("../feature/notification/src/test/java")) {
        include("**/NotificationLinkTest.kt", "**/RelativeTimeTest.kt")
        filter { line: String ->
            if (line == "package com.pixiv.reader.feature.notification")
                "$line\n\nimport com.pixiv.reader.shared.resources.*\nimport com.pixiv.reader.shared.resources.Res as R"
            else line
        }
    }
    into(layout.buildDirectory.dir("generated/tabletBehaviorTests"))
}
val jvmNotifications = tasks.register<Sync>("jvmNotifications") {
    from(rootProject.file("../feature/notification/src/main/java")) { include("**/NotificationClock.kt") }
    filter { line: String -> if (line.startsWith("fun notification")) "actual $line" else line }
    into(layout.buildDirectory.dir("generated/notificationClock"))
}
extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.matching { it.name == "desktopMain" || it.name == "androidMain" }.configureEach {
        kotlin.srcDir(jvmNotifications)
    }
    sourceSets.getByName("desktopTest") {
        kotlin.srcDir(tabletBehaviorTests)
        dependencies {
            implementation(libs.junit)
            implementation(libs.gson)
        }
    }
    sourceSets.commonMain.dependencies {
        implementation(project(":core:domain"))
        implementation(project(":core:design"))
        implementation("com.svenjacobs.reveal:reveal-shapes:${libs.versions.reveal.get()}")
    }
}
