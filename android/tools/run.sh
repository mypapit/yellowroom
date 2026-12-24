#!/bin/bash
# Builds, installs and starts the game on the test emulator, then takes screenshots.
# usage: run.sh <name> <wait seconds> [am start extras...]
cd "$(dirname "$0")/.."; export JAVA_HOME="C:/Program Files/Android/openjdk/jdk-21.0.8"; A="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"; export MSYS_NO_PATHCONV=1
n=$1; w=$2; shift 2
if [ -z "$NOBUILD" ]; then ./gradlew :app:assembleDebug --console=plain > tools/out/build.log 2>&1 || { grep -E '^e:|wrong|error' -A2 tools/out/build.log | head -30; exit 1; }; "$A" -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk 2>&1 | tail -1; fi
"$A" -s emulator-5554 logcat -c; "$A" -s emulator-5554 shell am force-stop net.mypapit.yellowroom; "$A" -s emulator-5554 shell am start -n net.mypapit.yellowroom/.MainActivity "$@" | tail -1
sleep "$w"; "$A" -s emulator-5554 exec-out screencap -p > "tools/out/$n.png"
"$A" -s emulator-5554 logcat -d | grep -E ' YR |YR  |E Filament|AndroidRuntime|F DEBUG|ANR in' | cut -c1-260 | tail -${LINES_MAX:-25}
