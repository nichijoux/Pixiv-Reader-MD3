plugins {
    id("pixiv.android.library")
}

android {
    namespace = "com.pixiv.reader.core.novel"
}

dependencies {
    api(project(":core:models"))
    implementation(libs.gson)
    implementation(libs.jsoup)
    testImplementation(libs.junit)
    // org.json 为 Android 内置类，本地 JVM 单测需引入同 API 的独立实现
    testImplementation(libs.json)
}
