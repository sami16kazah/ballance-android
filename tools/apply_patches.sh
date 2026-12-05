#!/usr/bin/env bash
# Applies patches/<name>.patch to the engine sub-repository listed in patches/series (idempotent).
set -euo pipefail
cd "$(dirname "$0")/.."
while read -r name dir; do
    case "$name" in ''|'#'*) continue ;; esac
    p="$PWD/patches/$name.patch"
    [ -s "$p" ] || continue
    if git -C "engine/$dir" apply --reverse --check "$p" 2>/dev/null; then
        continue  # already applied
    fi
    git -C "engine/$dir" apply --whitespace=nowarn "$p" || { echo "patch $name does not apply to engine/$dir" >&2; exit 1; }
    echo "applied $name -> engine/$dir"
done < patches/series
