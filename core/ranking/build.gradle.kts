plugins {
    id("pixiv.android.compose")
}

android {
    namespace = "com.pixiv.reader.core.ranking"
}

dependencies {
    // 排行榜竖切：列表组件依赖 UI 基建（三态/骨架/主题），VM 基类依赖分页与消息管线
    api(project(":core:ui"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
