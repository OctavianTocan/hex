plugins {
    id("com.android.application") version "8.10.1"
    kotlin("android") version "2.1.20"
}
android {
    namespace = "ly.anoma.probe"
    compileSdk = 36
    defaultConfig { applicationId = "com.octaviantocan.annotateprobe"; minSdk = 33; targetSdk = 36; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin.compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
