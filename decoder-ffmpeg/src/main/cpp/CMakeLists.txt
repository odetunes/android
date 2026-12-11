# Builds libffmpegJNI.so, Media3's bridge between FfmpegAudioDecoder and
# FFmpeg, for one ABI. FFmpeg itself comes from build-ffmpeg.sh, whose output
# folder Gradle passes in as FFMPEG_OUTPUT. Adapted from Media3's
# libraries/decoder_ffmpeg/src/main/jni/CMakeLists.txt.
cmake_minimum_required(VERSION 3.22.1)

project(ffmpegJNI C CXX)
set(CMAKE_CXX_STANDARD 11)

set(ffmpeg "${FFMPEG_OUTPUT}/${ANDROID_ABI}")

foreach(name avutil swresample avcodec)
    add_library(${name} STATIC IMPORTED)
    set_target_properties(${name} PROPERTIES IMPORTED_LOCATION "${ffmpeg}/lib/lib${name}.a")
endforeach()

add_library(ffmpegJNI SHARED ffmpeg_jni.cc)
target_include_directories(ffmpegJNI PRIVATE "${ffmpeg}/include")
set_target_properties(ffmpegJNI PROPERTIES
                      CXX_VISIBILITY_PRESET hidden
                      VISIBILITY_INLINES_HIDDEN ON)
target_link_libraries(ffmpegJNI PRIVATE android swresample avcodec avutil log)

# Needed for arm64-v8a since NDK 23.1; see
# https://github.com/google/ExoPlayer/issues/9933#issuecomment-1029775358.
if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_link_options(ffmpegJNI PRIVATE "-Wl,-Bsymbolic")
endif()

# FFmpeg is built with its functions public, so linked as they are, every one
# would be exported from this library. Kept inside it (only the JNI functions
# are exported), the linker can also drop the parts nothing calls.
target_link_options(ffmpegJNI PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,--gc-sections")
