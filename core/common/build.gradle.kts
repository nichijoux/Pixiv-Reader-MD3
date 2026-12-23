plugins {
    id("pixiv.android.library")
}

android {
    namespace = "com.pixiv.reader.core.common"
}

dependencies {
    api(project(":core:models"))
    api(libs.androidx.core.ktx)
    // Android 的 toCardData 转换需要 vendor 模型。
    api(project(":lib:pixivapi"))
    testImplementation(libs.junit)
}
