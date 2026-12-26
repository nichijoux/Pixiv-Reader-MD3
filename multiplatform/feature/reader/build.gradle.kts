import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        implementation(project(":core:domain"))
        implementation(project(":core:design"))
        implementation(project(":core:readerui"))
        implementation(project(":core:browseui"))
        implementation(project(":core:novel"))
    }
}
