plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.privacyvpn.core.privacy"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:database"))

    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlinx.coroutines.core)
}
