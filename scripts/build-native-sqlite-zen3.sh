#!/usr/bin/env bash
set -euo pipefail
dest="$(realpath -m "${1:?output directory}")"
mkdir -p "$dest"
src="$(mktemp -d)"
trap 'rm -rf "$src"' EXIT
git -C "$src" init
git -C "$src" fetch --depth=1 https://github.com/xerial/sqlite-jdbc.git 94c0ea142dccd729c9a56833704743d74602e58c
git -C "$src" checkout --detach FETCH_HEAD
test "$(git -C "$src" rev-parse HEAD)" = 94c0ea142dccd729c9a56833704743d74602e58c
cd "$src"
mkdir -p target/classpath
curl -fL --retry 4 -o target/classpath/slf4j-api.jar https://repo.maven.apache.org/maven2/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar
make jni-header OS_NAME=Linux OS_ARCH=x86_64
python3 - <<'PY'
from pathlib import Path
for p in [Path("src/main/java/org/sqlite/core/NativeDB.c"),Path("target/common-lib/NativeDB.h")]:
    b=p.read_bytes()
    p.write_bytes(b.replace(b"org/sqlite",b"dh_sqlite").replace(b"org_sqlite",b"dh_1sqlite"))
PY
cat > "$src/gcc-zen3" <<'SH'
#!/bin/sh
exec gcc "$@" -O3 -march=znver3 -mtune=znver3 -flto=auto
SH
chmod +x "$src/gcc-zen3"
make -j2 native OS_NAME=Linux OS_ARCH=x86_64 CC="$src/gcc-zen3"
cp src/main/resources/org/sqlite/native/Linux/x86_64/libsqlitejdbc.so "$dest/"
nm -D --defined-only "$dest/libsqlitejdbc.so" > "$dest/exported-symbols.txt"
grep -q 'Java_dh_1sqlite_core_NativeDB_' "$dest/exported-symbols.txt"
{ git rev-parse HEAD; gcc --version; cat VERSION; echo 'Flags: -O3 -march=znver3 -mtune=znver3 -flto=auto'; find target -name '*-src.zip' -exec sha256sum {} \;; } > "$dest/provenance.txt"
(cd "$dest" && sha256sum *.so > SHA256SUMS)
