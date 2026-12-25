plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.core.data"
    sourceSets["main"].kotlin.directories.add("src/jvmShared/kotlin")
    sourceSets["test"].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/paging").path)
}

dependencies {
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
