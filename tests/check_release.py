"""Verify the companion package and optionally check dedicated server smoke-test logs."""
import argparse
import json
from pathlib import Path
import re
import tomllib
from zipfile import ZipFile


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def check_package(path):
    with ZipFile(path) as jar:
        require(jar.testzip() is None, "Damaged archive")
        names = jar.namelist()
        require(len(names) == len(set(names)), "Duplicate archive entries")
        require(all(n.startswith("descentmines/") for n in names if n.endswith(".class")),
                "Unexpected classes bundled")
        require(not any(n.endswith(".jar") for n in names), "Unexpected nested JAR")
        meta = tomllib.loads(jar.read("META-INF/neoforge.mods.toml").decode())
        require([m["modId"] for m in meta["mods"]] == ["descent_mines"], "Unexpected mod ID")
        version = meta["mods"][0]["version"]
        require(path.name == f"descent-mines-1.21.1-{version}.jar", "Version mismatch")
        terrain = [d for d in meta["dependencies"]["descent_mines"] if d["modId"] == "descent"]
        require(len(terrain) == 1 and terrain[0]["type"] == "required"
                and terrain[0].get("side") == "BOTH"
                and terrain[0].get("versionRange") == "[3.9.0,4.0.0)",
                "Expected a single terrain dependency starting at stable 3.9.0 for all 3.x updates")
        deps = {d["modId"]: d["type"] for d in meta["dependencies"]["descent_mines"]}
        require(deps.get("doodles_mine_guard") == "incompatible", "Missing legacy conflict")
        require(deps.get("create") != "required", "Create must remain optional")
        cfg = json.loads(jar.read("descent_mines.mixins.json"))
        lifts = {"LiftBoarding", "LiftArrival", "LiftSneak"}
        require(lifts <= set(cfg["mixins"]), "Missing integrated or dedicated lift hooks")
        hooks = {"TrackTick", "TrackRead"}
        require(hooks <= set(cfg["server"]), "Incomplete server hooks")
        for side in ("client", "mixins"):
            require(hooks.isdisjoint(cfg.get(side, [])), "Dedicated hooks on wrong side")
        for name in [cfg["plugin"], "descentmines.MineGuard",
                     *(cfg["package"] + "." + hook for hook in hooks | lifts)]:
            require(name.replace(".", "/") + ".class" in names, f"Missing {name}")
        print("Package OK", version)


def check_log(path, explore):
    text = path.read_text(errors="replace")
    for marker in ("Done (", "Saved the game", "All dimensions are saved"):
        require(marker in text, f"{path.name} missing {marker}")
    require("Doodles Mine Guard 1.0.0 (doodles_mine_guard)" not in text, "Legacy guard loaded")
    require("A single server tick took" not in text, "Watchdog timeout")
    if explore:
        for marker in ("joined the game", "Processing mine track update",
                       "unloaded mine track reads", "mine track updates over later ticks"):
            require(marker in text, f"{path.name} missing {marker}")
        samples = re.findall(r"Overall: ([\d.]+) TPS", text.split("joined the game", 1)[1])
        require(len(samples) >= 3, "Sample TPS at each of three stops")
        print("TPS after join", samples)
    print("Log OK", path.name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--exploration", type=Path)
    parser.add_argument("--startup", type=Path, action="append", default=[])
    args = parser.parse_args()
    check_package(args.jar)
    for path in args.startup:
        check_log(path, False)
    if args.exploration:
        check_log(args.exploration, True)
