import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain {
        dependencies {
            api(project(":core:domain"))
            api(project(":core:components"))
        }
    }
}
