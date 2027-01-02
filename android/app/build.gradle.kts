import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Override visible names only in the fork. New translations from upstream get the same treatment.
abstract class KeyboardLabels : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val translations: ConfigurableFileCollection
    @get:Input abstract val brand: Property<String>
    @get:OutputDirectory abstract val resources: DirectoryProperty

    @TaskAction fun generate() {
        val out = resources.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val name = brand.get()
        val strings = Regex("""<string\s[^>]*>.*?</string>""", RegexOption.DOT_MATCHES_ALL)
        val original = Regex("""\bHex\b""")
        translations.files.sortedBy { it.path }.forEach { file ->
            val changes = strings.findAll(file.readText()).mapNotNull { match ->
                val row = match.value
                val label = when {
                    // These describe the source application and the actual recipient of feedback.
                    "name=\"words_export_detail\"" in row -> row.replace("hex-words.hexwords", name + "-words.hexwords")
                    "name=\"feedback_thanks" in row -> original.replace(row, "Anomaly")
                    else -> original.replace(row, name)
                }
                label.takeIf { it != row }
            }.toList()
            if (changes.isNotEmpty()) {
                val dir = out.resolve(file.parentFile.name).also { it.mkdirs() }
                dir.resolve(file.name).writeText(changes.joinToString("\n", "<resources>\n", "\n</resources>\n"))
            }
        }
    }
}

val forkName = "h4x"
val keyboardLabels by tasks.registering(KeyboardLabels::class) {
    translations.from(fileTree("src/main/res") { include("values*/*.xml") })
    brand.set(forkName)
    resources.set(layout.buildDirectory.dir("generated/keyboardLabels/res"))
}

// A generated model copied from the exact previous builder is still checked
// against the same immutable upstream pin. Reuse verified bytes, not a
// second network download merely because the Gradle task history is new.
fun exactCachedAsset(file: java.io.File, sha: String): Boolean {
    if (!file.isFile) return false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) { val n = input.read(buffer); if (n < 0) break; if (n > 0) digest.update(buffer, 0, n) }
    }
    return digest.digest().joinToString("") { "%02x".format(it) } == sha
}

// Gradle may clear a task's declared outputs before re-running the action.
// This optional verified build-input cache is deliberately outside those
// outputs, not in any APK source set. Both the cached input and copy must
// match the exact build pin before the ordinary task considers it ready.
val verifiedModelCache = layout.buildDirectory.dir("verified-model-cache")
fun copyExactCachedAsset(cache: java.io.File, target: java.io.File, sha: String): Boolean {
    if (!exactCachedAsset(cache, sha)) return false
    target.parentFile.mkdirs()
    val part = Files.createTempFile(target.parentFile.toPath(), "verified-model", ".part")
    try {
        Files.copy(cache.toPath(), part, StandardCopyOption.REPLACE_EXISTING)
        check(exactCachedAsset(part.toFile(), sha)) { "Verified model copy checksum mismatch" }
        Files.move(part, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        return true
    } finally { Files.deleteIfExists(part) }
}

// Resolved at build time only. A clean install works with airplane mode on.
val modelAssets = layout.buildDirectory.dir("generated/whisper/assets")
val modelRevision = "5359861c739e955e79d9a303bcbc70fb988958b1"
val modelSha256 = "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7"
val prepareSpeechModel by tasks.registering {
    val modelUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/$modelRevision/ggml-tiny-q5_1.bin"
    inputs.property("url", modelUrl)
    inputs.property("sha256", modelSha256)
    val destination = modelAssets.map { it.file("whisper-tiny.bin") }
    outputs.file(destination)
    doLast {
        val file = destination.get().asFile
        if (exactCachedAsset(file, modelSha256) || copyExactCachedAsset(verifiedModelCache.get().asFile.resolve("whisper-tiny.bin"), file, modelSha256)) return@doLast
        file.parentFile.mkdirs()
        val part = Files.createTempFile(file.parentFile.toPath(), "whisper", ".part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            URI(modelUrl).toURL().openConnection().apply {
                connectTimeout = 30_000
                readTimeout = 120_000
            }.getInputStream().use { stream ->
                DigestInputStream(stream, digest).use { input ->
                    Files.newOutputStream(part).use { output -> input.copyTo(output) }
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == modelSha256) {
                "Whisper model checksum mismatch"
            }
            Files.move(part, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(part)
        }
    }
}

// What the small speech engines need beside the model downloaded on the phone (Settings › Dictation model): for Blood
// STT its voice detector, the model that hears which language is spoken (for TinyASR) and the one that tells a voice from music, and
// for Freya's Miskal its word pieces and its language model. Android's packager unpacks *.gz, hence ".bin".
val smallAssets = layout.buildDirectory.dir("generated/small-speech/assets")
val prepareSmallSpeech by tasks.registering {
    val tiny = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models"
    val sounds = "https://huggingface.co/audio-cpp/audio.cpp-gguf/resolve/0dc9c9307387635eb7731ae879671026c6994824"
    val freya = "https://huggingface.co/freyavoice/miskal-en/resolve/498b3147c4750e775a09d7de59778cbc600a9b82"
    val files = mapOf(
        "tinyasr/silero_vad.onnx.gz.bin" to listOf("$tiny/silero_vad.onnx.gz", "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13"),
        "tinyasr/tinylid.bin.gz.bin" to listOf("$tiny/tinylid.bin.gz", "40237963d6012b31ac8a62a3efe887f0a1a1a07ed6dd99bf0b3e48b739029876"),
        "ears/firered-vad.gguf" to listOf("$sounds/FireRedVAD-GGUF/firered-vad-f32.gguf", "f3019a3b9f8343aa998110bf31d04f086ee75da00f60768c396d1583e3993968"),
        "freya/pieces.model" to listOf("$freya/spm-en-1024-v1.model", "277660be595c3c99abecbcc7b5375507920cf76a6a6d7f765389cd3331f74d4f"),
        "freya/language.tlm" to listOf("$freya/miskal-en-lm.tlm", "f1fb40d83faffa30197b8da262674967e274bce09cd88d2cea32729e2ae0053f"))
    inputs.property("files", files)
    outputs.dir(smallAssets)
    doLast {
        for ((name, from) in files) {
            val (url, sha256) = from
            val file = smallAssets.get().asFile.resolve(name)
            if (exactCachedAsset(file, sha256) || copyExactCachedAsset(verifiedModelCache.get().asFile.resolve(name), file, sha256)) continue
            val connection = URI(url).toURL().openConnection().apply { connectTimeout = 30_000; readTimeout = 120_000 }
            val bytes = connection.getInputStream().use { it.readBytes() }
            check(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == sha256) {
                "Checksum mismatch: $name"
            }
            file.also { it.parentFile.mkdirs() }.writeBytes(bytes)
        }
    }
}

// Labs › Dictation sounds plays desktop Hex's own sound sets, read from the repository rather than copied: the
// dictation sounds of each set only (none of the onboarding sounds), as assets/sounds/<set>/<sound>.wav.
val soundAssets = layout.buildDirectory.dir("generated/sounds/assets")
val prepareDictationSounds by tasks.registering(Sync::class) {
    val sets = listOf("classic", "signature", "click", "soft", "wood", "analog", "thock")
    val sounds = listOf("start", "stop", "done", "cancel", "error")
    from(rootProject.file("../resources/audio/sounds")) {
        sets.forEach { set -> sounds.forEach { include("$set/$it.wav") } }
    }
    into(soundAssets.map { it.dir("sounds") })
}

// Opt-in source only for evaluated own-package candidates. The ordinary
// assembleOwn/full release remains unchanged when these properties are absent.
val ownLeanData = providers.gradleProperty("ownLeanData").map(String::toBooleanStrict).orElse(false)
val ownCompressNative = providers.gradleProperty("ownCompressNative").map(String::toBooleanStrict).orElse(false)
val ownCompressDex = providers.gradleProperty("ownCompressDex").map(String::toBooleanStrict).orElse(false)
val ownFeatureStarter = providers.gradleProperty("ownFeatureStarter").map(String::toBooleanStrict).orElse(false)
val ownFeatureQaUnsigned = providers.gradleProperty("ownFeatureQaUnsigned").map(String::toBooleanStrict).orElse(false)
check(!ownFeatureQaUnsigned.get() || ownFeatureStarter.get()) { "Unsigned feature QA is valid only for the explicit starter bundle." }
check(!ownFeatureStarter.get() || ownLeanData.get()) { "Feature starter requires the exact lean-data candidate." }
val featureStage = providers.gradleProperty("ownFeatureStage")
val featureRevision = providers.gradleProperty("ownFeatureRevision")
check(!ownFeatureStarter.get() || featureStage.isPresent && featureRevision.isPresent) { "Starter requires an exact normally verified full package native stage and revision." }
check(!ownFeatureStarter.get() || providers.gradleProperty("ownEars").isPresent && providers.gradleProperty("ownChangelog").isPresent) { "Starter keeps the exact Blood engine configuration and release changelog." }
val featureGroups = mapOf(
    "speech_core" to listOf("libhexspeech.so","libears.so","libearsbase.so","libhexears.so","libhexearsbase.so"),
    "speech_extra" to listOf("libhexenglish.so"), "freya" to listOf("libhexfreya.so"),
    "voice" to listOf("libhexvoice.so"), "local_language" to listOf("libhexwords.so"),
    "annotation" to listOf("libhexannotate.so"))
val verifyFeatureStage by tasks.registering {
    onlyIf { ownFeatureStarter.get() }
    doLast {
        val stage = file(featureStage.get())
        val json = groovy.json.JsonSlurper().parse(stage.resolve("native-stage.json")) as Map<*,*>
        check((json["schema"] as Number).toInt()==1 && json["package"]=="com.octaviantocan.hex")
        // An explicitly unsigned QA source has no production certificate and
        // is never acceptable to the signed-set or feed publication verifier.
        if (ownFeatureQaUnsigned.get()) check(json["qaUnsigned"]==true && json["certificateSha256"]==null)
        else check(json["qaUnsigned"]==null && (json["certificateSha256"] as? String)?.matches(Regex("[a-f0-9]{64}"))==true)

        check((json["versionCode"] as Number).toInt()==providers.gradleProperty("ownBuild").get().toInt() && json["versionName"]==providers.gradleProperty("ownName").get() && json["revision"]==featureRevision.get())
        val groups=json["groups"] as Map<*,*>
        check(groups.keys==featureGroups.keys)
        for ((group,names) in featureGroups) {
            val rows=(groups[group] as List<*>).map { it as Map<*,*> }
            check(rows.map { it["name"] }.toSet()==names.toSet() && rows.size==names.size)
            val dir=stage.resolve("$group/arm64-v8a")
            check(dir.list().orEmpty().toSet()==names.toSet())
            for (row in rows) {
                val binary=dir.resolve(row["name"] as String)
                check(binary.isFile && binary.length()==(row["size"] as Number).toLong())
                val digest=MessageDigest.getInstance("SHA-256")
                binary.inputStream().use { input -> val buffer=ByteArray(65536); while(true){val n=input.read(buffer);if(n<0)break;if(n>0)digest.update(buffer,0,n)} }
                check(digest.digest().joinToString(""){"%02x".format(it)}==row["sha256"])
            }
        }
    }
}
val leanPaths = file("src/main/assets/lean-data.tsv").readLines().map { it.split('\t')[1] }.toSet()
val optionalFontPins = file("src/main/assets/optional-fonts.tsv").readLines().map { it.split('\t') }
val leanFonts = optionalFontPins.filter { it[0] == "resource" }.map { it[1] }.toSet()
val leanSmart = optionalFontPins.filter { it[0] == "smart" }.map { "smart/${it[1]}.ttf" }.toSet()
val leanAssets = layout.buildDirectory.dir("generated/lean-own/assets")
val leanResources = layout.buildDirectory.dir("generated/lean-own/res")
val prepareLeanAssets by tasks.registering(Sync::class) {
    // Only the actual signed-data manifest and deliberate optional font/sound
    // classes; keep core defaults, safety dictionary list, labels and licenses.
    from(file("src/main/assets")) { exclude(leanPaths + leanSmart + "tonette.bin") }
    from(soundAssets) { exclude(leanPaths) }
    dependsOn(prepareDictationSounds)
    into(leanAssets)
}
val prepareLeanResources by tasks.registering(Sync::class) {
    from(file("src/main/res")) { exclude(leanFonts.map { "font/$it.ttf" }) }
    into(leanResources)
    inputs.file("src/main/assets/optional-fonts.tsv")
    // Keep every R.font name valid without a dummy binary face. PackagedFonts
    // explicitly rejects an XML resource as actual font bytes, then uses a
    // verified private face or the real core fallback without changing choice.
    doLast {
        val directory = leanResources.get().asFile.resolve("font")
        directory.mkdirs()
        for (name in leanFonts) directory.resolve("$name.xml").writeText(
            """<font-family xmlns:android="http://schemas.android.com/apk/res/android"><font android:font="@font/font_google" android:fontStyle="normal" android:fontWeight="400" /></font-family>""")
    }
}

// Resolve the key relative to its private properties file, never to a checked-in path.
val uploadProperties = providers.environmentVariable("HEX_ANDROID_KEYSTORE_PROPERTIES").orNull
    ?.let(::file) ?: File(System.getProperty("user.home"), ".config/hex-android/keystore.properties")
val upload = Properties().apply {
    if (uploadProperties.isFile) uploadProperties.inputStream().use(::load)
}
val requireUploadKey by tasks.registering {
    doLast {
        check(listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !upload.getProperty(it).isNullOrBlank() } &&
            uploadProperties.parentFile.resolve(upload.getProperty("storeFile")).isFile) {
            "Release packaging requires a local upload keystore and keystore.properties."
        }
    }
}

// Hex Preview (the `preview` build type) is signed with its own key, never the Play upload key, read the same way.
val previewProperties = providers.environmentVariable("HEX_ANDROID_PREVIEW_KEYSTORE_PROPERTIES").orNull
    ?.let(::file) ?: File(System.getProperty("user.home"), ".config/hex-android-preview/keystore.properties")
val previewKey = Properties().apply {
    if (previewProperties.isFile) previewProperties.inputStream().use(::load)
}
val requirePreviewKey by tasks.registering {
    doLast {
        check(listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !previewKey.getProperty(it).isNullOrBlank() } &&
            previewProperties.parentFile.resolve(previewKey.getProperty("storeFile")).isFile) {
            "Hex Preview packaging requires the preview keystore and its keystore.properties."
        }
    }
}
// A Hex Preview build's number: android/scripts/preview-release.sh passes the count of dev's commits up to the
// commit it builds, which only grows. A local build without it is build 1 and updates to any published one.
// Our own build (scripts/own): its key, its version number (minutes since 1970) and where it finds newer versions.
val ownFolder = File(System.getProperty("user.home"), ".config/hex-own/signing")
val ownKey = Properties().apply { ownFolder.resolve("keystore.properties").takeIf { it.isFile }?.inputStream()?.use(::load) }
val ownBuild = providers.gradleProperty("ownBuild").orNull?.toInt() ?: 1
val ownName = providers.gradleProperty("ownName").orNull ?: "own"
val previewBuild = providers.gradleProperty("hexPreviewBuild").orNull?.toInt() ?: 1
val previewChannel = providers.gradleProperty("hexPreviewChannel").orNull
    ?: "https://raw.githubusercontent.com/anomalyco/hex/android-preview/latest.json"
// Send feedback's Bellhop report key (gradle.properties, or -PhexFeedbackKey=…): publishable, it can only send feedback
// to Hex's inbox, and kept out of the source so it can be rotated. Empty: the build has no Send feedback.
// Temporary annotation sharing is absent in normal builds until the exact
// reviewed owned endpoint is available. Never embed a private upload key.
val annotationShareOrigin=providers.gradleProperty("ownAnnotationShareOrigin").orNull.orEmpty()
check(annotationShareOrigin.isEmpty()||annotationShareOrigin=="https://159-195-246-182.sslip.io/annotation-share/"){"Use the exact reviewed own annotation share endpoint."}
val feedbackKey = providers.gradleProperty("hexFeedbackKey").orNull?.trim().orEmpty()
check(feedbackKey.isEmpty() || Regex("bh_pub_[0-9a-f]{64}").matches(feedbackKey)) { "hexFeedbackKey must be a Bellhop report key (bh_pub_…)" }

android {
    namespace = "ly.anoma.hex"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "ly.anoma.hex"
        manifestPlaceholders["recognizerEnabled"] = "false"
        minSdk = 29
        targetSdk = 36
        versionCode = 7
        versionName = "0.2.4"
        buildConfigField("String", "APP_TITLE", "\"Hex\"")
        buildConfigField("String", "FEEDBACK_KEY", "\"$feedbackKey\"")
        // Labs › Diagnostics: Hex Preview and debug builds (below), never the Play release.
        buildConfigField("boolean", "DIAGNOSTICS", "false")
        buildConfigField("String","ANNOTATION_SHARE_ORIGIN","\"\"")
        buildConfigField("boolean", "EARS", "${providers.gradleProperty("ownEars").isPresent}")
        buildConfigField("boolean", "OWN_FEATURE_STARTER", "${ownFeatureStarter.get()}")
        buildConfigField("boolean", "OWN_LEAN_DATA", "${ownLeanData.get()}")
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild.cmake {
            arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            targets += listOf("hexspeech", "hexenglish", "hexwords", "hexvoice", "hexfreya", "hexannotate")
        }
    }
    externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }
    signingConfigs {
        create("upload") {
            storeFile = upload.getProperty("storeFile")?.let { uploadProperties.parentFile.resolve(it) }
            storePassword = upload.getProperty("storePassword")
            keyAlias = upload.getProperty("keyAlias")
            keyPassword = upload.getProperty("keyPassword")
        }
        create("preview") {
            storeFile = previewKey.getProperty("storeFile")?.let { previewProperties.parentFile.resolve(it) }
            storePassword = previewKey.getProperty("storePassword")
            keyAlias = previewKey.getProperty("keyAlias")
            keyPassword = previewKey.getProperty("keyPassword")
        }
        create("own") {
            storeFile = ownKey.getProperty("storeFile")?.let(ownFolder::resolve)
            storePassword = ownKey.getProperty("storePassword")
            keyAlias = ownKey.getProperty("keyAlias")
            keyPassword = ownKey.getProperty("storePassword")
        }
    }
    buildTypes {
        debug { buildConfigField("boolean", "DIAGNOSTICS", "true") }
        release {
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("upload")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Hex Preview: the release build as an APK outside Google Play, beside the Play app, with its own updater
        // (src/preview). Play builds get src/play's empty one: Google Play forbids an app updating itself.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            signingConfig = signingConfigs.getByName("preview")
            matchingFallbacks += "release"
            resValue("string", "update_channel", previewChannel)
            buildConfigField("boolean", "DIAGNOSTICS", "true")
        }
        create("own") {
            initWith(getByName("release"))
            manifestPlaceholders["recognizerEnabled"] = "true"
            // Without the key the app comes out unsigned: scripts/own/build.sh signs what another computer built.
            signingConfig = signingConfigs.getByName("own").takeIf { it.storeFile != null }
            matchingFallbacks += "release"
            buildConfigField("String", "APP_TITLE", "\"$forkName\"")
            resValue("string", "own_update_server", providers.gradleProperty("ownServer").orNull ?: "https://localhost/")
            buildConfigField("String","ANNOTATION_SHARE_ORIGIN","\"$annotationShareOrigin\"")
        }
    }
    sourceSets["debug"].java.srcDir("src/play/java")
    sourceSets["release"].java.srcDir("src/play/java")
    // Labs › Diagnostics' speed-test clip ships only where the page does.
    sourceSets["debug"].assets.srcDir("src/diagnostics/assets")
    sourceSets["preview"].assets.srcDir("src/diagnostics/assets")
    packaging.resources.excludes += "DebugProbesKt.bin"
    if (ownFeatureStarter.get()) {
        dynamicFeatures += featureGroups.keys.map { ":$it" }
        // Bundletool makes one base APK and six independent feature APKs;
        // no required language/density/ABI config split strands the starter.
        bundle { language { enableSplit = false }; density { enableSplit = false }; abi { enableSplit = false } }
        packaging.jniLibs.excludes += featureGroups.values.flatten().map { "**/$it" }
    }
    buildFeatures { compose = true; buildConfig = true }
    // TypingModel.asset maps each typing file through openFd, which fails on a compressed asset (TypingAssetsTest).
    // Labs › Dictation sounds hands SoundPool each sound through openFd too.
    androidResources { noCompress += listOf("bin", "hextm", "valid", "capitals", "spellings", "wav") }
    if (ownLeanData.get()) {
        sourceSets["main"].assets.setSrcDirs(listOf(leanAssets))
        sourceSets["main"].res.setSrcDirs(listOf(leanResources))
    } else {
        sourceSets["main"].assets.srcDir(modelAssets)
        sourceSets["main"].assets.srcDir(smallAssets)
        sourceSets["main"].assets.srcDir(soundAssets)
    }
    if (providers.gradleProperty("ownChangelog").isPresent) {
        sourceSets["own"].assets.srcDir(layout.buildDirectory.dir("generated/own-changelog"))
    }
    // Blood STT, which scripts/own/ears.sh compiles: Gradle can't, as its compiler isn't everywhere.
    if (providers.gradleProperty("ownEars").isPresent) {
        sourceSets["own"].jniLibs.srcDir(layout.buildDirectory.dir("generated/own-ears"))
    }
    // The same plain-text Android policy ships in Settings and in the Play listing drafts.
    sourceSets["main"].assets.srcDir(rootProject.file("play/policy"))
    // The Hex words file's shared cases, read by path rather than copied (docs/specs/hex-words.md).
    sourceSets["test"].resources.srcDir("../../tests/fixtures/hex-words")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents {
    onVariants(selector().withBuildType("own")) { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(keyboardLabels, KeyboardLabels::resources)
        variant.applicationId.set("com.octaviantocan.hex")
        // AGP's normal compressed native/Dex APK packaging; neither is an
        // unsigned ZIP mutation. Separate explicit experiments, default off.
        if (ownCompressNative.get()) variant.packaging.jniLibs.useLegacyPackaging.set(true)
        if (ownCompressDex.get()) variant.packaging.dex.useLegacyPackaging.set(true)
        variant.outputs.forEach { it.versionCode.set(ownBuild); it.versionName.set(ownName) }
    }
    onVariants(selector().withBuildType("preview")) { variant ->
        val name = "${android.defaultConfig.versionName}-preview.$previewBuild"
        variant.outputs.forEach { it.versionCode.set(previewBuild); it.versionName.set(name) }
    }
}

kotlin.compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
tasks.matching { it.name in setOf("packageRelease", "packageReleaseBundle", "signReleaseBundle", "bundleRelease", "assembleRelease") }
    .configureEach { dependsOn(requireUploadKey) }
tasks.matching { it.name in setOf("packagePreview", "assemblePreview") }.configureEach { dependsOn(requirePreviewKey) }
// Unmodified InterVariable.ttf from rsms/inter v4.1, stored locally for offline builds.
val verifyInter by tasks.registering {
    val font = file("src/main/res/font/inter_variable.ttf")
    inputs.file(font)
    doLast {
        check(MessageDigest.getInstance("SHA-256").digest(font.readBytes()).joinToString("") { "%02x".format(it) }
            == "4989b125924991b90d05b2d16e0e388c48f7d5bb8b30539bbf9c755278d0ccaf") { "Inter v4.1 checksum mismatch" }
    }
}
// Pin the licensed HXTM files. An older prototype word-pair list cannot slip into an APK.
val verifyTypingModels by tasks.registering {
    val dir = file("src/main/assets/typing")
    val names = listOf("en.hextm", "es.hextm", "de.hextm", "nb.hextm", "fr.hextm", "it.hextm", "pt.hextm", "en.valid",
        "es.valid", "de.valid", "nb.valid", "fr.valid", "it.valid", "pt.valid",
        "en.capitals", "es.capitals", "de.capitals", "fr.capitals", "it.capitals", "pt.capitals", "en.spellings")
    val manifest = dir.resolve("SHA256SUMS")
    inputs.files(names.map(dir::resolve) + manifest)
    doLast {
        val entries = manifest.readLines().map { it.trim().split(Regex("\\s+")) }.associate { it.last() to it.first() }
        check(entries.keys == names.toSet())
        for (name in names) {
            val actual = MessageDigest.getInstance("SHA-256").digest(dir.resolve(name).readBytes()).joinToString("") { "%02x".format(it) }
            check(entries[name] == actual) { "Unverified typing model: $name" }
        }
    }
}
tasks.named("preBuild").configure {
    if (ownLeanData.get()) dependsOn(prepareLeanAssets,prepareLeanResources,verifyInter,verifyTypingModels)
    else dependsOn(prepareSpeechModel,prepareSmallSpeech,prepareDictationSounds,verifyInter,verifyTypingModels)
    if (ownFeatureStarter.get()) dependsOn(verifyFeatureStage)
}
// Do not accidentally create a Play/preview/debug package with experimental
// own data settings. The ordinary published full source path uses no flags.
if (ownLeanData.get() || ownCompressNative.get() || ownCompressDex.get() || ownFeatureStarter.get()) {
    gradle.taskGraph.whenReady {
        check(allTasks.none { task -> task.project.path == ":app" && task.name.matches(Regex("(?:assemble|bundle|package)(?:Debug|Release|Preview).*")) }) {
            "Lean/compression candidate properties are for own packages only."
        }
        if(ownFeatureStarter.get())check(allTasks.none { task->task.project.path==":app"&&task.name=="assembleOwn" }) {
            "Use the standard starter bundle/package-set workflow, never a base-only assembleOwn."
        }
    }
}
// Every native library the APK ships, Hex's own and AndroidX's prebuilt ones, gets the check Hex's get when they are built
// (src/main/cpp/check-imports.cmake): no call that starts, replaces or traces a process or loads a shared object, and
// nothing exported but JNI entry points.
tasks.matching { it.name.matches(Regex("merge(Debug|Release|Preview|Own)NativeLibs")) }.configureEach {
    val script = file("src/main/cpp/check-imports.cmake")
    val cmake = android.sdkDirectory.resolve("cmake/3.22.1/bin/cmake")
    val nm = android.ndkDirectory.resolve("toolchains/llvm/prebuilt").listFiles().orEmpty().map { it.resolve("bin/llvm-nm") }
    doLast {
        val tool = nm.first { it.canExecute() }
        val libraries = outputs.files.asFileTree.matching { include("**/*.so") }.files
        check(libraries.isNotEmpty()) { "No native libraries to check" }
        for (library in libraries) {
            val process = ProcessBuilder(cmake.path, "-DNM=${tool.path}", "-DLIB=${library.path}", "-P", script.path)
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { output.trim() }
        }
    }
}

dependencies {
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    implementation("androidx.activity:activity-compose:1.10.1")
    // The style bundle Android's password managers require to render inline suggestions in the strip.
    implementation("androidx.autofill:autofill:1.1.0")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.material3:material3")
    // The keyboard's emoji panel (Apache 2.0): categories, recents and skin tones, all kept on the device.
    implementation("androidx.emoji2:emoji2-emojipicker:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
