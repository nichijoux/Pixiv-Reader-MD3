plugins {
    id("pixiv.android.library")
    id("pixiv.android.hilt")
}

android {
    namespace = "com.pixiv.reader.core.database"
}

dependencies {
    implementation(project(":core:common"))
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
}
