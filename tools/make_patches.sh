#!/usr/bin/env bash
# Regenerates patches/<name>.patch from the working trees of the engine sub-repositories in patches/series
# (new files included). Run after editing engine sources.
set -euo pipefail
cd "$(dirname "$0")/.."
while read -r name dir; do
    case "$name" in ''|'#'*) continue ;; esac
    g="git -C engine/$dir"
    $g ls-files --others --exclude-standard -z | xargs -0 -r $g add -N --
    $g diff --binary --ignore-submodules=all HEAD > "patches/$name.patch"
    [ -s "patches/$name.patch" ] || rm -f "patches/$name.patch"
    if [ -f "patches/$name.patch" ]; then
        echo "patches/$name.patch: $(grep -c '^diff --git' "patches/$name.patch") files"
    fi
done < patches/series
