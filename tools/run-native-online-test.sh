#!/usr/bin/env bash
set -uo pipefail
result=0
./gradlew --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.interbus.ondaplayer.online.NativeOnlinePlaybackTest || result=$?
summary=0
python3 tools/summarize-native-online-test.py || summary=$?
if [ "$result" -ne 0 ]; then exit "$result"; fi
exit "$summary"
