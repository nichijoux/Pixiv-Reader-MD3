plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

kotlin {
    jvmToolchain(21)
    sourceSets.main {
        kotlin.srcDir("../src/main/java")
        kotlin.exclude("**/PixivOAuth.kt", "**/PixivApi.kt")
    }
    sourceSets.test {
        kotlin.srcDir("../src/test/java")
        kotlin.exclude("**/RefreshLoginTest.kt")
    }
}

// 仅复用登录库的 JVM 可用入口，URI 解析、浏览器和凭据由宿主提供。
val oauthArchive = configurations.create("oauthArchive") { isTransitive = false }
val extractOAuth = tasks.register<Sync>("extractOAuth") {
    from(provider { zipTree(oauthArchive.singleFile) }) {
        include("classes.jar")
        rename("classes.jar", "pixiv-login.jar")
    }
    into(layout.buildDirectory.dir("vendor"))
}

dependencies {
    add(oauthArchive.name, "${libs.pixiv.login.get().module}:${libs.versions.pixivLogin.get()}@aar")
    api(files(layout.buildDirectory.file("vendor/pixiv-login.jar")).builtBy(extractOAuth))
    api(libs.retrofit)
    api(libs.retrofit.converter.gson)
    api(libs.okhttp)
    api(libs.okhttp.logging)
    api(libs.gson)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.get()}")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation(libs.junit)
}
