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
            entries={KEEP[0]:bytes(elf),removed:b"non-linux"*1000,"some/package/Test.class":b"example-class",KEEP[1]:bytes(elf),KEEP[2]:bytes(elf),"META-INF/MANIFEST.MF":b"Manifest-Version: 1.0\n","assets/distanthorizons/lang/en_us.lang":b"dh.title=Distant Horizons\n"}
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
    def test_english_and_inactive_resources_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d); src=root/"src"; src.mkdir()
            jar=src/"DistantHorizons-3.4.1-1.12.2-forge.jar"
            elf=bytearray(64); elf[:6]=b"\x7fELF\x02\x01"; elf[18:20]=(62).to_bytes(2,"little")
            stub="com/seibel/distanthorizons/common/render/blaze/BlazeDhRenderApiDefinition.class"
            english="assets/distanthorizons/lang/en_us.lang"
            eng_json="assets/distanthorizons/lang/en_us.json"
            keep_entries={n:bytes(elf) for n in KEEP}
            keep_entries.update({english:b"dh.title=Distant Horizons\n",eng_json:b'{"dh.title":"Distant Horizons"}',
                stub:b"stub","assets/distanthorizons/shaders/terrain/gl/frag.frag":b"GL shader",
                "assets/distanthorizons/textures/clouds.png":b"texture","sqlScripts/scriptList.txt":b"list",
                "sqlScripts/0010-sqlite-createInitialDataTables.sql":b"SQL","LICENSE.txt":b"license",
                "assets/othermod/lang/fr_fr.lang":b"other namespace"})
            remove_entries={"assets/distanthorizons/lang/fr_fr.lang":b"French",
                "assets/distanthorizons/lang/en_gb.lang":b"British",
                "assets/distanthorizons/lang/zh_cn.json":b"Chinese",
                "assets/distanthorizons/shaders/terrain/blaze/frag.fsh":b"inactive shader",
                "sqlScripts/readme.md":b"docs"}
            with zipfile.ZipFile(jar,"w") as z:
                for n,b in {**keep_entries,**remove_entries}.items():z.writestr(n,b)
            subprocess.run([sys.executable,str(SCRIPT),str(src),str(root/"out")],check=True,capture_output=True)
            with zipfile.ZipFile(root/"out"/jar.name) as z:
                self.assertEqual(set(z.namelist()),set(keep_entries))
                for n,b in keep_entries.items(): self.assertEqual(z.read(n),b)
            report=json.loads((root/"out/linux-packaging.json").read_text())
            self.assertEqual(report["removed_by_category"]["locales"]["count"],3)
            # A full modern Blaze renderer must keep its shaders.
            keep_entries[stub]=b"AbstractDhApiRenderDefinition"
            with zipfile.ZipFile(jar,"w") as z:
                for n,b in {**keep_entries,**remove_entries}.items():z.writestr(n,b)
            subprocess.run([sys.executable,str(SCRIPT),str(src),str(root/"out")],check=True,capture_output=True)
            with zipfile.ZipFile(root/"out"/jar.name) as z:
                self.assertIn("assets/distanthorizons/shaders/terrain/blaze/frag.fsh",z.namelist())
if __name__=="__main__":unittest.main()
