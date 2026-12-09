#!/usr/bin/env bash
set -euo pipefail
version=16.2.0
prefix="$(realpath -m "${1:?compiler install prefix}")"
if [[ -x "$prefix/bin/gcc" ]] && [[ "$("$prefix/bin/gcc" -dumpfullversion)" == "$version" ]]; then
    echo "Using cached GCC $version"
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
    "../gcc-$version/configure" --prefix="$prefix" --enable-languages=c --disable-bootstrap --disable-multilib --disable-nls --disable-libsanitizer --disable-libquadmath --disable-libgomp --disable-libssp --disable-libvtv --with-system-zlib
    jobs="$(nproc)"; if (( jobs > 4 )); then jobs=4; fi
    make -j"$jobs" all-gcc all-target-libgcc
    make install-gcc install-target-libgcc
    mkdir -p "$prefix/share/gg2-provenance"
    cp "../gcc-$version"/COPYING* "$prefix/share/gg2-provenance/"
    printf '%s  %s\n' "$expected" "$archive" > "$prefix/share/gg2-provenance/gcc-source.sha512"
fi
test "$("$prefix/bin/gcc" -dumpfullversion)" = "$version"
"$prefix/bin/gcc" -v
probe="$(mktemp)"
printf 'int main(void){return 0;}\n' | "$prefix/bin/gcc" -O3 -march=znver3 -flto=auto -x c - -o "$probe"
rm -f "$probe"
