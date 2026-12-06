"""Build the portable glibc Linux x86-64 desktop app on Windows or Linux with JDK 21+."""
import argparse
import copy
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
LINUX = ROOT / "linux"
BUILD = LINUX / "build"
JRE = "OpenJDK21U-jre_x64_linux_hotspot_21.0.13.1_2.tar.gz"
JRE_URL = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/" + JRE
LIBRARIES = {
    "org/json/json/20250517/json-20250517.jar": "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796",
    "com/formdev/flatlaf/3.6.1/flatlaf-3.6.1.jar": "687be33e1e3eface1681fd194732d16e008126a47b6116b4301e7070c918c4c9",
}


def verified(path, checksum, url=None):
    if not path.exists() and url:
        with tempfile.TemporaryDirectory(dir=BUILD) as temp:
            download = Path(temp) / "download"
            urllib.request.urlretrieve(url, download)
            verified(download, checksum)
            download.replace(path)
    with path.open("rb") as file:
        if hashlib.file_digest(file, "sha256").hexdigest() != checksum:
            raise ValueError(f"Unexpected checksum for {path}")
    return path


def package(output, runtime, files):
    root = "Local-Plan-GPT"
    with tarfile.open(output, "w:gz", compresslevel=5) as archive:
        for name, path in files.items():
            info = archive.gettarinfo(str(path), f"{root}/{name}")
            info.mode = 0o755 if name == "local-plan-gpt" else 0o644
            with path.open("rb") as source:
                archive.addfile(info, source)
        # Copy Unix metadata directly. Extracting the JRE on Windows loses executable bits.
        with tarfile.open(runtime, "r:gz") as source:
            for item in source:
                info = copy.copy(item)
                info.name = f"{root}/runtime/" + item.name.partition("/")[2]
                if info.islnk():
                    info.linkname = f"{root}/runtime/" + item.linkname.partition("/")[2]
                with_stream = source.extractfile(item) if item.isfile() else None
                try:
                    archive.addfile(info, with_stream)
                finally:
                    if with_stream:
                        with_stream.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--windows-app", type=Path, help="Use dependency JARs and artwork from this Windows release")
    args = parser.parse_args()
    BUILD.mkdir(parents=True, exist_ok=True)
    java_home = os.environ.get("JAVA_HOME")
    javac = str(Path(java_home) / "bin" / "javac") if java_home else "javac"
    libs = []
    for artifact, checksum in LIBRARIES.items():
        name = artifact.split("/")[-1]
        location = (args.windows_app / "app" if args.windows_app else BUILD) / name
        url = None if args.windows_app else "https://repo.maven.apache.org/maven2/" + artifact
        libs.append(verified(location, checksum, url))
    runtime = verified(BUILD / JRE, "18f44fab9065217f3ba61d0eef8a7b5f3c3713aa7293001b0d4ac10ede3850f0", JRE_URL)
    windows = ROOT / "windows"
    android = ROOT / "android/src/main"
    sources = [p for p in (windows / "src").rglob("*.java") if p.name not in {"Vault.java", "DesktopPlatform.java"}]
    sources += list((LINUX / "src").rglob("*.java"))
    sources += [android / "java/dev/localplan/notebook" / name for name in ("SessionAccount.java", "LocalApi.java", "Remote.java")]
    with tempfile.TemporaryDirectory(dir=BUILD) as temp:
        stage = Path(temp)
        classes = stage / "classes"
        classes.mkdir()
        subprocess.run([javac, "--release", "21", "-encoding", "UTF-8", "-cp",
                        os.pathsep.join(map(str, libs)), "-d", classes, *sources], check=True)
        resources = {"english.xml": android / "res/values/strings.xml",
                     "thai.xml": android / "res/values-th/strings.xml",
                     "launcher_art.png": android / "res/drawable-nodpi/launcher_art.png"}
        resources.update({p.name: p for p in (windows / "art").glob("*.png")})
        jar = stage / "notebook.jar"
        with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED) as out:
            for p in classes.rglob("*.class"):
                out.write(p, p.relative_to(classes))
            if args.windows_app:
                with zipfile.ZipFile(args.windows_app / "app/notebook.jar") as release:
                    for name in resources:
                        out.writestr(name, release.read(name))
            else:
                for name, p in resources.items():
                    out.write(p, name)
        files = {"local-plan-gpt": LINUX / "local-plan-gpt", "README.md": LINUX / "README.md",
                 "JSON-java-LICENSE.txt": windows / "JSON-java-LICENSE.txt"}
        files.update({"app/" + p.name: p for p in [jar, *libs]})
        output = stage / "Local-Plan-GPT-linux-x86_64.tar.gz"
        package(output, runtime, files)
        output.replace(BUILD / output.name)
        print(BUILD / output.name)


if __name__ == "__main__":
    main()
