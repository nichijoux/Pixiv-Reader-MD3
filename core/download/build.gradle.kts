plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.core.download"
    sourceSets["test"].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/download").path)
}

dependencies {
    implementation(project(":core:interaction"))
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.retrofit)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
