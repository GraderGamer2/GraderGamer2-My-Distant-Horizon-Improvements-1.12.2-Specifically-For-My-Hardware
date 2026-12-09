# A2 — mesh, lighting, serialization and compiler tuning

A1 run 48224633647 succeeded, including both JARs. The earlier first run failed at JAR discovery, not compilation; the intermediate run was cancelled by a newer commit. Clean SHA-256 fa50dcf08b61bfed145a18bcd77013ca7772c37fb6b8c331453675467cf30d65, original JAR archive hash differs, but all 1,007 DH class fingerprints and all three selected Linux native SHA-256s match. A1 changed only the core group. All three native binaries remain original.

A2 retains A1 plus:
- Lighting: push primitive absolute coordinates and write known local coordinates directly for initial skylight, avoiding per-block position allocation. No propagation, opacity or height rule change. Chunk origins are 16-aligned.
- Mesh: already-sorted fast path, stable insertion sort for at most 24 quads, original stable radix sort for larger unordered runs. In-place merge compaction rather than null marking plus removeIf. No changes to vertex format, culling or merge predicate.
- Storage: remove full-size ByteArrayOutputStream copy when serializing; Zstd uses the same level 3, explicit bounded destination, only copies actual compressed bytes into the pooled array. Other modes use raw backing buffer plus exact length. No schema or compression-level change.
- Render: calculate the existing half-frame GPU task budget at nanosecond precision; keep the same guard and upload backpressure.
- Chunk position: use bitmask for power-of-two chunk width, including negative coordinates.
- Scheduler: remove cancelled scheduled checks from timer queue.
- Disable SelfUpdater's public startup/update/shutdown entrypoints, keeping API signatures and config compatibility. No multiplayer networking changes. Installer helpers remain in source; not a complete removal or full network audit.
- Add targeted regression tests for priority, concurrent queue insertion/recenter, and serialization round trips; CI checks they actually run. Source hash guard, baseline fingerprint gate and candidate native/non-core compatibility gates remain.
- Optional aggressive HotSpot C2 profile in profiles/zen3-aggressive-jit.txt. CI validates startup on Temurin 25; custom runtime and actual game throughput must be tested separately. These JVM flags affect the whole game; do not add on top of duplicate/conflicting flags. Start with A2 without profile, then compare A2 with profile using identical worlds, configs and warmup. More inlining may increase compiler work and code cache pressure; do not use -Xcomp, disable tiered compilation, or force huge untested inlining. No fake javac -O3: Java bytecode is JIT-compiled at runtime and still targets Java 8.

Native compiler follow-up: exact native source and relocated JNI ABI must be confirmed before replacing binaries. The exact zstd-jni v1.6.0-1 tag lookup returned 404 in the connector, so no source substitution or native rebuilding was performed. Planned separately benchmarkable GCC flags for Ryzen 7735HS: -O3 -march=znver3 -mtune=znver3 -flto (both compile/link), test symbol relocation and JNI round trips, SQLite integrity and old DB compatibility. No -ffast-math, no unverified library versions, no changing compression levels. This is a plan, not a native optimization already applied. Native hashes remain mandatory for A2.

No in-game benchmark or custom-JRE smoke test yet. Reject A2 or the optional JIT profile if actual LOD fill or frame/tick time regresses. See PERFORMANCE.md for methodology. A2 is a test artifact, not a stable release.
