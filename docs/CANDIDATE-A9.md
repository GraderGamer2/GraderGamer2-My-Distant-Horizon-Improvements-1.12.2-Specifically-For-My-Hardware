# A9 — upstream scheduling parity, optimized components

## Evidence and reason
The owner's same-seed cold-world A/B test reported slower visible LOD loading in A8. The original logged six matching cascading-generation warning events 3–19 seconds earlier than the fork (median 19 seconds); the world sessions were approximately 96 and 102 seconds. These warnings are incidental events, not completed-chunk counts; no measured chunks/sec or frame-time data was available. This is evidence warranting a rollback, not proof of the scheduler as the sole cause. Earlier microbenchmarks measured isolated queue operations on Intel/Java 21 and cannot establish whole-game performance on the target Ryzen/Java 25 system.

## Restored upstream sources
- `api/internal/chunkUpdating/ChunkPosQueue.java`
- `api/internal/chunkUpdating/ChunkUpdateQueueManager.java`
- `util/threading/PriorityTaskPicker.java`
- `generation/queues/WorldGenerationQueue.java`
- `render/QuadTree/LodQuadTree.java`
- `render/RenderThreadTaskHandler.java`
- `util/objects/RollingAverage.java`
- `util/threading/RateLimitedThreadPoolExecutor.java`

No copied versions of these classes remain in the patch overlay. The build uses the pinned upstream code directly. Restore original priorities, task queue synchronization, retry behavior, camera averaging, worker throttling and GPU upload scheduling. Chunk-position queue microbenchmark speedups are intentionally surrendered to recover end-to-end parity. ThreadPoolUtil and DhWorldGenerator were already upstream and are also protected.

## Retained
19 pinned Java overlays: coordinate arithmetic and hashing, packed-data serialization, vertical merge scratch, mesh sorting and compaction, lighting allocations, Zstd context/scratch reuse, primitive list compatibility fix, render data lookup, and updater disablement. These still require in-game validation. Retain A6 native compiler/linker profiles, Linux x86-64 and en_us only packaging, original filename, one public Zen 3 release. No forced config or JVM changes. Optional Java 25 flags remain opt-in, not a requirement. Native performance varied in prior Intel benchmarks; do not claim these flags guarantee better throughput. LZ4 remains unchanged.

## Gates
Clean reference fingerprints; 10 remaining targeted Java tests; 2 packaging tests; protected class bytecode equality against the clean JAR (all nested classes included); native ABI and cross-JAR Zstd/SQLite tests. Source overlay guard forbids restored classes; report included in release. Tests specific to removed implementations are removed rather than asserting behavior upstream never promised. CI success is not an in-game benchmark.

## A/B acceptance
Fresh worlds with identical seed, spawn, settings, JVM options and duration; enable generation progress including chunks/sec and DH F3 pool counters, keep player stationary and record at 30/60/120 seconds. Repeat runs, alternate order. Compare actual chunks/sec, LOD coverage, server tick delay and frame times; do not compare incidental warnings as throughput. Keep original JVM flags identical, do not add optional profile for one side only. If still slower, isolate remaining patches and native optimization before adding further changes.

## Updater cleanup follow-up
Replaced SelfUpdater, ModrinthGetter and GitlabGetter with offline compatibility facades (no private download/update implementation, remote metadata/changelog calls or file deletion). Hide updater category and entries via ONLY_IN_API, default checks off. Old TOML keys may remain as inert legacy settings. Keep common GUI classes for linkage compatibility, WebDownloader and unrelated networking intact. Added a regression test checking update return values, empty offline metadata and preservation of a temporary JAR. 22 overlays now, including three additional cleanup-only classes, 11 Java tests. No performance claim for removing dormant code.

## Owner gameplay validation — December 9, 2026

A9 passed CI and the owner reported visibly faster initial fresh-world chunk/LOD generation than A8. See [known-good gameplay checkpoint](A9-GAMEPLAY-CHECKPOINT.md) for build identity, observations, limitations and future comparison policy. A9 is the rollback reference; superiority to official DH remains unverified.
