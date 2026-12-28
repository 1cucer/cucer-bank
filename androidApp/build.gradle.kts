/*
 * The Android shell: name, version and supported Android versions. Everything a person sees comes from the
 * shared app.
 */
plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "com.cucer.bank"
    compileSdk { version = release(libs.versions.android.sdk.get().toInt()) { minorApiLevel = 1 } }
    defaultConfig {
        // The identity of the app on a device and in the store. It cannot be changed after the first release.
        applicationId = "com.cucer.bank"
        minSdk = libs.versions.android.min.get().toInt()
        targetSdk = libs.versions.android.sdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation(project(":app"))
    implementation(libs.activity.compose)
    // Speaks to the model that some phones carry themselves.
    implementation(libs.gemini.nano)
}
