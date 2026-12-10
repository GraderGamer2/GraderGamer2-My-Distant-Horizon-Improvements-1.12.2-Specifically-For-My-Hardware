# Development rules

Start with [README.md](README.md), [baseline provenance](docs/BASELINE.md), and the [owner JAR fingerprints](reference/owner-3.4.1.json). Use the exact upstream commit and recursive submodule revisions recorded there. This fork starts from 3.4.1 and does not inherit R1–R11 changes.

## Compatibility and release

- Target Minecraft 1.12.2 Forge/Cleanroom, Java 8 class files, Debian 13 Linux x86-64, Ryzen 7 7735HS, Radeon 680M and the owner's Java 25 runtime. Use the official filename `DistantHorizons-3.4.1-1.12.2-forge.jar`.
- Preserve the owner JAR and clean rebuild as controls. Gate the build on the recorded baseline fingerprints and the [protected generation and render scheduling classes](reference/upstream-scheduling-classes.json). Require reproducible same-seed in-game evidence before changing protected scheduling behavior.
- Keep all built-in update checks, downloads, replacement and remote changelog retrieval disabled. Preserve compatibility signatures, multiplayer networking, diagnostics, SQL schema migrations, and terrain updates.
- Preserve modded block state and biome overrides, lighting ownership, geometry tie order, storage formats and SQL connection ownership. Scope identity palette caches to exclusive, append-only imports. Keep such caches away from palette clears. Verify Java, frame, database, and API compatibility before changing behavior.
- Use the pinned [A14 GCC 16.2.0 stage 3](docs/CANDIDATE-A14.md) cache or its exact recovery artifact. Require the recorded four-object comparison and compiler probes. This is a targeted comparison. Retain the existing native target flags and mandatory ABI checks. Fail if the pinned toolchain is unavailable. Any change to native flags needs target-hardware evidence. Keep the shaded LZ4/XXHash fallback until native memory handling and parity have been audited.
- Use one consolidated CI workflow per candidate. Publish exactly one Linux x86-64 Zen 3, American English installable JAR after the gates pass. Keep original-native and baseline builds internal. Retain historical releases. Keep documentation-only edits outside release triggers.
- Keep source and licensing accessible. Document decisions alongside the changes. Avoid telemetry, permanent profiling, forced config, and unnecessary dependency changes.

## Performance evidence

Read the [A9 checkpoint](docs/A9-GAMEPLAY-CHECKPOINT.md) and [test protocol](docs/PERFORMANCE.md) before further tuning. A9 is the designated rollback. Preserve A10 and A11 as owner-observed comparisons and A14 as the compiler-only comparison.

Use separate copies of one world with the same seed, spawn, route, settings, JVM, warmup and LOD cache state. Compare with official 3.4.1 and the owner-observed checkpoints. Record ordinary chunk load, visible LOD completion, frame times, server ticks, CPU use and thermals. Use profiling to identify bottlenecks. Treat microbenchmarks and cascading-generation warnings as diagnostic evidence and base gameplay speed claims on measurements on the target hardware.

## A18 loading-latency exception

A18 retains all ten protected core scheduler fingerprints and original tick budget, generation order, and quality settings. Only the two declared common wrapper class families may differ from the clean common bytecode. The measured Xeon SQLite regression justifies a provisional official-native A/B candidate; it is not a target-Ryzen result. Preserve A17 as control, keep Zstd flags unchanged, and do not replace the protected scheduling policy until same-world evidence exists.

## A19 import-latency changes

A19 retains the protected core scheduler and native policy from A18. Add only ChunkWrapper to the common-class allowlist. The height-map scan uses the same modded state path, thresholds and order. The legacy drain remains FIFO-essential, capped and joined; submit it immediately after all release submissions. No cross-event retention, changed generation budget, SQL schema or durability changes. Keep A18 as immediate rollback.
