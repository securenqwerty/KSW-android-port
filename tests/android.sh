#!/bin/sh
# Run against an explicitly selected Android emulator, e.g. emulator-5554.
set -eu
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to an emulator}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) exit 2 ;; esac
ndk="$ANDROID_HOME/ndk/27.0.12077973"
compiler="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android26-clang++"
out=$(mktemp -d)
for test in check render; do
  "$compiler" -std=c++17 -O1 -static-libstdc++ -Iapp/src/main/cpp "tests/$test.cpp" -lEGL -lGLESv3 -o "$out/$test"
done
dir=/data/local/tmp/ksw-tests-$$
adb shell mkdir -p "$dir"
adb push "$out/check" "$out/render" app/src/main/assets/Shaders "$dir/"
adb shell "$dir/render"
adb shell "$dir/check" "$dir/Shaders"
