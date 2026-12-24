#!/usr/bin/env bash
# Cria a pasta android/ do Flutter e coloca por cima o que é nosso (android_overlay/).
set -euo pipefail
cd "$(dirname "$0")/.."
rm -rf android
flutter create --platforms=android --org com.jonatas --project-name lume_mini . >/dev/null
main=android/app/src/main
rm -rf $main/kotlin
cp android_overlay/AndroidManifest.xml $main/AndroidManifest.xml
cp -r android_overlay/kotlin android_overlay/cpp android_overlay/assets $main/
cp -r android_overlay/res/. $main/res/
cp android_overlay/app/* android/app/
mkdir -p android/app/src/test
cp -r android_overlay/test/. android/app/src/test/
