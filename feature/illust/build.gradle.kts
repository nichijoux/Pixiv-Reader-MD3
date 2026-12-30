plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.illust"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:detail"))

    testImplementation(project(":core:browseui"))
    testImplementation(libs.junit)
}
