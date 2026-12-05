#!/usr/bin/env bash
# Pinned third-party sources (release tarballs, checked by SHA-256), the Ballanced engine checkout with
# all nested submodules, and this port's patches on top of it (patches/*.patch, see patches/README.md).
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p deps
fetch() { # file url sha256
    if [ ! -f "deps/$1" ]; then
        curl -fsSL "$2" -o "deps/$1.part"
        mv "deps/$1.part" "deps/$1"
    fi
    echo "$3  deps/$1" | sha256sum -c --quiet - || { echo "checksum mismatch: deps/$1" >&2; exit 1; }
}
fetch SDL3-3.4.20.tar.gz https://github.com/libsdl-org/SDL/releases/download/release-3.4.20/SDL3-3.4.20.tar.gz \
      f3bb06f55bed9557227a700af2ea62e49497ebdf58037732a731a5fb3ef8581f
fetch libarchive-3.8.11.tar.gz https://github.com/libarchive/libarchive/releases/download/v3.8.11/libarchive-3.8.11.tar.gz \
      900fe9fc7237c2b04f090f3c3648de8fe597525771f5035016537ce2d667d12b

# engine/ is a submodule (doyaGu/Ballanced); its own submodules nest several levels deep.
if [ -d .git ] && [ ! -e engine/Source/Player/CMakeLists.txt ]; then
    git submodule update --init --recursive engine
fi
tools/apply_patches.sh
