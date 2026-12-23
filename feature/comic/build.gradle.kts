plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.comic"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
