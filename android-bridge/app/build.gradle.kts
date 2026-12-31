plugins {
    id("com.android.application")
}
val signingPath = System.getenv("STICKERBRIDGE_KEYSTORE")
val signingPassword = System.getenv("STICKERBRIDGE_KEYSTORE_PASSWORD")
val signingRequested = signingPath != null || signingPassword != null || System.getenv("STICKERBRIDGE_REQUIRE_SIGNING") == "1"
if (signingRequested) {
    require(!signingPath.isNullOrBlank() && !signingPassword.isNullOrBlank()) { "Stable signing credentials are incomplete" }
    require(file(signingPath!!).isFile) { "Stable signing keystore is missing" }
}
val stableVersion = System.getenv("STICKERBRIDGE_VERSION_CODE")?.let {
    it.toIntOrNull()?.also { n -> require(n in 1..2100000000) } ?: error("Invalid stable version code")
} ?: 1
android {
    namespace = "tw.stickerheart.verification"
    compileSdk = 35
    defaultConfig {
        applicationId = "tw.stickerheart.verification"
        // Gemini Nano direct model access requires API 26+. Existing Android 16 device remains eligible.
        minSdk = 26
        targetSdk = 35
        versionCode = stableVersion
        versionName = "3.0.${stableVersion}"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["bridgeAppLabel"] = "StickerBridge 測試版"
    }
    signingConfigs {
        if (signingRequested) {
            create("stable") {
                storeFile = file(signingPath!!)
                storePassword = signingPassword!!
                keyAlias = "stickerbridge"
                keyPassword = signingPassword
                storeType = "PKCS12"
            }
        }
    }
    buildTypes {
        getByName("release") {
            // The former randomly-signed debug package remains installed and untouched.
            applicationIdSuffix = ".stable"
            isDebuggable = false
            manifestPlaceholders["bridgeAppLabel"] = "StickerBridge AI 3.0"
            if (signingRequested) signingConfig = signingConfigs.getByName("stable")
        }
    }
    testBuildType = "release"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation(project(":"))
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    // Bundled Chinese + Latin model; no remote model/download needed.
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    // Official on-device direct model API, no remote API key or app Internet permission.
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
}

