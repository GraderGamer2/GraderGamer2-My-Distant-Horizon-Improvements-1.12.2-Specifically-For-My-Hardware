# Distant Horizons 3.4.1 — hardware-specific development

Fresh restart for Minecraft 1.12.2 Forge/Cleanroom on AMD Ryzen 7 7735HS (Zen 3+) and Radeon 680M. No previous 3.4.0 patches or native rebuilds are inherited.

## Downloads

**Release policy:** each successful workflow publishes exactly one installable JAR, the Linux x86-64 Zen 3 optimized, US-English-only build. Original-native and clean baseline builds are internal CI controls only, never separately published to GitHub Releases. If the native integration or tests fail, publish no release. Keep the official filename `DistantHorizons-3.4.1-1.12.2-forge.jar`. Existing historical releases are not deleted.

[Download from GitHub Releases](../../releases).

## Baseline first

The owner supplied the CurseForge JAR `DistantHorizons-3.4.1-1.12.2-forge.jar`. It declares source commit `b2dd05e830b13a09b6d3b1a601ef93fd4f15be9d` (main, User). SHA-256 and class/native fingerprints are recorded in [reference/owner-3.4.1.json](reference/owner-3.4.1.json).

Official [GitLab source](https://gitlab.com/distant-horizons-team/distant-horizons) is fetched by exact commit, including the original pinned core submodule. The workflow archives tracked source and mirrors it to `upstream-3.4.1-b2dd05e`; no current main or nearby tag is substituted. A second job compiles the unchanged source and compares the result with the reference JAR. Source acquisition and the readable source mirror succeeded; the clean baseline build was still running at the initial review. No optimized release is published.

See [source intake and binary findings](docs/BASELINE.md) and [development rules](AGENTS.md). Upstream license and notices will be included in the source snapshot. Do not use the previous fork as a source of truth.

See [initial performance investigation and reproducible test protocol](docs/PERFORMANCE.md). No runtime code has been changed.

## Consolidated candidate A1

See [candidate changes](docs/CANDIDATE-A1.md). The original source remains immutable. CI builds the control first and then the candidate. Neither is a validated performance release yet.

## Candidate A2

A1 compiled successfully and the clean control matches all 1,007 DH-owned classes and all three recorded Linux native hashes. [A2 changes and aggressive compiler profile](docs/CANDIDATE-A2.md). Candidate A2 is unvalidated in game.

## Candidate A3

A2 passed compile, targeted regressions and fingerprints. A3 batches downsampling, pooled Zstd encoding/decoding, varints and render hot paths. [A3 notes](docs/CANDIDATE-A3.md). A separate native experiment builds an unrelocated Zen 3 Zstd JNI library; the Minecraft JAR still uses official native binaries.

## A4 — Linux x86-64 releases

A3 passed all five regression tests and the raw Zstd JNI smoke test. A4 batches render-priority snapshots, terrain scratch reuse, small generation queue scans, scheduler ordering and rolling average corrections. [GitHub Releases](../../releases) will contain Linux x86-64-only prereleases when the packaging and JNI tests pass, with the official drop-in filename. The Zen3 native candidate is separate from the original-native fallback. [A4 notes](docs/CANDIDATE-A4.md).

## A5 — packaging fix and throughput

A4 Java compilation, seven tests and both relocated native builds passed; packaging failed because writing an original ZipInfo object mutates its header offset. A5 copies the metadata and adds a synthetic archive regression test. Adds bulk metadata serialization, primitive terrain DTO array loops, constant masks and bounded mesh sort scratch. [A5 notes](docs/CANDIDATE-A5.md). Release jobs are gated and still publish Linux-only candidates with the official filename.

## A6 — fastutil compatibility and expanded compiler tuning

A5 compiled but packedTerrainRoundTrip failed. A6 handles the fastutil 8.2.1 lazy default-empty backing array before size() in all four primitive ListUtil overloads and retains the original test. Both native libraries use shared expanded GCC profiles (33 compiler switches and 3 linker switches), with compiler probe, actual optimizer/target flag reports and ABI/runtime gates. Expanded optional Java 25 C2 profile is separately validated. [A6 notes](docs/CANDIDATE-A6.md).

## A7 — lean English-only Linux releases

Both installable Linux release variants retain only American English (`en_us.lang` and `en_us.json` if present), strip unsupported native platforms, remove inactive Blaze shader assets only when the Forge112 renderer stub is confirmed, remove SQL documentation (not SQL scripts), and remove directory entries emptied by stripping. All retained entries are byte-verified. License notices, GL shaders, textures, metadata, classes and database scripts remain. A6 compiler profiles and Java changes unchanged. [A7 notes](docs/CANDIDATE-A7.md).

## A8 — render lookups, compression scratch and scheduler overhead

Consolidated 27 pinned Java classes. Binary search for descending terrain columns replaces repeated linear top-block/side-light scans; bounded Zstd scratch is reused with each pooled context; mesh boundary checks use exact signed shifts; worker timing uses primitive thread-local storage. Snow cache published only after construction. Added three regression tests (13 Java total) and retained A7 English-only packaging and A6 compiler profiles. [A8 notes](docs/CANDIDATE-A8.md).

## A8 release workflow simplification

The A8 build passed all CI jobs. The separate original-native fallback publishing job has been removed at the owner's request; the native-optimized variant is now the sole public release. The baseline and candidate fingerprints, packaging regressions, native ABI checks and cross-JAR JNI/SQLite tests remain mandatory. The A8 optimization code and compiler profiles are unchanged.

## A9 — restore upstream scheduling and retain safe-path optimizations

A8's cold-world logs raised a potential generation regression despite queue microbenchmarks. A9 removes eight scheduling/timing overlays, protects ten upstream classes with source and compiled bytecode gates, retains 19 Java patches, the native Zen 3 profiles and the single English-only Linux release. [A9 regression response and A/B protocol](docs/CANDIDATE-A9.md). Initial in-game validation subsequently reported faster cold-world LOD loading than A8; superiority over official DH is not established.

A9 updater cleanup: removed executable self-update and release-fetch implementations, including GitLab constructor requests and Modrinth changelog fetching. Compatibility-only facades remain, updater settings are hidden and default off. Native, scheduler and packaging gates remain unchanged; 11 Java regression tests. Multiplayer and general-purpose networking are retained.

## Known-good checkpoint — A9

The owner reports visibly faster initial terrain/LOD generation than A8 on December 9, 2026. A9 passed all CI gates. Use [A9 as the rollback and comparison checkpoint](docs/A9-GAMEPLAY-CHECKPOINT.md); retain upstream scheduling behavior. The observation is qualitative, not a controlled proof of improved throughput over official 3.4.1.

## A10 — hot-path batch

Seven further core optimizations, 29 overlays total, with the A9 scheduler parity gate and rollback reference retained. [A10 changes, tests and deferred risks](docs/CANDIDATE-A10.md). Single Zen 3 US-English Linux release; actual gameplay improvement unverified.

## A11 — lighting scratch and terrain data hot paths

A10 passed CI and the owner reported faster initial LOD loading. A11 keeps A9/A10 releases and scheduler parity, and batches reduced lighting scratch preallocation, direct packed-column operations, fused light averaging, and mapping deserialization without changing the format. [A11 notes](docs/CANDIDATE-A11.md). Actual gameplay improvement remains unverified.

## A12 — GCC 16.2.0 and further hot-path work

Upgrade both rebuilt native libraries to checksum-pinned GCC 16.2.0, shared compiler cache/artifact, retain Zen 3 flags. Further optimize air classifications, lighting scratch use, packed lighting serialization, compression source buffers and mesh loop invariants. [A12 notes](docs/CANDIDATE-A12.md). A11 remains latest owner-confirmed checkpoint; A9/A10 retained.

## A13 — self-bootstrapped compiler and further refinements

A12 passed Java tests but its incomplete GCC runtime installation failed at link probe; A13 supersedes it. Three-stage GCC 16.2.0 bootstrap with LTO and aggressive portable host optimization, full target runtime installation, persistent profile-keyed cache, additional exact terrain/lighting/serialization optimizations. [A13 notes](docs/CANDIDATE-A13.md). A11 remains the latest gameplay checkpoint and A9 the designated fallback.

**A13 compiler recovery:** experimental GCC LTO self-bootstrap failed the mandatory stage comparison after nearly three hours. The release workflow now uses a checksum-pinned single-stage GCC 16.2.0 C build, complete libatomic runtime installation and immediate validated compiler caching. All A13 Java and Zen3 native-target optimizations remain. The self-bootstrap is not part of automatic releases until separately validated; see [A13 recovery notes](docs/CANDIDATE-A13.md#release-recovery-after-failed-bootstrap-2026-12-09).

## A14 — validated self-hosted GCC 16.2.0

Adopts the cached stage 3 compiler from successful run 48308323489; four targeted compiler object comparisons passed. No full canonical bootstrap claim. Retains all A13 Java and native target optimizations and compatibility gates; isolates compiler change for comparison. No automatic GCC rebuilding. [A14 notes](docs/CANDIDATE-A14.md).

## A15 — consolidated DH hot paths

Retains the exact validated stage 3 GCC cache. Batches terrain palette, primitive geometry, lighting reset, SQLite BLOB/query and bounded compression-memory changes. Native LZ4/XXHash linkage investigation remains gated; no unsafe activation. [A15 notes](docs/CANDIDATE-A15.md).
