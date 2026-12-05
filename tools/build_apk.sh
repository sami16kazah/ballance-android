#!/usr/bin/env bash
# The Android APK: Ballanced (Player + NeMo2 engine, static modules) cross-compiled for arm64 as libmain.so,
# the import helper (libimport.so, libarchive) and the Java app (SDL3 activity, game-data import, touch
# controls). Needs podman (or docker). The APK contains no game data: the player imports their own copy.
#   tools/build_apk.sh            -> out/android/Ballance.apk (unstripped libraries: out/android/symbols)
#   tools/build_apk.sh native     -> only the native libraries
set -euo pipefail
cd "$(dirname "$0")/.."
ENGINE="$(command -v podman || command -v docker)"
tools/build_android_deps.sh > /dev/null
mkdir -p out/android/dotandroid out/android/gradle-home
BUILD_NAME="$(date -u +%Y%m%d-%H%M) $(git rev-parse --short HEAD 2>/dev/null || echo dev)$(git diff --quiet HEAD -- . 2>/dev/null || echo +)"
BUILD_CODE=$(( ($(date -u +%s) - $(date -u -d 2026-01-01 +%s)) / 60 ))
"$ENGINE" run --rm -v "$PWD":/w:z -v "$PWD/out/android/dotandroid":/root/.android:z \
    -v "$PWD/out/android/gradle-home":/root/.gradle:z -w /w -e STAGE="${1:-apk}" -e BUILD_NAME="$BUILD_NAME" \
    -e BUILD_CODE="$BUILD_CODE" ballance-android-build bash -c '
  set -e
  J=$(nproc); API=28
  TC=$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake
  P=/w/out/android/prefix
  A="-G Ninja -DCMAKE_TOOLCHAIN_FILE=$TC -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-$API -DANDROID_STL=c++_shared"
  echo "== Ballanced"
  cmake -S engine -B /w/out/android/engine $A -DCMAKE_BUILD_TYPE=RelWithDebInfo \
      -DBALLANCE_TARGET_ARCH=arm64 -DBALLANCE_BUILD_STATIC=ON -DBUILD_TESTING=OFF \
      -DCMAKE_PREFIX_PATH=$P -DCMAKE_FIND_ROOT_PATH=$P -DSDL3_DIR=$P/lib/cmake/SDL3 \
      > /w/out/android/engine-configure.log 2>&1 || { tail -40 /w/out/android/engine-configure.log; exit 1; }
  cmake --build /w/out/android/engine --target Player -j $J -- -k 0 > /w/out/android/engine-build.log 2>&1 \
      || { grep -nE "FAILED|error:|undefined (symbol|reference)" /w/out/android/engine-build.log | head -60; exit 1; }
  echo "== import helper"
  cmake -S android/jni -B /w/out/android/import $A -DCMAKE_BUILD_TYPE=Release -DCMAKE_FIND_ROOT_PATH=$P \
      > /w/out/android/import.log 2>&1 || { tail -30 /w/out/android/import.log; exit 1; }
  cmake --build /w/out/android/import -j $J >> /w/out/android/import.log 2>&1 || { tail -30 /w/out/android/import.log; exit 1; }
  [ "$STAGE" = native ] && exit 0
  # jniLibs: stripped copies; the unstripped ones are kept for crash symbols
  L=/w/out/android/jniLibs/arm64-v8a; S=/w/out/android/symbols; rm -rf $L; mkdir -p $L $S
  STRIP=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip
  MAIN=$(find /w/out/android/engine -name libmain.so | head -1)
  for lib in $P/lib/libSDL3.so $MAIN /w/out/android/import/libimport.so \
             $ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so; do
    cp "$lib" $S/; $STRIP --strip-unneeded -o $L/$(basename "$lib") "$lib"
  done
  ls -la $L
  # runtime files the engine expects next to the game (open-source fonts, render-engine settings)
  AS=/w/out/android/assets/runtime; rm -rf $AS; mkdir -p $AS/Bin
  cp -r /w/out/android/engine/_deps/vxmath-fonts $AS/Fonts
  cp engine/Source/NeMo2/Source/RenderEngine/src/CK2_3D.ini $AS/Bin/
  gradle -p /w/android assembleRelease --no-daemon -q -PbuildName="$BUILD_NAME" -PbuildCode="$BUILD_CODE" 2>&1 | grep -v "^$" | tail -20
  cp /w/android/app/build/outputs/apk/release/app-release.apk /w/out/android/Ballance.apk'
[ "${1:-}" = native ] && exit 0
ls -la out/android/Ballance.apk
