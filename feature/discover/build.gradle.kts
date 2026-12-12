plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.discover"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))
    implementation(project(":core:ranking"))
    implementation(project(":core:comment"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))

    testImplementation(libs.junit)
}
