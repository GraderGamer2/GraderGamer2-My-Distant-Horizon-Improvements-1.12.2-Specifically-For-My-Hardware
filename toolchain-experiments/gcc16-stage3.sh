#!/usr/bin/env bash
set -euo pipefail
version=16.2.0
mode="$1"
prefix="$(realpath -m "$2")"
repo="$(cd "$(dirname "$0")/.." && pwd)"
profile="$repo/profiles/gcc16-release-host-cflags.txt"
profile_hash="$(sha256sum "$profile" | cut -d' ' -f1)"
expected=c51c30ca7422d0cbecf504b2e0f33c3aca31e0f90a76b65217f465163fa6fa17b3f5de39e145c47e5bab90ac0ce7fff3b03c8d553ae36e01faaea5a50f8648d1
stage2="$HOME/gg2-gcc-16.2.0-self-stage2"
report="$repo/stage3-report"
mkdir -p "$report"
for flag in avx avx2 bmi1 bmi2 fma f16c movbe abm xsave; do
    grep -qw "$flag" /proc/cpuinfo || { echo "Runner lacks $flag" >&2; exit 1; }
done
probe() (
    set -euo pipefail
    local p="$1" d cc1plus atomic
    # Validate with this installation's own runtime, not the input compiler's.
    export LD_LIBRARY_PATH="$p/lib64:$p/lib"
    test "$("$p/bin/gcc" -dumpfullversion)" = "$version"
    test "$("$p/bin/g++" -dumpfullversion)" = "$version"
    cc1plus="$("$p/bin/g++" -print-prog-name=cc1plus)"
    test -x "$cc1plus"
    [[ "$(realpath "$cc1plus")" == "$p/"* ]]
    atomic="$("$p/bin/gcc" -print-file-name=libatomic_asneeded.so)"
    test "$atomic" != libatomic_asneeded.so && test -e "$atomic"
    d="$(mktemp -d)"
    trap 'rm -rf "$d"' EXIT
    printf 'int main(void){return 0;}\n' | "$p/bin/gcc" -O3 -march=znver3 -flto=auto -x c - -o "$d/c"
    "$d/c"
    printf '#include <vector>\n#include <numeric>\nint main(){std::vector<int> a{1,2,3};return std::accumulate(a.begin(),a.end(),0)!=6;}\n' | "$p/bin/g++" -std=c++20 -O2 -flto=auto -x c++ - -o "$d/cxx"
    "$d/cxx"
    printf 'int probe(int x){return x+1;}\n' | "$p/bin/gcc" -O3 -march=znver3 -flto=auto -fPIC -shared -x c - -o "$d/libprobe.so"
    if readelf -d "$d/libprobe.so" | grep -E 'NEEDED.*libatomic'; then
        echo "Unexpected libatomic dependency" >&2; exit 1
    fi
)
verify() {
    local p="$1" stage="$2"
    test "$(cat "$p/share/gg2-provenance/experimental-stage")" = "$stage"
    test "$(cat "$p/share/gg2-provenance/release-host-profile.sha256")" = "$profile_hash"
    probe "$p"
    echo "Verified $stage C/C++/LTO/native-link probes"
}
case "$mode" in
    verify-stage3)
        verify "$prefix" stage3
        test -f "$prefix/share/gg2-provenance/stage-comparison.tsv"
        test "$(grep -c $'\tMATCH$' "$prefix/share/gg2-provenance/stage-comparison.tsv")" = 4
        cp "$prefix/share/gg2-provenance/"{stage-comparison.tsv,installed-compiler-sha256.txt} "$report/"
        exit
        ;;
    stage3)
        test "$prefix" = "$HOME/gg2-gcc-16.2.0-self-stage3"
        bash "$repo/toolchain-experiments/gcc16-stage2.sh" verify-stage2 "$stage2"
        input_cc="$stage2/bin/gcc"
        input_cxx="$stage2/bin/g++"
        export LD_LIBRARY_PATH="$stage2/lib64:$stage2/lib"
        ;;
    *) echo "Unknown mode $mode" >&2; exit 2 ;;
esac
# Never modify the production prefix or silently use a different input compiler.
test ! -e "$prefix" || { echo "Refusing to overwrite $prefix" >&2; exit 1; }
"$input_cc" --version
"$input_cxx" --version
test "$("$input_cc" -dumpfullversion)" = "$("$input_cxx" -dumpfullversion)"
test "$("$input_cc" -dumpmachine)" = "$("$input_cxx" -dumpmachine)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cd "$work"
# Fail early on the exact class of mixed C/C++ archive link error from genhooks.
mapfile -t flags < "$profile"
printf '%s\n' 'static const char value[]="compiler"; const char *probe(void){return value;}' > link-probe.c
printf '%s\n' 'extern "C" const char *probe(void); int main(){return probe()[0]!=99;}' > link-probe.cc
"$input_cc" "${flags[@]}" -c link-probe.c -o link-probe.o
ar rcs liblink-probe.a link-probe.o
"$input_cxx" "${flags[@]}" -static-libstdc++ -static-libgcc link-probe.cc liblink-probe.a -o link-probe
./link-probe
echo "Matched C/C++ static archive link preflight passed"
archive="gcc-$version.tar.xz"
for base in https://gcc.gnu.org/pub/gcc/releases https://ftp.gnu.org/gnu/gcc; do
    if curl --fail --location --retry 3 --connect-timeout 20 --max-time 600 -o "$archive" "$base/gcc-$version/$archive" &&
       printf '%s  %s\n' "$expected" "$archive" | sha512sum --check; then break; fi
    rm -f "$archive"
done
printf '%s  %s\n' "$expected" "$archive" | sha512sum --check
tar -xJf "$archive"
mkdir build
cd build
mapfile -t flags < "$profile"
host_flags="${flags[*]}"
# Stage 3 matches stage 2: non-LTO compiler host, output LTO remains enabled.
# A single non-bootstrap build per stage allows an independent validated cache.
CC="$input_cc" CXX="$input_cxx" CFLAGS="$host_flags" CXXFLAGS="$host_flags" \
    "../gcc-$version/configure" --prefix="$prefix" --enable-languages=c,c++ \
    --disable-bootstrap --enable-libatomic --disable-multilib --disable-nls \
    --disable-libsanitizer --disable-libquadmath --disable-libgomp --disable-libssp \
    --disable-libvtv --with-system-zlib
jobs="$(nproc)"; if (( jobs > 4 )); then jobs=4; fi
make -j"$jobs" CFLAGS_FOR_TARGET="-O2 -g0" CXXFLAGS_FOR_TARGET="-O2 -g0"
make install CFLAGS_FOR_TARGET="-O2 -g0" CXXFLAGS_FOR_TARGET="-O2 -g0"
probe "$prefix"
# Stage 2 retained installed binaries, not its build objects. Replay the exact
# four historically mismatched translation units using BOTH installed compilers
# against this same generated-header tree and fixed random seeds.
# This is a targeted code-generation comparison, not GCC's full bootstrap cmp.
(
    cd gcc
    common=("${flags[@]}" -fno-PIE -DIN_GCC -fno-exceptions -fno-rtti
        -fasynchronous-unwind-tables -DHAVE_CONFIG_H -I.
        -I../../gcc-16.2.0/gcc -I../../gcc-16.2.0/include
        -I../../gcc-16.2.0/libcpp/include -I../../gcc-16.2.0/libcody
        -I../../gcc-16.2.0/libdecnumber -I../../gcc-16.2.0/libdecnumber/bid
        -I../libdecnumber -I../../gcc-16.2.0/libbacktrace)
    printf 'unit\tstage2_sha256\tstage3_sha256\tresult\n' > "$report/stage-comparison.tsv"
    mismatch=0
    for unit in parser insn-recog-1 insn-recog-9 i386-expand; do
        extra=()
        case "$unit" in
            parser) source=../../gcc-16.2.0/gcc/cp/parser.cc
                extra=(-DIN_GCC_FRONTEND -Icp -I../../gcc-16.2.0/gcc/cp) ;;
            i386-expand) source=../../gcc-16.2.0/gcc/config/i386/i386-expand.cc ;;
            *) source="$unit.cc" ;;
        esac
        echo "Comparing $unit with both self-hosted compilers"
        for compiler in "$stage2" "$prefix"; do
            LD_LIBRARY_PATH="$compiler/lib64:$compiler/lib" "$compiler/bin/g++" \
                "${common[@]}" "${extra[@]}" "-frandom-seed=$unit" \
                -c "$source" -o "$work/compare.o"
            if [[ "$compiler" == "$stage2" ]]; then
                mv "$work/compare.o" "$work/compare-stage2.o"
            fi
        done
        a="$(sha256sum "$work/compare-stage2.o" | cut -d' ' -f1)"
        b="$(sha256sum "$work/compare.o" | cut -d' ' -f1)"
        if cmp -s "$work/compare-stage2.o" "$work/compare.o"; then
            result=MATCH
        else
            result=MISMATCH
            mismatch=1
        fi
        printf '%s\t%s\t%s\t%s\n' "$unit" "$a" "$b" "$result" | tee -a "$report/stage-comparison.tsv"
    done
    test "$mismatch" = 0
)
mkdir -p "$prefix/share/gg2-provenance"
cp "$report/stage-comparison.tsv" "$prefix/share/gg2-provenance/"
# Installed binaries can differ because configure prefixes and build paths differ.
for compiler in "$stage2" "$prefix"; do
    for component in cc1 cc1plus lto1; do
        exe="$("$compiler/bin/gcc" -print-prog-name="$component")"
        test -f "$exe"
        sha256sum "$exe"
    done
done > "$report/installed-compiler-sha256.txt"
cp "$report/installed-compiler-sha256.txt" "$prefix/share/gg2-provenance/"
cp "$profile" "../gcc-$version"/COPYING* "$prefix/share/gg2-provenance/"
printf '%s  %s\n' "$expected" "$archive" > "$prefix/share/gg2-provenance/gcc-source.sha512"
printf '%s\n' "$profile_hash" > "$prefix/share/gg2-provenance/release-host-profile.sha256"
{ printf 'CC=%s\nCXX=%s\n' "$input_cc" "$input_cxx"; "$input_cc" --version; "$input_cxx" --version; } > "$prefix/share/gg2-provenance/input-compilers.txt"
printf '%s\n' "$mode" > "$prefix/share/gg2-provenance/experimental-stage"
verify "$prefix" "$mode"
