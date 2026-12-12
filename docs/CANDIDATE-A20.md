# A20 for Minecraft 1.12.2

[Download the A20 prerelease](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A20-zen3-6907ff9) · [GitHub Actions run 29](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/actions/runs/48919558822) · [Reproduce the tests](../benchmarks/README.md)

**A20 reduced the median time to read, change and save one populated SQLite section from 12.43 to 4.23 ms versus A9.** The measurements cover synthetic CPU and storage tasks on a Xeon. They do not establish an improvement in visible terrain loading, world generation or frame rate on a Ryzen 7 7735HS and Radeon 680M. Overhang lighting remains a possible regression.

A20 uses [A18](CANDIDATE-A18.md) as its runtime base. The A19 unload timing, height-map changes and JDBC changes are excluded as a group after the reported slowdown. A9 remains the gameplay control. All prior tags remain available.

## What the scan found

The scan covered 67 tracked files in the release checkout and 1,457 in the patched upstream worktree. The latter has 961 Java files, including 896 in main source directories. There are 397 Java files in core, 188 in the API, 205 in the shared module, 169 in the loader modules and two in build tooling. The Forge 1.12.2 module contains 26 Java files.

The manual review followed the Forge 1.12.2 chunk path through legacy generation, block and biome wrappers, lighting, section updates, palette conversion, parent propagation, compression, SQL and mesh construction. The review also checked the release and bytecode gates. Counts of loops, allocations and synchronization sites guided inspection. They do not measure time spent in those methods.

A Java Flight Recorder run on the A18 JAR located 293 of 672 execution samples in recursive horizontal skylight propagation as the first DH frame. The initial profile comprised section lighting, changing one chunk, parent merging and codec operations. On A9, 371 of 1,243 samples had the same lighting method as their first DH frame. Another 212 were in varint writing and 177 in varint reading. These are CPU samples from synthetic fixtures. The available gameplay logs had different spawns, durations and world state, with no direct measure of completed visible terrain.

## Changes compared with A18

- Assign direct skylight before spreading it sideways. This stops open columns from successively lighting one another at lower levels. Finish the horizontal work at each column with consecutive transparent points below a roof. The next vertical copy in that column depends on the previous horizontal results. Retain the original column order, opacity and absorption rules. A dimension with zero sunlight only needs the clearing pass.
- Build the reverse palette lookup when a decoded section first receives an edit. A18 only restored the forward entries. An identical incoming block could get a new temporary ID and trigger a redundant relight and save. Keep serialized IDs, including duplicate fallback entries. Compare in the recipient palette and preserve changes to propagation flags. Reuse the list hash inside the existing hash recurrence.
- Walk four parent columns with one cursor each. Skip duplicate segment boundaries, select the first repeated non-air ID and keep the original tie behavior. Reuse the recipient's checked-out lists only when both complete column arrays match their separate pool checkouts. Use independent copies when any external list is present.
- Skip initialization of 4,096 empty placeholders only on full decodes, where every length is overwritten. Partial edge reads keep placeholders. Decode the two light channels as a single byte. Keep single-byte varints on a small path and handle longer values separately.

The two A18 common wrappers remain the only common-class exceptions. All ten protected scheduler families remain pinned. There are no changes to view distance, worker count, tick budget, quality, native flags, updater behavior, SQL schema, storage format or logging.

## Checks

The candidate reapplied to a clean snapshot and compiled for Java 8 with Temurin 25. The local suite passed 108 active Java tests, including 45 fork regressions, and five packaging tests. The separate GitHub Gradle core suite passed all 103 tests with no skips, including those same 45 regressions. The suites overlap.

Coverage includes 32 randomized sections compared against the original sequential skylight order, all 1,296 four-way votes over six IDs, palette reloading and duplicate fallbacks, changed blocks and flags, borrowed-column aliasing, all packed light bytes, partial edge reads and palette hash parity.

The [benchmark source](../benchmarks/TerrainBenchmark.java) runs against installed JARs using synthetic block and biome wrappers. It exercises DH's section and database code without Minecraft, Forge terrain generation or rendering. Follow the [same-world protocol](PERFORMANCE.md) for target gameplay comparisons. Keep [A9](A9-GAMEPLAY-CHECKPOINT.md) available during that test.

The [A20 JAR](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/download/3.4.1-A20-zen3-6907ff9/DistantHorizons-3.4.1-1.12.2-forge.jar) is 24,921,019 bytes. Its SHA-256 is `caa255fac4823e9e20dfc3796fc7d731386a3f89bf5c57eda565b8242eb39990`. The JAR downloaded from the public prerelease matched the benchmark JAR byte for byte. The first CI run passed packaging and stopped at a missing `fi` in the publish step. [The fix](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/commit/6907ff90e5d8c6c4d20e01c4df8590760101a8c7) only closes that conditional. The next run repeated the build and checks.

All 16 writer and reader combinations among official 3.4.1, A9, A18 and A20 passed with uncompressed, LZ4, Zstd and LZMA2 data. These 64 readbacks checked full sections and four edges in separate JVMs with bytecode verification enabled. All nine benchmark output digests agreed across the four builds. The tests use disposable databases and synthetic wrappers. Mod-specific block resolution and rendering still need the game.

## Five runs with fresh JVMs

[Main results by run](../benchmarks/results/A20.csv) · [Workload definitions and commands](../benchmarks/README.md)

The host was a Linux x86-64 Intel Xeon Platinum 8573C using Temurin 25.0.5.1, one logical CPU pinned with taskset, a fixed 1 GiB heap and Serial GC. Each of five rounds ran all four JARs in varying order, each in a separate JVM. Each task had 120 warmup and 180 timed iterations per JVM. The table uses the median of the five run medians, in milliseconds per operation. A negative time change means less time. Wins count rounds in which A20 recorded a lower median than A9. No timing runs used Flight Recorder.

| Workload | A9 | A20 | A18 | Official | Time vs A9 | A20 wins vs A9 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Open-surface skylight | 7.305 | 1.088 | 5.570 | 5.784 | -85.1% | 5/5 |
| Overhangs and shafts | 8.203 | 9.721 | 6.907 | 7.260 | +18.5% | 1/5 |
| First chunk in empty section | 1.433 | 0.944 | 0.761 | 1.468 | -34.2% | 4/5 |
| Changed chunk in populated section | 11.641 | 3.697 | 9.286 | 14.364 | -68.2% | 5/5 |
| Unchanged section replay | 3.727 | 0.972 | 8.070 | 3.708 | -73.9% | 5/5 |
| Dense parent merge | 5.201 | 4.091 | 4.337 | 7.451 | -21.3% | 5/5 |
| Dense Zstd encode | 7.154 | 3.686 | 2.752 | 7.795 | -48.5% | 5/5 |
| Dense geometry decode | 5.798 | 1.822 | 1.241 | 5.909 | -68.6% | 5/5 |
| SQLite read, change and save | 12.427 | 4.228 | 8.200 | 14.828 | -66.0% | 5/5 |

The SQLite workload repeatedly reads the same populated row, resolves the palette, updates one chunk, relights, compresses and saves. A20 cut the median by 66.0% from A9 and 48.4% from A18. The result includes the CPU work around SQL. It cannot be attributed to the SQLite library, which is unchanged from A18.

A18 treated 1,500 of 1,500 identical replays as changes across these runs, including warmup. A9, A20 and official 3.4.1 each flagged zero. A20 compares recipient palette IDs after remapping and still handles real palette changes and pending update flags. The fixture reproduces redundant work. Its frequency in a live world is unknown.

A20 had higher medians than A18 for the first chunk, standalone encode and decode, and overhang lighting in this series. Some run times varied substantially. For example, A9 overhang medians ranged from 6.83 to 13.53 ms. The main series includes all five complete rounds with the final JAR. One earlier pilot round for all builds was excluded because it used a different A20 class-file layout.

### Slow iterations and Java allocations

Each p95 entry is the median of five run-specific p95 values. Allocations are median bytes per operation on the measuring Java thread. Native memory, total heap occupancy and GPU memory are outside these counters.

| Workload | A9 p95 (ms) | A20 p95 (ms) | A9 bytes/op | A20 bytes/op |
| --- | ---: | ---: | ---: | ---: |
| Open-surface skylight | 9.061 | 1.605 | 48 | 48 |
| Overhangs and shafts | 10.560 | 16.744 | 48 | 48 |
| First chunk in empty section | 7.343 | 7.063 | 50,777 | 21,272 |
| Changed chunk in populated section | 17.230 | 7.569 | 311,544 | 21,928 |
| Unchanged section replay | 9.499 | 1.840 | 23,208 | 22,056 |
| Dense parent merge | 8.190 | 4.857 | 645,248 | 3,610 |
| Dense Zstd encode | 9.467 | 4.236 | 569,442 | 1,504 |
| Dense geometry decode | 9.291 | 3.016 | 17,781 | 17,789 |
| SQLite read, change and save | 16.912 | 8.272 | 379,572 | 84,380 |

Parent merging allocated 99.4% fewer Java bytes per operation than A9. The first-chunk median improved more than its p95. Its A20 allocation figure varied from 21,272 to 152,392 bytes across JVMs. A20's much higher overhang p95 warrants attention in cave-heavy scenes.

## Short alternating batches

[Interleaved block results](../benchmarks/results/interleaved.csv)

To check sensitivity to changing host load, a second experiment rotated the four builds in short blocks on the same CPU. Each of two rounds started four fresh JVMs with blocking compilation. Each JVM warmed up for 160 iterations per task and then ran 12 blocks of 24 timed operations per task. Only one JVM ran a timed block at a time. The table gives the median of 24 block medians in milliseconds. The paired column takes the median of the 24 percentage changes calculated within matching blocks. It can differ from a ratio of the two overall medians. Wins also compare matching blocks. Blocks within each JVM share state and are not independent trials.

| Workload | A9 | A20 | A18 | Official | Paired time vs A9 | A20 wins vs A9 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Open-surface skylight | 5.550 | 0.709 | 5.560 | 5.839 | -87.0% | 24/24 |
| Overhangs and shafts | 7.397 | 6.155 | 6.882 | 8.369 | -6.8% | 20/24 |
| First chunk in empty section | 0.992 | 0.395 | 0.651 | 1.656 | -61.0% | 24/24 |
| Changed chunk in populated section | 15.853 | 3.855 | 10.663 | 17.021 | -77.5% | 24/24 |
| Unchanged section replay | 3.720 | 0.970 | 8.416 | 3.980 | -74.3% | 24/24 |
| Dense parent merge | 6.543 | 3.698 | 5.457 | 10.739 | -44.3% | 24/24 |
| Dense Zstd encode | 8.426 | 3.067 | 3.155 | 8.968 | -64.9% | 24/24 |
| Dense geometry decode | 6.563 | 2.252 | 2.328 | 6.841 | -66.2% | 24/24 |
| SQLite read, change and save | 15.801 | 4.367 | 10.729 | 16.723 | -72.3% | 24/24 |

The longer runs put A20 18.5% behind A9 on overhangs. Within matching short blocks the median time change was -6.8%. Complex roof and air arrangements limit the amount of lighting work that can be grouped. Treat this case as unresolved. Both experiments showed large gains on populated section updates, replays and the warm SQLite cycle. The experiments differ in compilation mode and warmup, so their raw timings should stay separate.

## Earlier releases

[Historical results by run](../benchmarks/results/history.csv)

This separate diagnostic series used three fresh JVMs per build, 90 warmup and 130 timed iterations per task. Values are median run medians in milliseconds. The fixture used the same CPU and JVM settings, with a broader development classpath behind each packaged JAR. Only the eight tasks common to all rounds are included. Compare builds within this series.

| Build | Sky | Overhangs | Fresh | Changed | Replay | Parent | Encode | Decode |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [A9](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A9-zen3-b27c74a) | 5.636 | 7.137 | 1.406 | 12.949 | 3.880 | 7.175 | 7.317 | 6.069 |
| [A10](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A10-zen3-2f4977b) | 5.600 | 7.126 | 1.202 | 12.367 | 3.648 | 7.149 | 7.370 | 5.913 |
| [A11](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A11-zen3-c007b28) | 5.663 | 7.317 | 1.419 | 12.483 | 3.325 | 7.154 | 7.601 | 5.980 |
| [A14](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A14-zen3-45abc0a) | 5.878 | 7.178 | 1.256 | 11.768 | 3.368 | 7.274 | 7.267 | 6.071 |
| [A17](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A17-zen3-1360788) | 5.733 | 7.219 | 0.857 | 7.519 | 7.509 | 4.756 | 2.786 | 1.403 |
| [A18](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A18-zen3-4437cc5) | 5.680 | 7.350 | 1.153 | 7.522 | 7.677 | 5.066 | 2.947 | 1.444 |

A17 and A18 were faster on changed sections and codecs, but both flagged all 660 identical replays as changes. The earlier four builds flagged zero. These results help isolate the regression. They do not determine which build produces visible terrain fastest.
