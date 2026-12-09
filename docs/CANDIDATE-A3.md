# A3 — consolidated terrain and compression throughput

A2 run 48226643026 passed all build steps and targeted tests. A3 retains the eleven previous patched classes and adds six. No 3.4.0 changes inherited.

- FullDataSourceV2: replace repeated linear searches for unique vertical transition boundaries with BitSet collection and ascending iteration. Same sorted boundaries, sample positions, IDs, light and merge semantics. Packed bottom/height are unsigned.
- Pooled Zstd encoder: reusable native compression contexts with a bounded idle cache (16), level remains 3. Failed or surplus contexts are closed. No unbounded per-thread native state.
- Pooled Zstd decoder: bounded idle context cache; close failed/excess contexts; verify compressed frame length and decoded size before allocation; pass logical length to JNI.
- DhDataInputStream: avoid copying complete compressed input for synchronous Zstd block decompression, preserve independent ownership for streaming modes.
- Varints: short value fast path, retain multibyte encoding and malformed-length guard.
- Block position distance: replace pow(x,2) with multiply while preserving the original int subtraction and sqrt.
- Render column builder: reuse existing per-build debug flag instead of config lookup per datapoint (debug flag changes take effect at next build).
- Add exact sorted-boundary equivalence and pooled Zstd/varint roundtrip tests, including excess backing capacity. CI requires five tests.

Native compilation: verified upstream Zstd JNI tag v1.6.0-1 points to b753d79b75a3e4825dbce8e1636afdfc1508967f; SQLite JDBC 3.53.2.1 points to 94c0ea142dccd729c9a56833704743d74602e58c and LZ4 Java 1.8.0 to 78eae489e8163e4df56735a79dd8ef9c4f4ec056. A parallel experimental job compiles exact Zstd JNI C and ASM sources using GCC -O3 -march=znver3 -mtune=znver3 -flto=auto and upstream Linux symbol/link options; records exports, hash and provenance, smoke tests raw JNI if runner supports relevant ISA. This is deliberately NOT the relocated DH native and is NOT installed into the game artifact. Relocation ABI and runtime compatibility need additional verification; SQLite and LZ4 builds are not implemented. Existing optional aggressive C2 profile remains unchanged. No global JVM defaults forced.

A3 changes are untested until CI completes; hardware/game throughput remains unmeasured. Preserve original native binaries, quality, worker limits, schema, compression level and vanilla chunk processing. Reject regression based on actual visible LOD fill and frame/tick times, not synthetic throughput.
