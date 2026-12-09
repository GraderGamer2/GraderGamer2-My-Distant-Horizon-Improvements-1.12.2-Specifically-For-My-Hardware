# A13 — self-bootstrapped GCC and further safe hot paths

A12 Java regression gate succeeded; native compilation was blocked by missing libatomic_asneeded in incomplete GCC install. A12 is unpublished. A13 supersedes it, retaining every A12 Java optimization, aggressive Zen3 target flags, and A9/A10/A11 release history.

## Compiler
GCC 16.2.0 official pinned source, standard three-stage bootstrap-lean, bootstrap-lto build configuration, stage2/3 optimized with profiles/gcc16-bootstrap-cflags.txt (O3, x86-64-v3 host, generic tuning, LTO, IPA and alignment). No PGO. Normal stage comparison remains mandatory. Configure C/C++ and libatomic, build/install all enabled target libraries; no partial libgcc-only install. Test libatomic_asneeded resolution, C and C++ executable probes and LTO shared-library probe. Reject unexpected libatomic dynamic dependency in shipped Zstd/SQLite. Cache key includes install script and host profile, not DH source; successful validated compiler reused on subsequent workflows. A separate artifact serves both native jobs. Cache eviction or profile/toolchain changes require recompilation. First full bootstrap may exceed runner resources or fail comparison; no publication on failure. Actual compile-time or game-speed benefit unmeasured.

## DH
- Lighting: replace per-light-task nine-coordinate HashSet with exact 9-bit membership; preserve class-sensitive position equality, wrapping integer arithmetic, duplicate suppression and original traversal order. Delay relative-coordinate conversion until an adjacent chunk exists.
- FullDataSourceV2: use logical transition and column backing arrays during exclusive merge, preserving slice order and all light and ID decisions.
- Zstd: avoid small throwaway buffer initialization on source-pool hits, keep exact ownership and output format.
- Legacy V1 serializer: direct logical backing-array reads, same encoded bytes.
- New tests exercise adjacency mask equivalence including overflow and duplicate positions, and air-cache hits/collisions. 24 Java tests + 2 packaging tests, unchanged scheduler bytecode gates and native compatibility checks.

## Deferred
Local test of the owner-provided official 3.4.1 JAR on Java21 with empty java.library.path showed nativeInstance fails both relocated LZ4JNI.init and XXHashJNI.init; fastestInstance selects JavaUnsafe. Rebuilding the unchanged binary cannot resolve that. Old JNI source also has local-reference and nested critical-array issues; do not activate it without repair and dedicated native tests. A12 adds factory diagnostics and interop tests, retained here. LZ4 is not the configured Zstd block compression path. SQL statement caching, modded biome/block bypass and bulk lighting mutation are also deferred until equivalence/lifecycle evidence. No changes to visual quality, SQL format, scheduler priorities, platform/language filtering or updater behavior. A11 is latest gameplay-tested comparison and A9 designated fallback.
