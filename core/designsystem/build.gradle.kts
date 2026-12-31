plugins {
    alias(libs.plugins.gameport.android.library)
    alias(libs.plugins.gameport.android.compose)
}

android {
    namespace = "app.gameport.core.designsystem"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:ports"))
    api(libs.coil.compose)
    api(libs.androidx.compose.material.icons.extended)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // The glass of the interface: a real blur of what lies behind, from Android 12.
    api(libs.haze)
    // The trailers are Steam's HLS streams, whose sound is a separate rendition: the framework's VideoView plays them without it on some devices, Media3 plays both.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
}
