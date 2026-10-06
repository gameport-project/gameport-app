plugins {
    alias(libs.plugins.gameport.android.feature)
}

android {
    namespace = "app.gameport.feature.auth"
}

dependencies {
    implementation(project(":core:settings"))
    implementation(libs.zxing.core)
}
