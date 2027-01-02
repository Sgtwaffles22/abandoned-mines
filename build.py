"""Compile Create: Abandoned Mines for NeoForge 1.21.1."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parent
VERSION = '21.1.269'
OUT = ROOT / 'build'
with (ROOT / 'mines/src/main/resources/META-INF/neoforge.mods.toml').open('rb') as metadata:
    MOD_VERSION = tomllib.load(metadata)['mods'][0]['version']
NAME = f'create-abandoned-mines-1.21.1-{MOD_VERSION}.jar'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ['libraries', 'client', 'patched_client', 'create']:
        parser.add_argument(arg, type=Path)
    parser.add_argument('--terra-api', type=Path, default=os.environ.get('TERRA_API'), required=not os.environ.get('TERRA_API'), help='Compile-only Terra Profunda 7.1.0 JAR with Terra Core v1')
    args = parser.parse_args()
    libs = args.libraries.resolve()
    neo = libs / 'net/neoforged/neoforge' / VERSION
    server = neo / f'neoforge-{VERSION}-server.jar'
    cp = [server]
    cp.extend(sorted(p for p in libs.rglob('*.jar') if p != server
                     and not p.name.endswith('fatjar.jar') and p.name != 'server-1.21.1.jar'))
    cp.extend([args.patched_client, args.client, args.create, args.terra_api])
    for item in cp:
        if not item.is_file():
            parser.error(f'Missing dependency {item}')
    OUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        work = Path(temp)
        for source, pattern, dest in [
            (neo / f'neoforge-{VERSION}-universal.jar', 'mixinextras-neoforge-', 'mixinextras.jar'),
            (args.create, 'Registrate-', 'registrate.jar'),
            (args.create, 'ponder-', 'ponder.jar'),
            (args.create, 'flywheel-', 'flywheel.jar')
        ]:
            with zipfile.ZipFile(source) as archive:
                nested = next(n for n in archive.namelist()
                              if n.startswith('META-INF/jarjar/' + pattern) and n.endswith('.jar'))
                (work / dest).write_bytes(archive.read(nested))
            cp.append(work / dest)

        javac = ['javac', '--release', '21', '-encoding', 'UTF-8', '-proc:none']
        annotations = work / 'annotations'
        subprocess.run([*javac, '-d', annotations,
                        *sorted((ROOT / 'tools/annotations').glob('*.java'))], check=True)
        cp.append(annotations)
        src = ROOT / 'mines/src/main'
        classes = work / 'classes'
        subprocess.run([*javac, '-cp', os.pathsep.join(map(str, cp)), '-d', classes,
                        *sorted((src / 'java').rglob('*.java'))], check=True)
        shutil.copytree(src / 'resources', classes, dirs_exist_ok=True)
        with zipfile.ZipFile(work / NAME, 'w') as jar:
            for path in sorted(classes.rglob('*')):
                if path.is_file():
                    if path.suffix == '.json':
                        json.loads(path.read_text(encoding='utf-8'))
                    entry = zipfile.ZipInfo(path.relative_to(classes).as_posix())
                    jar.writestr(entry, path.read_bytes(), zipfile.ZIP_DEFLATED)
        (work / NAME).replace(OUT / NAME)
    print(OUT / NAME)


if __name__ == '__main__':
    main()
