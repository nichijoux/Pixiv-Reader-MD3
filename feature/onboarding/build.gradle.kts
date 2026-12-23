plugins {
    id("pixiv.android.compose")
}

android {
    namespace = "com.pixiv.reader.feature.onboarding"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:libraryui"))
    testImplementation(libs.junit)
}
