# A12 — GCC upgrade and consolidated hot-path changes

A11 latest owner-reported positive checkpoint; A9 remains original fallback, A10/A11 remain downloadable. No change to 10 protected scheduler classes.

## Native compiler
Build exact GCC 16.2.0 stable C toolchain from official GNU source (SHA-512 pinned from https://gcc.gnu.org/pub/gcc/releases/gcc-16.2.0/sha512.sum), using Ubuntu 24.04 to preserve existing glibc baseline, no bootstrap/PGO, C only, shared cached compiler and artifact. Both Zstd and SQLite require exact 16.2.0 (no fallback); original 33 compiler and 3 linker flags unchanged. Existing probe, symbol, bytecode and JNI/SQLite gates remain. First cold toolchain build is heavier and may fail due to environment or changed flags; no publication on failure. LZ4/XXHash remain original binaries; new shaded factory diagnostics, cross-JAR raw LZ4 and XXHash smoke tests establish actual selected implementations before native relocation work. Native LZ4 rebuild deliberately deferred until actual linkage evidence.

## Java
- MergeScratch direct-mapped 64-entry air classification cache scoped to one parent update, original ID voting/tie/air behavior retained; assumes stable input palette during existing exclusive merge.
- Lighting: borrow only required scratch stacks, cache chunk origins for skylight initialization, clear stale stack indices when returning after a failed task. No light locking changes or bulk uniform writes.
- Packed light extraction reads adjacent nibbles once in serializer; byte layout unchanged.
- Zstd block source buffer pool (8 buffers, each at most 512 KiB; at most 4 MiB retained); each stream owns its own array until close, detaches after copying/compressing, repeated close idempotent for block mode. Larger arrays discarded. Other codecs retain existing behavior. No output alias or compression level change.
- Vertex loop hoists invariant quad byte size and list length. No change to vertex layout or GPU scheduling.

22 Java tests, 2 packaging tests, extra LZ4/XXHash smoke checks; cache initialization test alone is not a full equivalence proof. Existing packed terrain roundtrip covers serializer. No settings, visual quality, SQL schema, updater, language, platform or scheduling changes. Actual GCC16 output and gameplay performance unverified until CI and owner's tests. Prepared statement caches, direct modded wrapper bypass, bulk lighting mutation, native LZ4 rebuild and manual SIMD remain deferred pending evidence.

## A12 outcome

Run 48253565625: Java baseline and 22 regression tests passed; GCC installed only compiler/libgcc and failed the link probe (`cannot find -latomic_asneeded`). Native jobs and publication skipped. A12 was not released. A13 supersedes it with full bootstrap and enabled target-runtime installation. A11 remains the latest gameplay-tested release.
