#!/usr/bin/env python3
"""Build the Linux Forge JAR and verify the contents before publication."""

import argparse
import copy
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile


ZSTD_NATIVE = "linux/amd64/libzstd-jni_dh-1.6.0-1.so"
SQLITE_NATIVE = "dh_sqlite/native/Linux/x86_64/libsqlitejdbc.so"
LZ4_NATIVE = "DistantHorizons/libraries/jpountz/util/linux/amd64/liblz4-java.so"
LINUX_BINARIES = {ZSTD_NATIVE, SQLITE_NATIVE, LZ4_NATIVE}
NATIVE_FILE = re.compile(r"\.(?:so(?:\.\d+)*|dll|dylib|jnilib|a|lib)$", re.I)
KNOWN_NATIVE = re.compile(r"(?:libzstd-jni|sqlitejdbc|liblz4-java|lz4-java\.dll)", re.I)

LANG = re.compile(r"^assets/(?:distanthorizons|lod)/lang/[^/]+\.(?:json|lang)$", re.I)
ENGLISH = re.compile(r"/en_us\.(?:json|lang)$", re.I)
BLAZE_SHADER = re.compile(r"^assets/distanthorizons/shaders/[^/]+/blaze/[^/]+$")
BLAZE_DEF = "com/seibel/distanthorizons/common/render/blaze/BlazeDhRenderApiDefinition.class"
DEFLATE_LEVEL = 9


def removed_directories(names, removed):
    """Find explicitly listed directories whose files were all stripped."""
    parents_of_removed = set()
    parents_of_retained = set()
    for name in names:
        if name.endswith("/"):
            continue
        parents = parents_of_removed if name in removed else parents_of_retained
        parent = name.rpartition("/")[0]
        while parent and parent not in parents:
            parents.add(parent)
            parent = parent.rpartition("/")[0]
    return {f"{parent}/" for parent in parents_of_removed - parents_of_retained} & names


def removed_payloads(archive, names, english):
    native = set()
    for name in names - LINUX_BINARIES:
        if NATIVE_FILE.search(name):
            if not KNOWN_NATIVE.search(name):
                raise SystemExit(f"Unknown native payload: {name}")
            native.add(name)

    # The Forge 1.12.2 Blaze renderer is an empty stub.
    blaze_stub = BLAZE_DEF in names and b"AbstractDhApiRenderDefinition" not in archive.read(BLAZE_DEF)
    categories = {
        "native": native,
        "locales": {name for name in names if LANG.fullmatch(name)} - english,
        "inactive_blaze_shaders": {name for name in names if BLAZE_SHADER.fullmatch(name)} if blaze_stub else set(),
        "documentation": names & {"sqlScripts/readme.md"},
    }
    categories["empty_directories"] = removed_directories(names, set().union(*categories.values()))
    return categories


def is_linux_x64_elf(data):
    return data[:6] == b"\x7fELF\x02\x01" and int.from_bytes(data[18:20], "little") == 62


def exported_symbols(path):
    output = subprocess.check_output(["nm", "-D", "--defined-only", str(path)], text=True)
    exports = set()
    for line in output.splitlines():
        columns = line.split()
        if columns:
            name = columns[-1].split("@")[0]
            if name.startswith(("Java_", "JNI_On", "ZSTD_", "ZDICT_", "zstd_java_")):
                exports.add(name)
    return exports


def verify_native(archive, replacement_paths, work):
    native_bytes = {}
    report = {}
    for name in sorted(LINUX_BINARIES):
        original = archive.read(name)
        if not is_linux_x64_elf(original):
            raise SystemExit(f"Invalid Linux x86-64 binary: {name}")
        packaged = original
        if name in replacement_paths:
            replacement_path = replacement_paths[name]
            packaged = replacement_path.read_bytes()
            if not is_linux_x64_elf(packaged) or packaged == original:
                raise SystemExit(f"Invalid or unmodified native replacement: {name}")
            original_path = work / f"original-{replacement_path.name}"
            original_path.write_bytes(original)
            required = exported_symbols(original_path)
            missing = required - exported_symbols(replacement_path)
            if not any(symbol.startswith("Java_") for symbol in required) or missing:
                raise SystemExit(f"JNI export mismatch for {name}. Missing: {sorted(missing)}")
        native_bytes[name] = packaged
        report[name] = {
            "original_sha256": hashlib.sha256(original).hexdigest(),
            "packaged_sha256": hashlib.sha256(packaged).hexdigest(),
        }
    return native_bytes, report


def package(jar, destination, replacement_paths):
    destination.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=destination) as temporary, zipfile.ZipFile(jar) as source:
        work = Path(temporary)
        names = set(source.namelist())
        if len(names) != len(source.infolist()) or source.testzip() is not None:
            raise SystemExit("Invalid input archive")
        if not LINUX_BINARIES <= names:
            raise SystemExit(f"Missing native binaries: {sorted(LINUX_BINARIES - names)}")
        if any(name.upper().startswith("META-INF/") and name.upper().endswith((".SF", ".RSA", ".DSA", ".EC")) for name in names):
            raise SystemExit("Signed input")
        english = {name for name in names if LANG.fullmatch(name) and ENGLISH.search(name)}
        if not any(name.lower() == "assets/distanthorizons/lang/en_us.lang" for name in english):
            raise SystemExit("Forge 1.12.2 English .lang missing")

        categories = removed_payloads(source, names, english)
        removed = set().union(*categories.values())
        retained = names - removed
        native_bytes, native_report = verify_native(source, replacement_paths, work)

        output = work / jar.name
        with zipfile.ZipFile(output, "w") as archive:
            archive.comment = source.comment
            for entry in source.infolist():
                name = entry.filename
                if name in retained:
                    data = native_bytes[name] if name in native_bytes else source.read(entry)
                    # Writing the original ZipInfo would overwrite the input's header offset.
                    archive.writestr(copy.copy(entry), data, compresslevel=DEFLATE_LEVEL)

        with zipfile.ZipFile(output) as archive:
            if set(archive.namelist()) != retained or len(archive.infolist()) != len(retained):
                raise SystemExit("Packaged archive entry list differs from expected")
            for name in retained:
                expected = native_bytes[name] if name in native_bytes else source.read(name)
                if archive.read(name) != expected:
                    raise SystemExit(f"Packaged entry differs from expected bytes: {name}")

        with output.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        report = {
            "removed": sorted(removed),
            "native": native_report,
            "removed_by_category": {
                key: {"count": len(entries), "uncompressed_bytes": sum(source.getinfo(name).file_size for name in entries)}
                for key, entries in categories.items()
            },
            "retained_english": sorted(english),
            "deflate_level": DEFLATE_LEVEL,
            "size_before": jar.stat().st_size,
            "size_after": output.stat().st_size,
            "sha256": digest,
        }
        report_contents = json.dumps(report, indent=2) + "\n"
        report_path = work / "linux-packaging.json"
        report_path.write_text(report_contents)
        output.replace(destination / output.name)
        report_path.replace(destination / report_path.name)
        print(report_contents, end="")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    parser.add_argument("zstd", type=Path, nargs="?")
    parser.add_argument("sqlite", type=Path, nargs="?")
    parser.add_argument("--keep-original-sqlite", action="store_true",
                        help="Replace only Zstd; retain the fingerprint-verified upstream SQLite")
    args = parser.parse_args()
    if args.keep_original_sqlite:
        if args.zstd is None or args.sqlite is not None:
            parser.error("--keep-original-sqlite requires only the Zstd replacement directory")
    elif (args.zstd is None) != (args.sqlite is None):
        parser.error("Pass both native replacement directories or leave both blank")
    jars = list(args.source.glob("*.jar"))
    if len(jars) != 1:
        parser.error(f"Expected one input JAR, found {len(jars)}")
    replacement_paths = {}
    if args.zstd is not None:
        replacement_paths[ZSTD_NATIVE] = args.zstd / Path(ZSTD_NATIVE).name
    if args.sqlite is not None:
        replacement_paths[SQLITE_NATIVE] = args.sqlite / Path(SQLITE_NATIVE).name
    package(jars[0], args.destination, replacement_paths)


if __name__ == "__main__":
    main()
