plugins {
    id("pixiv.android.library")
}

android {
    namespace = "com.pixiv.reader.core.common"
}

dependencies {
    api(libs.androidx.core.ktx)
    // NovelCardData / toCardData（历史/下载页反序列化）需要 vendor 模型
    api(project(":lib:pixivapi"))
    testImplementation(libs.junit)
}
