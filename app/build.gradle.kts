plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

fun detectGitHubRepo(): String {
  val envRepo = System.getenv("GITHUB_REPOSITORY")?.trim()
  if (!envRepo.isNullOrEmpty() && envRepo.contains('/')) return envRepo
  return try {
    val gitConfig = rootDir.resolve(".git/config")
    if (!gitConfig.exists()) return ""
    val text = gitConfig.readText()
    val urlLine = Regex("""url\s*=\s*(\S+)""").find(text)?.groupValues?.getOrNull(1) ?: return ""
    val regex = Regex("""github\.com[:/]([^/]+/[^/\s]+?)(?:\.git)?$""")
    regex.find(urlLine)?.groupValues?.getOrNull(1) ?: ""
  } catch (_: Throwable) {
    ""
  }
}

val ciVersionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
val ciVersionName = System.getenv("CINESYNC_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.$ciVersionCode"
val detectedRepo = detectGitHubRepo().replace("\"", "")

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "com.aistudio.cinesync.kpxqvm"
    minSdk = 24
    targetSdk = 37
    versionCode = ciVersionCode
    versionName = ciVersionName

    buildConfigField("String", "GITHUB_REPO", "\"$detectedRepo\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = false } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.fragment)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.ui)
  implementation(libs.coil.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)

  // Commented out unused template dependencies to keep APK lightweight for 4GB RAM devices.
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.retrofit)
  // implementation(libs.converter.moshi)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.firebase.ai)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
