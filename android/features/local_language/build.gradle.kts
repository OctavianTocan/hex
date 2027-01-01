plugins { id("com.android.dynamic-feature") }

// Native-only, on-demand package supplied by Android's own bundle tooling.
// This folder is exact staged bytes from the verified FULL package of the
// identical source/release version, not a downloaded loose native library.
android {
    namespace = "ly.anoma.hex.feature.local_language"
    compileSdk = 36
    defaultConfig { minSdk = 29 }
    buildTypes { create("own") { initWith(getByName("release")); matchingFallbacks += "release" } }
    sourceSets["main"].jniLibs.srcDir(providers.gradleProperty("ownFeatureStage").map { "$it/local_language" })
    packaging.jniLibs.keepDebugSymbols += "**/*.so" // actual staged bytes were already stripped/verified
}
dependencies { implementation(project(":app")) }
