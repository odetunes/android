# decoder-ffmpeg

FFmpeg decoders for the audio formats Android can't decode itself:
Apple Lossless (ALAC), Dolby Digital (AC-3), Dolby Digital Plus (E-AC-3) and
DTS. Media3 plays a song with Android's own decoders when it can and hands it
to FFmpeg when it can't (`EXTENSION_RENDERER_MODE_ON` in `PlaybackService`).

Everything here is built from source, so F-Droid can build the app too:

| Part | Where | From |
|---|---|---|
| FFmpeg | `ffmpeg/` (git submodule, `release/6.0`) | https://github.com/FFmpeg/FFmpeg |
| `FfmpegAudioRenderer` and the other audio classes | `src/main/java` | Media3 1.11.1, `libraries/decoder_ffmpeg/src/main/java`, unchanged; `ExperimentalFfmpegVideoRenderer` left out (the app plays no video, and FFmpeg is built with audio decoders only) |
| JNI bridge (`ffmpeg_jni.cc`) | `src/main/cpp` | Media3 1.11.1, `libraries/decoder_ffmpeg/src/main/jni`, unchanged |
| `consumer-rules.pro` | here | Media3 1.11.1, `libraries/decoder_ffmpeg/proguard-rules.txt`, unchanged |
| `CMakeLists.txt`, `build-ffmpeg.sh` | here | adapted from Media3's files of the same names |

Media3 doesn't publish this module to Maven, which is why it lives here.

## Building

After cloning, fetch FFmpeg once:

```
git submodule update --init
```

Gradle does the rest. `buildFfmpeg` compiles FFmpeg for all four ABIs into
`build/ffmpeg` (a few minutes, once), and CMake links each ABI's
`libffmpegJNI.so`. The NDK version is `ndk` in `gradle/libs.versions.toml`.
Building needs macOS or Linux, with `make`.

To add a format, add its FFmpeg decoder name to `decoders` in
`build.gradle.kts` (see Media3's supported formats page:
https://developer.android.com/media/media3/exoplayer/supported-formats#ffmpeg-library).

## Updating Media3

When the app moves to a new Media3 version (`media3` in
`gradle/libs.versions.toml`), copy the same files again from that version's
tag of https://github.com/androidx/media, and check its
`libraries/decoder_ffmpeg/README.md` for a new recommended FFmpeg branch. To
move FFmpeg:

```
git -C decoder-ffmpeg/ffmpeg fetch --depth 1 origin <branch>
git -C decoder-ffmpeg/ffmpeg checkout FETCH_HEAD
```

and set `branch` in `.gitmodules` to match.

## Licence

FFmpeg is LGPL 2.1 or later as built here (no `--enable-gpl`); Media3's files
are Apache 2.0. Both allow use in this GPL 3.0 app.
