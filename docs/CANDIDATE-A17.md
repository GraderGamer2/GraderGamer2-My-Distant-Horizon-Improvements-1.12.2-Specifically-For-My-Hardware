# A17 — sustained LOD processing

The A16 gameplay log showed a one-time startup tick backlog but contained no frame times or completed-LOD counts for the slowdown later in the session. This change targets measurable work that accumulates as more LOD data is stored and read. The pinned A14 compiler, native build flags, compression formats, geometry decisions, and protected scheduling bytecode still use the existing release policies.

## Changes

- Read and write packed LOD bytes directly in the private stream buffers. Single-byte operations are common in the varint codec. The input cursor stays within the logical length, and the output stream uses its existing growth path when it fills. Pooled buffer and JNI ownership stay local to the codec.
- Reuse one temporary column during a parent merge and copy exact-sized arrays only for changed columns. Palette compaction uses dense ID translations and skips the second pass when the referenced IDs keep their order.
- Use a single SQLite lookup for each section's presence and generation steps. Reuse the result when the requested section is already at the generator detail. Keep the strict parent check, child generation thresholds, and traversal order. Existing callers can still read the metadata through the original method.

## Verification

The A16 Java Flight Recorder profile on a repeated 64 × 64 LOD fixture showed most of the DH samples in packed-byte processing, parent merges and associated allocation. The benchmark below used the compiled Java 8-targeted core of each revision, identical dependencies and the same pinned CPU on an Intel Xeon Platinum 8573C with Temurin 25 and a 1 GiB heap. Each value is the median of three alternated fresh JVM runs.

| Workload | A16 | A17 |
| --- | ---: | ---: |
| Decode one Zstd LOD tile | 6.85 ms | 1.24 ms |
| Encode one Zstd LOD tile | 6.99 ms | 2.13 ms |
| Decode one uncompressed LOD tile | 6.20 ms | 0.92 ms |
| Encode one uncompressed LOD tile | 6.20 ms | 3.66 ms |
| Merge an unchanged child into its parent | 5.96 ms | 4.93 ms |
| Merge a changing child into its parent | 8.08 ms | 5.68 ms |

An unchanged parent merge allocated 624,644 bytes on A16 and 4,066 bytes on A17. The changing case fell from 626,625 to 237,932 bytes. Terrain checksums and compressed-frame checksums matched for all runs.

A separate 512-position SQLite fixture with 75% stored rows measured 52.7 µs per position for the two-query sequence and 43.3 µs for the single read, with identical checksums.

All 101 local JUnit tests and four packaging tests passed. Regressions cover byte-stream growth and cursor behavior, parent column ownership, palette compaction, saved legacy metadata and generation selection with mixed ready and missing sections. In-game frame times and visible LOD fill on the target Ryzen await a comparable run.

## Released JAR

[Actions run #25](../../actions/runs/48443749942) passed all six jobs, including the clean baseline fingerprints, protected scheduling bytecode and cross-JAR native interoperability. The single [A17 JAR](../../releases/tag/3.4.1-A17-zen3-1360788) matched its published SHA-256. The two released JARs produced matching terrain and codec checksums on the same fixture. All three packaged native payloads were byte-identical to A16.
