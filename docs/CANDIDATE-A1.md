# A1 — consolidated aggressive scheduling candidate

The first clean Gradle build succeeded in 3m34s; the comparison failed solely at JAR discovery (the glob assumed a different filename). CI now discovers complete Forge Java 8 output by contents and keeps official install filename. It builds the clean control before the candidate; this intentionally relaxes the prior in-game-parity-before-patching rule at owner request, not the requirement for in-game validation before calling a build faster.

Changes (exact source hash checked before applying):
- Single monitor-protected ordered chunk index replaces dual queues and linear removal. Closest/furthest order remains distance-based, deterministic coordinate tie-breaking differs from upstream. Recenter still rebuilds the index. Atomic debounce-aware removal avoids a peek/pop race.
- Guarded queue wake-up, bounded timed waits during the existing 250ms neighbor debounce, volatile capacity.
- Scheduler coalesced asynchronous handoff on failed tryLock, reserve worker slot before submission, bounded rejected-task retry, 50ms retry for paused work, constant-time queue size via LinkedBlockingQueue, volatile executor and wakeup on resize. Existing worker budget and priorities retained.
- World-gen primitive center distances instead of temporary position objects, volatile state visibility, conditional removal to avoid dispatching cancelled/replaced tasks. Parallel reduction and distance policy retained.
- Allocation-free chunk hash preserving Objects.hash numeric result; squared-distance multiplication.

Do not mistake this for proven speedup: no actual hardware benchmark yet. Keep lighting, mesh, GPU upload backpressure, storage and native libraries untouched until evidence warrants change; no forced settings or thread cap reduction. No previous R1–R11 patches inherited. Runtime updater removal remains separate pending source audit. CI checks source provenance, builds control/candidate, inventories JARs; no game test or concurrency stress test performed yet. Candidate is an Actions artifact only. Compare against original official jar on separate test-world copies, not the survival world. Roll back on slower visible LOD fill, frame/tick regression, missing terrain, lighting or database issues.
