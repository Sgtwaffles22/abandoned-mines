"""Export barrierblock.bbmodel to a Minecraft 1.21.1 preview pack or mod resources."""
import argparse
import base64
import json
from pathlib import Path
import time
from zipfile import ZipFile, ZIP_DEFLATED

HOME = Path.home() / "Documents"
MODEL = HOME / "MinecraftProjects/Create-Abandoned-Mines/barrierblock.bbmodel"
PACKS = HOME / "curseforge/minecraft/Instances/House of Doodles/resourcepacks"
ROOT = Path(__file__).resolve().parents[1] / "mines/src/main/resources"
ASSETS = "assets/terra_mines/"


def export(el, textures, height=16, moving=False):
    # Clip UVs to show the top of the moving plate first. Respect each
    # face rotation when selecting the UV axis to shorten.
    faces = {}
    for side, face in el["faces"].items():
        if face.get("texture") is None or moving and side == "down":
            continue
        uv = face["uv"].copy()
        if side not in ("up", "down") and height < 16:
            end = {0: 3, 90: 0, 180: 1, 270: 2}[face.get("rotation", 0)]
            uv[end] = uv[end ^ 2] + (uv[end] - uv[end ^ 2]) * height / 16
        faces[side] = dict(face, uv=uv, texture=textures[int(face["texture"])])
        if not moving:
            axis, bound = {"north": (2, 0), "south": (2, 16), "west": (0, 0),
                           "east": (0, 16), "up": (1, 16), "down": (1, 0)}[side]
            if el["to" if bound else "from"][axis] == bound:
                faces[side]["cullface"] = side
    return {"name": el["name"], "from": el["from"],
            "to": [el["to"][0], min(height, el["to"][1]), el["to"][2]], "faces": faces}


def wall(el):
    # Quarter turn about Z. Vanilla blockstate variants only rotate about X/Y.
    sides = {"up": "east", "east": "down", "down": "west", "west": "up",
             "north": "north", "south": "south"}
    a, b = el["from"], el["to"]
    faces = {}
    for side, face in el["faces"].items():
        f = face.copy()
        if "cullface" in f:
            f["cullface"] = sides[f["cullface"]]
        angle = {"north": -90, "south": 90, "up": 90, "down": 90, "west": 90, "east": 90}[side]
        f["rotation"] = (f.get("rotation", 0) + angle) % 360
        faces[sides[side]] = f
    return dict(el, faces=faces, **{"from": [a[1], 16-b[0], a[2]], "to": [b[1], 16-a[0], b[2]]})


def variants(name, suffix):
    for i, direction in enumerate(("north", "east", "south", "west")):
        key = f",facing={direction}," + suffix
        model = "terra_mines:block/" + name
        yield "face=floor" + key, {"model": model, "y": 90*i}
        yield "face=ceiling" + key, {"model": model, "x": 180, "y": (90*i+180)%360}
        yield "face=wall" + key, {"model": model + "_wall", "y": (90*i-90)%360}


def generate(source, preview):
    elements = [e for e in source["elements"] if e.get("export", True)]
    if any(e["type"] != "cube" or any(e.get("rotation", [])) for e in elements):
        raise ValueError("Use unrotated Java block cubes")
    plates = [e for e in elements if e["name"] == "barrier"]
    if len(plates) != 1 or plates[0]["from"] != [0, 0, 7] or plates[0]["to"] != [16, 16, 9]:
        raise ValueError("Keep one moving cube named barrier from [0,0,7] to [16,16,9] to match collision")
    plate = plates[0]
    files = {}

    def save(file, data):
        files[ASSETS + file + ".json"] = (json.dumps(data, indent=2) + "\n").encode()

    parent = "terra_mines:block/barrier_materials"
    textures = []
    def models(name, elements):
        save("models/block/" + name, {"parent": parent, "elements": elements})
        save("models/block/" + name + "_wall", {"parent": parent, "elements": [wall(e) for e in elements]})
    if preview:
        # Private preview uses the paint saved in the user's project.
        files["pack.mcmeta"] = json.dumps({"pack": {"pack_format": 34,
            "description": "Elevator Barrier • Blockbench preview"}}).encode()
        textures = []
        for i, tex in enumerate(source["textures"]):
            data = tex.get("source", "")
            if not data.startswith("data:image/png;base64,"):
                raise ValueError("Save with embedded PNG textures")
            files[ASSETS + f"textures/block/barrier_preview_{i}.png"] = base64.b64decode(data.split(",", 1)[1])
            textures.append(f"terra_mines:block/barrier_preview_{i}")
    else:
        # The distributable mod uses installed textures and an original fallback.
        for tex in source["textures"]:
            name = Path(tex["name"]).stem
            if name == "andesite_casing":
                textures.append("#casing")
            elif name == "hazard_stripes_diagonal_a_on_black":
                textures.append("#stripe")
            elif tex.get("namespace") in ("create", "minecraft"):
                textures.append(tex["namespace"] + ":" + tex["folder"] + "/" + name)
            else:
                raise ValueError("Map texture before publishing: " + name)
        materials = {"parent": "minecraft:block/block",
                     "textures": {"particle": "#casing", "casing": "create:block/andesite_casing",
                                  "stripe": "terra_mines:block/barrier_stripe"}}
        save("models/block/barrier_materials", materials)
        materials["textures"]["stripe"] = "railways:block/palettes/yellow/hazard_stripes_diagonal_a_on_black"
        files["resourcepacks/barrier/" + ASSETS + "models/block/barrier_materials.json"] = (
            json.dumps(materials, indent=2) + "\n").encode()
    body = [export(e, textures) for e in elements]
    for side in ("north", "south"):
        body[elements.index(plate)]["faces"].pop(side, None)
    models("elevator_barrier", body)
    # With the panel out, expose the interior lining and retain a bottom cap.
    socket = [element for i, element in enumerate(body) if i != elements.index(plate)]
    insert = body[elements.index(plate)]
    cap = dict(insert, to=[16, 2, 9], faces={side: face.copy() for side, face in insert["faces"].items()})
    cap["faces"]["up"] = {"texture": insert["faces"]["down"]["texture"], "uv": [0, 7, 16, 9]}
    for side in ("west", "east"):
        if side in cap["faces"]:
            cap["faces"][side]["uv"] = [7, 14, 9, 16]
    models("elevator_barrier_slot", socket + [cap])
    save("models/item/elevator_barrier", {"parent": "terra_mines:block/elevator_barrier"})
    bases = dict(variants("elevator_barrier", "extended=false"))
    bases.update(variants("elevator_barrier_slot", "extended=true"))
    save("blockstates/elevator_barrier", {"variants": bases})
    panels = {}
    for i in range(1, 5):
        name = "barrier_panel_" + str(i)
        models(name, [export(plate, textures, i*4, True)])
        panels.update(variants(name, "height=" + str(i)))
    save("blockstates/barrier_panel", {"variants": panels})
    return files


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", nargs="?", type=Path, default=MODEL)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--mod", action="store_true", help="Export geometry into this source tree")
    mode.add_argument("--preview", type=Path, nargs="?", const=PACKS, help="Pack folder (default House of Doodles)")
    parser.add_argument("--watch", action="store_true", help="Update whenever the model is saved")
    args = parser.parse_args()
    if args.mod and not (ROOT / "META-INF/neoforge.mods.toml").is_file():
        parser.error("Run --mod from the source tree's tools folder")
    if not args.model.is_file():
        parser.error(f"Model missing at {args.model}")
    previous = None
    while True:
        try:
            content = args.model.read_bytes()
            if content != previous:
                files = generate(json.loads(content), not args.mod)
                if args.mod:
                    for path, data in files.items():
                        dest = ROOT / path
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        dest.write_bytes(data)
                else:
                    args.preview.mkdir(parents=True, exist_ok=True)
                    pack = args.preview / "Elevator-Barrier-Preview.zip"
                    temp = pack.with_suffix(".tmp")
                    with ZipFile(temp, "w", compression=ZIP_DEFLATED) as z:
                        for path, data in files.items():
                            z.writestr(path, data)
                    temp.replace(pack)
                    print(f"Updated {pack}. Enable the pack once, then press F3 + T after each update.", flush=True)
                previous = content
        except (OSError, KeyError, ValueError, IndexError) as exc:
            if not args.watch:
                parser.error(str(exc))
            print(f"Waiting for a valid save. {exc}", flush=True)
        if not args.watch:
            break
        time.sleep(1)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
