import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.nelitv.app"
    minSdk = 24
    targetSdk = 36
    versionCode = 210
    versionName = "3.0"

    buildConfigField("String", "TMDB_PROXY_BASE_URL", "\"https://nelitv.online/api/v1/tmdb\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      val keystorePropsFile = rootProject.file("keystore.properties")
      if (keystorePropsFile.exists()) {
        val props = Properties()
        val reader = keystorePropsFile.reader()
        props.load(reader)
        reader.close()
        val sFile = props.getProperty("storeFile")
        if (sFile != null && sFile.isNotEmpty()) {
          storeFile = rootProject.file(sFile)
        }
        storePassword = props.getProperty("storePassword")
        keyAlias = props.getProperty("keyAlias")
        keyPassword = props.getProperty("keyPassword")
      } else {
        val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/nelitv-release-key.jks"
        val keyFile = file(keystorePath)
        if (keyFile.exists()) {
          storeFile = keyFile
          storePassword = System.getenv("STORE_PASSWORD")
          keyAlias = System.getenv("KEY_ALIAS")
          keyPassword = System.getenv("KEY_PASSWORD")
        }
      }
    }
    getByName("debug") {
      // debug uses default debug keystore
    }
  }

  buildTypes {
    debug {
      // default debug signing config
    }
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      excludes += "/META-INF/DEPENDENCIES"
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  sourceSets {
    getByName("main") {
      assets.srcDir(layout.buildDirectory.dir("generated/neliplayAssets").get().asFile)
    }
  }
}

val syncCatalogJsonToAssets by tasks.registering(Copy::class) {
  from(rootProject.file("movie.json"))
  from(rootProject.file("series.json"))
  from(rootProject.file("ads.json"))
  from(rootProject.file("public/assets/aistudio/Classic_Brand_Tanzania_Services_Showcase-2_4fbf6ef2.png")) {
    into("ads")
    rename { "classic_brand_showcase.png" }
  }
  from(rootProject.file("public/assets/aistudio/Classic_Brand_Tanzania_Services_Banner_5f5625dc.png")) {
    into("ads")
    rename { "classic_brand_banner.png" }
  }
  from(rootProject.file("public/assets/aistudio/Classic_Brand_Tanzania_Promotional_Popup_163408ab.png")) {
    into("ads")
    rename { "classic_brand_popup.png" }
  }
  into(layout.buildDirectory.dir("generated/neliplayAssets"))
}

tasks.named("preBuild") {
  dependsOn(syncCatalogJsonToAssets)
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = if (rootProject.file(".env").exists()) ".env" else ".env.example"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.remove("TMDB_API_KEY")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.zxing.core)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.common)
  // implementation(libs.androidx.media3.exoplayer.ima)
  implementation("net.java.dev.jna:jna:5.14.0@aar")
  testImplementation(libs.jna)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Firebase Firestore & Realtime Database for web sync, subscriptions & channel lock
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.database)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.play.services.ads)
  implementation(libs.unity.ads)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "kspDebug"(libs.androidx.room.compiler)
  "kspRelease"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

tasks.matching { it.name.startsWith("ksp") }.configureEach {
  doFirst {
    val prev = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      val details = (throwable.message ?: "") + "\n" + throwable.stackTraceToString()
      if (
        thread.name.startsWith("AWT-EventQueue") &&
          (details.contains("ksp.com.intellij.openapi") ||
            details.contains("BinaryFileTypeDecompilers") ||
            details.contains("ApplicationManager.getApplication"))
      ) {
        return@setDefaultUncaughtExceptionHandler
      }
      if (prev != null) {
        prev.uncaughtException(thread, throwable)
      } else if (throwable.javaClass.name != "java.lang.ThreadDeath") {
        System.err.print("Exception in thread \"${thread.name}\" ")
        throwable.printStackTrace(System.err)
      }
    }
  }
}
