"""Rebuild the native APK. Only the public v2 signature block is distributed."""
from pathlib import Path
import hashlib
import json
import os
import struct
import subprocess
import sys
import tempfile
import zipfile

SOURCE = Path(__file__).resolve().parent
SDK = Path(os.environ["ANDROID_HOME"])
JDK = Path(os.environ["JAVA_HOME"]) / "bin"
TOOLS = SDK / "build-tools" / "35.0.0"
PLATFORM = SDK / "platforms" / "android-35" / "android.jar"
EXE = ".exe" if os.name == "nt" else ""

def run(*args):
    subprocess.run(list(map(str, args)), check=True)

def canonical_zip(path, entries):
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_STORED) as archive:
        for name, data in sorted(entries.items()):
            entry = zipfile.ZipInfo(name, (2000, 1, 1, 0, 0, 0))
            entry.create_system = 0
            entry.external_attr = 32
            archive.writestr(entry, data)

def compile_apk(root, output):
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        classes, dex, generated = [work / name for name in ("classes", "dex", "generated")]
        for folder in (classes, dex, generated):
            folder.mkdir()
        aapt = TOOLS / ("aapt2" + EXE)
        res = []
        if (root / "res").exists():
            run(aapt, "compile", "--dir", "res", "-o", work / "resources.zip")
            res.append(work / "resources.zip")
        run(aapt, "link", "-I", PLATFORM, "--manifest", "AndroidManifest.xml", "--java", generated,
            "-o", work / "base.apk", *res)
        sources = sorted((root / "src").rglob("*.java")) + sorted(generated.rglob("*.java"))
        run(JDK / ("javac" + EXE), "-encoding", "UTF-8", "-g:none", "-source", "8", "-target", "8",
            "-bootclasspath", str(TOOLS / "core-lambda-stubs.jar") + os.pathsep + str(PLATFORM), "-classpath", PLATFORM, "-d", classes, *sources)
        canonical_zip(work / "classes.jar", {f.relative_to(classes).as_posix(): f.read_bytes()
                                             for f in classes.rglob("*.class")})
        run(JDK / ("java" + EXE), "-cp", TOOLS / "lib/d8.jar", "com.android.tools.r8.D8",
            "--release", "--min-api", "33", "--lib", PLATFORM, "--output", dex, work / "classes.jar")
        with zipfile.ZipFile(work / "base.apk") as base:
            parts = {name: base.read(name) for name in base.namelist()}
        for name in ("CormorantGaramond-Italic.ttf","OFL.txt","THIRD_PARTY_NOTICES.txt"):
            asset=root/"assets"/name
            if asset.is_file():parts["assets/"+name]=asset.read_bytes()
        parts["classes.dex"] = (dex / "classes.dex").read_bytes()
        canonical_zip(work / "canonical.apk", parts)
        run(TOOLS / ("zipalign" + EXE), "-f", "4", work / "canonical.apk", output)

def hash_of(data):
    return hashlib.sha256(data).hexdigest()

def apply_public_signature(unsigned, proof):
    if hash_of(unsigned) != proof["unsigned_sha256"]:
        raise ValueError("Compiled APK differs from the original unsigned build")
    block = (SOURCE / "signature.v2").read_bytes()
    # apksigner page-aligns the signing block by padding the local-file area.
    eocd = unsigned.rindex(b"PK\x05\x06")
    central = struct.unpack_from("<I", unsigned, eocd + 16)[0]
    added = b"\0" * proof["pad"] + block
    signed = bytearray(unsigned[:central] + added + unsigned[central:])
    struct.pack_into("<I", signed, eocd + len(added) + 16, central + len(added))
    if hash_of(signed) != proof["signed_sha256"]:
        raise ValueError("Signed APK differs from the expected release")
    return signed

if __name__ == "__main__":
    os.chdir(SOURCE)
    output = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else SOURCE / "Black-Bubble-Reader-0.3.35.apk"
    with tempfile.TemporaryDirectory() as directory:
        unsigned = Path(directory) / "unsigned.apk"
        compile_apk(SOURCE, unsigned)
        signed = apply_public_signature(unsigned.read_bytes(), json.loads((SOURCE / "release.json").read_text()))
        output.write_bytes(signed)
    run(JDK / ("java" + EXE), "-jar", TOOLS / "lib/apksigner.jar", "verify", "--verbose", output)
    print(hash_of(signed), output.name)
