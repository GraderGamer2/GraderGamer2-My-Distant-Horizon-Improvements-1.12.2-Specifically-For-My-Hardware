# A16 — codebase review and correctness fixes

Base is the [A15 release](../../releases/tag/3.4.1-A15-zen3-fd6de11). The owner-provided official JAR matches SHA-256 `330796ad5b2ca15338b0617cdf4e3b1de089892d795f16d35ce10d524673bc94`. The upstream review used the pinned root and core revisions from [the baseline](BASELINE.md). A9 remains the rollback release.

## Changes

- **Terrain updates.** Compare old and new columns in the recipient's palette. An incoming block and the previous block could have the same numeric ID in different palettes, suppressing database writes and render notifications. Detect changes in generation step or column compression metadata. Parent fills now preserve existing higher-detail columns and skip donor columns with no terrain. Keep the empty datapoint sentinel through ID remapping.
- **Palette compaction.** Look up each referenced block/biome entry once per compaction, reuse the existing pair, and scan primitive column storage in the original order. Copy and compare same-size columns in one traversal. Keep the existing downsampling vote, sampling, and light averaging.
- **Mesh building.** Continue the stable insertion sort from the first out-of-order quad. Skip the unused merge tally and avoid creating a temporary sublist when no quads merge. Preserve face traversal, tie order and vertex encoding.
- **Storage and compression.** Share DTO loading between full and adjacent SQL rows. Return pooled arrays immediately on failed row reads and encodes. Keep the same schema and connection ownership. Make Zstd buffer ownership explicit in the stream code and propagate an `IOException` without a message intact.
- **Repository layout.** Store five focused patches for 29 pinned sources. The patch directory replaces 14,681 lines of copied Java with 3,746 lines of unified diff. Applying the converted A15 patches reproduced all 29 former file copies byte for byte before the A16 changes were added. The patch application checks file scope and upstream hashes, and the build still compares protected classes with the clean JAR.
- **Linux packaging.** Check removal candidates by walking their parent paths and verify native replacements against the exact bytes written. Use DEFLATE level 9 for compressed entries. On the official input, with original native libraries on both sides, packaging reduced 24,438,255 bytes to 24,386,164 bytes with identical retained payloads. The allowed native, language, shader and SQL contents follow the existing release policy.

## Source review and scope

| Area | Review outcome |
| --- | --- |
| Forge 1.12.2 integration and common Minecraft wrappers | The legacy loader, mixins, modded block and biome lookups, and render entry points stay on the pinned upstream source. |
| Generation, lighting and render scheduling | The A9 protected classes remain outside the patch manifest. Further scheduling or lighting ownership changes require same-world profiling on the target system. |
| Data, meshing and storage | This build addresses confirmed palette, metadata, and resource ownership problems in the core. Packet, database and vertex formats remain compatible. |
| Assets and dependencies | The relocated fastutil library occupies approximately 16.7 MB of compressed entries in A15. Keep the full library for the old loader. Safe dependency pruning needs class loading and external mod compatibility coverage. |
| Native builds and CI | Reuse the validated A14 GCC cache, existing Zen 3 target flags and JNI gates. The original LZ4/XXHash fallback stays active. |

## Verification

Local Java 25 compilation targeted Java 8 bytecode. All 96 active upstream and fork JUnit tests passed, including the 33 fork regressions. Four packaging tests covered retaining entry bytes, language filtering, directories and rejection of an unknown native library. The full Forge workflow checks owner fingerprints, protected bytecode, packaged native exports and cross-JAR Zstd and SQLite data.

Headless tests and microbenchmarks run on the build host. Gameplay throughput, frame times and thermals on the target machine await the [same-world test](PERFORMANCE.md).

## Published build and headless benchmark

[Actions run #24](../../actions/runs/48434684538) passed all six jobs, including the clean fingerprints, protected scheduler bytecode, native export checks and Zstd/SQLite interop. The [A16 release](../../releases/tag/3.4.1-A16-zen3-aac89a7) contains one installable JAR. It is 25,831,935 bytes, down 53,349 bytes from A15 and 46.0% from the official JAR. All three packaged native libraries have the same bytes as A15.

All three exact JARs ran in five fresh JVMs each, with the order rotated. The host used an Intel Xeon Platinum 8573C, Temurin 25.0.5.1, one pinned CPU, and a fixed 1 GiB heap. The table gives median milliseconds per operation with the range of the five runs in parentheses.

| Workload | Official 3.4.1 | A15 | A16 |
| --- | ---: | ---: | ---: |
| Parent LOD merge | 16.222 (14.418–21.177) | 6.728 (6.566–8.137) | 5.534 (4.877–6.943) |
| Zstd block round trip | 1.040 (0.976–1.100) | 1.000 (0.958–1.149) | 1.001 (0.987–1.177) |
| In-memory SQLite BLOB upsert and read | 0.089 (0.078–0.098) | 0.291 (0.253–0.532) | 0.315 (0.248–0.340) |

The terrain fixture merged a seeded 64 × 64 child section with 16 vertical segments per column into its parent. Each JVM ran 160 warmup and 220 measured merges. Terrain checksums matched across the builds. Zstd and SQLite used deterministic 12,288 through 196,608-byte payloads, 3,000 warmup operations, and 6,000 measured operations per JVM. The SQLite workload reused prepared statements against a RAM database.

In a separate three-pair SQLite check, substituting only the official SQLite native library into a private A16 control reduced median time from 0.267 to 0.155 ms. This isolates a difference associated with the rebuilt native library on the Xeon host. Frame times, generated chunk throughput, visible LOD fill, and thermals on Ryzen 7 7735HS remain gameplay measurements.
