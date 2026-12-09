#!/usr/bin/env python3
"""Inventory exact-commit baseline and compare to the owner's release JAR."""
import collections
import hashlib
import json
from pathlib import Path
import shutil
import sys
import zipfile

src, dist = map(Path, sys.argv[1:3])
ref = json.loads((Path(__file__).resolve().parents[1] / "reference/owner-3.4.1.json").read_text())
dist.mkdir(parents=True, exist_ok=True)
# The upstream single-loader build uses forge112 naming; select only the final
# downgraded complete mod, not sources, dev, API or intermediate remap jars.
candidates = []
for path in sorted(src.rglob("DistantHorizons*.jar")):
    if "build" not in path.parts or "1.12.2" not in path.name:
        continue
    try:
        with zipfile.ZipFile(path) as z:
            names = set(z.namelist())
            classes = [n for n in names if n.startswith("com/seibel/distanthorizons/") and n.endswith(".class")]
            if ({"mcmod.info", "build_info.json"} <= names
                and set(ref["native_sha256"]) <= names
                and len(classes) >= 1000
                and all(int.from_bytes(z.read(n)[6:8], 'big') == 52 for n in classes)
                and any('jvmdg' in n.lower() or 'jvmdowngrader' in n.lower() for n in names)):
                candidates.append(path)
            else:
                print("Not final:", path)
    except (OSError, zipfile.BadZipFile):
        continue
if not candidates:
    raise SystemExit("No complete Java 8 Forge 1.12.2 output JAR")
def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()
if len({digest(path) for path in candidates}) != 1:
    raise SystemExit("Ambiguous nonidentical output jars: " + str(candidates))
jar = candidates[0]
with zipfile.ZipFile(jar) as z:
    if z.testzip() is not None or len(set(z.namelist())) != len(z.namelist()):
        raise SystemExit("Invalid output archive")
    build = json.loads(z.read("build_info.json"))
    if build["info_git_commit"] != ref["commit"]:
        raise SystemExit("Build metadata does not match source commit")
    mod = json.loads(z.read("mcmod.info"))[0]
    if mod["modid"] != "distanthorizons" or mod["mcversion"] != ref["minecraft"]:
        raise SystemExit("Wrong mod or Minecraft version")
    groups = collections.defaultdict(list)
    for name in sorted(z.namelist()):
        if name.startswith("com/seibel/distanthorizons/") and name.endswith(".class"):
            pair = (name, hashlib.sha256(z.read(name)).hexdigest())
            groups["all"].append(pair)
            groups[name.split("/")[3]].append(pair)
    fingerprints = {name: {"count": len(entries), "sha256": hashlib.sha256(
        "".join(f"{path} {sha}\n" for path, sha in entries).encode()).hexdigest()}
        for name, entries in groups.items()}
    native = {name: hashlib.sha256(z.read(name)).hexdigest() if name in z.namelist() else None
              for name in ref["native_sha256"]}
    report = {
        "filename": jar.name, "size": jar.stat().st_size, "sha256": digest(jar),
        "source_commit": build["info_git_commit"], "mod_version": mod["version"],
        "version_matches": mod["version"] == ref["version"],
        "byte_identical_jar": digest(jar) == ref["sha256"],
        "class_groups": fingerprints,
        "class_groups_match": {name: fingerprints.get(name) == expected
                               for name, expected in ref["class_groups"].items()},
        "native_sha256": native,
        "native_match": {name: native[name] == expected for name, expected in ref["native_sha256"].items()},
        "note": "A byte mismatch can reflect compiler, mappings, dependencies, build metadata or source differences. Do not equate a successful build with gameplay parity.",
    }
    print(json.dumps(report, indent=2))
    (dist / "baseline-comparison.json").write_text(json.dumps(report, indent=2) + "\n")
    shutil.copyfile(jar, dist / ref["filename"])
