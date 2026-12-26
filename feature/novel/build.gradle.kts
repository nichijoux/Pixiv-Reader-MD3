import com.android.build.api.variant.HostTestBuilder

plugins {
    id("pixiv.android.feature")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.feature.novel"
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    sourceSets["test"].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/export").path)
    // pdfbox 内部会调 android.util.Log（JVM 单测 stub 默认抛异常），放行返回默认值
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

androidComponents.onVariants { variant ->
    // 字体测试直接校验 APK 使用的字体。
    variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.sources?.resources?.addStaticSourceDirectory("src/main/assets")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:detail"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
    implementation(project(":core:ranking"))
    implementation(project(":core:comment"))
    implementation(project(":core:database"))
    implementation(project(":core:novel"))
    implementation(project(":core:datastore"))

    implementation(libs.androidx.work.runtime.ktx)
    // PDF 导出
    implementation(libs.pdfbox)
    // SAF 目录访问（导出目录 DocumentFile）
    implementation(libs.androidx.documentfile)

    androidTestImplementation(libs.androidx.test.runner)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
}
