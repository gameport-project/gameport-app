plugins {
    alias(libs.plugins.gameport.android.feature)
}

android {
    namespace = "app.gameport.feature.settings"
}

dependencies {
    implementation(project(":core:catalog"))
    implementation(project(":core:device"))
    implementation(project(":core:install"))
    implementation(project(":core:ports"))
    implementation(project(":core:settings"))
    implementation(project(":core:sync"))
}
