#!/usr/bin/env bash
# PC test build: Ballanced for x86-64 Linux (static modules, like the Android build), in the
# tools/linux/Containerfile image. Output: out/linux/stage/Bin/Player (+ libSDL3.so next to it).
#   tools/build_linux.sh         -> build
#   tools/build_linux.sh clean   -> drop the engine build dir first
set -euo pipefail
cd "$(dirname "$0")/.."
ENGINE="$(command -v podman || command -v docker)"
tools/fetch_deps.sh
"$ENGINE" build -q -t ballance-linux-build -f tools/linux/Containerfile tools/linux > /dev/null
[ "${1:-}" = clean ] && rm -rf out/linux/engine
mkdir -p out/linux/src
[ -d out/linux/src/SDL3-3.4.20 ] || tar -xzf deps/SDL3-3.4.20.tar.gz -C out/linux/src
"$ENGINE" run --rm -v "$PWD":/w:z -w /w -e EXTRA_CXXFLAGS="${EXTRA_CXXFLAGS:-}" ballance-linux-build bash -c '
  set -e
  J=$(nproc); P=/w/out/linux/prefix; B=/w/out/linux
  if [ ! -f $P/lib/libSDL3.so ]; then echo "== SDL3"
    cmake -S $B/src/SDL3-3.4.20 -B $B/sdl3 -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX=$P \
      -DCMAKE_INSTALL_LIBDIR=lib -DSDL_SHARED=ON -DSDL_STATIC=OFF -DSDL_TEST_LIBRARY=OFF -DSDL_EXAMPLES=OFF > $B/sdl3.log
    cmake --build $B/sdl3 --target install -j $J >> $B/sdl3.log
  fi
  echo "== Ballanced"
  cmake -S engine -B $B/engine -G Ninja -DCMAKE_BUILD_TYPE=RelWithDebInfo -DBALLANCE_TARGET_ARCH=x64 \
      -DBALLANCE_BUILD_STATIC=ON -DBUILD_TESTING=OFF -DCMAKE_PREFIX_PATH=$P \
      -DCMAKE_BUILD_RPATH="\$ORIGIN" -DCMAKE_INSTALL_RPATH="\$ORIGIN" -DCMAKE_CXX_FLAGS="$EXTRA_CXXFLAGS" > $B/engine-configure.log 2>&1 \
      || { tail -40 $B/engine-configure.log; exit 1; }
  cmake --build $B/engine --target stage -j $J > $B/engine-build.log 2>&1 \
      || { grep -nE "FAILED|error:|undefined reference" $B/engine-build.log | head -60; exit 1; }
  cp -a $P/lib/libSDL3.so* $B/engine/stage/Bin/ 2>/dev/null || true; ls $B/engine/stage $B/engine/stage/Bin
'
