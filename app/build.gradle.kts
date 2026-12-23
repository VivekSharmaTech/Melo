plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android { namespace = "com.melo.nativeplayer"; compileSdk = 35
defaultConfig {
    applicationId = "com.melo.nativeplayer"; minSdk = 31; targetSdk = 35; versionCode = 1; versionName = "1.0"
    testInstrumentationRunner = "com.melo.nativeplayer.SearchChecks"
}
compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17; isCoreLibraryDesugaringEnabled = true }
kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.media3:media3-ui:1.6.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}
dependencies { implementation("androidx.core:core-ktx:1.15.0"); implementation("androidx.media3:media3-exoplayer:1.6.1"); implementation("androidx.media3:media3-session:1.6.1") }
