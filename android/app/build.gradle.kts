plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val server = providers.gradleProperty("serverUrl").orElse(providers.environmentVariable("VIDEO_SERVER_URL")).orElse("https://ai-video-translator-2-project.onrender.com").get().trim().trimEnd('/')
require(server.isEmpty() || Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?").matches(server)) { "serverUrl must be an HTTPS origin" }
android {
 namespace="com.khaledsalman.videotranslator"; compileSdk=35
 defaultConfig { applicationId="com.khaledsalman.videotranslator"; minSdk=26; targetSdk=35; versionCode=3; versionName="2.1"; buildConfigField("String","DEFAULT_SERVER","\"$server\"") }
 buildFeatures { buildConfig=true }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget="17" }
}
dependencies { implementation("androidx.activity:activity-ktx:1.9.3"); testImplementation("junit:junit:4.13.2") }
