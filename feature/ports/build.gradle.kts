plugins {
    alias(libs.plugins.gameport.android.feature)
}

android {
    namespace = "app.gameport.feature.ports"
}

dependencies {
    implementation(project(":core:catalog"))
    implementation(project(":core:ports"))
    implementation(project(":core:device"))
    implementation(project(":core:settings"))
    implementation(project(":core:sync"))

    testImplementation(libs.junit)
}
