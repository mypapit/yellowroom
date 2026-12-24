#!/bin/bash
# shots.sh sheet cell cols go-commands... : photographs places in the running game
cd "$(dirname "$0")/.."; A="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"; export MSYS_NO_PATHCONV=1; o=$1; c=$2; k=$3; shift 3; n=()
for g in "$@"; do f="z_${g//[:.-]/_}"; "$A" -s emulator-5554 shell am start -n net.mypapit.yellowroom/.MainActivity --es go "$g" > /dev/null 2>&1; sleep ${W:-1.6}; "$A" -s emulator-5554 exec-out screencap -p > tools/out/$f.png; n+=($f); done
"$A" -s emulator-5554 logcat -d | grep -E 'AndroidRuntime|F DEBUG' | head -12
unset MSYS_NO_PATHCONV; bash tools/sheet.sh $o $c $k ${n[@]}
