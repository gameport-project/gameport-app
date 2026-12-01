plugins {
    alias(libs.plugins.gameport.android.library)
    alias(libs.plugins.gameport.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.gameport.core.install"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:device"))
    implementation(project(":core:settings"))
    implementation(project(":core:steam"))
    implementation(project(":core:patch"))
    // The expansion-file rule (app.gameport.hook.ObbRule): the same code runs here and in the hook inside the game.
    implementation(project(":hook"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
