plugins {
    id("pixiv.android.compose")
    id("pixiv.android.hilt")
}

android {
    namespace = "com.pixiv.reader.core.comment"
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
}

dependencies {
    // 评论竖切依赖 UI 基建（三态/通知/主题/图片）、网络层（仓库/翻译）与偏好存储（评论过滤）
    api(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:network"))
    implementation(project(":core:detail"))
    implementation(project(":core:datastore"))

    implementation(libs.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
}
