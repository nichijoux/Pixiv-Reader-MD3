plugins {
    id("pixiv.android.compose")
}

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.pixiv.reader.core.ui"
    sourceSets["test"].kotlin.directories.add(rootProject.file("multiplatform/checks/fixtures/paging").path)
}

dependencies {
    api(project(":core:common"))
    api(project(":core:components"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:interaction"))

    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    api(libs.androidx.activity.compose)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    api(libs.coil.compose)
    // 相册式图片缩放手势（捏合/双击/平移，与 Pager 自动协作）
    api(libs.telephoto.zoomable)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
