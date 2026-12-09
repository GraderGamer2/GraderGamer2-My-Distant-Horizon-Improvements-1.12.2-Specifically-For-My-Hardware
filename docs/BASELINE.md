# Initial intake — 3.4.1

The exact source was retrieved and archived in [the upstream snapshot](../../tree/upstream-3.4.1-b2dd05e). The A1 workflow rebuilt all 1,007 DH classes and the three recorded Linux native libraries byte for byte. The complete archive hash differed. See [the A2 notes](CANDIDATE-A2.md) for the rebuilt digest and [the current README](../README.md) for the build layout. The intake notes below record the findings available before that workflow finished.

## Owner JAR inspected directly

File: DistantHorizons-3.4.1-1.12.2-forge.jar. User reports downloaded from CurseForge; direct checksum verification against CurseForge not yet available. ZIP CRC passed, no conventional JAR signature entries. Size 47,846,633 bytes, SHA-256 330796ad5b2ca15338b0617cdf4e3b1de089892d795f16d35ce10d524673bc94. Manifest and mcmod.info specify 3.4.1 and Forge 1.12.2, with FML core plugin and JVM Downgrader 1.3.6. All 1,007 DH-owned class files use class major version 52 (Java 8). Total classes 12,525. Embedded build_info.json specifies b2dd05e830b13a09b6d3b1a601ef93fd4f15be9d, main, User.

SQLite JDBC 3.53.2.1 (engine 3.53.2), JOML 1.10.2, Zstd JNI 1.6.0-1 (native resource names), bundled LZ4/XXHash. 45 native files occupy 18,711,753 compressed bytes, including non-Linux and non-x86_64 variants. Preserve all files in baseline. Three Linux host binary hashes and grouped DH class fingerprints recorded under reference/.

Comparison against the owner's prior 3.4.0 JAR (not prior fork): 63 common DH-owned class files differ byte-for-byte; 3 additional classes, 0 removed. Changed files include ChunkUpdateQueueManager, LodQuadBuilder, DhLightingEngine, FullDataSourceProviderV2, LodQuadTree, LodRenderSection, PriorityTaskPicker nested classes and ForgeMain. Byte differences are not proof of functional changes; review exact source. Zstd native version changes from 1.5.7-12 to 1.6.0-1.

Preliminary printable-constant scan of all DH-owned class files finds external HTTP URL strings in GitlabGetter, ModrinthGetter, WebDownloader. WebDownloader has example.com and URLConnection references. SelfUpdater references URL and URLEncoder. No telemetry/analytics strings matched in this limited scan. Other URL references can be class/resource loading. Not an exhaustive dependency audit or evidence of runtime requests. Do not alter during baseline.

## Source retrieval and validation

Official repository: https://gitlab.com/distant-horizons-team/distant-horizons.git
Exact source commit: b2dd05e830b13a09b6d3b1a601ef93fd4f15be9d. Direct GitLab DNS failed in local sandbox and exact commit page was not accessible to the web tool. GitHub Actions will attempt exact commit fetch and recursive submodules, record actual core SHA and source properties, and archive source plus a readable snapshot branch. If fetch fails, request a recursive clone at this exact commit from owner; do not silently switch to a nearby release. Source acquisition, matching source review and build still pending. The older local 3.4.1-dev source ZIP lacks its core submodule and is not accepted as matching source.

The baseline workflow builds unmodified source using upstream build command for Minecraft 1.12.2 with Java 25 and Java 8 toolchain, preserving declared build metadata. Compare output class groups and Linux native hashes. A nonmatching source version or different bytecode is reported, not hidden; candidate remains a diagnostic artifact and is not a release. Gameplay parity must be demonstrated separately. No current optimizations applied.
