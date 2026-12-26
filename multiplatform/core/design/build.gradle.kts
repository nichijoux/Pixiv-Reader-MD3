import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain {
        dependencies {
            api(project(":core:domain"))
            implementation(project(":core:interaction"))
            implementation(project(":core:browseui"))
            api(project(":core:components"))
        }
    }
}
