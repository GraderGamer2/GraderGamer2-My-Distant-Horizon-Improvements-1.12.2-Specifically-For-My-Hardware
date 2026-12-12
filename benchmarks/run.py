#!/usr/bin/env python3
"""Run DH 3.4.1 section benchmarks and a cross-JAR database round trip on Linux."""

import argparse
import csv
from contextlib import ExitStack
import hashlib
import os
from pathlib import Path
import statistics
import subprocess
import sys
import tempfile
from urllib.request import urlopen


HERE = Path(__file__).resolve().parent
SNAPSHOT = "5d9bd2179e7051f7e8489060cc770c43227e0674"
WRAPPERS = Path("coreSubProjects/core/src/test/java/testItems/wrappers")
DEPENDENCIES = {
    "com.google.guava:failureaccess:1.0.1": "a171ee4c734dd2da837e4b16be9df4661afab72a41adaf31eb84dfdaf936ca26",
    "com.google.guava:guava:31.1-jre": "a42edc9cab792e39fe39bb94f3fca655ed157ff87a8af78e1d6ba5b07c4a00ab",
    "org.apache.logging.log4j:log4j-api:2.23.1": "92ec1fd36ab3bc09de6198d2d7c0914685c0f7127ea931acc32fd2ecdd82ea89",
    "org.apache.logging.log4j:log4j-core:2.23.1": "7079368005fc34f56248f57f8a8a53361c3a53e9007d556dbc66fc669df081b5",
    "io.netty:netty-buffer:4.1.9.Final": "84795e6d84c0d114c448f19b5ba5889500169e0e5dc1a2a2338391202bf593e1",
    "io.netty:netty-common:4.1.9.Final": "b7d23170ae6d04819e520a38129a88d63e806e2357d09555a457ad8ac491d6fc",
    "org.slf4j:slf4j-api:1.7.36": "d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0",
}
TASKS = ("sky", "overhangs", "fresh", "leaf", "replay", "parent", "encode", "decode", "database")
FIELDS = ("run", "build", "task", "mean_ms", "median_ms", "p95_ms", "thread_bytes_per_op",
          "digest", "replay_changes", "warmup", "samples", "sha256")


def dependencies(directory):
    directory.mkdir(exist_ok=True, parents=True)
    paths = []
    for coordinate, expected in DEPENDENCIES.items():
        group, artifact, version = coordinate.split(":")
        filename = f"{artifact}-{version}.jar"
        path = directory / filename
        if not path.is_file():
            url = f"https://repo.maven.apache.org/maven2/{group.replace('.', '/')}/{artifact}/{version}/{filename}"
            with urlopen(url, timeout=60) as response:
                payload = response.read()
            if hashlib.sha256(payload).hexdigest() != expected:
                raise ValueError(f"Dependency checksum failed for {filename}")
            path.write_bytes(payload)
        if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
            raise ValueError(f"Incorrect cached dependency {path}")
        paths.append(str(path.resolve()))
    return os.pathsep.join(paths)


def compile_benchmarks(work, jar, deps, source):
    for name in ("TestBiomeWrapper.java", "TestBlockStateWrapper.java"):
        rel = WRAPPERS / name
        contents = (source / rel).read_bytes() if source else subprocess.check_output(
            ["git", "show", f"{SNAPSHOT}:{rel}"], cwd=HERE)
        (work / name).write_bytes(contents)
    for name in ("TerrainBenchmark.java", "StorageInterop.java"):
        text = (HERE / name).read_text()
        (work / name).write_text(text.replace("it.unimi.dsi.", "DistantHorizons.libraries.unimi.dsi."))
    subprocess.run(["javac", "-proc:none", "-cp", f"{jar}:{deps}", "-d", str(work),
                    *sorted(work.glob("*.java"))], check=True)


def java_command(work, jar, deps, main, args, *extra, options=()):
    return [
        "taskset", "-c", str(args.cpu), "java", "--enable-native-access=ALL-UNNAMED",
        "-Xms1g", "-Xmx1g", "-XX:ActiveProcessorCount=1", "-XX:+UseSerialGC",
        *options, f"-Dwarmup={args.warmup}", f"-Dsamples={args.samples}",
        "-cp", f"{work}:{jar}:{deps}", main, *extra,
    ]


def launch(work, jar, deps, main, args, *extra):
    command = java_command(work, jar, deps, main, args, *extra)
    run = subprocess.run(command, cwd=work, capture_output=True, text=True)
    if run.returncode:
        raise RuntimeError(run.stdout + run.stderr)
    return run.stdout.splitlines()


def orders(labels, count):
    # Rotate the order of the four primary builds and reverse the two middle comparisons.
    if len(labels) == 4:
        cycle = [(1, 3, 0, 2), (3, 2, 1, 0), (2, 0, 3, 1), (1, 2, 0, 3), (0, 1, 2, 3)]
        for i in range(count):
            yield [labels[j] for j in cycle[i % len(cycle)]]
    else:
        for i in range(count):
            offset = i % len(labels)
            yield labels[offset:] + labels[:offset]


def wait_for(process, kind, name):
    for line in process.stdout:
        fields = line.rstrip().split(",")
        if fields[0] == kind:
            if fields[1] != name:
                raise ValueError(f"Expected {name}, got {line}")
            return fields[2:]
        if fields[0] in ("WARMUP", "BLOCK", "RESULT"):
            raise ValueError(f"Expected {kind} for {name}, got {line}")
    raise RuntimeError(f"Benchmark exited before {kind} for {name}")


def signal_turn(process):
    process.stdin.write("1")
    process.stdin.flush()


def interleave(work, jars, deps, args, writer, sums):
    """Alternate small blocks in warmed JVMs pinned to one CPU, with blocking compilation."""
    options = ("-Xbatch", f"-Dblocks={args.blocks}")
    labels = list(jars)
    digests = {}
    for run in range(1, args.rounds + 1):
        with ExitStack() as stack:
            processes = {}
            for label, jar in jars.items():
                command = java_command(work, jar, deps, "TerrainBenchmark", args, options=options)
                proc = stack.enter_context(subprocess.Popen(command, cwd=work, text=True,
                        stdin=subprocess.PIPE, stdout=subprocess.PIPE))
                stack.callback(proc.kill)
                processes[label] = proc
            for task in TASKS:
                print(f"Round {run}, {task}", file=sys.stderr)
                for proc in processes.values():
                    wait_for(proc, "WARMUP", task)
                for proc in processes.values():
                    signal_turn(proc)
                    wait_for(proc, "BLOCK", task)
                for index in range(args.blocks):
                    offset = index % len(labels)
                    for label in labels[offset:] + labels[:offset]:
                        proc = processes[label]
                        signal_turn(proc)
                        fields = wait_for(proc, "RESULT", task)
                        if index + 1 < args.blocks:
                            wait_for(proc, "BLOCK", task)
                        if fields[-1] != digests.setdefault(task, fields[-1]):
                            raise ValueError(f"{task} output differs on {label}")
                        writer.writerow([run, index + 1, label, task, *fields, args.warmup,
                                         args.samples, sums[label]])
                    sys.stdout.flush()
            for label, proc in processes.items():
                tail = proc.stdout.read()
                if proc.wait() or tail.strip():
                    raise RuntimeError(f"Unexpected termination of {label} {tail}")


def run_comparison(work, jars, args, writer):
    deps = dependencies(args.deps)
    compile_benchmarks(work, next(iter(jars.values())), deps, args.source)
    if args.interop:
        for index, (name, jar) in enumerate(jars.items()):
            fixture = work / f"fixture-{index}.sqlite"
            launch(work, jar, deps, "StorageInterop", args, "write", fixture)
            for other, reader in jars.items():
                lines = launch(work, reader, deps, "StorageInterop", args, "read", fixture)
                if sum(line.startswith("PASS read ") for line in lines) != 4:
                    raise ValueError(f"Storage verification failed for {name} to {other}")
                print(f"Database verified from {name} to {other}", file=sys.stderr)
    sums = {label: hashlib.sha256(jar.read_bytes()).hexdigest() for label, jar in jars.items()}
    if args.blocks:
        return interleave(work, jars, deps, args, writer, sums)
    medians = {(label, task): [] for label in jars for task in TASKS}
    digests = {}
    for run, order in enumerate(orders(list(jars), args.rounds), 1):
        for label in order:
            print(f"Run {run} / {args.rounds}   {label}", file=sys.stderr)
            lines = launch(work, jars[label], deps, "TerrainBenchmark", args)
            changes, = [s.split(",")[1] for s in lines if s.startswith("REPLAY_CHANGES,")]
            rows = [s.split(",")[1:] for s in lines if s.startswith("RESULT,")]
            if tuple(row[0] for row in rows) != TASKS:
                raise ValueError(f"Incomplete benchmark for {label}")
            for row in rows:
                task, mean, median, p95, allocation, digest = row
                if digest != digests.setdefault(task, digest):
                    raise ValueError(f"{task} output differs on {label}")
                medians[label, task].append(float(median))
                writer.writerow([run, label, *row, changes if task == "replay" else "",
                                 args.warmup, args.samples, sums[label]])
            sys.stdout.flush()
    for task in TASKS:
        print(task, *(f"{label} {statistics.median(medians[label, task]):.3f} ms" for label in jars),
              file=sys.stderr)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jars", metavar="LABEL=JAR", nargs="+")
    parser.add_argument("--source", type=Path, help="unpacked pinned upstream source")
    parser.add_argument("--deps", type=Path, default=HERE / "deps", help="local Maven dependency cache")
    parser.add_argument("--cpu", type=int, default=min(os.sched_getaffinity(0)))
    parser.add_argument("--rounds", type=int, default=5)
    parser.add_argument("--warmup", type=int, default=120)
    parser.add_argument("--samples", type=int, default=180)
    parser.add_argument("--blocks", type=int, default=0,
                        help="alternate N timed blocks per task between warmed JVMs with -Xbatch")
    parser.add_argument("--interop", action="store_true", help="verify databases written by every build first")
    args = parser.parse_args()
    if args.blocks < 0 or min(args.rounds, args.samples, args.warmup) < 1 or args.samples % 2 or args.warmup % 2:
        parser.error("use positive counts with even warmup and sample iterations")
    jars = {}
    for spec in args.jars:
        label, sep, path = spec.partition("=")
        if not sep or not label.isalnum() or label in jars or not Path(path).is_file():
            parser.error(f"Expected a unique alphanumeric LABEL=JAR, got {spec!r}")
        jars[label] = Path(path).resolve()
    writer = csv.writer(sys.stdout, lineterminator="\n")
    if args.blocks:
        writer.writerow(["run", "block", *FIELDS[1:8], *FIELDS[9:]])
    else:
        writer.writerow(FIELDS)
    with tempfile.TemporaryDirectory(prefix="dh-section-test-") as tmp:
        run_comparison(Path(tmp), jars, args, writer)


if __name__ == "__main__":
    main()
