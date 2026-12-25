plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

android {
    namespace = "com.pixiv.reader.core.datastore"
}

dependencies {
    api(project(":core:common"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.mmkv)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
