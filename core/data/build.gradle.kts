plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

android {
    namespace = "com.pixiv.reader.core.data"
}

dependencies {
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
