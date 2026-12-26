plugins {
    id("pixiv.android.compose")
    id("pixiv.android.hilt")
}

android {
    namespace = "com.pixiv.reader.core.detail"
}

dependencies {
    api(project(":core:ui"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:interaction"))
    implementation(project(":core:browseui"))
    implementation(project(":core:data"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
