#!/bin/sh
set -eu
bin=$(mktemp)
trap 'rm -f "$bin"' EXIT
c++ -std=c++17 -Iapp/src/main/cpp tests/check.cpp -lEGL -lGLESv2 -o "$bin"
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 MESA_SHADER_CACHE_DIR=/tmp/ksw-mesa "$bin"
c++ -std=c++17 -Iapp/src/main/cpp tests/render.cpp -lEGL -lGLESv2 -o "$bin"
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 MESA_SHADER_CACHE_DIR=/tmp/ksw-mesa "$bin"
