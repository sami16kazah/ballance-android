#!/usr/bin/env bash
# Applies patches/<name>.patch to the engine sub-repository listed in patches/series (idempotent).
# A sub-repository with local edits newer than its patch is left alone (tools/make_patches.sh exports them).
set -euo pipefail
cd "$(dirname "$0")/.."
while read -r name dir; do
    case "$name" in ''|'#'*) continue ;; esac
    p="$PWD/patches/$name.patch"
    [ -s "$p" ] || continue
    g="git -C engine/$dir"
    if $g apply --reverse --check "$p" 2>/dev/null; then
        continue  # already applied
    elif $g apply --check "$p" 2>/dev/null; then
        $g apply --whitespace=nowarn "$p"
        echo "applied $name -> engine/$dir"
    else
        echo "note: engine/$dir has local changes beyond patches/$name.patch (tools/make_patches.sh exports them)" >&2
    fi
done < patches/series
