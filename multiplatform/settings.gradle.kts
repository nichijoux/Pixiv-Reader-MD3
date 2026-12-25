pluginManagement {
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
    }
}

dependencyResolutionManagement {
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
    repositories {
        google { content { includeGroupByRegex("androidx.*"); includeGroupByRegex("com\\.(android|google).*") } }
        // 部分仓库仅返回通用 POM。引导层必须按 Gradle 元数据解析 Android 和桌面变体。
        mavenCentral {
            name = "RevealMultiplatform"
            metadataSources { gradleMetadata() }
            content { includeGroup("com.svenjacobs.reveal") }
        }
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.SoxiaLiSA") } }
    }
}
rootProject.name = "PixivReaderMultiplatform"

include(":core:models", ":core:interaction", ":core:labels", ":core:domain", ":core:components", ":core:design", ":core:novel")
include(":core:readerui", ":core:libraryui", ":core:browseui")
include(":feature:browse", ":feature:reader", ":feature:library")
include(":sharedApp", ":desktopApp")
include(":lib:pixivapi", ":core:network", ":core:data", ":core:download")
project(":lib").projectDir = file("../lib")
project(":lib:pixivapi").projectDir = file("../lib/pixivapi/desktop")
