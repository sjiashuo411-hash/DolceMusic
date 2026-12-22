plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.sjiashuo.dolcemusic"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.sjiashuo.dolcemusic"; minSdk = 23; targetSdk = 34
        versionCode = 2; versionName = "1.1"
        // 只保留应用支持的五种语言,裁掉第三方库自带的其他语言资源,减小安装包
        resConfigs("zh", "en", "ko", "ja", "hi")
    }
    packaging { resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}") } }
    buildFeatures { viewBinding = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-session:1.3.1")
    implementation("com.google.guava:guava:32.1.3-android")
}
