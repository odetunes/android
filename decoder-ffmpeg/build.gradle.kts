// FFmpeg's decoders for the audio formats Android can't decode itself, built
// from source: FFmpeg from the ./ffmpeg submodule (build-ffmpeg.sh), and
// Media3's FfmpegAudioRenderer and its JNI bridge, copied unchanged from
// Media3's libraries/decoder_ffmpeg. See README.md.
plugins {
    alias(libs.plugins.android.library)
}

// The formats FFmpeg decodes for the app: Apple Lossless, Dolby Digital
// (AC-3), Dolby Digital Plus (E-AC-3), DTS, Monkey's Audio (APE) and WavPack.
// Each name is an FFmpeg decoder.
val decoders = listOf("alac", "ac3", "eac3", "dca", "ape", "wavpack")
val ffmpegOutput = layout.buildDirectory.dir("ffmpeg")

android {
    namespace = "androidx.media3.decoder.ffmpeg"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
        externalNativeBuild {
            cmake {
                arguments("-DFFMPEG_OUTPUT=${ffmpegOutput.get().asFile}")
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Compiles FFmpeg for every ABI, once for all build variants. It runs again
// only when the FFmpeg source, the script, the decoders or the NDK change.
val buildFfmpeg = tasks.register<Exec>("buildFfmpeg") {
    description = "Builds FFmpeg's decoders for each Android ABI."
    // Local copies: the configuration cache can't keep references to this script.
    val script = file("build-ffmpeg.sh")
    val ndk = androidComponents.sdkComponents.ndkDirectory
    val minSdk = libs.versions.minSdk.get()
    val jobs = gradle.startParameter.maxWorkerCount
    val names = decoders
    val output = ffmpegOutput
    inputs.file(script).withPropertyName("script")
    inputs.dir("ffmpeg").withPropertyName("source")
    inputs.property("decoders", names)
    inputs.property("ndk", libs.versions.ndk.get())
    inputs.property("minSdk", minSdk)
    outputs.dir(output).withPropertyName("output")
    outputs.cacheIf { true }
    executable(script)
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(ndk.get().asFile.path, minSdk, output.get().asFile.path, jobs.toString()) + names
    })
}
tasks.named("preBuild") { dependsOn(buildFfmpeg) }

dependencies {
    api(libs.androidx.media3.decoder)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.annotation)
    // Annotations Media3's code is checked with; not needed at run time.
    compileOnly(libs.checker.qual)
}
