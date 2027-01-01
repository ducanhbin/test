#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
root="$PWD"
compiler="$root/tools/mingw/usr/bin/x86_64-w64-mingw32-g++-posix"
export PATH="$root/tools/mingw/usr/bin:$PATH"
export LIBRARY_PATH="$root/tools/mingw/usr/lib/gcc/x86_64-w64-mingw32/12-posix:$root/tools/mingw/usr/x86_64-w64-mingw32/lib"
"$compiler" -std=c++20 -O2 -static -municode -mwindows -I overlay-dev/native overlay-dev/native/core.cpp overlay-dev/native/renderer3d.cpp overlay-dev/native/overlay.cpp -o overlay-dev/native/prebuilt/SVBK-Overlay-Windows-x64.exe -luser32 -lgdi32 -lshell32 -lwinmm
file overlay-dev/native/prebuilt/SVBK-Overlay-Windows-x64.exe
