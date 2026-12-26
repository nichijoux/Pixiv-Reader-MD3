plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    jvmToolchain(21)
    sourceSets.test {
        kotlin.srcDir(rootProject.file("checks/fixtures/export"))
        kotlin.srcDir(rootProject.file("checks/fixtures/download"))
    }
}

dependencies {
    implementation(project(":core:interaction"))
    implementation(project(":core:domain"))
    implementation(project(":core:novel"))
    implementation("org.apache.pdfbox:pdfbox:3.0.6")
    implementation("org.jcodec:jcodec-javase:0.2.5")
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.processResources {
    from(rootProject.file("../feature/novel/src/main/assets")) { include("epub/**", "pdf_fonts/**") }
}
