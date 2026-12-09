#!/usr/bin/env bash
set -euo pipefail
dest="$(realpath -m "${1:?output directory}")"
mkdir -p "$dest"
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
profile_dir="$(cd "$script_dir/../profiles" && pwd)"
mapfile -t native_cflags < "$profile_dir/zen3-native-cflags.txt"
mapfile -t native_ldflags < "$profile_dir/zen3-native-ldflags.txt"
cc="${CC:?Set CC to pinned GCC 16.2.0}"
test "$("$cc" -dumpfullversion)" = 16.2.0
"$cc" --version
printf 'int main(void) { return 0; }\n' | "$cc" "${native_cflags[@]}" "${native_ldflags[@]}" -x c - -o "$dest/compiler-probe"
rm "$dest/compiler-probe"
"$cc" "${native_cflags[@]}" -Q --help=optimizers > "$dest/effective-optimizers.txt"
"$cc" "${native_cflags[@]}" -Q --help=target > "$dest/effective-target.txt"
cp "$profile_dir"/zen3-native-{cflags,ldflags}.txt "$dest/"
src="$(mktemp -d)"
trap 'rm -rf "$src"' EXIT
git -C "$src" init
git -C "$src" fetch --depth=1 https://github.com/xerial/sqlite-jdbc.git 94c0ea142dccd729c9a56833704743d74602e58c
git -C "$src" checkout --detach FETCH_HEAD
test "$(git -C "$src" rev-parse HEAD)" = 94c0ea142dccd729c9a56833704743d74602e58c
cd "$src"
mkdir -p target/classpath
bash "$script_dir/fetch-slf4j.sh" target/classpath/slf4j-api.jar
make jni-header OS_NAME=Linux OS_ARCH=x86_64
python3 - <<'PY'
from pathlib import Path
# SQLite-JDBC injects this call before appending the function definition.
# GCC 14+ rejects implicit function declarations; retain the exact call
# and add the matching block-scope prototype (no diagnostic suppression).
makefile = Path("Makefile")
extension = Path("src/main/ext/extension-functions.c")
original = "if(!db->mallocFailed && rc==SQLITE_OK){ rc = RegisterExtensionFunctions(db); }"
corrected = "if(!db->mallocFailed && rc==SQLITE_OK){ extern int RegisterExtensionFunctions(sqlite3 *db); rc = RegisterExtensionFunctions(db); }"
recipe = makefile.read_text()
if recipe.count(original) != 1 or extension.read_text().count("int RegisterExtensionFunctions(sqlite3 *db){") != 1:
    raise SystemExit("Pinned SQLite-JDBC extension-registration recipe/signature changed")
makefile.write_text(recipe.replace(original, corrected, 1))
print("Applied GCC-compatible SQLite extension registration prototype")
for p in [Path("src/main/java/org/sqlite/core/NativeDB.c"),Path("target/common-lib/NativeDB.h")]:
    b=p.read_bytes()
    p.write_bytes(b.replace(b"org/sqlite",b"dh_sqlite").replace(b"org_sqlite",b"dh_1sqlite"))
PY
export GG2_REAL_CC="$cc" GG2_PROFILE_DIR="$profile_dir"
cat > "$src/gcc-zen3" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
mapfile -t cflags < "$GG2_PROFILE_DIR/zen3-native-cflags.txt"
mapfile -t ldflags < "$GG2_PROFILE_DIR/zen3-native-ldflags.txt"
for arg in "$@"; do
  if [[ "$arg" == -c ]]; then exec "$GG2_REAL_CC" "$@" "${cflags[@]}"; fi
done
exec "$GG2_REAL_CC" "$@" "${cflags[@]}" "${ldflags[@]}"
SH
chmod +x "$src/gcc-zen3"
make -j2 native OS_NAME=Linux OS_ARCH=x86_64 CC="$src/gcc-zen3"
cp src/main/resources/org/sqlite/native/Linux/x86_64/libsqlitejdbc.so "$dest/"
# Forward the same build dependency to the integration job, not the public mod.
cp target/classpath/slf4j-api.jar "$dest/slf4j-api.jar"
(cd "$dest" && sha256sum slf4j-api.jar > SLF4J-SHA256SUMS)
# Do not ship a library depending on a newer libatomic runtime.
if readelf -d "$dest/libsqlitejdbc.so" | grep -E 'NEEDED.*libatomic'; then
  echo "Unexpected libatomic runtime dependency" >&2; exit 1
fi
nm -D --defined-only "$dest/libsqlitejdbc.so" > "$dest/exported-symbols.txt"
grep -q 'Java_dh_1sqlite_core_NativeDB_' "$dest/exported-symbols.txt"
{ git rev-parse HEAD; "$cc" --version; cat VERSION; echo "SQLite extension registration: explicit matching forward declaration"; cat "$profile_dir"/zen3-native-{cflags,ldflags}.txt; find target -name '*-src.zip' -exec sha256sum {} \;; } > "$dest/provenance.txt"
(cd "$dest" && sha256sum *.so > SHA256SUMS)
