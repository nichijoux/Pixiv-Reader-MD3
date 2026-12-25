plugins { alias(libs.plugins.kotlin.jvm) }

val backupSnapshot = tasks.register<Sync>("backupSnapshot") {
    from(rootProject.file("../core/datastore/src/main/java")) { include("**/PreferencesBackupSnapshot.kt") }
    into(layout.buildDirectory.dir("generated/backup"))
}
kotlin {
    jvmToolchain(21)
    sourceSets.main { kotlin.srcDir(backupSnapshot) }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.gson)
    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    testImplementation(project(":core:novel"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
