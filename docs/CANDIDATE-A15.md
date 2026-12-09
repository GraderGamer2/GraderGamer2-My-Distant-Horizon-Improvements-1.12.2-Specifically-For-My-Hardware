# A15 — consolidated DH hot-path optimization

A14 run 48314713822 succeeded across all six jobs. Retain its pinned validated self-hosted GCC stage 3 cache, exact native flags and unchanged upstream scheduling classes. One consolidated A15 commit/build.

- Chunk import: scoped 64-slot identity-only block/biome ID lookup, full original lookup for misses/collisions/nulls; cache begins empty for each append-only import. API overrides still run before resolving IDs. Reuse sampled chunk coordinates.
- Geometry: limit pooled link initialization to logical capacity; clear stale size counters on empty/invisible input; compare primitive backing arrays directly with unchanged fastutil quicksort and tie behavior.
- Lighting: hoist world coordinates and propagation upper bound; fix reset to reset the counts and return nonuniform arrays to the existing recycler under the existing ownership check. No bulk propagation or scheduler change.
- SQLite: pinned Xerial JDBC3ResultSet.getBinaryStream calls getBytes then wraps it. Copy materialized BLOB once into the owned DTO buffer; retain generic stream helper for decompression. Fixed position SELECT projections use ordinal reads. Cache the eight possible upsert SQL strings per repo with AtomicReferenceArray, never cache or share PreparedStatements or change SQL order/flags/schema.
- Zstd: share immutable empty buffer sentinel and discard oversized native compression contexts instead of retaining workspace indefinitely. No level or frame format changes.
- LZ4/XXHash: existing shaded JNI fails to initialize; add explicit native-factory diagnostic plus sliced XXHash64 and baseline/native interop tests. Do not activate broken native code, rename symbols blindly or bypass critical-array safety; original safe fallback unchanged. Native repair, manual SIMD and SQL statement pooling deferred until dedicated equivalence/lifetime evidence. No claimed gain from these deferred items.
- Four new Java tests (28 total minimum), expanded shaded JNI tests, preserve all existing gates and release filename. No PGO, compiler rebuild, graphics settings, protected scheduler or updater changes. Actual improvement and CI pending at commit time.
