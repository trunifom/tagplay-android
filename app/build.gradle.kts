import groovy.json.JsonException
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    jacoco
}

val releaseKeystoreProps =
    Properties().apply {
        val propsFile = rootProject.file("keystore.properties")
        if (propsFile.isFile) {
            propsFile.inputStream().use { load(it) }
        }
    }

fun resolveSigningValue(
    propKey: String,
    envKey: String,
): String? =
    releaseKeystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val releaseStorePath = resolveSigningValue("storeFile", "TAGPLAY_KEYSTORE_PATH")
val releaseStorePassword = resolveSigningValue("storePassword", "TAGPLAY_KEYSTORE_PASSWORD")
val releaseKeyAlias = resolveSigningValue("keyAlias", "TAGPLAY_KEY_ALIAS")
val releaseKeyPassword = resolveSigningValue("keyPassword", "TAGPLAY_KEY_PASSWORD")
val releaseKeystoreFile = releaseStorePath?.let { rootProject.file(it) }?.takeIf { it.isFile }
val hasReleaseSigning =
    releaseKeystoreFile != null &&
        releaseStorePassword != null &&
        releaseKeyAlias != null &&
        releaseKeyPassword != null

android {
    namespace = "com.tagplay"

    compileSdk {
        version =
            release(37) {
                minorApiLevel = 1
            }
    }

    defaultConfig {
        applicationId = "com.tagplay"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0-alpha01"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

ktlint {
    version.set(libs.versions.ktlintEngine.get())
    android.set(true)
    ignoreFailures.set(false)
    filter {
        exclude("**/generated/**")
    }
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt.yml"))
    parallel = true
}

abstract class SyncSharedConfigTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val configSourceDir: DirectoryProperty

    @get:OutputDirectory
    abstract val assetsOutputDir: DirectoryProperty

    @TaskAction
    fun syncAndValidate() {
        val sourceDir = configSourceDir.get().asFile
        val targetDir = assetsOutputDir.get().asFile
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw GradleException("Could not create assets config directory: ${targetDir.absolutePath}")
        }

        val requiredFiles =
            listOf(
                "app.defaults.json",
                "ui.themes.json",
                "features.flags.json",
                "nfc.profiles.json",
                "env.dev.json",
                "env.prod.json",
            )

        val slurper = JsonSlurper()
        val parsed = linkedMapOf<String, Map<String, Any?>>()

        for (fileName in requiredFiles) {
            val file = File(sourceDir, fileName)
            if (!file.isFile) {
                throw GradleException("syncSharedConfig failed: missing required config file '${file.absolutePath}'")
            }
            parsed[fileName] = parseJsonObject(slurper, file)
        }

        validateAppDefaults(parsed.getValue("app.defaults.json"))
        validateUiThemes(parsed.getValue("ui.themes.json"))
        validateFeatureFlags(parsed.getValue("features.flags.json"))
        validateNfcProfiles(parsed.getValue("nfc.profiles.json"))
        validateEnvOverride("env.dev.json", parsed.getValue("env.dev.json"))
        validateEnvOverride("env.prod.json", parsed.getValue("env.prod.json"))

        for (fileName in requiredFiles) {
            val sourceFile = File(sourceDir, fileName)
            val destinationFile = File(targetDir, fileName)
            sourceFile.copyTo(destinationFile, overwrite = true)
        }
    }

    private fun parseJsonObject(
        slurper: JsonSlurper,
        file: File,
    ): Map<String, Any?> {
        val raw =
            try {
                slurper.parse(file)
            } catch (ex: JsonException) {
                throw GradleException(
                    "syncSharedConfig failed: invalid JSON syntax in '${file.name}': ${ex.message}",
                    ex,
                )
            } catch (ex: IllegalArgumentException) {
                throw GradleException("syncSharedConfig failed: unreadable JSON in '${file.name}': ${ex.message}", ex)
            }

        @Suppress("UNCHECKED_CAST")
        return raw as? Map<String, Any?>
            ?: throw GradleException("syncSharedConfig failed: '${file.name}' must have a JSON object as root")
    }

    private fun validateAppDefaults(json: Map<String, Any?>) {
        val file = "app.defaults.json"
        requireSchemaVersion1(file, json)

        val ui = requireObject(file, json, "ui")
        requireEnum(file, ui, "mode", setOf("simple", "advanced"))
        requireEnum(file, ui, "theme", setOf("system", "light", "dark", "kids_vibrant", "high_contrast"))
        requireBoolean(file, ui, "animationsEnabled")
        val simple = requireObject(file, ui, "simple")
        requireIntInRange(file, simple, "minTouchTargetDp", 48..160)

        val kids = requireObject(file, json, "kids")
        requireEnum(file, kids, "parentalGateType", setOf("none", "hold_3s", "math_challenge", "pin"))
        requireIntInRange(file, kids, "maxVolumePercent", 10..100)

        val nfc = requireObject(file, json, "nfc")
        requireIntInRange(file, nfc, "debounceMs", 500..5000)
        requireEnum(file, nfc, "sameTagPolicy", setOf("ignore", "toggle_pause", "restart"))
        requireBoolean(file, nfc, "rejectRandomUid08")

        requireObject(file, json, "media")

        val storage = requireObject(file, json, "storage")
        requireIntInRange(file, storage, "historyMaxEntries", 50..2000)

        val debug = requireObject(file, json, "debug")
        requireEnum(file, debug, "logLevel", setOf("error", "warn", "info", "debug"))
    }

    private fun validateUiThemes(json: Map<String, Any?>) {
        val file = "ui.themes.json"
        requireSchemaVersion1(file, json)
        val themes = requireObject(file, json, "themes")
        for (themeName in listOf("light", "dark", "kids_vibrant", "high_contrast")) {
            requireObject(file, themes, themeName)
        }
        val layout = requireObject(file, json, "layout")
        requireIntInRange(file, layout, "simpleModeMinTouchTargetDp", 64..160)
    }

    private fun validateFeatureFlags(json: Map<String, Any?>) {
        val file = "features.flags.json"
        requireSchemaVersion1(file, json)
        for ((key, value) in json) {
            if (key != "schemaVersion" && value !is Boolean) {
                throw GradleException("syncSharedConfig failed: '$file' flag '$key' must be a boolean")
            }
        }
    }

    private fun validateNfcProfiles(json: Map<String, Any?>) {
        val file = "nfc.profiles.json"
        requireSchemaVersion1(file, json)
        requireIntInRange(file, json, "randomUidByteLength", 4..4)
        val prefix = json["randomUidPrefixHex"] as? String
        if (prefix != "08") {
            throw GradleException("syncSharedConfig failed: '$file' randomUidPrefixHex must be '08'")
        }
        requireBoolean(file, json, "iso15693ReverseByteOrderOnAndroid")
        val bounds = requireObject(file, json, "debounceBoundsMs")
        val min = requireIntInRange(file, bounds, "min", 500..5000)
        val max = requireIntInRange(file, bounds, "max", 500..5000)
        val defaultVal = requireIntInRange(file, bounds, "default", 500..5000)
        if (min > defaultVal || defaultVal > max) {
            throw GradleException(
                "syncSharedConfig failed: '$file' debounceBoundsMs must satisfy min <= default <= max",
            )
        }
    }

    private fun validateEnvOverride(
        file: String,
        json: Map<String, Any?>,
    ) {
        val features = json["features"]
        if (features != null) {
            @Suppress("UNCHECKED_CAST")
            val featuresMap =
                features as? Map<String, Any?>
                    ?: throw GradleException("syncSharedConfig failed: '$file' 'features' must be an object")
            for ((key, value) in featuresMap) {
                if (value !is Boolean) {
                    throw GradleException("syncSharedConfig failed: '$file' features.$key must be a boolean")
                }
            }
        }
        val debug = json["debug"]
        if (debug != null) {
            @Suppress("UNCHECKED_CAST")
            val debugMap =
                debug as? Map<String, Any?>
                    ?: throw GradleException("syncSharedConfig failed: '$file' 'debug' must be an object")
            if (debugMap.containsKey("logLevel")) {
                requireEnum(file, debugMap, "logLevel", setOf("error", "warn", "info", "debug"))
            }
        }
    }

    private fun requireSchemaVersion1(
        file: String,
        json: Map<String, Any?>,
    ) {
        val version = (json["schemaVersion"] as? Number)?.toInt()
        if (version != 1) {
            throw GradleException("syncSharedConfig failed: '$file' must have schemaVersion == 1")
        }
    }

    private fun requireObject(
        file: String,
        parent: Map<String, Any?>,
        key: String,
    ): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return parent[key] as? Map<String, Any?>
            ?: throw GradleException("syncSharedConfig failed: '$file' missing or invalid object '$key'")
    }

    private fun requireBoolean(
        file: String,
        parent: Map<String, Any?>,
        key: String,
    ) {
        if (parent[key] !is Boolean) {
            throw GradleException("syncSharedConfig failed: '$file' missing or invalid boolean '$key'")
        }
    }

    private fun requireEnum(
        file: String,
        parent: Map<String, Any?>,
        key: String,
        allowed: Set<String>,
    ) {
        val value = parent[key] as? String
        if (value == null || value !in allowed) {
            throw GradleException(
                "syncSharedConfig failed: '$file' field '$key' must be one of $allowed (was '$value')",
            )
        }
    }

    private fun requireIntInRange(
        file: String,
        parent: Map<String, Any?>,
        key: String,
        range: IntRange,
    ): Int {
        val number =
            parent[key] as? Number
                ?: throw GradleException("syncSharedConfig failed: '$file' missing or non-numeric '$key'")
        val doubleVal = number.toDouble()
        val intVal = number.toInt()
        if (doubleVal != intVal.toDouble() || intVal !in range) {
            throw GradleException(
                "syncSharedConfig failed: '$file' field '$key' must be an integer in $range (was '$number')",
            )
        }
        return intVal
    }
}

val syncSharedConfig =
    tasks.register<SyncSharedConfigTask>("syncSharedConfig") {
        group = "tagplay"
        description = "Validates shared JSON config files from config/ and copies them to app/src/main/assets/config/."
        configSourceDir.set(rootProject.layout.projectDirectory.dir("config"))
        assetsOutputDir.set(layout.projectDirectory.dir("src/main/assets/config"))
    }

tasks.named("preBuild") {
    dependsOn(syncSharedConfig)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui.compose.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
