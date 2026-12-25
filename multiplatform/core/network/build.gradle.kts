plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    jvmToolchain(21)
    sourceSets.test {
        kotlin.srcDir(rootProject.file("checks/fixtures/download"))
        kotlin.srcDir(rootProject.file("../core/network/src/jvmSharedTest/kotlin"))
        kotlin.srcDir(rootProject.file("checks/fixtures/reading"))
        kotlin.srcDir(rootProject.file("checks/fixtures/network"))
    }
    sourceSets.main {
        kotlin.srcDir(rootProject.file("../core/common/src/jvmShared/kotlin"))
        kotlin.srcDir(rootProject.file("../core/data/src/jvmShared/kotlin"))
        kotlin.srcDir(rootProject.file("../core/network/src/jvmShared/kotlin"))
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":lib:pixivapi"))
    implementation(project(":core:novel"))
    implementation(libs.jsoup)
    compileOnly("androidx.annotation:annotation:1.9.1")
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
