plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.core.network"
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildFeatures { buildConfig = true }
    sourceSets["main"].kotlin.directories.add("src/jvmShared/kotlin")
    sourceSets["test"].kotlin.directories.add("src/jvmSharedTest/kotlin")
    sourceSets["test"].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/download").path)
    sourceSets["androidTest"].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/network").path)
}

dependencies {
    api(project(":lib:pixivapi"))
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:novel"))
    implementation(project(":core:database"))

    implementation(libs.jsoup)
    implementation(libs.mmkv)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.retrofit)
    testImplementation(libs.okhttp)
    androidTestImplementation(libs.androidx.test.runner)
}
