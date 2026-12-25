plugins {
    id("pixiv.android.library")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.core.common"
    sourceSets["main"].kotlin.directories.add("src/jvmShared/kotlin")
}

dependencies {
    api(project(":core:models"))
    api(libs.androidx.core.ktx)
    // Android 的 toCardData 转换需要 vendor 模型。
    api(project(":lib:pixivapi"))
    testImplementation(libs.junit)
}
