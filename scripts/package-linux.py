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
report={"removed":[],"native":{}}
with tempfile.TemporaryDirectory() as tmp,zipfile.ZipFile(jar) as zin:
    names=set(zin.namelist())
    assert keep<=names
    assert len(names)==len(zin.infolist()) and zin.testzip() is None, 'Invalid input archive'
    assert not any(n.upper().startswith("META-INF/") and n.upper().endswith((".SF",".RSA",".DSA",".EC")) for n in names),"Signed input"
    removed=set()
    for n in names:
        if n.endswith("/"):continue
        if re.search(r"\.(?:so(?:\.\d+)*|dll|dylib|jnilib|a|lib)$",n,re.I):
            if n in keep:continue
            # Strip known platform payloads only. Unknown library paths require review.
            if re.search(r"(?:libzstd-jni|sqlitejdbc|liblz4-java|lz4-java\.dll)",n,re.I):removed.add(n)
            else:raise SystemExit("Unknown native payload: "+n)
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
report["size_before"]=jar.stat().st_size
report["size_after"]=(out/jar.name).stat().st_size
report["sha256"]=sha((out/jar.name).read_bytes())
(out/"linux-packaging.json").write_text(json.dumps(report,indent=2)+"\n")
print(json.dumps(report,indent=2))
