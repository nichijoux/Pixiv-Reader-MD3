plugins {
    id("pixiv.android.feature")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.feature.user"
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    sourceSets["main"].kotlin.directories.add("src/jvmShared/kotlin")
    sourceSets["test"].kotlin.directories.add("src/jvmSharedTest/kotlin")
    sourceSets["test"].resources.directories.add(rootProject.file("multiplatform/checks/fixtures/backup").path)
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:libraryui"))
    implementation(project(":core:network"))
    implementation(project(":core:detail"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
    implementation(project(":core:comment"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))

    implementation(libs.androidx.core.ktx)
    // SAF 目录访问（下载位置 DocumentFile）
    implementation(libs.androidx.documentfile)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
}
