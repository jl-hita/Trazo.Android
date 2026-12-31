import java.net.URI
import java.util.Properties

plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
val explicitApiBaseUrl = providers.gradleProperty("apiBaseUrl").orNull?.let { if (it.endsWith("/")) it else "$it/" }
val configuredApiHost = providers.gradleProperty("apiHost").orNull
val apiScheme = providers.gradleProperty("apiScheme").orElse("http").get()
val apiHost = configuredApiHost ?: "10.0.2.2"
val apiPort = providers.gradleProperty("apiPort").orElse("5001").get()
val apiBasePath = providers.gradleProperty("apiBasePath").orElse("/").get().let {
 if (it.startsWith("/")) it else "/$it"
}.let { if (it.endsWith("/")) it else "$it/" }
val composedApiUrl = "$apiScheme://$apiHost:$apiPort$apiBasePath"
val debugApiUrl = explicitApiBaseUrl ?: composedApiUrl
// A debug build is for a local server. If the address comes from gradle.properties (apiHost) or from -PapiBaseUrl and it is not a local one,
// say so every time: it is easy to forget that the machine has a production host there (INC-060).
URI(debugApiUrl).host.let { host ->
 if (host != "10.0.2.2" && host != "localhost" && host != "127.0.0.1")
  logger.warn("TRAZO: the debug build will talk to a server that is not local (the host is not printed here). The address comes from apiHost/apiBaseUrl (gradle.properties or -P). For a local API use -PapiBaseUrl=http://10.0.2.2:5001/")
}
val hasExplicitReleaseEndpoint = configuredApiHost != null ||
 providers.gradleProperty("apiPort").isPresent ||
 providers.gradleProperty("apiScheme").isPresent

// Release signing and build numbers come from local.properties, Gradle properties or the environment: never from the repo.
val localProps = Properties().apply {
 val file = rootProject.file("local.properties")
 if (file.exists()) file.inputStream().use { load(it) }
}
fun secret(name: String, env: String): String? =
 localProps.getProperty(name) ?: providers.gradleProperty(name).orNull ?: System.getenv(env)
val signingKeystorePath = secret("trazoSigningKeystorePath", "TRAZO_SIGNING_KEYSTORE_PATH")
val signingKeystorePassword = secret("trazoSigningKeystorePassword", "TRAZO_SIGNING_KEYSTORE_PASSWORD")
val signingKeyAlias = secret("trazoSigningKeyAlias", "TRAZO_SIGNING_KEY_ALIAS")
val signingKeyPassword = secret("trazoSigningKeyPassword", "TRAZO_SIGNING_KEY_PASSWORD")
val hasReleaseSigning = !signingKeystorePath.isNullOrBlank() && rootProject.file(signingKeystorePath).exists() &&
 !signingKeystorePassword.isNullOrBlank() && !signingKeyAlias.isNullOrBlank() && !signingKeyPassword.isNullOrBlank()

// CI supplies a unique Play versionCode with -PversionCode. Local builds use the historical baseline only;
// never upload a local build without overriding it with a code greater than the latest one in Play Console.
val appVersionName = "0.2.2"
val configuredVersionName = providers.gradleProperty("versionName").orNull ?: appVersionName
// Subscription product used by the (inactive) Play Billing flow. Change it here or with -PbillingProductId=...
val billingProductId = providers.gradleProperty("billingProductId").orElse("trazo_premium").get()
val releaseApiUrl = explicitApiBaseUrl ?: if (hasExplicitReleaseEndpoint) composedApiUrl else "https://api.example.invalid/"
android {
 namespace = "com.trazo.android"
 compileSdk = 36
 // Users can choose any translated language in-app, even when it is not a language of the device.
 // Keep every locale in the base APK instead of relying on Play to deliver device-language splits.
 bundle { language { enableSplit = false } }
 defaultConfig {
  applicationId = "com.trazo.android"
  minSdk = 26
  targetSdk = 36
  // Play Store versionCode can be overridden by CI; keep the existing Play baseline for local builds.
  val configuredVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull()
  versionCode = configuredVersionCode ?: 30002
  versionName = configuredVersionName
  testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  val googleClientId = providers.gradleProperty("googleWebClientId").orNull ?: ""
  buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
  buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleClientId\"")
  buildConfigField("String", "BILLING_PRODUCT_ID", "\"$billingProductId\"")
  // Host of the verified App Links (email verification and password reset): the site that serves the API.
  val appLinkHost = runCatching { URI(releaseApiUrl).host }.getOrNull() ?: "api.example.invalid"
  manifestPlaceholders["appLinkHost"] = appLinkHost
  buildConfigField("String", "APP_LINK_HOST", "\"$appLinkHost\"")
 }
 signingConfigs {
  if (hasReleaseSigning) create("release") {
   storeFile = rootProject.file(signingKeystorePath!!)
   storePassword = signingKeystorePassword
   keyAlias = signingKeyAlias
   keyPassword = signingKeyPassword
  }
 }
 buildTypes {
  debug {
   buildConfigField("String", "API_BASE_URL", "\"$debugApiUrl\"")
  }
  release {
   isMinifyEnabled = true
   isShrinkResources = true
   proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
   if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
  }
 }
 testOptions {
  unitTests.isReturnDefaultValues = true
  // The emulator CI uses for the instrumented tests; Gradle downloads and boots it.
  managedDevices.localDevices.create("pixelApi34") { device = "Pixel 6"; apiLevel = 34; systemImageSource = "aosp-atd" }
 }
 // The fake APIs of the unit tests also drive the screens in the instrumented ones.
 sourceSets { getByName("androidTest").java.srcDir("src/test/java/com/trazo/android/testing") }
 buildFeatures { compose = true; buildConfig = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
// Kotlin must target the same JVM as Java regardless of the JDK running Gradle (Android Studio ships 21).
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
 implementation(platform("androidx.compose:compose-bom:2025.10.00"))
 implementation("androidx.activity:activity-compose:1.11.0")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-core")
 implementation("androidx.credentials:credentials:1.6.0")
 implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
 implementation("com.google.android.libraries.identity.googleid:googleid:1.2.0")
 implementation("com.squareup.retrofit2:retrofit:2.11.0")
 implementation("com.squareup.retrofit2:converter-gson:2.11.0")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("io.coil-kt:coil-compose:2.7.0")
 implementation("androidx.navigation:navigation-compose:2.9.6")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
 implementation("com.android.billingclient:billing-ktx:9.1.0")
 implementation("com.android.installreferrer:installreferrer:2.2")
 // Whether Play has a newer version of the app for this user.
 implementation("com.google.android.play:app-update:2.1.0")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
 implementation("androidx.work:work-runtime-ktx:2.10.0")
 // Push notifications. Firebase is started at run time with the options the API serves, so there is no google-services plugin.
 implementation(platform("com.google.firebase:firebase-bom:34.4.0"))
 implementation("com.google.firebase:firebase-messaging")
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
 testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
 debugImplementation("androidx.compose.ui:ui-tooling")
 androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.00"))
 androidTestImplementation("androidx.compose.ui:ui-test-junit4")
 androidTestImplementation("androidx.compose.ui:ui-test-junit4-accessibility")
 androidTestImplementation("androidx.test.ext:junit:1.3.0")
 androidTestImplementation("androidx.test:runner:1.7.0")
 // Newer than the one Compose brings: older versions fail on recent Android.
 androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
 debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// R8KeepRulesTest reads the rules file: a change there must run the tests again.
tasks.withType<Test>().configureEach { inputs.file("proguard-rules.pro") }
