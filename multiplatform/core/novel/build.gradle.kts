import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val novelSources = rootProject.file("../core/novel/src/main")
extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain {
        dependencies { api(project(":core:domain")) }
    }
    sourceSets.getByName("desktopMain") {
        kotlin.srcDir(novelSources.resolve("java"))
        resources.srcDir(novelSources.resolve("resources"))
        dependencies {
            implementation(libs.gson)
            implementation(libs.jsoup)
            implementation(libs.json)
        }
    }
    sourceSets.getByName("desktopTest") {
        kotlin.srcDir(rootProject.file("../core/novel/src/test/java"))
        resources.srcDir(rootProject.file("../core/novel/src/test/resources"))
        dependencies { implementation(libs.junit) }
    }
}
