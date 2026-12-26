import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        api(project(":core:components"))
        implementation(project(":core:interaction"))
        implementation(libs.reveal.shapes)
    }
    sourceSets.matching { it.name == "desktopMain" || it.name == "androidMain" }.configureEach {
        kotlin.srcDir("src/jvmShared/kotlin")
    }
    sourceSets.matching { it.name == "desktopTest" || it.name == "androidHostTest" }.configureEach {
        kotlin.srcDir("src/jvmSharedTest/kotlin")
        dependencies { implementation(libs.gson) }
    }
}
