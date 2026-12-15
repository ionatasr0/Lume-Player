#!/usr/bin/env bash
# Compila um FFmpeg mínimo (WMA, APE, MP3, AAC e Opus) e as pontes JNI do Onda para arm64.
# Uso: ANDROID_NDK_HOME=/caminho/do/ndk tools/build-ffmpeg-wma.sh
# As bibliotecas vão para app/src/main/jniLibs (fora do git). FFmpeg é LGPL 2.1+.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK_HOME:?defina ANDROID_NDK_HOME}"
tc="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
work="$root/.toolchain/ffmpeg"
src="$work/src"
out="$work/arm64"
jni="$root/app/src/main/jniLibs/arm64-v8a"

[ -d "$src" ] || git clone --depth 1 --branch n7.1.1 https://github.com/FFmpeg/FFmpeg "$src"

mkdir -p "$work/build"
cd "$work/build"
"$src/configure" \
  --prefix="$out" --target-os=android --arch=aarch64 --enable-cross-compile \
  --cc="$tc/aarch64-linux-android26-clang" \
  --nm="$tc/llvm-nm" --ar="$tc/llvm-ar" --ranlib="$tc/llvm-ranlib" --strip="$tc/llvm-strip" \
  --enable-shared --disable-static --enable-pic --enable-small \
  --disable-everything --disable-autodetect --disable-programs --disable-doc \
  --disable-avdevice --disable-avfilter --disable-swscale --disable-network \
  --enable-demuxer=asf,ape --enable-decoder=wmav1,wmav2,wmapro,wmalossless,ape,mp3float,aac,opus \
  --extra-ldflags="-Wl,-z,max-page-size=16384"
make -j"$(nproc)"
make install

mkdir -p "$jni"
cp "$out/lib/libavutil.so" "$out/lib/libavcodec.so" "$out/lib/libavformat.so" "$out/lib/libswresample.so" "$jni/"
"$tc/aarch64-linux-android26-clang" -shared -fPIC -O2 -Wall \
  -Wl,-z,max-page-size=16384 -Wl,-soname,libondawma.so \
  -I"$out/include" "$root/app/src/main/native/onda_wma.c" "$root/app/src/main/native/onda_wma_jni.c" \
  "$root/app/src/main/native/onda_dec.c" "$root/app/src/main/native/onda_dec_jni.c" \
  -L"$jni" -lavformat -lavcodec -lswresample -lavutil -o "$jni/libondawma.so"
"$tc/llvm-strip" --strip-unneeded "$jni"/*.so
ls -l "$jni"
