plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.illust"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:network"))
    implementation(project(":core:detail"))

    // 后台下载（普通 Worker + EntryPoint，无需 @HiltWorker）
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
}
