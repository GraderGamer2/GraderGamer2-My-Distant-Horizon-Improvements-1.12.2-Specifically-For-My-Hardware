# A9 — known-good gameplay checkpoint (2026-12-09)

## Exact build
- Source commit: `b27c74a50441f1b212ce9b334b5fa983d1e15aab`.
- Release: [3.4.1-A9-zen3-b27c74a](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A9-zen3-b27c74a).
- JAR: `DistantHorizons-3.4.1-1.12.2-forge.jar`, 25,440,886 bytes.
- Release asset digest: `sha256:a30ff53c93ade20fe4cca56e7ca08199ad539b6fff20380614cd17c9e6965da6`.
- [CI run 48238061782](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/actions/runs/48238061782): successful, including protected scheduler bytecode parity, Java tests, packaging checks and native ABI/interoperability tests.
- The test log identifies DH 3.4.1, not its fork revision. A9 identification is based on the newly released build and conversation context, not a checksum of the installed JAR.

## Owner's in-game observation
On December 9, 2026, the owner confirmed after testing A9 in a fresh world: "yes it does load faster the first time i made the world and generated the chunks quite quickly". This is a positive qualitative result compared with A8, which had visibly slow LOD appearance. It is not proof that A9 is faster than official 3.4.1.

## Previously reviewed logs
The prior official and A8 tests used the same reported seed and spawn (17.5, 63.0, 210.5); the A9 test had a different spawn and longer session. Earlier log analysis recorded initial server tick delay warnings of 2,520 ms (official) and 2,914 ms (A8), and no such warning for A9. First cascading generation warning after joining: 41 s official, 60 s A8, 11 s A9. Approximate session lengths including shutdown: 96 s, 102 s, 161 s, respectively. These are incidental log events, not completed terrain counts or measured chunks/sec. Different spawn and duration prevent a controlled three-way performance ranking. A9 shutdown was still approximately six seconds in the prior analysis. No new raw log parsing was performed for this documentation-only update.

## Development policy
Treat A9 as the known-good qualitative gameplay checkpoint and rollback reference. Preserve protected upstream scheduler/generation/render timing classes, the exact source baseline, single Zen 3 Linux x86-64 US-English release, disabled updater functionality, and compatibility checks. Do not reintroduce A8 scheduling patches or prior 3.4.0 changes solely because microbenchmarks looked faster. Future changes should focus on measured computational or allocation overhead and be compared against both A9 and official 3.4.1 with identical seed, spawn, settings, Java flags, cache state and test duration. Record actual generation throughput, LOD coverage, server tick delays and frame times. If a future candidate visibly regresses, use A9 as rollback reference. Do not claim superiority to upstream without controlled gameplay evidence.
