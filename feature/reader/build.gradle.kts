plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.reader"
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:novel"))

    // 简繁转换（OpenCC JNI，词典内置于 aar assets）
    implementation(libs.android.opencc)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
