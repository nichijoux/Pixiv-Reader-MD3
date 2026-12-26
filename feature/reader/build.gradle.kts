plugins {
    id("pixiv.android.feature")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.feature.reader"
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    for (name in listOf("test", "androidTest")) {
        sourceSets[name].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/reading").path)
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:readerui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:interaction"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:novel"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.core.ktx)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}
