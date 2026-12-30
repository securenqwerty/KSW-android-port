#!/bin/bash
set -euo pipefail
: "${ANDROID_SERIAL:?Choose the test emulator}"
: "${RESULTS:?Set output directory}"
adb exec-out run-as dev.ksw tar cf - -C files/visual "$1" | tar xf - -C "$RESULTS"
