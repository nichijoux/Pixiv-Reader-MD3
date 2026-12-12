import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

private fun Project.implementation(alias: String) {
    val libs = extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
    dependencies.add("implementation", libs.findLibrary(alias).get())
}

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        extensions.configure(LibraryExtension::class.java) { android ->
            android.compileSdk = 37
            android.defaultConfig.minSdk = 26
            android.compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
    }
}

class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("pixiv.android.library")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        extensions.configure(LibraryExtension::class.java) { android -> android.buildFeatures.compose = true }
        extensions.configure(ComposeCompilerGradlePluginExtension::class.java) { compiler ->
            compiler.stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_stability.conf"))
        }
    }
}

class AndroidHiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.google.dagger.hilt.android")
            pluginManager.apply("com.google.devtools.ksp")
            implementation("hilt-android")
            val libs = extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
            dependencies.add("ksp", libs.findLibrary("hilt-compiler").get())
        }
    }
}

class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("pixiv.android.compose")
        pluginManager.apply("pixiv.android.hilt")
        implementation("hilt-lifecycle-viewmodel-compose")
        implementation("kotlinx-coroutines-android")
    }
}
