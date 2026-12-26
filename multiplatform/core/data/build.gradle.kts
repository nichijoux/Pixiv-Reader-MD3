plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    jvmToolchain(21)
    sourceSets.test { resources.srcDir(rootProject.file("checks/fixtures/backup")) }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:network"))
    implementation(project(":lib:pixivapi"))
    implementation(libs.gson)
    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    testImplementation(project(":core:novel"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
