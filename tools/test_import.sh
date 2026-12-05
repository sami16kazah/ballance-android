#!/usr/bin/env bash
# PC test of the Android import helper: builds android/jni/ArchiveImport.c (without JNI) against the same
# pinned libarchive for x86-64 Linux and unpacks the given archive (read-only) into out/import-test.
#   tools/test_import.sh "<path to Setup.exe / .rar / .zip>"
set -euo pipefail
cd "$(dirname "$0")/.."
ARCHIVE="$(realpath "$1")"
ENGINE="$(command -v podman || command -v docker)"
tools/fetch_deps.sh > /dev/null
"$ENGINE" build -q -t ballance-linux-build -f tools/linux/Containerfile tools/linux > /dev/null
mkdir -p out/linux/src
[ -d out/linux/src/libarchive-3.8.11 ] || tar -xzf deps/libarchive-3.8.11.tar.gz -C out/linux/src
rm -rf out/import-test && mkdir -p out/import-test
"$ENGINE" run --rm -v "$PWD":/w:z -v "$ARCHIVE":/archive:ro,z -w /w ballance-linux-build bash -c '
  set -e
  P=/w/out/linux/prefix; B=/w/out/linux
  if [ ! -f $P/lib/libarchive.a ]; then
    cmake -S $B/src/libarchive-3.8.11 -B $B/libarchive -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX=$P \
      -DCMAKE_INSTALL_LIBDIR=lib -DBUILD_SHARED_LIBS=OFF -DENABLE_TEST=OFF -DENABLE_TAR=OFF -DENABLE_CPIO=OFF \
      -DENABLE_CAT=OFF -DENABLE_UNZIP=OFF -DENABLE_OPENSSL=OFF -DENABLE_LZMA=OFF -DENABLE_LZ4=OFF -DENABLE_ZSTD=OFF \
      -DENABLE_BZip2=OFF -DENABLE_LIBXML2=OFF -DENABLE_EXPAT=OFF -DENABLE_ICONV=OFF -DENABLE_ACL=OFF -DENABLE_XATTR=OFF \
      -DENABLE_LIBB2=OFF -DENABLE_PCREPOSIX=OFF -DENABLE_PCRE2POSIX=OFF -DENABLE_ZLIB=OFF > $B/libarchive.log 2>&1
    cmake --build $B/libarchive --target install >> $B/libarchive.log 2>&1
  fi
  cc -O2 -DBALLANCE_IMPORT_NO_JNI -I$P/include -o $B/test_import tools/linux/test_import.c android/jni/ArchiveImport.c $P/lib/libarchive.a
  $B/test_import /archive /w/out/import-test'
