plugins {
    alias(libs.plugins.gameport.android.library)
    alias(libs.plugins.gameport.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.gameport.core.steam"
    // The tests run the real sign-in, which writes to the log of Android: there is none here.
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:settings"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.javasteam)
    // JavaSteam only brings OkHttp at run time; the cloud transfers use it directly.
    implementation(libs.okhttp)
    // The cloud file states come from JavaSteam's generated protobuf types.
    implementation(libs.protobuf.java)
    // The depot downloader of JavaSteam 1.8.0 is built into this module (package in.dragonbra.javasteam.depotdownloader), with one change:
    // chunks are fetched, decrypted, decompressed and written by native code (see NativeChunk). Its dependencies:
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.okio)
    implementation(libs.commons.lang3)
    // JavaSteam looks this crypto provider up by name on Android.
    implementation(libs.spongycastle)
    // Depot chunks are zstd- or LZMA-compressed; JavaSteam leaves both decoders to the app.
    implementation(libs.zstd.jni) { artifact { type = "aar" } }
    implementation(libs.xz)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
