"""Build a signed APK using Android SDK Build Tools 35.0.0 and a JDK 17+."""
import argparse
import os
import subprocess
import tempfile
import zipfile
from pathlib import Path
from xml.etree import ElementTree as ET


def run(*args):
    subprocess.run(list(map(str, args)), check=True)


def build(source, android, tools, jdk, key, alias, output):
    if not os.environ.get("LINKCHOICE_KEY_PASSWORD"):
        raise SystemExit("Set LINKCHOICE_KEY_PASSWORD to your keystore password.")
    source = source.resolve()
    main = source / "app" / "src" / "main"
    api = source / "app" / "libs" / "xposed-api-82.jar"
    ext = ".exe" if os.name == "nt" else ""
    java = jdk / "bin" / ("java" + ext)
    javac = jdk / "bin" / ("javac" + ext)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        work = Path(tmp)
        manifest = ET.parse(main / "AndroidManifest.xml")
        manifest.getroot().set("package", "dev.local.linkchoice")
        manifest.write(work / "AndroidManifest.xml", encoding="utf-8", xml_declaration=True)
        aapt = tools / ("aapt2" + ext)
        run(aapt, "compile", "--dir", main / "res", "-o", work / "resources.zip")
        run(aapt, "link", "-I", android, "--manifest", work / "AndroidManifest.xml",
            "--version-code", "11", "--version-name", "1.1.1", "--min-sdk-version", "27",
            "--target-sdk-version", "35", "-A", main / "assets", "-o", work / "base.apk",
            work / "resources.zip")
        classes = work / "classes"
        classes.mkdir()
        bootclasspath = os.pathsep.join(map(str, [tools / "core-lambda-stubs.jar", android]))
        run(javac, "-encoding", "UTF-8", "-source", "8", "-target", "8", "-bootclasspath", bootclasspath,
            "-cp", api, "-d", classes, *sorted((main / "java").rglob("*.java")))
        with zipfile.ZipFile(work / "classes.jar", "w") as jar:
            for item in classes.rglob("*.class"):
                jar.write(item, item.relative_to(classes).as_posix())
        run(java, "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8", "--release",
            "--min-api", "27", "--lib", android, "--classpath", api, "--output", work,
            work / "classes.jar")
        with zipfile.ZipFile(work / "base.apk", "a", zipfile.ZIP_DEFLATED) as apk:
            apk.write(work / "classes.dex", "classes.dex")
        run(tools / ("zipalign" + ext), "-f", "4", work / "base.apk", work / "aligned.apk")
        signer = [java, "-jar", tools / "lib/apksigner.jar"]
        run(*signer, "sign", "--ks", key, "--ks-key-alias", alias, "--ks-pass",
            "env:LINKCHOICE_KEY_PASSWORD", "--v4-signing-enabled", "false",
            "--out", output, work / "aligned.apk")
        run(*signer, "verify", "--verbose", output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ["android-jar", "build-tools", "jdk", "keystore", "output"]:
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--alias", default="linkchoice")
    args = parser.parse_args()
    build(Path(__file__).parent, args.android_jar, args.build_tools, args.jdk,
          args.keystore, args.alias, args.output)
