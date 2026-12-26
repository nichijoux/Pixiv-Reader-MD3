plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.viewer"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:interaction"))
    implementation(project(":core:data"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))

    testImplementation(libs.junit)
}
