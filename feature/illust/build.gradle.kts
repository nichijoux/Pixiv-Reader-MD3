plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.illust"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:detail"))

    testImplementation(libs.junit)
}
