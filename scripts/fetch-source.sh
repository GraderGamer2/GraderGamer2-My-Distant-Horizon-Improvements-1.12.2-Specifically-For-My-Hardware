#!/usr/bin/env bash
set -euo pipefail
src="${1:?source directory}"
report="${2:?report directory}"
commit="b2dd05e830b13a09b6d3b1a601ef93fd4f15be9d"
remote="https://gitlab.com/distant-horizons-team/distant-horizons.git"
mkdir -p "$report"
git init "$src"
git -C "$src" remote add origin "$remote"
git -C "$src" fetch --depth=1 origin "$commit"
git -C "$src" checkout --detach FETCH_HEAD
test "$(git -C "$src" rev-parse HEAD)" = "$commit"
git -C "$src" submodule update --init --recursive
core="$(git -C "$src" rev-parse HEAD:coreSubProjects)"
test "$(git -C "$src/coreSubProjects" rev-parse HEAD)" = "$core"
if git -C "$src" submodule status --recursive | grep -E '^[+-U]'; then
  echo "Unmatched submodule revision" >&2
  exit 1
fi
test -z "$(git -C "$src" status --porcelain --untracked-files=no)"
{
  printf 'Upstream: %s\nSource commit: %s\nCore commit: %s\n' "$remote" "$commit" "$core"
  git -C "$src" log -1 --format='Commit date: %cI%nSubject: %s'
  git -C "$src" submodule status --recursive
  cat "$src/gradle.properties"
  cat "$src/gradle/wrapper/gradle-wrapper.properties"
} | tee "$report/source-provenance.txt"
