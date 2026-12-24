#!/usr/bin/env bash
# Testa a saída de áudio no host. Precisa só do cabeçalho AAudio.h do NDK (em ANDROID_HOME).
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
header=$(find "$ANDROID_HOME/ndk" -name AAudio.h | sort | tail -1)
mkdir "$tmp/aaudio"; cp "$header" "$tmp/aaudio/"
flags=(-std=c++17 -O1 -g -fsanitize=address,undefined -pthread -Itest/stubs -I"$tmp" -D_Nonnull= -D_Nullable= -D_Null_unspecified= '-D__INTRODUCED_IN(x)=')
g++ -std=c++17 -O2 -Wall -Wextra -pthread test/OutputTest.cpp -o "$tmp/core" & core=$!
g++ "${flags[@]}" -fPIC -shared test/FakeAAudio.cpp -o "$tmp/libaaudio.so" & fake=$!
wait $core; wait $fake
g++ "${flags[@]}" test/AAudioOutTest.cpp output/AAudioOut.cpp -o "$tmp/out" -L"$tmp" -laaudio -ldl
"$tmp/core"
LD_LIBRARY_PATH="$tmp" "$tmp/out"
