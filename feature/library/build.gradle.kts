plugins {
    alias(libs.plugins.gameport.android.feature)
}

android {
    namespace = "app.gameport.feature.library"
}

dependencies {
    implementation(project(":core:catalog"))
    implementation(project(":core:device"))
    implementation(project(":core:install"))
    implementation(project(":core:ports"))
    implementation(project(":core:sync"))
    implementation(project(":core:settings"))
    implementation(libs.androidx.activity.compose)
}
