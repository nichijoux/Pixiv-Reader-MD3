plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.fanbox"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:network"))

    testImplementation(libs.junit)
}
