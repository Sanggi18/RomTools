plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.dandatools"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.dandatools"
    minSdk = 30
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.0"

    ndk { abiFilters += "arm64-v8a" }
  }

  androidResources {
    localeFilters += listOf("en", "in")
  }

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
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      val releaseKeystore = System.getenv("KEYSTORE_PATH")?.let { file(it) } ?: file("${rootDir}/my-upload-key.jks")
      if (releaseKeystore.exists()) {
        signingConfig = signingConfigs.getByName("release")
      }
      vcsInfo.include = false
    }
    debug {
      if (file("${rootDir}/debug.keystore").exists()) {
        signingConfig = signingConfigs.getByName("debugConfig")
      }
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    buildConfig = false
  }

  packaging {
    dex {
      useLegacyPackaging = true
    }
    jniLibs {
      useLegacyPackaging = true
      keepDebugSymbols += "**/*.so"
    }
    resources {
      excludes += setOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "/META-INF/DEPENDENCIES",
        "/META-INF/LICENSE*",
        "/META-INF/NOTICE*",
        "/META-INF/maven/**",
        "/META-INF/proguard/**",
        "/META-INF/versions/**",
        "/META-INF/*.kotlin_module",
        "/kotlin/**",
        "/kotlin-tooling-metadata.json",
        "/DebugProbesKt.bin",
        "/smali.properties",
        "/com/android/tools/smali/**/*.tokens"
      )
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.kotlinx.coroutines.android)

  implementation("com.github.luben:zstd-jni:1.5.7-2@aar")

  implementation("com.android.tools.smali:smali:3.0.9")
  implementation("com.android.tools.smali:smali-baksmali:3.0.9")
  implementation("com.android.tools.smali:smali-dexlib2:3.0.9")
  implementation("com.google.guava:guava:33.6.0-android")
  implementation("io.github.Rosemoe.sora-editor:editor:0.23.4")
}
