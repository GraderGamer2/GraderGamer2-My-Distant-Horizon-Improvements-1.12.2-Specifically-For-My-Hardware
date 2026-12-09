# A11 — incremental cold-generation and terrain data optimization

A10 owner-reported faster visual LOD loading; A9 remains designated fallback. A10's release SHA-256 is 17506c83862ca981eba12a52296a96aab660b07d7175b3df7c4f535169efedcd. Both release tags remain unchanged.

## Consolidated changes
- DhLightingEngine: reduce initial scratch capacity from 40,000 positions per light level to 2,048 per level, 8,192 for level 15. Initial int backing storage per fresh stack drops from 7,680,000 to 466,944 bytes (93.92% reduction), excluding object overhead; buffers still grow and retain high-water capacity. Allocate missing stack outside shared cache lock, use primitive array writes on reused slots, keep LIFO order and cache synchronization. Growth may cost extra on unusually large first tasks.
- FullDataSourceV2: primitive backing arrays for transition scanning, exact logical-size column comparison, and remapping. Fuse block and sky light average calculation into one traversal while preserving winning-ID matching and fallback rounding; keep upstream most-common-ID selection and all data update/validation semantics.
- FullDataPointIdMap: bulk read each mapping's unsigned bytes into a per-deserialization growable scratch buffer (max 65,535 bytes), widen to chars identically to upstream, use pooled substring ranges rather than two copied lists. Preserve upstream separator matching and malformed-partial behavior, interruption checks, API wrapper resolution, ID ordering, byte format and duplicate validation. This is not a change to UTF encoding semantics.

## Validation and constraints
29 existing pinned overlays, three refined; 19 Java tests plus packaging tests, protected upstream bytecode gate and native ABI/interoperability tests. New regression tests cover lighting stack growth/reuse and LIFO, fused averages vs prior implementation, logical-size column comparison and byte widening/substring semantics. No changes to world-generation priorities, render timing, lighting section concurrency, mods/API behavior, language/native stripping, compiler flags, updater removal, SQL durability, defaults, or the single-public-build workflow. Keep pinned SLF4J mirror/cache fixes.

Do not infer total memory or performance gains from the initial allocation calculation. A10's logs showed increased warning-associated generation activity and the owner saw faster visible terrain, not controlled throughput data. Test A11 against A10 and official 3.4.1 with equivalent seed/spawn, cache state, settings and JVM options. A9 and A10 releases are rollback references. Deferred: biome caching, modded getActualState fast paths, SQL statement caches, native LZ4/XXHash and additional flags pending correctness and profiling evidence.

## Gameplay follow-up

A11 CI run 48249429637 passed. Release `3.4.1-A11-zen3-c007b28` SHA-256 `d4dc2080b55a2422b1add6d1ba27e2c58ecc5c34f65704ef8b2919a141a75ea1`. Owner reported visibly faster terrain generation on December 9, 2026. Previous log review found no initial server overload warning in the approximately 474-second session; different worlds and incidental warnings are not a controlled performance measurement. A11 is latest qualitative checkpoint; A9 and A10 remain rollback releases.
