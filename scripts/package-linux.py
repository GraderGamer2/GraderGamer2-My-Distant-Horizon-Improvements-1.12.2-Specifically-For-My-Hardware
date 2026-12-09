#!/usr/bin/env python3
import copy,hashlib,json,pathlib,re,subprocess,sys,tempfile,zipfile
source,out=map(pathlib.Path,sys.argv[1:3])
out.mkdir(parents=True,exist_ok=True)
jars=list(source.glob("*.jar"))
assert len(jars)==1,jars
jar=jars[0]
keep={
"linux/amd64/libzstd-jni_dh-1.6.0-1.so",
"dh_sqlite/native/Linux/x86_64/libsqlitejdbc.so",
"DistantHorizons/libraries/jpountz/util/linux/amd64/liblz4-java.so",
}
replacements={}
if len(sys.argv)==5:
    replacements={ "linux/amd64/libzstd-jni_dh-1.6.0-1.so":pathlib.Path(sys.argv[3])/"libzstd-jni_dh-1.6.0-1.so",
    "dh_sqlite/native/Linux/x86_64/libsqlitejdbc.so":pathlib.Path(sys.argv[4])/"libsqlitejdbc.so"}
def sha(b):return hashlib.sha256(b).hexdigest()
def elf(b):return b[:6]==b"\x7fELF\x02\x01" and int.from_bytes(b[18:20],"little")==62
def symbols(path):
    s=subprocess.check_output(["nm","-D","--defined-only",str(path)],text=True)
    return {l.split()[-1].split("@")[0] for l in s.splitlines() if l.split() and l.split()[-1].startswith(("Java_","JNI_On","ZSTD_","ZDICT_","zstd_java_"))}
LANG = re.compile(r"^assets/(?:distanthorizons|lod)/lang/[^/]+\.(?:json|lang)$", re.I)
ENGLISH = re.compile(r"/en_us\.(?:json|lang)$", re.I)
BLAZE_SHADER = re.compile(r"^assets/distanthorizons/shaders/[^/]+/blaze/[^/]+$")
BLAZE_DEF = "com/seibel/distanthorizons/common/render/blaze/BlazeDhRenderApiDefinition.class"
report={"removed":[],"native":{},"removed_by_category":{}}
with tempfile.TemporaryDirectory() as tmp,zipfile.ZipFile(jar) as zin:
    names=set(zin.namelist())
    assert keep<=names
    assert len(names)==len(zin.infolist()) and zin.testzip() is None, 'Invalid input archive'
    assert not any(n.upper().startswith("META-INF/") and n.upper().endswith((".SF",".RSA",".DSA",".EC")) for n in names),"Signed input"
    removed=set()
    locales = {n for n in names if LANG.fullmatch(n)}
    english = {n for n in locales if ENGLISH.search(n)}
    assert any(n.lower()=="assets/distanthorizons/lang/en_us.lang" for n in english), "Forge 1.12.2 English .lang missing"
    removed_locales = locales-english
    # Forge112 compiles an empty BlazeDhRenderApiDefinition stub. Do not remove
    # its shader resources if this condition changes in a future upstream.
    blaze_stub = BLAZE_DEF in names and b"AbstractDhApiRenderDefinition" not in zin.read(BLAZE_DEF)
    removed_blaze = {n for n in names if BLAZE_SHADER.fullmatch(n)} if blaze_stub else set()
    # Documentation only; executable SQL scripts and scriptList.txt stay intact.
    removed_docs = names & {"sqlScripts/readme.md"}
    removed.update(removed_locales | removed_blaze | removed_docs)
    removed_native=set()
    for n in names:
        if n.endswith("/"):continue
        if re.search(r"\.(?:so(?:\.\d+)*|dll|dylib|jnilib|a|lib)$",n,re.I):
            if n in keep:continue
            # Strip known platform payloads only. Unknown library paths require review.
            if re.search(r"(?:libzstd-jni|sqlitejdbc|liblz4-java|lz4-java\.dll)",n,re.I):removed_native.add(n)
            else:raise SystemExit("Unknown native payload: "+n)
    removed.update(removed_native)
    # Remove directory entries only if every original file beneath them was stripped.
    files={n for n in names if not n.endswith("/")}
    removed_dirs={n for n in names if n.endswith("/") and any(f.startswith(n) for f in files)
                  and all(f in removed for f in files if f.startswith(n))}
    removed.update(removed_dirs)
    report["removed_by_category"]={k:{"count":len(v),"uncompressed_bytes":sum(zin.getinfo(n).file_size for n in v)}
        for k,v in {"native":removed_native,"locales":removed_locales,"inactive_blaze_shaders":removed_blaze,
                    "documentation":removed_docs,"empty_directories":removed_dirs}.items()}
    report["retained_english"]=sorted(english)
    for n in keep:
        original=zin.read(n)
        assert elf(original),n
        new=original
        if n in replacements:
            path=replacements[n]
            old=pathlib.Path(tmp)/path.name
            old.write_bytes(original);new=path.read_bytes()
            assert elf(new) and original!=new,n
            required=symbols(old)
            assert any(x.startswith("Java_") for x in required),n
            assert required<=symbols(path),(n,sorted(required-symbols(path)))
        report["native"][n]={"original_sha256":sha(original),"packaged_sha256":sha(new)}
    report["removed"]=sorted(removed)
    with zipfile.ZipFile(out/jar.name,"w") as zout:
        zout.comment=zin.comment
        for entry in zin.infolist():
            n=entry.filename
            if n in removed:continue
            zout.writestr(copy.copy(entry),replacements[n].read_bytes() if n in replacements else zin.read(n))
    with zipfile.ZipFile(out/jar.name) as z:
        assert z.testzip() is None and set(z.namelist())==names-removed and len(z.namelist())==len(names-removed)
        assert all(z.read(n)==zin.read(n) for n in names-removed-replacements.keys())
        assert {n for n in z.namelist() if LANG.fullmatch(n)}==english
        assert not any(n in z.namelist() for n in removed_blaze)
        assert all(z.read(n)==zin.read(n) for n in english)
report["size_before"]=jar.stat().st_size
report["size_after"]=(out/jar.name).stat().st_size
report["sha256"]=sha((out/jar.name).read_bytes())
(out/"linux-packaging.json").write_text(json.dumps(report,indent=2)+"\n")
print(json.dumps(report,indent=2))
