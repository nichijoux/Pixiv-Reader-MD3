plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.home"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:comment"))
}
