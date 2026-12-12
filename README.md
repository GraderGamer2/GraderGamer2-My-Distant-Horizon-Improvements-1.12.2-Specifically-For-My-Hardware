**[Download A20](https://github.com/GraderGamer2/GraderGamer2-My-Distant-Horizon-Improvements-1.12.2-Specifically-For-My-Hardware/releases/tag/3.4.1-A20-zen3-6907ff9)** · [Benchmarks and compatibility checks](docs/CANDIDATE-A20.md) · [Run the tests](benchmarks/README.md)

Compare A20 with the [A9 gameplay checkpoint](docs/A9-GAMEPLAY-CHECKPOINT.md). A20 uses [A18](docs/CANDIDATE-A18.md) as its base after the [reported A19 regression](docs/CANDIDATE-A19.md#owner-test--2026-12-10).

# Distant Horizons 3.4.1 for Ryzen 7 7735HS

A Minecraft 1.12.2 Forge/Cleanroom fork for Debian 13 on Ryzen 7 7735HS and Radeon 680M. The mod uses Java 8 class files and is developed for the owner's Java 25 runtime.

Install `DistantHorizons-3.4.1-1.12.2-forge.jar` from a successful [GitHub release](../../releases). Each release has one installable JAR for Linux x86-64 Zen 3, with American English assets. In-game update checks and downloads are disabled. [A9 is the known-good rollback](docs/A9-GAMEPLAY-CHECKPOINT.md).

## Source layout

| Path | Purpose |
| --- | --- |
| [Upstream source snapshot](../../tree/upstream-3.4.1-b2dd05e) | Exact upstream commit `b2dd05e830b13a09b6d3b1a601ef93fd4f15be9d` and pinned submodules, including the Minecraft wrappers, API, core, render code, and licenses |
| [patches/](patches/) | Changes grouped into terrain, rendering, storage, updater and utility patches |
| [patches/manifest.json](patches/manifest.json) | Upstream blob hash for each patched Java source |
| [reference/](reference/) | Owner JAR fingerprints, protected classes, and GCC 16.2.0 comparison data |
| [scripts/](scripts/) and [tests/](tests/) | Exact source intake, native builds, packaging, regressions, and JNI interop |
| [benchmarks/](benchmarks/) | Packaged JAR timing, temporary database tests and measurements by build |
| [profiles/](profiles/) and [toolchain-experiments/](toolchain-experiments/) | Native compiler flags, the optional JVM profile, and the earlier GCC stage experiments |

To review the working source with the fork's changes applied, run these commands from the fork checkout.

```bash
git worktree add --detach ../dh-source origin/upstream-3.4.1-b2dd05e
python3 scripts/apply-candidate.py ../dh-source
```

Edit the applied source in that worktree. Refresh the affected patch with `git -C ../dh-source diff --full-index -- <paths>`, using the paths already in that patch and updating the manifest only if the touched files change.

## Validation and history

CI fetches the exact upstream revisions, compares the unmodified Forge build with the owner JAR, then builds the patched candidate. It checks the protected scheduling bytecode, runs Java and packaging regressions, and verifies JNI exports and SQLite/Zstd interop before publishing. A20 retains A18's pinned GCC 16.2.0 stage 3 toolchain for Zstd and exact owner-fingerprint upstream SQLite binary.

- [Development rules](AGENTS.md), [baseline provenance](docs/BASELINE.md) and [test protocol](docs/PERFORMANCE.md).
- [A20 skylight, palette reloads, parent merges and benchmarks](docs/CANDIDATE-A20.md).
- [A19 sustained loading and import latency](docs/CANDIDATE-A19.md).
- [A18 loading-latency candidate](docs/CANDIDATE-A18.md).
- [A17 sustained LOD processing and verification](docs/CANDIDATE-A17.md).
- [A16 codebase review, fixes and validation](docs/CANDIDATE-A16.md).
- [Earlier candidates and toolchain history](docs/). [A14](docs/CANDIDATE-A14.md) isolates the compiler change. [A15](docs/CANDIDATE-A15.md) is the preceding runtime build.
