import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.matching { it.name == "desktopMain" || it.name == "androidMain" }.configureEach {
        kotlin.srcDir("src/jvmShared/kotlin")
        dependencies { implementation(libs.gson) }
    }
    sourceSets.commonTest.dependencies { implementation(libs.kotlinx.coroutines.test) }
    sourceSets.commonMain.dependencies {
        api("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.get()}")
    }
}
