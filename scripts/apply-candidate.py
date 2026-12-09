#!/usr/bin/env python3
import json, pathlib, subprocess, sys, shutil
root = pathlib.Path(__file__).resolve().parents[1]
src = pathlib.Path(sys.argv[1]).resolve()
manifest = json.loads((root / "patches/manifest.json").read_text())
protected = json.loads((root / "reference/upstream-scheduling-classes.json").read_text())
for name in protected:
    if name in manifest:
        raise SystemExit(f"Protected upstream scheduling class must not be patched: {name}")
    if (root / "patches" / name).exists():
        raise SystemExit(f"Stale protected overlay: {name}")
for name, expected in manifest.items():
    actual = subprocess.check_output(["git", "hash-object", str(src / name)], text=True).strip()
    if actual != expected:
        raise SystemExit(f"Source mismatch for {name}: {actual} != {expected}")
for name in manifest:
    shutil.copyfile(root / "patches" / name, src / name)
    print("Applied", name)

# Tests are build-only; they are not included in the game JAR.
test = root / "tests/GG2CandidateTest.java"
shutil.copyfile(test, src / "coreSubProjects/core/src/test/java/tests/GG2CandidateTest.java")
