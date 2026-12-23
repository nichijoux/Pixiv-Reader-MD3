plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.auth"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:libraryui"))
    implementation(project(":core:network"))

    implementation(libs.androidx.browser)
}
