import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val localProperties = Properties().apply {
    val file = rootProject.file("gradle.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun configValue(key: String): String = (localProperties.getProperty(key) ?: "").replace("\\", "\\\\").replace("\"", "\\\"")
android {
    namespace = "com.bibgg.bhakti"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.bibgg.bhakti"
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
        buildConfigField("String", "SUPABASE_URL", "\"" + configValue("SUPABASE_URL") + "\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"" + configValue("SUPABASE_ANON_KEY") + "\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
