pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
        // pixiv-login (com.github.SoxiaLiSA) 由 JitPack 发布
        maven { url = uri("https://jitpack.io") }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "PixivReader"

include(":app")

// vendor 的 pixiv API 模块（上游源码封装）
include(":lib:pixivapi")

// core 层
include(":core:common")
include(":core:network")
include(":core:data")
include(":core:detail")
include(":core:download")
include(":core:database")
include(":core:datastore")
include(":core:ui")
include(":core:novel")
include(":core:comment")
include(":core:ranking")

// feature 层
include(":feature:auth")
include(":feature:home")
include(":feature:discover")
include(":feature:illust")
include(":feature:viewer")
include(":feature:novel")
include(":feature:reader")
include(":feature:user")
include(":feature:bookmark")
include(":feature:watchlist")
include(":feature:notification")
include(":feature:manga")
include(":feature:follow")
include(":feature:onboarding")
include(":feature:fanbox")
include(":feature:comic")
