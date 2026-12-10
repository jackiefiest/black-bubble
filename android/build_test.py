"""Build a separately-installable Black Bubble Reader test APK from this fork.\nGitHub Actions trigger marker: 2026-12-10.\n"""
from pathlib import Path
import hashlib
import os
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
TEST_PACKAGE = "app.blackbubble.reader.test"
SOURCE_PACKAGE = "app.blackbubble.reader"
KEY_ALIAS = "blackbubble-test"
KEY_PASSWORD = "blackbubble-test"

def run(*args):
    subprocess.run(list(map(str, args)), check=True)

def canonical_zip(path, entries):
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_STORED) as archive:
        for name, data in sorted(entries.items()):
            entry = zipfile.ZipInfo(name, (2000, 1, 1, 0, 0, 0))
            entry.create_system = 0
            entry.external_attr = 32
            archive.writestr(entry, data)

def test_manifest(work):
    text = (SOURCE / "AndroidManifest.xml").read_text(encoding="utf-8")
    text = text.replace('android:versionCode="36"', 'android:versionCode="900036"')
    text = text.replace('android:versionName="0.3.36"', 'android:versionName="0.3.36-test1"')
    text = text.replace('android:label="Black Bubble Reader"', 'android:label="Black Bubble Reader Test"')
    path = work / "AndroidManifest.xml"
    path.write_text(text, encoding="utf-8")
    return path

def compile_apk(root, output):
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        classes, dex, generated = [work / name for name in ("classes", "dex", "generated")]
        for folder in (classes, dex, generated):
            folder.mkdir()

        aapt = TOOLS / ("aapt2" + EXE)
        manifest = test_manifest(work)
        res = []
        if (root / "res").exists():
            run(aapt, "compile", "--dir", root / "res", "-o", work / "resources.zip")
            res.append(work / "resources.zip")

        run(
            aapt, "link",
            "-I", PLATFORM,
            "--manifest", manifest,
            "--java", generated,
            "--custom-package", SOURCE_PACKAGE,
            "--rename-manifest-package", TEST_PACKAGE,
            "--debug-mode",
            "-o", work / "base.apk",
            *res
        )

        sources = sorted((root / "src").rglob("*.java")) + sorted(generated.rglob("*.java"))
        run(
            JDK / ("javac" + EXE),
            "-encoding", "UTF-8",
            "-g:none",
            "-source", "8",
            "-target", "8",
            "-bootclasspath", str(TOOLS / "core-lambda-stubs.jar") + os.pathsep + str(PLATFORM),
            "-classpath", PLATFORM,
            "-d", classes,
            *sources
        )

        canonical_zip(
            work / "classes.jar",
            {f.relative_to(classes).as_posix(): f.read_bytes() for f in classes.rglob("*.class")}
        )

        run(
            JDK / ("java" + EXE),
            "-cp", TOOLS / "lib/d8.jar",
            "com.android.tools.r8.D8",
            "--release",
            "--min-api", "33",
            "--lib", PLATFORM,
            "--output", dex,
            work / "classes.jar"
        )

        with zipfile.ZipFile(work / "base.apk") as base:
            parts = {name: base.read(name) for name in base.namelist()}

        for name in ("CormorantGaramond-Italic.ttf", "OFL.txt", "THIRD_PARTY_NOTICES.txt"):
            asset = root / "assets" / name
            if asset.is_file():
                parts["assets/" + name] = asset.read_bytes()

        parts["classes.dex"] = (dex / "classes.dex").read_bytes()
        canonical_zip(work / "canonical.apk", parts)
        run(TOOLS / ("zipalign" + EXE), "-f", "4", work / "canonical.apk", output)

def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

if __name__ == "__main__":
    os.chdir(SOURCE)
    unsigned = SOURCE / "Black-Bubble-Reader-Test-unsigned.apk"
    output = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else SOURCE / "Black-Bubble-Reader-Test.apk"
    keystore = Path(os.environ["TEST_KEYSTORE"]).resolve()

    compile_apk(SOURCE, unsigned)

    run(
        TOOLS / ("apksigner" + EXE),
        "sign",
        "--ks", keystore,
        "--ks-key-alias", KEY_ALIAS,
        "--ks-pass", f"pass:{KEY_PASSWORD}",
        "--key-pass", f"pass:{KEY_PASSWORD}",
        "--out", output,
        unsigned
    )

    run(TOOLS / ("apksigner" + EXE), "verify", "--verbose", output)
    print(sha256(output), output.name)
    unsigned.unlink(missing_ok=True)
