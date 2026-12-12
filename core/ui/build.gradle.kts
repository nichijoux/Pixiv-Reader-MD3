plugins {
    id("pixiv.android.compose")
}

android {
    namespace = "com.pixiv.reader.core.ui"
}

dependencies {
    api(project(":core:common"))
    implementation(project(":core:network"))

    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api(libs.androidx.compose.ui.tooling.preview)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    api(libs.androidx.activity.compose)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    api(libs.coil.compose)
    // 相册式图片缩放手势（捏合/双击/平移，与 Pager 自动协作）
    api(libs.telephoto.zoomable)
    // driver.js 风格交互式聚光灯引导（支持跨组件圆角挖孔与指向气泡；显式 Android 构件避免 KMP 根元数据依赖）
    api(libs.reveal.common)
    api(libs.reveal.core) { exclude(group = "com.svenjacobs.reveal", module = "reveal-common") }
    api(libs.reveal.shapes) { exclude(group = "com.svenjacobs.reveal", module = "reveal-common") }
    // 简介富文本（Pixiv caption HTML → AnnotatedString）解析
    implementation(libs.jsoup)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
