"""Build Doodles Mine Guard 1.0.0 from a populated NeoForge server directory."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent
NAME = "Doodles-Mine-Guard-1.0.0.jar"
# Reuse the tested archive's entry metadata so identical inputs can reproduce it.
ENTRY_TIME = (2026, 12, 29, 17, 47, 14)
TESTED_SHA256 = "d06b0a1f3626be07a7e533de1a5ecee47893874f0967f1fed57e8032445d5b71"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("server", type=Path, help="directory containing libraries/ and mods/")
    parser.add_argument("--verify", action="store_true", help="require the tested archive hash")
    args = parser.parse_args()
    server = args.server.resolve()
    libs = server / "libraries"
    neo = libs / "net/neoforged/neoforge/21.1.269/neoforge-21.1.269-server.jar"
    mods = server / "mods"
    create = mods / "create-1.21.1-6.0.10.jar"
    dependencies = [create, mods / "descent-mines-1.21.1-1.2.2.jar",
                    mods / "the-long-descent-1.21.1-3.9.0-alpha.13.jar"]
    for path in [neo, *dependencies]:
        if not path.is_file():
            parser.error(f"Missing dependency {path}")
    cp = [neo]
    cp.extend(sorted(p for p in libs.rglob("*.jar") if p != neo
                     and p.name != "server-1.21.1.jar" and not p.name.endswith("fatjar.jar")))
    cp.extend(dependencies)

    out = ROOT / "build"
    out.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out) as temp:
        work = Path(temp)
        with ZipFile(create) as archive:
            names = [n for n in archive.namelist()
                     if n.startswith("META-INF/jarjar/ponder-") and n.endswith(".jar")]
            if len(names) != 1:
                parser.error("Expected one Ponder library inside Create 6.0.10")
            ponder = work / "ponder.jar"
            ponder.write_bytes(archive.read(names[0]))
            cp.append(ponder)
        classes = work / "classes"
        subprocess.run(["javac", "--release", "21", "-encoding", "UTF-8", "-proc:none",
                        "-cp", os.pathsep.join(map(str, cp)), "-d", classes,
                        *sorted((ROOT / "src").rglob("*.java"))], check=True)
        jar = work / NAME
        with ZipFile(jar, "w") as archive:
            for base in [classes, ROOT / "meta"]:
                for path in sorted(base.rglob("*")):
                    if path.is_file():
                        entry = ZipInfo(path.relative_to(base).as_posix(), ENTRY_TIME)
                        entry.create_system = 3
                        entry.external_attr = 0o100644 << 16
                        archive.writestr(entry, path.read_bytes(), ZIP_DEFLATED)
        digest = hashlib.sha256(jar.read_bytes()).hexdigest()
        print(f"SHA-256  {digest}")
        if args.verify and digest != TESTED_SHA256:
            parser.error("Build differs from the tested JAR. Check inputs and toolchain.")
        jar.replace(out / NAME)
    print(out / NAME)


if __name__ == "__main__":
    main()
