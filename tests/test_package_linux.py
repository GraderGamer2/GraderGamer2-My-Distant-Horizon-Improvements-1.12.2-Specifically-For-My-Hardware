import json, pathlib, subprocess, sys, tempfile, unittest, zipfile
SCRIPT=pathlib.Path(__file__).resolve().parents[1]/"scripts/package-linux.py"
KEEP=["linux/amd64/libzstd-jni_dh-1.6.0-1.so","dh_sqlite/native/Linux/x86_64/libsqlitejdbc.so","DistantHorizons/libraries/jpountz/util/linux/amd64/liblz4-java.so"]
class PackagingTest(unittest.TestCase):
    def test_stripped_entry_offsets_do_not_mutate_source(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d); src=root/"src"; src.mkdir()
            jar=src/"DistantHorizons-3.4.1-1.12.2-forge.jar"
            elf=bytearray(64); elf[:6]=b"\x7fELF\x02\x01"; elf[18:20]=(62).to_bytes(2,"little")
            removed="win/amd64/libzstd-jni_dh-1.6.0-1.dll"
            entries={KEEP[0]:bytes(elf),removed:b"non-linux"*1000,"some/package/Test.class":b"example-class",KEEP[1]:bytes(elf),KEEP[2]:bytes(elf),"META-INF/MANIFEST.MF":b"Manifest-Version: 1.0\n"}
            with zipfile.ZipFile(jar,"w",compression=zipfile.ZIP_DEFLATED) as z:
                for n,b in entries.items(): z.writestr(n,b)
            original=jar.read_bytes()
            subprocess.run([sys.executable,str(SCRIPT),str(src),str(root/"out")],check=True,capture_output=True)
            self.assertEqual(jar.read_bytes(),original)
            with zipfile.ZipFile(root/"out"/jar.name) as z:
                self.assertEqual(set(z.namelist()),set(entries)-{removed})
                for n in z.namelist():self.assertEqual(z.read(n),entries[n])
                self.assertIsNone(z.testzip())
            report=json.loads((root/"out/linux-packaging.json").read_text())
            self.assertEqual(report["removed"],[removed])
if __name__=="__main__":unittest.main()
