plugins {
    id("com.android.application") version "8.7.3"
}
android {
    namespace = "tw.stickerheart.verification"
    compileSdk = 35
    defaultConfig {
        applicationId = "tw.stickerheart.verification"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "0.1-test"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(project(":"))
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
}
