plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.pixiv.reader.feature.novel"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    // pdfbox 内部会调 android.util.Log（JVM 单测 stub 默认抛异常），放行返回默认值
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Compose 编译器稳定性配置：读取根目录 compose_stability.conf，把 Gson 解析模型与共享 UI 模型声明为 stable
composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_stability.conf"))
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:network"))
    implementation(project(":core:detail"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
    implementation(project(":core:ranking"))
    implementation(project(":core:comment"))
    implementation(project(":core:database"))
    implementation(project(":core:novel"))

    implementation(project(":core:datastore"))
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    // 后台下载（普通 Worker + EntryPoint，无需 @HiltWorker）
    implementation(libs.androidx.work.runtime.ktx)
    // PDF 导出
    implementation(libs.pdfbox)
    // SAF 目录访问（导出目录 DocumentFile）
    implementation(libs.androidx.documentfile)
    // 简繁转换（OpenCC，导出前格式化的繁→简步骤）
    implementation(libs.android.opencc)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
