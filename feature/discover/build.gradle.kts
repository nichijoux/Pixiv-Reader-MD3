plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.discover"
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))
    implementation(project(":core:ranking"))
    implementation(project(":core:comment"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
