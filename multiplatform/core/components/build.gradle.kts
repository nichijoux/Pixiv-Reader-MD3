import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

// 两个根工程分别配置目标，组件依赖共享模型和文案，平台能力由宿主提供。
extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        val compose = libs.versions.composeMultiplatform.get()
        api(project(":core:models"))
        api(project(":core:labels"))
        api(libs.reveal.core)
        api("org.jetbrains.compose.runtime:runtime:$compose")
        api("org.jetbrains.compose.foundation:foundation:$compose")
        api("org.jetbrains.compose.ui:ui:$compose")
        api("org.jetbrains.compose.material3:material3:1.12.0-alpha03")
        api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    }
    sourceSets.matching { it.name == "desktopMain" || it.name == "androidMain" }.configureEach {
        kotlin.srcDir("src/jvmShared/kotlin")
        dependencies { implementation(libs.jsoup) }
    }
    sourceSets.matching { it.name == "androidMain" }.configureEach {
        dependencies {
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.compose.material3)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
        }
    }
}
