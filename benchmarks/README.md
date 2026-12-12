# Measuring a packaged Forge 1.12.2 JAR

Use a Linux x86-64 machine compatible with the chosen JARs. The A20 measurements used Temurin JDK 25, Python 3, Git and taskset. The harness runs installed DH code against deterministic fixtures. It does not start Minecraft or change a world. SQLite tests use temporary files. No profiling code goes into the mod.

## Reproduce the A20 tests

Use a full checkout with the pinned upstream branch available. Fetch it if your clone contains only main.

```bash
git fetch origin upstream-3.4.1-b2dd05e
```

Place one JAR per directory outside the checkout. The [A20 report](../docs/CANDIDATE-A20.md) links the builds, and the CSV files record their SHA-256 hashes. Python downloads seven SHA-256 checked Java dependencies from Maven Central on the first run. Use `--deps PATH` for a local cache or `--source PATH` for a local copy of the pinned source tree. The Java compiler and runtime must come from the same JDK.

```bash
name=DistantHorizons-3.4.1-1.12.2-forge.jar
jars=("A9=../A9/$name" "A20=../A20/$name" "A18=../A18/$name" "Official=../Official/$name")
python3 benchmarks/run.py --cpu 3 --interop --warmup 120 --samples 180 --rounds 5 \
    "${jars[@]}" > comparison.csv
python3 benchmarks/run.py --cpu 3 --warmup 160 --samples 24 --blocks 12 --rounds 2 \
    "${jars[@]}" > interleaved.csv
```

Omit `--cpu 3` to use the first CPU available to this process. Each JVM uses a fixed 1 GiB heap and Serial GC. With `--blocks`, one JVM stays open per JAR and only one runs its timed batch at a time. This mode rotates the first build in each batch and uses blocking compilation (`-Xbatch`). Allow memory for every JVM. Use positive even warmup and sample counts so that alternating inputs end on the same state.

With `--interop`, a separate JVM writes a temporary database per JAR. Every reader verifies each writer's full section and four adjacent edges, including empty columns and light values, in four compression modes. It checks packed terrain and metadata. It cannot validate modded block resolution inside a running game.

## What one iteration measures

All the terrain fixtures use 64 × 64 sections. The main lighting fixture has six segments per column, a varying surface and some buried air. Dense sections have 16 segments per column. The donor chunks are already constructed. The block and biome wrappers are synthetic. The codec is Zstd block compression and the world compression mode is visually equal.

| Task | Timed work |
| --- | --- |
| sky | Recompute skylight on a section with an open surface |
| overhangs | Recompute skylight after carving shafts and adding stacked transparent segments below roofs |
| fresh | Add a 16 × 16 donor to a newly checked out empty section, light it and encode it |
| leaf | Alternate changed donors in a populated section, relight, encode and decode geometry and metadata |
| replay | Restore the same saved section with its palette, merge identical data and only relight and encode when flagged as changed |
| parent | Merge alternating dense child sections into the same coarser parent |
| encode | Encode a dense section to DH's compressed storage object |
| decode | Decode dense geometry and metadata without resolving the block palette |
| database | Read a populated SQLite row, restore the palette, change one donor, relight, encode and save to that row |

The file-backed database test is warm and repeatedly uses the same row. It does not include opening a world or cold disk access. The benchmark consumes each result and checks final output digests after timing. For encode, the digest covers the compressed data payload. Other tasks hash the final packed columns and metadata. A digest match is a limited consistency check. Dedicated regression tests cover additional cases.

## Read the CSV files

Each row summarizes one task in one JVM or one interleaved block. Times are wall-clock milliseconds per operation. The median is the upper middle sorted sample. The p95 uses nearest rank. The allocation column counts bytes allocated by the measuring Java thread per operation. It excludes native allocations and background threads. The noninterleaved replay counter includes warmup. Interleaved results omit the counter.

For the main comparison, take the median across the five per-JVM values for each metric. For the interleaved check, take the median of all 24 block medians for each build and task and compare matching round and block numbers. Blocks within a JVM share compiled code and caches. They are not independent process repetitions. Keep results from the two methods separate. For the exact original single-JVM harness before the optional interleaving mode, use the [A20 release commit](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/tree/6907ff90e5d8c6c4d20e01c4df8590760101a8c7/benchmarks).
