plugins {
  alias(libs.plugins.android.test)
  alias(libs.plugins.androidx.baselineprofile)
}

android {
  namespace = "com.mins822.csattime.benchmark"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  defaultConfig {
    minSdk = 24
    targetSdk = 36
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // Perfetto SDK 및 Jetpack Compose Composition Tracing 활성화
    testInstrumentationRunnerArguments["androidx.benchmark.fullTracing.enable"] = "true"
  }

  buildTypes {
    create("benchmark") {
      isDebuggable = true
      signingConfig = getByName("debug").signingConfig
      matchingFallbacks += listOf("release")
    }
  }

  targetProjectPath = ":app"
  experimentalProperties["android.experimental.self-instrumenting"] = true
}

baselineProfile {
  useConnectedDevices = true
}

dependencies {
  implementation(libs.androidx.junit)
  implementation(libs.androidx.espresso.core)
  implementation(libs.androidx.uiautomator)
  implementation(libs.androidx.benchmark.macro.junit4)
  implementation(libs.androidx.tracing.perfetto)
  implementation(libs.androidx.tracing.perfetto.binary)
}

androidComponents {
  beforeVariants(selector().all()) {
    it.enable =
      it.buildType == "benchmark" ||
        it.buildType == "nonMinifiedRelease" ||
        it.buildType == "benchmarkRelease"
  }
}
