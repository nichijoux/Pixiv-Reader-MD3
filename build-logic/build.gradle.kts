plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    // 根项目统一加载插件实现，约定插件只编译依赖其 DSL。
    compileOnly("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
    compileOnly("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${libs.versions.kotlin.get()}")
    implementation(libs.xz)
}

gradlePlugin {
    plugins {
        register("pdfAssets") {
            id = "pixiv.android.pdf-assets"
            implementationClass = "PdfAssetsPlugin"
        }
        listOf("Library", "Compose", "Hilt", "Feature").forEach { kind ->
            register("android$kind") {
                id = "pixiv.android.${kind.lowercase()}"
                implementationClass = "Android${kind}ConventionPlugin"
            }
        }
    }
}
