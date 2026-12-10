import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile


SCRIPT = Path(__file__).resolve().parents[1] / "scripts/package-linux.py"
JAR = "DistantHorizons-3.4.1-1.12.2-forge.jar"
LINUX_BINARIES = (
    "linux/amd64/libzstd-jni_dh-1.6.0-1.so",
    "dh_sqlite/native/Linux/x86_64/libsqlitejdbc.so",
    "DistantHorizons/libraries/jpountz/util/linux/amd64/liblz4-java.so",
)
ENGLISH = "assets/distanthorizons/lang/en_us.lang"
BLAZE_STUB = "com/seibel/distanthorizons/common/render/blaze/BlazeDhRenderApiDefinition.class"


class PackagingTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        root = Path(temporary.name)
        self.source = root / "source"
        self.source.mkdir()
        self.output = root / "out"
        elf = bytearray(64)
        elf[:6] = b"\x7fELF\x02\x01"
        elf[18:20] = (62).to_bytes(2, "little")
        self.required = {name: bytes(elf) for name in LINUX_BINARIES}
        self.required[ENGLISH] = b"dh.title=Distant Horizons\n"

    def write_jar(self, entries):
        with zipfile.ZipFile(self.source / JAR, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for name, data in entries.items():
                archive.writestr(name, data)

    def package(self, entries):
        self.write_jar(entries)
        source = self.source / JAR
        original = source.read_bytes()
        subprocess.run([sys.executable, str(SCRIPT), str(self.source), str(self.output)], check=True, capture_output=True)
        self.assertEqual(source.read_bytes(), original)
        with zipfile.ZipFile(self.output / JAR) as archive:
            self.assertIsNone(archive.testzip())
            packaged = {name: archive.read(name) for name in archive.namelist()}
        report = json.loads((self.output / "linux-packaging.json").read_text())
        return packaged, report

    def test_stripped_entry_offsets_do_not_mutate_source(self):
        removed = "win/amd64/libzstd-jni_dh-1.6.0-1.dll"
        keep = {
            **self.required,
            "some/package/Test.class": b"example-class",
            "META-INF/MANIFEST.MF": b"Manifest-Version: 1.0\n",
        }
        packaged, report = self.package({removed: b"non-linux" * 1000, **keep})
        self.assertEqual(packaged, keep)
        self.assertEqual(report["removed"], [removed])

    def test_english_and_inactive_resources_only(self):
        keep = {
            **self.required,
            "assets/distanthorizons/lang/en_us.json": b'{"dh.title":"Distant Horizons"}',
            BLAZE_STUB: b"stub",
            "assets/distanthorizons/shaders/terrain/gl/frag.frag": b"GL shader",
            "assets/distanthorizons/textures/clouds.png": b"texture",
            "sqlScripts/scriptList.txt": b"list",
            "sqlScripts/0010-sqlite-createInitialDataTables.sql": b"SQL",
            "LICENSE.txt": b"license",
            "assets/othermod/lang/fr_fr.lang": b"other namespace",
        }
        shader = "assets/distanthorizons/shaders/terrain/blaze/frag.fsh"
        removed = {
            "assets/distanthorizons/lang/fr_fr.lang": b"French",
            "assets/distanthorizons/lang/en_gb.lang": b"British",
            "assets/distanthorizons/lang/zh_cn.json": b"Chinese",
            shader: b"inactive shader",
            "sqlScripts/readme.md": b"docs",
        }
        packaged, report = self.package({**keep, **removed})
        self.assertEqual(packaged, keep)
        self.assertEqual(report["removed_by_category"]["locales"]["count"], 3)

        keep[BLAZE_STUB] = b"AbstractDhApiRenderDefinition"
        packaged, _ = self.package({**keep, **removed})
        self.assertEqual(packaged[shader], removed[shader])

    def test_removes_only_directories_emptied_by_filtering(self):
        keep = {
            **self.required,
            "linux/": b"",
            "linux/amd64/": b"",
            "empty/": b"",
        }
        removed = {
            "linux/arm64/": b"",
            "linux/arm64/libzstd-jni_dh-1.6.0-1.so": b"other architecture",
        }
        packaged, report = self.package({**keep, **removed})
        self.assertEqual(packaged, keep)
        self.assertEqual(report["removed_by_category"]["empty_directories"]["count"], 1)

    def test_explicit_zstd_only_mode_retains_sqlite(self):
        self.write_jar(self.required)
        replacements = self.source.parent / "zstd"
        replacements.mkdir()
        source = self.source.parent / "native.c"
        source.write_text("void Java_test_method(void) {}\n")
        library = replacements / Path(LINUX_BINARIES[0]).name
        subprocess.run(["cc", "-shared", "-fPIC", str(source), "-o", str(library)], check=True)
        # Use a valid original export set for the actual replacement check.
        original = self.source.parent / "original.so"
        source.write_text("void Java_test_method(void) { volatile int x = 1; (void)x; }\n")
        subprocess.run(["cc", "-shared", "-fPIC", str(source), "-o", str(original)], check=True)
        entries = {**self.required, LINUX_BINARIES[0]: original.read_bytes()}
        self.write_jar(entries)
        subprocess.run([sys.executable, str(SCRIPT), str(self.source), str(self.output),
                        str(replacements), "--keep-original-sqlite"], check=True, capture_output=True)
        with zipfile.ZipFile(self.output / JAR) as archive:
            self.assertEqual(archive.read(LINUX_BINARIES[0]), library.read_bytes())
            self.assertEqual(archive.read(LINUX_BINARIES[1]), entries[LINUX_BINARIES[1]])
        report = json.loads((self.output / "linux-packaging.json").read_text())
        sqlite = report["native"][LINUX_BINARIES[1]]
        self.assertEqual(sqlite["original_sha256"], sqlite["packaged_sha256"])

    def test_unknown_native_blocks_publication(self):
        self.write_jar({**self.required, "native/mystery.so": b"unknown"})
        result = subprocess.run([sys.executable, str(SCRIPT), str(self.source), str(self.output)], capture_output=True, text=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Unknown native payload: native/mystery.so", result.stderr)
        self.assertFalse((self.output / JAR).exists())


if __name__ == "__main__":
    unittest.main()
