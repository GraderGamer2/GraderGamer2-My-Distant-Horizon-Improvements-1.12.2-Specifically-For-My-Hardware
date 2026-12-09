# Development rules

Read README.md, docs/BASELINE.md and reference/owner-3.4.1.json first. This is a clean project, not a continuation of R1–R11. Preserve the exact owner JAR as the performance control. Official source must match its embedded commit and recursive submodule revisions. Do not substitute a release tag or main branch. A successful compile is not evidence of equivalent gameplay.

Target: Minecraft 1.12.2 Forge/Cleanroom, Debian 13 Linux x86_64, Ryzen 7 7735HS and Radeon 680M, custom Java 25 runtime. Preserve upstream Java bytecode target and game compatibility. Keep the installable filename identical to the official version.

1. Establish the unmodified baseline, compare class and native fingerprints, explain any mismatch. No optimization patches before baseline validation.
2. Test the exact owner JAR and clean rebuilt baseline on separate copies of one world seed, same settings, route, warmup and LOD cache state; report ordinary chunk load, DH LOD completion, frame times, server tick time and CPU/thermal behavior.
3. Only then remove unwanted external update functionality; preserve multiplayer networking, diagnostics and storage. Confirm terrain class/native bytes unchanged where feasible.
4. Profile actual slow paths, design measured changes, verify frame/database compatibility and test gameplay again. Do not use microbenchmarks as proof of whole-game performance.
5. Keep source and licensing accessible, document decisions and changes, use one consolidated CI build per tested candidate. No unnecessary runtime monitoring, telemetry, forced config or dependency changes. Do not automatically import old patches or aggressively tune native libraries before evidence.

6. Publish exactly one installable build per successful workflow: Linux x86-64 Zen 3 optimized, American English only. Never publish a separate fallback release. Baseline and original-native comparison JARs are internal CI artifacts, not public releases. Failed native checks must block publication rather than silently falling back. Keep the exact official JAR filename. Do not reintroduce multiple public builds without an explicit owner request.

7. A9 protects upstream generation/render scheduling and timing classes listed in `reference/upstream-scheduling-classes.json`. Do not patch these again merely to improve queue microbenchmarks. Require reproducible same-seed in-game throughput evidence before changing scheduler semantics. Verify compiled protected classes against the clean baseline. Do not claim a candidate faster than upstream until measured on target hardware.

8. Keep all built-in stable/nightly update checks, downloads, automatic replacement and remote changelog retrieval disabled. Preserve inert compatibility signatures where needed. Do not remove multiplayer networking, SQL schema migrations or terrain updates; these are not application updaters.

9. A9 (`b27c74a50441f1b212ce9b334b5fa983d1e15aab`, release `3.4.1-A9-zen3-b27c74a`) is the owner-confirmed qualitative gameplay checkpoint. Read `docs/A9-GAMEPLAY-CHECKPOINT.md` before further optimization. Compare new candidates with both A9 and official 3.4.1. Prefer rollback to A9 if visible LOD loading regresses; never treat microbenchmark wins as sufficient evidence. Keep documentation-only changes outside build-trigger paths unless an actual build change is required.

10. A10 and later changes must keep A9 release available as rollback. Do not bypass modded getActualState, biome overrides, lighting ownership checks or SQL connection lifecycle without parity tests. Keep native flags unchanged absent target-hardware evidence.

11. A10 (`2f4977b0db37840eb1365a629ab9563dd4b49683`) is the latest owner-confirmed qualitative performance comparison point; A9 remains the designated fallback. Preserve both releases. Compare new candidates against A10 and official 3.4.1. Do not interpret cascading-generation warnings as completed LOD throughput. Keep one consolidated build and mandatory compatibility gates.

12. A11 (`c007b28db33928102285671d50c86781b64d336b`, release `3.4.1-A11-zen3-c007b28`) is the latest owner-confirmed qualitative gameplay checkpoint. A12 uses pinned GCC 16.2.0 for both rebuilt native libraries. Fail rather than fall back to older compiler; retain ABI gates. Do not assume newer GCC or more flags improve game throughput. Preserve A9/A10/A11 releases.

13. A12 was not published. A13 builds a self-bootstrapped GCC 16.2.0 with complete enabled target runtime libraries and a separate compiler-host profile. Cache key must depend on compiler script and host flags; do not invalidate it for DH-only edits. Require normal bootstrap comparison and C/C++/LTO/link probes. Do not publish a native library with an unexpected GCC16 libatomic dependency. Keep A9/A10/A11 releases. Do not enable LZ4 JNI solely by renaming symbols; original shaded native linkage fails, and upstream JNI lifetime/critical-array issues need separate validation.

14. A13 bootstrap run 48260773724 failed stage comparison. Rule 13's experimental bootstrap is superseded for automatic releases: use pinned single-stage GCC 16.2.0 with complete enabled target runtimes and validated cache saved immediately before downstream work. Do not repeat or bypass failed bootstrap automatically. Preserve experimental configuration in history; only reconsider after upstream issue investigation and explicit approval. Keep all A13 Java changes and existing native-target flags, compatibility gates and release history.

15. Owner approved adopting stage 3 after successful run 48308323489. For A14 supersede the production compiler selection in rule 14 only: use the pinned validated stage 3 cache or exact artifact recovery, verify all probes and exact comparison report, and fail rather than rebuild or fall back. Targeted four-object replay is not a full canonical bootstrap; never claim it is. Retain A13, existing flags and all compatibility gates. A14 isolates the compiler change; do not claim gameplay acceleration without evidence.

16. A15 retains the A14 validated stage 3 compiler and all native flags. Preserve API block/biome overrides, exact geometry tie ordering, lighting ownership checks, connection lifecycle and storage format. Scoped identity palette cache only in exclusive append-only imports; never across clears. Do not activate broken shaded LZ4/XXHash native code without audited JNI memory handling and parity tests. Keep A9 designated fallback and A14 compiler-only comparison release.
