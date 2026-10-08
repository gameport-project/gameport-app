plugins {
    alias(libs.plugins.gameport.android.feature)
}

android {
    namespace = "app.gameport.feature.downloads"
}

dependencies {
    implementation(project(":core:settings"))
    implementation(project(":core:install"))
    implementation(project(":core:catalog"))
    implementation(project(":core:device"))
    implementation(project(":core:ports"))
    implementation(project(":feature:ports"))
}
