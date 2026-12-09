#!/usr/bin/env bash
set -euo pipefail
version=16.2.0
prefix="$(realpath -m "${1:?compiler install prefix}")"
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
profile="$script_dir/../profiles/gcc16-bootstrap-cflags.txt"
mapfile -t host_flags < "$profile"
boot_flags="${host_flags[*]}"
profile_hash="$(sha256sum "$profile" | cut -d' ' -f1)"
stamp="$prefix/share/gg2-provenance/bootstrap-profile.sha256"
for flag in avx avx2 bmi1 bmi2 fma f16c movbe abm xsave; do
    grep -qw "$flag" /proc/cpuinfo || { echo "Runner lacks $flag for compiler host profile" >&2; exit 1; }
done
if [[ -x "$prefix/bin/gcc" && -f "$stamp" ]] &&
   [[ "$(cat "$stamp")" == "$profile_hash" ]] &&
   [[ "$("$prefix/bin/gcc" -dumpfullversion)" == "$version" ]]; then
    echo "Using cached self-bootstrapped GCC $version"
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
    "../gcc-$version/configure" --prefix="$prefix" --enable-languages=c,c++ --enable-bootstrap --with-build-config=bootstrap-lto --enable-libatomic --disable-multilib --disable-nls --disable-libsanitizer --disable-libquadmath --disable-libgomp --disable-libssp --disable-libvtv --disable-libstdcxx-pch --with-system-zlib
    jobs="$(nproc)"; if (( jobs > 4 )); then jobs=4; fi
    mem_kib="$(awk '/MemTotal:/ {print $2}' /proc/meminfo)"
    if (( mem_kib < 12000000 && jobs > 2 )); then jobs=2; fi
    # Standard stage comparison and complete enabled target runtime installation.
    make -j"$jobs" bootstrap-lean BOOT_CFLAGS="$boot_flags" CFLAGS_FOR_TARGET="-O2 -g0" CXXFLAGS_FOR_TARGET="-O2 -g0"
    make install BOOT_CFLAGS="$boot_flags" CFLAGS_FOR_TARGET="-O2 -g0" CXXFLAGS_FOR_TARGET="-O2 -g0"
    mkdir -p "$prefix/share/gg2-provenance"
    cp "$profile" "$prefix/share/gg2-provenance/"
    printf '%s\n' "$profile_hash" > "$stamp"
    cp "../gcc-$version"/COPYING* "$prefix/share/gg2-provenance/"
    printf '%s  %s\n' "$expected" "$archive" > "$prefix/share/gg2-provenance/gcc-source.sha512"
fi
test "$("$prefix/bin/gcc" -dumpfullversion)" = "$version"
"$prefix/bin/gcc" -v
atomic="$("$prefix/bin/gcc" -print-file-name=libatomic_asneeded.so)"
test "$atomic" != libatomic_asneeded.so && test -e "$atomic"
test -x "$prefix/bin/g++"
probe_dir="$(mktemp -d)"
printf 'int main(void){return 0;}\n' | "$prefix/bin/gcc" -O3 -march=znver3 -flto=auto -x c - -o "$probe_dir/c-probe"
"$probe_dir/c-probe"
printf 'int main(){return 0;}\n' | "$prefix/bin/g++" -O3 -flto=auto -x c++ - -o "$probe_dir/cxx-probe"
"$probe_dir/cxx-probe"
printf 'int probe(int x){return x+1;}\n' | "$prefix/bin/gcc" -O3 -march=znver3 -flto=auto -fPIC -shared -x c - -o "$probe_dir/libprobe.so"
if readelf -d "$probe_dir/libprobe.so" | grep -E 'NEEDED.*libatomic'; then
    echo "Unexpected GCC16 runtime dependency" >&2; exit 1
fi
rm -rf "$probe_dir"
echo "Self-bootstrapped GCC $version: C, C++, LTO and shared-library probes passed"
