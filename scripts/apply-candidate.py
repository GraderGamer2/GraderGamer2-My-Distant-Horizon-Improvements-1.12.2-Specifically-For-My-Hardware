#!/usr/bin/env python3
"""Apply the reviewed core patches to the pinned 3.4.1 source tree."""

import json
from pathlib import Path
import shutil
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[1]


def apply_candidate(source):
    patch_directory = ROOT / "patches"
    patches = sorted(patch_directory.glob("*.patch"))
    manifest = json.loads((patch_directory / "manifest.json").read_text())
    protected = set(json.loads((ROOT / "reference/upstream-scheduling-classes.json").read_text()))

    # NUL-delimited paths keep validation independent of Git's quoting settings.
    paths = []
    for patch in patches:
        stats = subprocess.check_output(["git", "apply", "--numstat", "-z", str(patch)], cwd=source)
        for record in stats.decode().split("\0")[:-1]:
            added, removed, path = record.split("\t", 2)
            if not added.isdecimal() or not removed.isdecimal() or not path:
                raise SystemExit(f"Expected an in-place text patch in {patch.name}: {record!r}")
            paths.append(path)

    patched = set(paths)
    if not paths or patched != set(manifest) or len(paths) != len(patched):
        raise SystemExit(
            f"Patch paths differ from manifest or occur more than once. "
            f"Missing: {sorted(set(manifest) - patched)}. Extra: {sorted(patched - set(manifest))}."
        )
    if patched & protected:
        raise SystemExit(f"Protected upstream classes in candidate: {sorted(patched & protected)}")

    for name, expected in manifest.items():
        actual = subprocess.check_output(["git", "hash-object", "--no-filters", str(source / name)], text=True).strip()
        if actual != expected:
            raise SystemExit(f"Source mismatch for {name}: {actual} != {expected}")

    # Git validates every hunk before writing any of the files.
    subprocess.run(["git", "apply", "--whitespace=nowarn", *map(str, patches)], cwd=source, check=True)
    print(f"Applied {len(patches)} patches to {len(paths)} pinned sources")

    # Tests are build-only and stay out of the game JAR.
    shutil.copyfile(ROOT / "tests/GG2CandidateTest.java", source / "coreSubProjects/core/src/test/java/tests/GG2CandidateTest.java")


if __name__ == "__main__":
    apply_candidate(Path(sys.argv[1]).resolve())
