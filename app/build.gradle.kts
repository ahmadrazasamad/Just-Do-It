import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

// ---------------------------------------------------------------------------
// Signing
//
// Android only installs an update over an existing app when both are signed
// with the same key, and the only way around a key mismatch is uninstalling,
// which deletes every task. So debug AND release builds are signed with one
// release key, and the build stops if that key isn't set up (it never falls
// back to Android's default debug key).
//
// The keystore and its passwords live outside the project, in the folder next
// to it: ../JustDoIT-signing/keystore.properties. Another location can be given
// with the Gradle property `justdoit.signing.properties`.
// ---------------------------------------------------------------------------
val signingPropertiesFile: File = providers.gradleProperty("justdoit.signing.properties")
    .map { File(it) }
    .getOrElse(rootProject.file("../JustDoIT-signing/keystore.properties"))
    .absoluteFile
    .normalize()

val signingPropertiesText: String? = providers
    .fileContents(objects.fileProperty().fileValue(signingPropertiesFile))
    .asText
    .orNull

val signingProperties = Properties().apply {
    signingPropertiesText?.let { load(it.reader()) }
}
val requiredSigningKeys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
val missingSigningKeys = requiredSigningKeys.filter { signingProperties.getProperty(it).isNullOrBlank() }

// storeFile may be absolute or relative to the folder that holds keystore.properties.
val keystoreFile: File? = signingProperties.getProperty("storeFile")
    ?.takeIf { it.isNotBlank() }
    ?.let { File(it).let { f -> if (f.isAbsolute) f else File(signingPropertiesFile.parentFile, it) } }
    ?.normalize()

val signingSetupHelp = """
    |Debug and release builds of JUST DO IT are both signed with one release key, so every
    |build can be installed as an update over the previous one. (If the key changed, the app
    |would have to be uninstalled first, which deletes all tasks.) There is no fallback to
    |Android's default debug key.
    |
    |Expected file: ${signingPropertiesFile.path}
    |It must contain these four lines:
    |  storeFile=justdoit-release.jks   (relative to that folder, or an absolute path)
    |  storePassword=<keystore password>
    |  keyAlias=<key alias>
    |  keyPassword=<key password>
    |
    |Building your own copy of this project? Create your own keystore with keytool and point
    |the build to its properties file with -Pjustdoit.signing.properties=<path>, or put
    |justdoit.signing.properties=<path> in the gradle.properties file in your Gradle user home.
""".trimMargin()

// Values that are still placeholders from the setup instructions, e.g. "YOUR_PASSWORD" or "<key alias>".
val placeholderSigningKeys = requiredSigningKeys.filter { key ->
    val value = signingProperties.getProperty(key).orEmpty()
    value.contains("YOUR_PASSWORD", ignoreCase = true) || (value.startsWith("<") && value.endsWith(">"))
}

val checkSigningSetup = tasks.register("checkSigningSetup") {
    group = "verification"
    description = "Stops the build with a clear message if the release signing key isn't set up."
    val propertiesFound = signingPropertiesText != null
    val missingKeys = missingSigningKeys
    val placeholderKeys = placeholderSigningKeys
    val keystorePath = keystoreFile?.path
    val help = signingSetupHelp
    doLast {
        val problem = when {
            !propertiesFound -> "The signing properties file was not found."
            missingKeys.isNotEmpty() -> "The signing properties file is missing: ${missingKeys.joinToString()}."
            placeholderKeys.isNotEmpty() ->
                "These lines still hold a placeholder instead of the real value: ${placeholderKeys.joinToString()}."
            keystorePath == null || !File(keystorePath).isFile -> "The keystore file was not found: $keystorePath"
            else -> null
        }
        if (problem != null) {
            throw GradleException("JUST DO IT: signing is not set up, so the build was stopped.\n$problem\n\n$help")
        }
    }
}

// ---------------------------------------------------------------------------
// Brand font
//
// Century Gothic Bold is a commercial font licensed with Windows, so it is not
// in the repository. Each developer copies it in locally. Without this check a
// fresh clone would fail with an obscure "resource not found" error.
// ---------------------------------------------------------------------------
val checkBrandFont = tasks.register("checkBrandFont") {
    group = "verification"
    description = "Stops the build with a clear message if the Century Gothic Bold font file is missing."
    val fontFile = layout.projectDirectory.file("src/main/res/font/century_gothic_bold.ttf").asFile
    doLast {
        if (!fontFile.isFile) {
            throw GradleException(
                """
                |JUST DO IT: the brand font is missing, so the build was stopped.
                |
                |The app uses Century Gothic Bold for headings and the app name. The font is not in
                |the repository because it is a commercial font and can't be redistributed.
                |
                |Place a copy of Century Gothic Bold (TrueType) at:
                |  app/src/main/res/font/century_gothic_bold.ttf
                |  (full path: ${fontFile.path})
                |The file name must be exactly century_gothic_bold.ttf (lowercase, underscores).
                |On Windows the font is usually installed as GOTHICB.TTF in the Fonts folder.
                |Git ignores this file, so it will never be committed.
                """.trimMargin()
            )
        }
    }
}

android {
    namespace = "com.justdoit.app"
    compileSdk {
        // Android 17 (API 37), minor release 37.2: the newest Compose needs 37.1 or later.
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.justdoit.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("justdoit") {
            if (keystoreFile != null) storeFile = keystoreFile
            storePassword = signingProperties.getProperty("storePassword")
            keyAlias = signingProperties.getProperty("keyAlias")
            keyPassword = signingProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            // Same key as release, so debug builds update the installed app (see "Signing" above).
            signingConfig = signingConfigs.getByName("justdoit")
        }
        release {
            signingConfig = signingConfigs.getByName("justdoit")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            // Robolectric runs the database tests on the PC with Android's own SQLite.
            // (No instrumented tests on the phone: running them uninstalls the app, deleting its data.)
            isIncludeAndroidResources = true
        }
    }
}

room {
    // Every schema version is exported here and committed. MigrationTest rebuilds each one
    // from these files and migrates it to the current version.
    schemaDirectory("$projectDir/schemas")
}

// Run the font check before anything else is built, and the signing check
// before any APK is signed (so unit tests still run without the keystore).
tasks.named("preBuild") { dependsOn(checkBrandFont) }
tasks.matching { it.name.startsWith("validateSigning") }.configureEach { dependsOn(checkSigningSetup) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    // The home-screen widget
    implementation(libs.androidx.glance.appwidget)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.room.paging)
    implementation(libs.paging.runtime)
    implementation(libs.paging.compose)
    implementation(libs.work.runtime)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
