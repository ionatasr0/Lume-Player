#!/bin/sh
# Operação FLAC nativo: compila o código do app que não depende do Android e roda as verificações
# com os arquivos reais de tests/fixtures/flac. Precisa de JDK 17+ e ffmpeg.
set -e
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
OUT=${TMPDIR:-/tmp}/onda-flac-native
rm -rf "$OUT" && mkdir -p "$OUT"
SRC=$ROOT/app/src/main/java/com/interbus/ondaplayer
javac -nowarn -d "$OUT" $(find "$ROOT/tests/flac-native/stubs" -name '*.java') \
  "$SRC/AudioFileProbe.java" "$SRC/OndaDspAudioProcessor.java" "$SRC/OndaLoudness.java" "$SRC/AudioLabBackend.java" \
  "$SRC/BiquadCascade.java" "$SRC/BiquadDesigner.java" "$SRC/DspConfig.java" "$SRC/RoomEffects.java" "$SRC/SamplePeakLimiter.java" \
  "$SRC/SpectrumTap.java" "$SRC/EqualizerCurve.java" "$SRC/HiResPolicy.java" "$ROOT/tests/flac-native/FlacNativeCheck.java"
cd "$ROOT" && java -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT" com.interbus.ondaplayer.FlacNativeCheck tests/fixtures/flac
