plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.notification"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))

    testImplementation(libs.junit)
}
