#!/bin/sh
# Uses production Java/Kotlin bytecode, with the same pure JVM Media3 processor stubs as before.
# Requires the project's Android/JDK toolchain and ffmpeg. No custom Kotlin compiler bootstrap.
set -e
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
cd "$ROOT"
./gradlew --no-daemon :app:compileDebugJavaWithJavac
python3 tests/flac-native/run.py
