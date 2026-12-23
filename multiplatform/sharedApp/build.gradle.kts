import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        implementation(project(":core:domain"))
        implementation(project(":core:design"))
        implementation(project(":core:browseui"))
        implementation(project(":core:libraryui"))
        implementation(project(":core:novel"))
        implementation(project(":feature:browse"))
        implementation(project(":feature:library"))
        implementation(project(":feature:reader"))
    }
}
