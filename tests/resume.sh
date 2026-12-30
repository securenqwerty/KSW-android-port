#!/bin/bash
# Build :app:assembleDebug and :app:assembleDebugAndroidTest first.
set -euo pipefail
case "${ANDROID_SERIAL:-}" in emulator-*) ;; *) echo 'Select a temporary emulator' >&2; exit 2 ;; esac
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e resume yes dev.ksw.test/dev.ksw.VisualRunner |
    tee /dev/stderr | grep -F 'Time, frame number, feedback and resize OK'
