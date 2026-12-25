import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins { id("org.jetbrains.compose") }

val previewArt = tasks.register<Sync>("previewArt") {
    from(rootProject.file("../feature/onboarding/src/main/res")) { include("drawable/preview_illust_*.xml") }
    from(rootProject.file("../app/src/main/res")) {
        include("drawable/ic_launcher_background.xml", "drawable/ic_launcher_foreground.xml")
    }
    into(layout.buildDirectory.dir("generated/previewArt"))
}

compose.resources {
    generateResClass = always
    publicResClass = true
    packageOfResClass = "com.pixiv.reader.feature.onboarding.images"
    customDirectory("commonMain", layout.dir(previewArt.map { it.destinationDir }))
}

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        implementation(project(":core:domain"))
        implementation(project(":core:interaction"))
        implementation(project(":core:design"))
        implementation(project(":core:libraryui"))
    }
}
