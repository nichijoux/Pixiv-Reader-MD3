plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.bookmark"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
