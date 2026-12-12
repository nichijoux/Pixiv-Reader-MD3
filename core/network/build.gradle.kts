plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

android {
    namespace = "com.pixiv.reader.core.network"
    buildFeatures { buildConfig = true }
}

dependencies {
    api(project(":lib:pixivapi"))
    implementation(project(":core:common"))
    implementation(project(":core:novel"))
    implementation(project(":core:database"))

    implementation(libs.jsoup)
    implementation(libs.mmkv)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.retrofit)
    testImplementation(libs.okhttp)
}
