plugins {
    id("pixiv.android.feature")
}

android {
    namespace = "com.pixiv.reader.feature.manga"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:network"))
    implementation(project(":core:interaction"))
    implementation(project(":core:data"))
    implementation(project(":core:datastore"))
    implementation(project(":core:comment"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
