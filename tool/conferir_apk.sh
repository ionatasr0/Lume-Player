#!/usr/bin/env bash
# O APK tem o motor Lume e nenhum outro player?
set -euo pipefail
apk=$1
grep -q 'lib/arm64-v8a/libondalume.so' <(unzip -l "$apk") || { echo "::error::faltou libondalume.so no APK"; exit 1; }
if unzip -l "$apk" | grep "lib/" | grep -qv arm64-v8a; then echo "::error::o APK tem bibliotecas de outros processadores"; exit 1; fi
pasta=$(mktemp -d)
trap 'rm -r "$pasta"' EXIT
unzip -q "$apk" 'classes*.dex' -d "$pasta"
for nome in 'androidx/media3' 'com/google/android/exoplayer' 'com/ryanheise' 'Landroid/media/MediaCodec;'; do
  if grep -aq "$nome" "$pasta"/classes*.dex; then echo "::error::$nome apareceu no APK"; exit 1; fi
done
grep -aq 'com/interbus/ondaplayer/engine/LumeNative' "$pasta"/classes*.dex || { echo "::error::a ponte do motor sumiu do APK"; exit 1; }
grep -aq 'com/interbus/ondaplayer/engine/AAudioNative' "$pasta"/classes*.dex || { echo "::error::a saída AAudio sumiu do APK"; exit 1; }
unzip -q "$apk" lib/arm64-v8a/libondalume.so -d "$pasta"
grep -aq 'libaaudio.so' "$pasta"/lib/arm64-v8a/libondalume.so || { echo "::error::o motor não está ligado ao AAudio"; exit 1; }
echo "APK só com o motor Lume."
