import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        api(project(":core:components"))
    }
    sourceSets.commonTest.dependencies { implementation(libs.kotlinx.coroutines.test) }
}
