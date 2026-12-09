# 3.4.1 performance investigation — initial source review

Date: 2026-12-09. No game-code changes. Source intake succeeded in [run 48222729751](../../actions/runs/48222729751); clean compilation was still in progress at review time.

- Upstream root: b2dd05e830b13a09b6d3b1a601ef93fd4f15be9d
- Pinned core: 5767db3484192d34fe9fb2424505d04ddc2b66ef
- Readable snapshot: 5d9bd2179e7051f7e8489060cc770c43227e0674 on upstream-3.4.1-b2dd05e (1915 Git tree entries including directories)
- Source artifact: exact-source-3.4.1, ID 16246382489.
- Source properties confirm 3.4.1, Java 8 target, Zstd 1.6.0-1, SQLite JDBC 3.53.2.1 and Gradle wrapper 9.6.1.

## First source findings (hypotheses, not measured bottlenecks)

Paths below are relative to coreSubProjects/core/src/main/java/com/seibel/distanthorizons/core/ in the immutable snapshot.

| Area | Actual code | Candidate and validation |
| --- | --- | --- |
| Chunk intake | api/internal/chunkUpdating/ChunkUpdateQueueManager.java:245–383 | Queue-empty check occurs outside notifier monitor, followed by unguarded wait. Producer notification can arrive between the check and wait. Also loops continuously while closest item is inside 250 ms neighbor debounce. Reproduce lost wakeup and quantify CPU spin; design predicate-based timed waits retaining debounce, interrupt handling and producer notifications. |
| Chunk priority queue | api/internal/chunkUpdating/ChunkPosQueue.java | Two PriorityBlockingQueues plus concurrent map; add, pop and rebuild are multi-step operations without shared exclusion. Arbitrary removal from opposite heap is linear; center changes rebuild both heaps. Stress test concurrent insert/pop/recenter; verify no stale/orphaned items and identical nearest/farthest semantics before considering indexed heaps or other data structure changes. |
| Shared worker scheduler | util/threading/PriorityTaskPicker.java:79–175, 332–365, 504–530 | Shared worker budget, tryLock scheduling, paused-pool retry after 1000 ms, task submission before occupied-count increment, linear ConcurrentLinkedQueue.size(). Investigate missed scheduling handoff, temporary negative counter, repeated queue scans and starvation. Reproduce with deterministic concurrent tasks, rejection, resize and shutdown tests. Do not indiscriminately raise worker cap. |
| World generation | generation/queues/WorldGenerationQueue.java:271–365 | Each next-task selection reduces over waiting map with per-entry distance calculation and TaskDistancePair creation; parallel reduction threshold 1024 may use common pool. Profile at large radius; preserve distance/detail prioritization, deduplication and future completion. |
| Work throttling | util/threading/ThreadPoolUtil.java:107–260 | World generation and propagation are gated by movement, LOD builder backlog and (generation only) server health. Verify queue and movement state when terrain stops progressing. Do not remove protections without evidence. |
| Render upload | render/QuadTree/LodRenderSection.java:180–234 | Worker joins GPU upload future intentionally to bound staging memory. Measure upload wait versus build time and frame budget. Do not remove join without explicit bounded buffer ownership/backpressure and shutdown/error handling. |
| Storage and lighting | file/fullDatafile/V2/FullDataSourceProviderV2.java; generation/DhLightingEngine.java | Profile actual database I/O, decoding, allocation and lighting; keep official native libraries and storage format. |

## Reproducible comparison

Use separate copies of a disposable test world, not the survival save. For each repeat start from the same snapshot of Minecraft chunks and DH database. Test cold LOD data (identical initially empty DH caches), then warm LOD data (identical populated caches); do not confuse these scenarios. Keep the Java runtime, 8 GiB heap, JVM flags, Celeritas/mod set, config, render and LOD distances, resolution, FPS cap, world seed, coordinates, camera route, power profile and temperature conditions fixed. Record any unavoidable differences. Use the same stationary 120-second workload and a fixed movement route for both JARs, repeating each at least three times and alternating order. Separate cold/warm JVM conditions where applicable. Do not edit chunks, generate extra terrain between repetitions or use the live survival world.

Keep the original release JAR SHA-256 as the control. Install only one DH JAR per run. Record JAR SHA-256, config, logs, ordinary chunk progress, visible LOD fill at 30/60/120 seconds, time to a predefined coverage target, FPS/frame time (median/p95/p99 if a frame-time capture is available), tick time if available, CPU and temperature. If the coverage target is not reached, report incomplete rather than inventing a completion time.

The upstream F3Screen has existing thread-pool, render-thread tasks and queued chunk update diagnostics (showThreadPools, showRenderThreadTasks, showQueuedChunkUpdateCount). Use identical visibility settings and collect screenshots at the same intervals for World Gen/Import, Render Load, File Handler, Update Propagator and LOD Builder. Tasks completed are stage-specific counters, not equivalent to rendered chunks; do not treat them as coverage. Debug screens themselves can impose overhead. On Forge 1.12.2 verify availability before relying on these counters.

If the timing runs show a real bottleneck, perform a separate diagnostic run with Java Flight Recorder, if the custom JRE includes JFR, using a JVM argument such as -XX:StartFlightRecording=filename=dh-profile.jfr,settings=profile,dumponexit=true. Remove it from normal timing runs. Analyze CPU samples, lock/park time, allocation and GC pauses with a compatible JDK/JMC. No runtime profiler is bundled and no permanent logging added.

## Acceptance gate

1. Clean build must finish and produce the expected Forge JAR and comparison report. Review every reported mismatch (including version, class and native hashes); successful compilation alone is insufficient.
2. Original and rebuilt baseline must exhibit equivalent visible coverage and frame/tick performance within repeat variability. Verify no missing LODs, broken lighting, seams, database errors or crashes.
3. Remove unwanted updater behavior only after parity, preserving multiplayer networking and diagnostics. Recheck performance.
4. Prioritize the above queue and scheduling correctness candidates using recorded evidence; stage logically related changes into one test build, keep separate reviewable commits or patches and preserve upstream semantics. Reject regressions rather than accepting CPU reductions as speed improvements.
5. Do not reapply R1–R11 or modify native libraries, compression, JVM target, default quality, generation plan or cache format as a shortcut.

Actual hardware measurements, full source audit, clean JAR comparison and code fixes remain pending.
