#!/usr/bin/env bash
#
# Builds FFmpeg's audio decoders as static libraries for each Android ABI,
# from the FFmpeg source in ./ffmpeg (a git submodule). Gradle runs this
# (the buildFfmpeg task); it can also be run by hand:
#
#   build-ffmpeg.sh <NDK dir> <min SDK> <output dir> <jobs> <decoder>...
#
# Each ABI ends up in <output dir>/<ABI>/lib (libavcodec.a, libavutil.a,
# libswresample.a) and <output dir>/<ABI>/include. The configure options are
# Media3's own (libraries/decoder_ffmpeg/src/main/jni/build_ffmpeg.sh); the
# build runs outside the source tree, so the submodule stays clean.
set -euo pipefail

ndk="$1"
min_sdk="$2"
output="$3"
jobs="$4"
shift 4
decoders=("$@")

source_dir="$(cd "$(dirname "$0")/ffmpeg" && pwd)"
if [[ ! -x "$source_dir/configure" ]]; then
    echo "FFmpeg source is missing: run 'git submodule update --init'" >&2
    exit 1
fi

case "$(uname -s)" in
    Darwin) host=darwin-x86_64 ;;
    Linux) host=linux-x86_64 ;;
    *) echo "Unsupported build machine: $(uname -s)" >&2; exit 1 ;;
esac
toolchain="$ndk/toolchains/llvm/prebuilt/$host/bin"
if [[ ! -d "$toolchain" ]]; then
    echo "No NDK toolchain at $toolchain" >&2
    exit 1
fi

common=(
    --target-os=android
    --enable-static
    --disable-shared
    --disable-doc
    --disable-programs
    --disable-everything
    --disable-avdevice
    --disable-avformat
    --disable-swscale
    --disable-postproc
    --disable-avfilter
    --disable-symver
    --enable-swresample
    --extra-ldexeflags=-pie
    --disable-v4l2-m2m
    --disable-vulkan
    --nm="$toolchain/llvm-nm"
    --ar="$toolchain/llvm-ar"
    --ranlib="$toolchain/llvm-ranlib"
    --strip="$toolchain/llvm-strip"
)
for decoder in "${decoders[@]}"; do
    common+=("--enable-decoder=$decoder")
done

# build <ABI> <compiler prefix> <configure options for the ABI>...
build() {
    local abi="$1" prefix="$2"
    shift 2
    local work="$output/work/$abi"
    rm -rf "$work" "${output:?}/$abi"
    mkdir -p "$work"
    (
        cd "$work"
        "$source_dir/configure" \
            --prefix="$output/$abi" \
            --cross-prefix="$toolchain/$prefix$min_sdk-" \
            "${common[@]}" "$@"
        make -j"$jobs"
        make install-libs install-headers
    )
    rm -rf "$work"
}

build armeabi-v7a armv7a-linux-androideabi --arch=arm --cpu=armv7-a \
    --extra-cflags="-march=armv7-a -mfloat-abi=softfp" --extra-ldflags="-Wl,--fix-cortex-a8"
build arm64-v8a aarch64-linux-android --arch=aarch64 --cpu=armv8-a
build x86 i686-linux-android --arch=x86 --cpu=i686 --disable-asm
build x86_64 x86_64-linux-android --arch=x86_64 --cpu=x86-64 --disable-asm
rmdir "$output/work"
