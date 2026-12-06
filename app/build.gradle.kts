plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.androidx.baselineprofile)
}


val appVersionFile = rootProject.file("gradle/app-version.properties")
val appVersionState = java.util.Properties().apply {
  appVersionFile.inputStream().use { load(it) }
}
val appMajorVersion = appVersionState.getProperty("major").toInt()
val appMinorVersion = appVersionState.getProperty("minor").toInt()
val appPatchVersion = appVersionState.getProperty("patch").toInt()
val appVersionCode = appVersionState.getProperty("versionCode").toInt()

fun currentKstBuildTimestamp(): String =
  java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Seoul"))
    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.mins822.csattime"
    minSdk = 24
    targetSdk = 36
    versionCode = appVersionCode + 1
    versionName = "$appMajorVersion.$appMinorVersion.$appPatchVersion"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug { signingConfig = signingConfigs.getByName("debugConfig") }
    create("benchmark") {
      initWith(buildTypes.getByName("release"))
      signingConfig = signingConfigs.getByName("debugConfig")
      matchingFallbacks += listOf("release")
      isDebuggable = false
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
  androidResources {
    noCompress += listOf("m4a", "mp4", "mp3", "wav")
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
}


baselineProfile {
  automaticGenerationDuringBuild = false
  dexLayoutOptimization = true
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
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.profileinstaller)
  baselineProfile(project(":benchmark"))
  implementation(libs.androidx.tracing.ktx)
  implementation(libs.androidx.compose.runtime.tracing)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.gson)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.paging)
  implementation(libs.androidx.paging.compose)
  implementation(libs.androidx.media)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
}

androidComponents {
  onVariants(selector().all()) { variant ->
    variant.outputs.forEach { output ->
      output.versionCode.set(appVersionCode + 1)
      output.versionName.set(
        providers.provider {
          "$appMajorVersion.$appMinorVersion.$appPatchVersion.${currentKstBuildTimestamp()}"
        }
      )
    }
  }
}

val finalizeAppBuildVersionState = tasks.register("finalizeAppBuildVersionState") {
  group = "versioning"
  description = "Advance versionCode and record completion time after a successful APK/AAB build."

  onlyIf {
    val artifactTasks = gradle.taskGraph.allTasks.filter { task ->
      task.name == "assemble" || task.name.startsWith("assemble") ||
        task.name == "bundle" || task.name.startsWith("bundle")
    }
    artifactTasks.isNotEmpty() && artifactTasks.all { it.state.failure == null }
  }

  doLast {
    val lockFile = layout.buildDirectory.file("versioning/app-version.lock").get().asFile
    lockFile.parentFile.mkdirs()
    java.io.RandomAccessFile(lockFile, "rw").channel.use { channel ->
      channel.lock().use {
        val latestState = java.util.Properties()
        appVersionFile.inputStream().use { latestState.load(it) }
        val nextVersionCode = latestState.getProperty("versionCode").toInt() + 1
        latestState.setProperty("versionCode", nextVersionCode.toString())

        val temporaryFile = rootProject.file("gradle/app-version.properties.tmp")
        temporaryFile.outputStream().use {
          latestState.store(it, "Updated after successful Android artifact build")
        }
        java.nio.file.Files.move(
          temporaryFile.toPath(),
          appVersionFile.toPath(),
          java.nio.file.StandardCopyOption.REPLACE_EXISTING
        )
      }
    }

    val completionFile = layout.buildDirectory.file("outputs/versioning/last-build-completed.txt").get().asFile
    completionFile.parentFile.mkdirs()
    completionFile.writeText(currentKstBuildTimestamp() + System.lineSeparator())
  }
}

tasks.configureEach {
  if (name == "assemble" || name.startsWith("assemble") ||
    name == "bundle" || name.startsWith("bundle")
  ) {
    finalizedBy(finalizeAppBuildVersionState)
  }
}
