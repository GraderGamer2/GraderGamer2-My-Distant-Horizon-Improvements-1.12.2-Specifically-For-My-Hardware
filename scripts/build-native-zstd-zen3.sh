#!/usr/bin/env bash
set -euo pipefail
dest="$(realpath -m "${1:?output directory}")"
mkdir -p "$dest"
src="$(mktemp -d)"
trap 'rm -rf "$src"' EXIT
git -C "$src" init
git -C "$src" fetch --depth=1 https://github.com/luben/zstd-jni.git b753d79b75a3e4825dbce8e1636afdfc1508967f
git -C "$src" checkout --detach FETCH_HEAD
test "$(git -C "$src" rev-parse HEAD)" = b753d79b75a3e4825dbce8e1636afdfc1508967f
test "$(cat "$src/version")" = 1.6.0-1
cd "$src"
python3 - <<'PY'
from pathlib import Path
for p in [*Path("src/main/native").rglob("*"),Path("libzstd-jni.so.map")]:
    if p.is_file() and p.suffix in (".c",".h",".S",".map"):
        b=p.read_bytes()
        p.write_bytes(b.replace(b"com/github/luben",b"dhcomgithubluben").replace(b"com_github_luben",b"dhcomgithubluben"))
PY
mapfile -d '' sources < <(find src/main/native -type f \( -name '*.c' -o -name '*.S' \) -print0 | sort -z)
test "${#sources[@]}" -ge 30
gcc -O3 -march=znver3 -mtune=znver3 -flto=auto -fPIC -shared -std=c99 -DZSTD_MULTITHREAD=1 -pthread \
  -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -Isrc/main/native -Isrc/main/native/common \
  -Isrc/main/native/compress -Isrc/main/native/decompress -Isrc/main/native/dictBuilder \
  -static-libgcc -Wl,--version-script=libzstd-jni.so.map -Wl,-Bsymbolic -Wl,-z,relro,-z,now \
  "${sources[@]}" -o "$dest/libzstd-jni_dh-1.6.0-1.so"
nm -D --defined-only "$dest/libzstd-jni_dh-1.6.0-1.so" > "$dest/exported-symbols.txt"
grep -q 'Java_dhcomgithubluben_zstd_' "$dest/exported-symbols.txt"
{ git rev-parse HEAD; gcc --version; echo 'Flags: -O3 -march=znver3 -mtune=znver3 -flto=auto'; } > "$dest/provenance.txt"
(cd "$dest" && sha256sum *.so > SHA256SUMS)
