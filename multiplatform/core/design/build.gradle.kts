import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain {
        dependencies {
            api(project(":core:domain"))
            implementation(project(":core:interaction"))
            api(project(":core:components"))
        }
    }
}
