plugins {
    id("pixiv.android.compose")
}

android {
    namespace = "com.pixiv.reader.feature.onboarding"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    testImplementation(libs.junit)
}
