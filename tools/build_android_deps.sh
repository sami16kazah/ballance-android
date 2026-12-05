#!/usr/bin/env bash
# Android arm64 builds of the third-party libraries, in the tools/android/Containerfile image:
# SDL3 (shared, with its Java glue) and libarchive (static, RAR/ZIP readers for the game-data import).
# Output: out/android/prefix (headers, libraries, CMake packages).
set -euo pipefail
cd "$(dirname "$0")/.."
ENGINE="$(command -v podman || command -v docker)"
tools/fetch_deps.sh
"$ENGINE" build -q -t ballance-android-build -f tools/android/Containerfile tools/android > /dev/null
mkdir -p out/android/src
for a in SDL3-3.4.20.tar.gz libarchive-3.8.11.tar.gz; do
    d=out/android/src/${a%.tar.gz}
    [ -d "$d" ] || tar -xzf "deps/$a" -C out/android/src
done
"$ENGINE" run --rm -v "$PWD":/w:z -w /w ballance-android-build bash -c '
  set -e
  J=$(nproc); API=28
  TC=$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake
  A="-G Ninja -DCMAKE_TOOLCHAIN_FILE=$TC -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-$API -DCMAKE_BUILD_TYPE=Release"
  P=/w/out/android/prefix; B=/w/out/android/build; mkdir -p $P $B
  if [ ! -f $P/lib/libSDL3.so ]; then echo "== SDL3"
    cmake -S out/android/src/SDL3-3.4.20 -B $B/sdl3 $A -DCMAKE_INSTALL_PREFIX=$P \
      -DSDL_SHARED=ON -DSDL_STATIC=OFF -DSDL_TEST_LIBRARY=OFF -DSDL_EXAMPLES=OFF > $B/sdl3.log
    cmake --build $B/sdl3 --target install -j $J >> $B/sdl3.log
  fi
  if [ ! -f $P/lib/libarchive.a ]; then echo "== libarchive"
    cmake -S out/android/src/libarchive-3.8.11 -B $B/libarchive $A -DCMAKE_INSTALL_PREFIX=$P \
      -DBUILD_SHARED_LIBS=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DENABLE_TEST=OFF -DENABLE_TAR=OFF \
      -DENABLE_CPIO=OFF -DENABLE_CAT=OFF -DENABLE_UNZIP=OFF -DENABLE_OPENSSL=OFF -DENABLE_MBEDTLS=OFF \
      -DENABLE_NETTLE=OFF -DENABLE_LZMA=OFF -DENABLE_LZ4=OFF -DENABLE_ZSTD=OFF -DENABLE_BZip2=OFF \
      -DENABLE_LIBXML2=OFF -DENABLE_EXPAT=OFF -DENABLE_LIBB2=OFF -DENABLE_ICONV=OFF -DENABLE_ACL=OFF \
      -DENABLE_XATTR=OFF -DENABLE_CNG=OFF -DENABLE_PCREPOSIX=OFF -DENABLE_PCRE2POSIX=OFF -DENABLE_LIBGCC=OFF \
      -DENABLE_WIN32_XMLLITE=OFF -DENABLE_ZLIB=ON > $B/libarchive.log 2>&1 || { tail -30 $B/libarchive.log; exit 1; }
    cmake --build $B/libarchive --target install -j $J >> $B/libarchive.log 2>&1 || { tail -30 $B/libarchive.log; exit 1; }
  fi
  ls $P/lib'
