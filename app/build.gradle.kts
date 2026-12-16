import com.android.build.api.variant.FilterConfiguration
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.aboutlibraries)
}

// About → Open source licenses: every library the app ships with and its
// licence, collected from the dependencies at build time into
// res/raw/aboutlibraries.json. Libraries that aren't Maven dependencies
// (FFmpeg) are described in aboutlibraries/libraries.
aboutLibraries {
    // No network during the build (F-Droid builds offline); licence texts
    // come from the plugin's own copies.
    offlineMode = true
    collect {
        configPath = file("aboutlibraries")
    }
    // Packages with no code in the app aren't listed: a BOM only pins other
    // packages' versions, and Guava's listenablefuture is an empty stand-in
    // (its classes ship inside Guava itself).
    library {
        exclusionPatterns.addAll(
            ".*:.*-bom".toPattern(),
            "com\\.google\\.guava:listenablefuture".toPattern(),
        )
    }
}

// The processor types that get their own APK (see splits below). Their
// order is part of each APK's version code, so only ever add to the end.
val apkAbis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")

room {
    // Each schema version is written here as JSON and committed, so database
    // migrations can be checked against the exact old schema.
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "com.example.audioplay"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.odetunes.android"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = 37
        versionCode = 8
        versionName = "1.1.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The name Android shows (home screen, app settings, widget list).
        // Builds that install beside the real app get their own, below.
        manifestPlaceholders["appLabel"] = "@string/app_name"
    }

    // The upload key that signs release builds for Google Play. Its location
    // and passwords live in keystore.properties at the project root, kept out
    // of git (storeFile, storePassword, keyAlias, keyPassword). Without that
    // file, release builds come out unsigned.
    val keystore = providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
        .asText.orNull?.let { text -> Properties().apply { load(text.reader()) } }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    testOptions {
        // Robolectric tests read the app's resources (strings, layouts) as on a phone.
        unitTests.isIncludeAndroidResources = true
        // One test JVM with capped memory, so a test run never takes over the machine.
        unitTests.all {
            it.maxParallelForks = 1
            it.maxHeapSize = "1g"
        }
    }
    // The exported database schemas, for the migration tests (MigrationTest):
    // Robolectric reads assets from the build under test, so the debug build
    // carries them. Release builds don't.
    sourceSets["debug"].assets.directories.add("$projectDir/schemas")

    buildTypes {
        // A separate app: a test build installs beside the released one
        // instead of over it (which Android refuses: they're signed apart).
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "Ode Tunes Debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8 shrinks, optimises and renames all code, the app's included,
            // and drops unused resources. Classes found by name at run time
            // (Room, Glance actions, workers, serializers) are kept by the
            // rules their libraries ship, and by keep-rules.pro where those
            // don't keep enough.
            optimization {
                enable = true
                keepRules {
                    files.add(file("keep-rules.pro"))
                }
            }
        }
        // A test build for trying changes on a phone that has the real app
        // installed: built like a release, so it runs as fast, but a separate
        // app named "Ode Tunes Test". (Gradle reserves names starting with
        // "test", hence "preview".)
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".test"
            manifestPlaceholders["appLabel"] = "Ode Tunes Test"
            matchingFallbacks += "release"
        }
    }
    // Strips debug symbols from FFmpeg's native code with the NDK that built it.
    ndkVersion = libs.versions.ndk.get()
    // Download sites (GitHub and others) get one APK per processor type,
    // each carrying only that type's FFmpeg, plus a universal APK that runs
    // on any phone. App bundles don't need it (Google Play splits them itself)
    // and fail to build with it on (issuetracker.google.com/402800800), so
    // it is off when building a bundle.
    splits {
        abi {
            isEnable = gradle.startParameter.taskNames.none { it.contains("bundle", ignoreCase = true) }
            reset()
            // Lint only reads ABIs written out here, so it can't see x86_64 in apkAbis.
            //noinspection ChromeOsAbiSupport
            include(*apkAbis.toTypedArray())
            isUniversalApk = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    // Lists the app's languages (each values-xx/ folder) for Android 13+'s
    // per-app language setting (Settings → System → App languages).
    // English, the default folder's language, is set in res/resources.properties.
    androidResources {
        generateLocaleConfig = true
        // Only the app's own languages: its libraries bring their texts in
        // some 80 more (about 0.45 MB), where the app itself shows English.
        // Read from res/ (English, plus each values-xx/ with a strings.xml),
        // so a language added there is never left out here.
        localeFilters += listOf("en") + file("src/main/res").listFiles().orEmpty()
            .filter { it.name.startsWith("values-") && it.resolve("strings.xml").isFile }
            .map { it.name.removePrefix("values-") }
    }
    // Keep every language in the base APK Google Play installs. By default
    // Play installs only the phone's own languages, so choosing another one
    // in App languages would show English until Play fetched it. The app's
    // own text in the other 15 languages is about 0.2 MB.
    bundle {
        language {
            enableSplit = false
        }
    }
    // Translations come from Weblate, one text at a time, so a language is
    // often part done; Android shows English for the rest. Lint would fail
    // the build for every text a language doesn't have yet.
    lint {
        warning += "MissingTranslation"
    }
}

// APK files are named odetunes-<version>-<processor type>-<build type>.apk.
base {
    archivesName = "odetunes-${android.defaultConfig.versionName}"
}

// Every APK gets its own version code: versionCode × 10, plus 0 for the
// universal APK and 1, 2, 3… for each processor type in apkAbis. So 1.0's
// APKs are 10–14 and the next version's 20–24. Stores that serve one APK
// per phone (F-Droid) need the codes to differ, and someone who installed
// the universal APK can update with their phone's own, smaller one.
androidComponents {
    val versionCode = checkNotNull(android.defaultConfig.versionCode)
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters.find { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier
            val offset = abi?.let { apkAbis.indexOf(it) + 1 } ?: 0
            output.versionCode.set(versionCode * 10 + offset)
        }
    }
}

dependencies {
    // FFmpeg's decoders for the formats Android can't play (ALAC, AC-3, E-AC-3, DTS), built from source.
    implementation(project(":decoder-ffmpeg"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    // ListenableFuture <-> coroutines: future {} for session callbacks, await() for Media3 futures.
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.coil.compose)
    // Google's Material colour code (Kotlin port): a colour scheme from a cover's colour.
    implementation(libs.material.color.utilities)
    // Android's standard unlock prompt (fingerprint, face or the phone's PIN), for the hiding lock.
    implementation(libs.androidx.biometric.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.androidx.media3.inspector)
    // Writes a saved part of a song to a new file (Sections > Save as file).
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.androidx.window.core)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.reorderable)
    // Blur of the page behind the mini player (Android 12+; a solid colour before).
    implementation(libs.haze)
    implementation(libs.haze.blur)
    // Home-screen widget, written in Compose style (Glance turns it into RemoteViews).
    implementation(libs.androidx.glance.appwidget)
    // The widget in the app's own colours where Android has none of its own (before 12).
    implementation(libs.androidx.glance.material3)
    // Background jobs that survive the app closing (the widget preview's retry).
    implementation(libs.androidx.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Android code in JVM tests (Robolectric): the database, the playback service, screens.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.media3.test.utils)
    testImplementation(libs.androidx.media3.test.utils.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}