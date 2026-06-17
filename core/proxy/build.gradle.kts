plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.privacyvpn.core.proxy"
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
    implementation(project(":core:privacy"))

    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.tls)
    implementation(libs.bouncycastle.prov)
    implementation(libs.bouncycastle.pkix)
}
