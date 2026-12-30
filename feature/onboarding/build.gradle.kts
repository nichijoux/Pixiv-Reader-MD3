plugins {
    id("pixiv.android.compose")
}

android {
    namespace = "com.pixiv.reader.feature.onboarding"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:libraryui"))
    testImplementation(project(":core:browseui"))
    testImplementation(libs.junit)
}
