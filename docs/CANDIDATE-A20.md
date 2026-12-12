# A20 for Minecraft 1.12.2

A20 uses [A18](CANDIDATE-A18.md) as its runtime base. The A19 unload timing, height-map changes and JDBC changes are excluded as a group after the reported slowdown. A9 remains the gameplay control. All prior tags remain available.

## What the scan found

The review covered all tracked paths on main and the pinned source snapshot. Static checks counted 961 Java files including 896 production sources in the snapshot. The manual review followed the Forge 1.12.2 chunk path through legacy generation, block and biome wrappers, lighting, section updates, palette conversion, parent propagation, compression, SQL and mesh construction. The review also checked the release and bytecode gates. Counts of loops, allocations and synchronization sites guided inspection. They do not measure time spent in those methods.

A Java Flight Recorder run on the A18 JAR located 293 of 672 execution samples in recursive horizontal skylight propagation as the first DH frame. The initial profile comprised section lighting, changing one chunk, parent merging and codec operations. A9 also spent substantial time reading and writing varints. These are CPU samples from synthetic fixtures. The available gameplay logs had different spawns, durations and world state, with no direct measure of completed visible terrain.

## Changes compared with A18

- Assign direct skylight before spreading it sideways. This stops open columns from successively lighting one another at lower levels. Finish the horizontal work at each column with consecutive transparent points below a roof. The next vertical copy in that column depends on the previous horizontal results. Retain the original column order, opacity and absorption rules. A dimension with zero sunlight only needs the clearing pass.
- Build the reverse palette lookup when a decoded section first receives an edit. A18 only restored the forward entries. An identical incoming block could get a new temporary ID and trigger a redundant relight and save. Keep serialized IDs, including duplicate fallback entries. Compare in the recipient palette and preserve changes to propagation flags. Reuse the list hash inside the existing hash recurrence.
- Walk four parent columns with one cursor each. Skip duplicate segment boundaries, select the first repeated non-air ID and keep the original tie behavior. Reuse the recipient's checked-out lists only when both complete column arrays match their separate pool checkouts. Use independent copies when any external list is present.
- Skip initialization of 4,096 empty placeholders only on full decodes, where every length is overwritten. Partial edge reads keep placeholders. Decode the two light channels as a single byte. Keep single-byte varints on a small path and handle longer values separately.

The two A18 common wrappers remain the only common-class exceptions. All ten protected scheduler families remain pinned. There are no changes to view distance, worker count, tick budget, quality, native flags, updater behavior, SQL schema, storage format or logging.

## Checks

The candidate reapplied to a clean snapshot and compiled for Java 8 with Temurin 25. The local suite passed 108 active Java tests, including 45 fork regressions, and five packaging tests. Coverage includes 32 randomized sections compared against the original sequential skylight order, all 1,296 four-way votes over six IDs, palette reloading and duplicate fallbacks, changed blocks and flags, borrowed-column aliasing, all packed light bytes, partial edge reads and palette hash parity.

The [benchmark source](../benchmarks/TerrainBenchmark.java) runs against installed JARs using synthetic block and biome wrappers. It exercises DH's section and database code without Minecraft, Forge terrain generation or rendering. Follow the [same-world protocol](PERFORMANCE.md) for target gameplay comparisons. Keep [A9](A9-GAMEPLAY-CHECKPOINT.md) available during that test.
