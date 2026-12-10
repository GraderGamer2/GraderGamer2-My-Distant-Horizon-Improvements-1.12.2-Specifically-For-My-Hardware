#!/usr/bin/env python3
"""Fail the release if any protected scheduler class differs from the clean control."""
import hashlib
import json
import pathlib
import sys
import zipfile

root = pathlib.Path(__file__).resolve().parents[1]
protected = json.loads((root / "reference/upstream-scheduling-classes.json").read_text())
manifest = json.loads((root / "patches/manifest.json").read_text())
assert not (set(protected) & set(manifest)), "Protected source appears in patch manifest"

def locate(directory):
    jars = list(pathlib.Path(directory).glob("*.jar"))
    assert len(jars) == 1, jars
    return jars[0]

def group(archive, prefix):
    names = [n for n in archive.namelist() if n == prefix + ".class" or (n.startswith(prefix + "$") and n.endswith(".class"))]
    assert prefix + ".class" in names, prefix
    return {n: hashlib.sha256(archive.read(n)).hexdigest() for n in names}

report = {}
with zipfile.ZipFile(locate(sys.argv[1])) as baseline, zipfile.ZipFile(locate(sys.argv[2])) as candidate:
    # Legacy integration is not a protected core scheduler. Permit only the
    # three explicitly reviewed common classes (and their nested classes).
    allowed_common = {
        "com/seibel/distanthorizons/common/wrappers/worldGeneration/DhInternalServerGenerator",
        "com/seibel/distanthorizons/common/wrappers/minecraft/AbstractMinecraftSharedWrapper",
        "com/seibel/distanthorizons/common/wrappers/chunk/ChunkWrapper",
    }
    def common_unchanged(archive):
        return {n: hashlib.sha256(archive.read(n)).hexdigest()
                for n in archive.namelist()
                if n.startswith("com/seibel/distanthorizons/common/") and n.endswith(".class")
                and not any(n == p + ".class" or n.startswith(p + "$") for p in allowed_common)}
    assert common_unchanged(baseline) == common_unchanged(candidate), "Unreviewed common bytecode changed"
    for path in protected:
        prefix = path.split("/src/main/java/", 1)[1].removesuffix(".java")
        before, after = group(baseline, prefix), group(candidate, prefix)
        assert before == after, f"Protected scheduler bytecode differs: {prefix}"
        report[prefix] = before
        print(f"Upstream byte-identical: {prefix} ({len(before)} classes)")
pathlib.Path(sys.argv[2], "upstream-scheduling-verification.json").write_text(json.dumps(report, indent=2) + "\n")
