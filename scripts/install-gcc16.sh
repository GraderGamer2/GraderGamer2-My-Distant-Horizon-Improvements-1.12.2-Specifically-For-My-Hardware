#!/usr/bin/env bash
set -euo pipefail
version=16.2.0
prefix="$(realpath -m "${1:?compiler install prefix}")"
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
profile="$script_dir/../profiles/gcc16-release-host-cflags.txt"
mapfile -t host_flags < "$profile"
host_cflags="${host_flags[*]}"
profile_hash="$(sha256sum "$profile" | cut -d' ' -f1)"
stamp="$prefix/share/gg2-provenance/release-host-profile.sha256"
for flag in avx avx2 bmi1 bmi2 fma f16c movbe abm xsave; do
    grep -qw "$flag" /proc/cpuinfo || { echo "Runner lacks $flag for compiler host profile" >&2; exit 1; }
done
if [[ -x "$prefix/bin/gcc" && -f "$stamp" ]] &&
   [[ "$(cat "$stamp")" == "$profile_hash" ]] &&
   [[ "$("$prefix/bin/gcc" -dumpfullversion)" == "$version" ]]; then
    echo "Using cached validated GCC $version"
else
    work="$(mktemp -d)"
    trap 'rm -rf "$work"' EXIT
    cd "$work"
    archive="gcc-$version.tar.xz"
    expected="c51c30ca7422d0cbecf504b2e0f33c3aca31e0f90a76b65217f465163fa6fa17b3f5de39e145c47e5bab90ac0ce7fff3b03c8d553ae36e01faaea5a50f8648d1"
    for base in https://gcc.gnu.org/pub/gcc/releases https://ftp.gnu.org/gnu/gcc; do
        if curl --fail --location --retry 3 --connect-timeout 20 --max-time 600 -o "$archive" "$base/gcc-$version/$archive" &&
           printf '%s  %s\n' "$expected" "$archive" | sha512sum --check; then break; fi
        rm -f "$archive"
    done
    test -f "$archive"
    printf '%s  %s\n' "$expected" "$archive" | sha512sum --check
    tar -xJf "$archive"
    mkdir build
    cd build
    # GCC 16 has reported LTO bootstrap comparison regressions. Build the
    # pinned C compiler once using the runner's established system compiler.
    # Host optimization is independent of the shipped native target profile.
    CFLAGS="$host_cflags" CXXFLAGS="$host_cflags" "../gcc-$version/configure" --prefix="$prefix" --enable-languages=c --disable-bootstrap --enable-libatomic --disable-multilib --disable-nls --disable-libsanitizer --disable-libquadmath --disable-libgomp --disable-libssp --disable-libvtv --with-system-zlib
    jobs="$(nproc)"; if (( jobs > 4 )); then jobs=4; fi
    # Complete enabled build/install, including libatomic and its linker scripts.
    # The previous partial all-gcc/all-target-libgcc install was insufficient.
    make -j"$jobs" CFLAGS_FOR_TARGET="-O2 -g0"
    make install CFLAGS_FOR_TARGET="-O2 -g0"
    mkdir -p "$prefix/share/gg2-provenance"
    cp "$profile" "$prefix/share/gg2-provenance/"
    cp "../gcc-$version"/COPYING* "$prefix/share/gg2-provenance/"
    printf '%s  %s\n' "$expected" "$archive" > "$prefix/share/gg2-provenance/gcc-source.sha512"
fi
test "$("$prefix/bin/gcc" -dumpfullversion)" = "$version"
"$prefix/bin/gcc" -v
atomic="$("$prefix/bin/gcc" -print-file-name=libatomic_asneeded.so)"
test "$atomic" != libatomic_asneeded.so && test -e "$atomic"
probe_dir="$(mktemp -d)"
printf 'int main(void){return 0;}\n' | "$prefix/bin/gcc" -O3 -march=znver3 -flto=auto -x c - -o "$probe_dir/c-probe"
"$probe_dir/c-probe"
printf 'int probe(int x){return x+1;}\n' | "$prefix/bin/gcc" -O3 -march=znver3 -flto=auto -fPIC -shared -x c - -o "$probe_dir/libprobe.so"
if readelf -d "$probe_dir/libprobe.so" | grep -E 'NEEDED.*libatomic'; then
    echo "Unexpected GCC16 runtime dependency" >&2; exit 1
fi
rm -rf "$probe_dir"
# Stamp only after all mandatory link and execution checks succeed.
mkdir -p "$(dirname "$stamp")"
printf '%s\n' "$profile_hash" > "$stamp"
echo "GCC $version: C, LTO and shared-library probes passed; release toolchain ready"
