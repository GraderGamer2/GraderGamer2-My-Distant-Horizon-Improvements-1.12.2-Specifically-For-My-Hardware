# A10 — bounded hot-path optimization batch

Rollback: [A9 known-good gameplay checkpoint](A9-GAMEPLAY-CHECKPOINT.md), release 3.4.1-A9-zen3-b27c74a. Preserve the protected upstream scheduling bytecode and all A9 release gates. Seven additional core overlays (29 total); no changes to common Minecraft wrappers, native compilation flags, game defaults or scheduler.

- LodDataBuilder: move lighting reads into the existing segment-change branch, before API event callbacks, retaining previous light sampling positions and emitted packed data. Identity fast paths for equal block and biome wrappers; all distinct wrappers still use upstream equality.
- ChunkLightStorage: unchanged mixed-section writes avoid bit and counter updates; empty recycler allocates outside global lock. Existing per-section locks, bounds and uniform-section semantics retained.
- BlockBiomeWrapperPair: publish lazy hash and serial cache safely; same-wrapper equality bypasses redundant serial comparison.
- ColumnRenderView: direct strided array copy and zero padding instead of pooled temporary subviews; exceptional input follows original validation.
- StringPool: read validated primitive char array directly and validate optimistic read after child lookup; retain locking, canonicalization and clear behavior.
- FullDataSourceV2Repo: bulk BLOB/decoded-stream reads into reusable 8 KiB thread-local buffer, exact logical byte count, zero-read fallback, EOF handling preserved. Same SQL and durability settings.
- RenderDataPointReducingList: skip quicksort only for strictly ascending keys; ties and unsorted inputs use original quicksort and comparators.

Tests: 15 Java regression tests and 2 packaging tests. New cases cover bulk BLOB reading, light count invariants, concurrent canonical strings, strided copy. CI verifies A9 protected classes unchanged and runs native cross-JAR compatibility checks.

Deferred after inspection: 1.12.2 biome caching, direct block-state/heightmap paths (modded getActualState and biome overrides must be respected; common wrapper changes require separate equivalence evidence); bulk light snapshots and lock removal (ownership not proven); prepared-statement reuse (connection lifecycle/transaction semantics); further compression buffer changes (A9 bounded reuse already exists); LZ4/XXHash native relocation and AVX2/flag changes (native loading and target CPU throughput unverified). Do not claim speedups until owner tests against A9 and official. No forced graphics or config changes.

## CI dependency-transfer fix

Run 48243147680 compiled successfully, passed all 15 Java regression tests, protected scheduler parity, native builds and packaging, but the final JNI/SQLite test never started because Maven Central returned HTTP 429 on all five attempts to fetch SLF4J 1.7.36. The SQLite native job already fetched that exact dependency successfully. Forward that file and its SHA-256 checksum through the existing internal SQLite artifact; verify the checksum before the final smoke test, without a second Maven request. This is an integrity check of artifact transfer, not independent verification of the upstream Maven dependency. The dependency is not included in the public mod or release assets. Native interoperability testing remains mandatory. The initial SQLite build still requires its original dependency download. No Java or native optimization changes; A9 fallback retained.

## Second CI fix — pinned mirror fallback and cache

Run 48244525155 failed before SQLite compilation because the original dependency fetch also received HTTP 429. Use `scripts/fetch-slf4j.sh`: exact version 1.7.36, SHA-256 `d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0` (cross-checked against FreeBSD ports and published dependency-check reports), cached locally and across CI runs, Google Maven Central mirror / Forge Maven / repo1 / canonical Central fallback, bounded retries and timeouts, reject any mismatched bytes. Integration independently verifies the pinned digest as well as the artifact-transfer checksum. No release if all mirrors fail or tests fail. The mirrors are fallback endpoints; availability is not guaranteed. No runtime, compiler or packaging changes. A9 remains the fallback.

## Owner gameplay follow-up

A10 release `3.4.1-A10-zen3-2f4977b`, SHA-256 `17506c83862ca981eba12a52296a96aab660b07d7175b3df7c4f535169efedcd`, passed workflow 48245085364. Owner reported visibly faster LOD loading on December 9, 2026. Prior log analysis found first cascading generation warnings at 8s versus 11s A9 and 60s A8; farthest warning-associated chunk after 90s was 75 chunks versus 32 A9. These are incidental warnings, not throughput or completed LOD counts; different spawn and uncontrolled runs preclude quantified speedup. A10 is the next comparison reference; preserve A9 as original fallback and A10 as newer rollback.
