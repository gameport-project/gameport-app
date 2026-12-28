plugins {
    alias(libs.plugins.gameport.android.feature)
}

android {
    namespace = "app.gameport.feature.auth"
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(project(":core:settings"))
    implementation(libs.zxing.core)
    implementation(project(":core:sync"))
}
