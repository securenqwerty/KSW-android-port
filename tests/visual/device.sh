#!/bin/bash
set -euo pipefail
: "${ANDROID_SERIAL:?Choose a temporary x86_64 emulator}"
: "${RESULTS:?Set reference directory}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) exit 2 ;; esac
tag=${1:-mobile}
if [ "${INSTALL:-yes}" = yes ]; then
 adb install -r app/build/outputs/apk/debug/app-debug.apk
 adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
fi
adb shell run-as dev.ksw mkdir -p files/visual
(cd "$RESULTS"; shopt -s nullglob; tar cf - paths.json *.done *.audio) | adb exec-in run-as dev.ksw tar xf - -C files/visual
adb shell am instrument -w -e output "$tag" -e adapt "${ADAPT:-on}" -e ids "${IDS:-all}" dev.ksw.test/dev.ksw.VisualRunner
expected=$(find "$RESULTS" -maxdepth 1 -name '*.done' | wc -l)
if [ -n "${IDS:-}" ]; then
    expected=$(python -c 'import os,sys,pathlib; ids=set(map(int,sys.argv[1].split(","))); print(sum(int(p.name[:3]) in ids for p in pathlib.Path(os.environ["RESULTS"]).glob("*.done")))' "$IDS")
fi
actual=$(adb shell run-as dev.ksw ls "files/visual/$tag" | tr -d '\r' | grep -c '\.raw$')
test "$actual" -eq "$expected"
