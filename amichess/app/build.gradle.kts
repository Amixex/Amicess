plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.example.chess"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.chess"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "2.0"
    }
    // Движок запускается как файл, поэтому должен распаковываться при установке
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libstockfish.so" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
