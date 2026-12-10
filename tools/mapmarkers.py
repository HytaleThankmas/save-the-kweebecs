#!/usr/bin/env python3
"""Author Save the Kweebecs world-contract markers in the bundled instance JSON.

Edits the pack's world resources in place:

    Server/Instances/<Map>/resources/PointData.json          points (spawn/spawn, shops)
    Server/Instances/<Map>/resources/TriggerVolumeData.json  CAGE volumes

Contract (WorldContract.kt / docs/ASSETS.md): a marker carries exactly one bare
tag key naming its type — no value. Spawn markers are keyed `SPAWN_<TEAM>`
(framework `Regions.spawnTypeFor`), shops `KWEEBEC_SHOP` / `TRORK_SHOP` (points
only), cage sites `CAGE` (**volumes only** — CageBehavior reads regions, which
are trigger volumes; a CAGE point does nothing).

    tools/mapmarkers.py harvest <Map> <TAG> [--prefix spawn_kwee] [--volumes] [--live DIR] [--dry-run]
        pull markers authored in the live instance world into the pack, tagged

Usage:
    tools/mapmarkers.py list  <Map>
    tools/mapmarkers.py spawn <Map> <kweebecs|trorks> X Y Z [yawDeg]
    tools/mapmarkers.py shop  <Map> <kweebecs|trorks> X Y Z [yawDeg]
    tools/mapmarkers.py cage  <Map> X Y Z [--half 2.0]   # X Y Z = prisoner's feet
    tools/mapmarkers.py rm    <Map> <id-or-name>...
    tools/mapmarkers.py tag   <Map> <point-name> <TAG>      # re-tag existing points by name

Coordinates are world blocks (same numbers as the in-game position readout).
`cage` takes the coordinate where the caged kweebec should STAND: the box is
placed half-extent (default 2) around one block above it, because CageBehavior
spawns the NPC at the region's bottom cell + 1 and stamps the placeholder cage
block at the top cell.
"""

import json
import random
import string
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
INSTANCES = ROOT / "src/main/resources/Server/Instances"

TEAMS = {
    "kweebecs": ("SPAWN_KWEEBECS", "spawn_kwee", "KWEEBEC_SHOP", "shop_kweebec"),
    "trorks": ("SPAWN_TRORKS", "spawn_tror", "TRORK_SHOP", "shop_trork"),
}


def paths(map_name):
    res = INSTANCES / map_name / "resources"
    if not res.is_dir():
        sys.exit(f"no such instance: {map_name} ({res})")
    return res / "PointData.json", res / "TriggerVolumeData.json"


def load(path, key):
    if not path.exists() or path.stat().st_size == 0:
        return {key: {}}
    data = json.loads(path.read_text())
    data.setdefault(key, {})
    return data


def save(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def team_of(word):
    key = word.lower()
    if key not in TEAMS:
        sys.exit(f"unknown team '{word}' (kweebecs | trorks)")
    return TEAMS[key]


def num(text):
    return float(text)


def vec(x, y, z):
    return {"X": num(x), "Y": num(y), "Z": num(z)}


def new_point_id(points):
    alphabet = string.ascii_lowercase + string.digits
    while True:
        pid = "pt_" + "".join(random.choice(alphabet) for _ in range(6))
        if pid not in points:
            return pid


def numbered_name(points, prefix):
    n = 1
    taken = {p.get("Name") for p in points.values()}
    while f"{prefix}_{n}" in taken:
        n += 1
    return f"{prefix}_{n}"


def add_point(map_name, tag, prefix, x, y, z, yaw):
    point_path, _ = paths(map_name)
    data = load(point_path, "Points")
    points = data["Points"]
    pid = new_point_id(points)
    points[pid] = {
        "Position": vec(x, y, z),
        "Rotation": {"X": 0.0, "Y": num(yaw) if yaw is not None else 0.0, "Z": 0.0},
        "Name": numbered_name(points, prefix),
        "Enabled": True,
        "Shape": "Sphere",
        "Tags": {tag: ""},
    }
    save(point_path, data)
    return pid, points[pid]["Name"]


def add_cage(map_name, x, y, z, half):
    """Add a CAGE volume whose box bottom cell is the floor under (x, y, z)."""
    _, volume_path = paths(map_name)
    data = load(volume_path, "Volumes")
    volumes = data["Volumes"]
    n = 1
    while f"cage-{n}" in volumes:
        n += 1
    vid = f"cage-{n}"
    # (x, y, z) is where the prisoner's FEET should be. CageBehavior spawns the
    # NPC at minY + 1 and stamps the placeholder block at maxY - 1, so the box
    # is centred one block ABOVE the marker; centring it on the marker puts the
    # prisoner one block into the floor and the cage block two above.
    volumes[vid] = {
        "Position": vec(x, num(y) + 1.0, z),
        "Shape": {
            "Type": "Box",
            "Min": vec(-half, -half, -half),
            "Max": vec(half, half, half),
        },
        "Name": "CAGE",
        "Tags": {"CAGE": ""},
        "Enabled": True,
        "TargetTypes": ["Player"],
        "KeepLoaded": True,
    }
    save(volume_path, data)
    return vid


def remove_markers(map_name, needles):
    point_path, volume_path = paths(map_name)
    removed = []
    points = load(point_path, "Points")
    for key in list(points["Points"]):
        entry = points["Points"][key]
        if key in needles or entry.get("Name") in needles:
            del points["Points"][key]
            removed.append(f"point {key} ({entry.get('Name')})")
    volumes = load(volume_path, "Volumes")
    for key in list(volumes["Volumes"]):
        entry = volumes["Volumes"][key]
        if key in needles or entry.get("Name") in needles:
            del volumes["Volumes"][key]
            removed.append(f"volume {key}")
    save(point_path, points)
    save(volume_path, volumes)
    return removed


def live_world_dir(map_name, live=None):
    """The newest runtime copy of <Map> under run/universe/worlds."""
    if live is not None:
        return Path(live)
    base = ROOT / "run/universe/worlds"
    cands = sorted(base.glob(f"instance-{map_name}-*"),
                   key=lambda p: p.stat().st_mtime, reverse=True)
    return cands[0] if cands else None


def harvest(map_name, tag, prefix, kind="points", live=None, dry_run=False):
    """Copy markers authored in a live instance world into the packed assets.

    Markers placed with the in-game tools land in the runtime world copy
    (run/universe/worlds/instance-<Map>-<uuid>/resources) with no tags and no
    names, and they vanish when the instance stops. This pulls them into the
    pack, tagged, skipping anything already present at the same position.
    """
    live_dir = live_world_dir(map_name, live)
    if live_dir is None:
        sys.exit(f"no live instance world for {map_name} under run/universe/worlds")

    if kind == "volumes":
        src = load(live_dir / "resources/TriggerVolumeData.json", "Volumes")
        dst_path, _ = paths(map_name)
        dst = load(dst_path, "Volumes")
        seen = {tuple(round(v["Position"][k], 3) for k in "XYZ")
                for v in dst["Volumes"].values()}
        added = []
        for entry in src["Volumes"].values():
            key = tuple(round(entry["Position"][k], 3) for k in "XYZ")
            if key in seen:
                continue
            n = 1
            while f"cage-{n}" in dst["Volumes"]:
                n += 1
            vid = f"cage-{n}"
            entry = dict(entry)
            entry["Name"] = "CAGE"
            entry["Tags"] = {tag: ""}
            dst["Volumes"][vid] = entry
            seen.add(key)
            pos = entry["Position"]
            added.append(f"volume {vid} ({pos['X']:.2f},{pos['Y']:.2f},{pos['Z']:.2f})")
        if not dry_run:
            save(dst_path, dst)
        return added, live_dir

    src = load(live_dir / "resources/PointData.json", "Points")
    dst_path, _ = paths(map_name)
    dst = load(dst_path, "Points")
    seen = {tuple(round(p["Position"][k], 3) for k in "XYZ") for p in dst["Points"].values()}
    added = []
    for pid in sorted(src["Points"]):
        entry = src["Points"][pid]
        key = tuple(round(entry["Position"][k], 3) for k in "XYZ")
        if key in seen:
            continue
        entry = dict(entry)
        entry["Name"] = numbered_name(dst["Points"], prefix)
        entry["Tags"] = {tag: ""}
        new_id = new_point_id(dst["Points"])
        dst["Points"][new_id] = entry
        seen.add(key)
        pos = entry["Position"]
        added.append(f"{entry['Name']} ({pos['X']:.2f},{pos['Y']:.2f},{pos['Z']:.2f})")
    if not dry_run:
        save(dst_path, dst)
    return added, live_dir


def retag_points(map_name, name, tag):
    point_path, _ = paths(map_name)
    data = load(point_path, "Points")
    hits = 0
    for entry in data["Points"].values():
        if entry.get("Name") == name:
            entry["Tags"] = {tag: ""}
            hits += 1
    if not hits:
        sys.exit(f"no point named '{name}' in {map_name}")
    save(point_path, data)
    return hits


def describe(map_name):
    point_path, volume_path = paths(map_name)
    points = load(point_path, "Points")["Points"]
    volumes = load(volume_path, "Volumes")["Volumes"]

    def tally(entries):
        counts = {}
        for entry in entries:
            for key in entry.get("Tags", {}):
                counts[key] = counts.get(key, 0) + 1
        return counts

    print(f"== {map_name} ==")
    print(f"   points: {len(points)}   volumes: {len(volumes)}")
    point_tags = tally(points.values())
    volume_tags = tally(volumes.values())
    for tag in ("SPAWN_KWEEBECS", "SPAWN_TRORKS", "KWEEBEC_SHOP", "TRORK_SHOP"):
        print(f"   {tag:14} points={point_tags.get(tag, 0):3}  volumes={volume_tags.get(tag, 0):3}")
    print(f"   {'CAGE':14} points={point_tags.get('CAGE', 0):3}  volumes={volume_tags.get('CAGE', 0):3}")
    for key, entry in sorted(volumes.items()):
        if "CAGE" in entry.get("Tags", {}):
            pos = entry["Position"]
            box = entry["Shape"]
            print(f"     {key:8} ({pos['X']:9.1f},{pos['Y']:8.1f},{pos['Z']:9.1f})"
                  f"  half={box['Max']['X']:.1f}")


def main(argv):
    if len(argv) < 2:
        sys.exit(__doc__)
    cmd, map_name, rest = argv[0], argv[1], argv[2:]

    if cmd == "list":
        describe(map_name)
    elif cmd in ("spawn", "shop"):
        if len(rest) < 4:
            sys.exit(f"usage: {cmd} <Map> <kweebecs|trorks> X Y Z [yawDeg]")
        spawn_tag, spawn_prefix, shop_tag, shop_prefix = team_of(rest[0])
        tag, prefix = (spawn_tag, spawn_prefix) if cmd == "spawn" else (shop_tag, shop_prefix)
        x, y, z = rest[1], rest[2], rest[3]
        yaw = rest[4] if len(rest) > 4 else None
        pid, name = add_point(map_name, tag, prefix, x, y, z, yaw)
        print(f"+ {map_name}: point {pid} {name} ({x},{y},{z}) [{tag}]")
    elif cmd == "cage":
        half = 2.0
        args = list(rest)
        if "--half" in args:
            i = args.index("--half")
            half = float(args[i + 1])
            del args[i:i + 2]
        if len(args) < 3:
            sys.exit("usage: cage <Map> X Y Z [--half 2.0]")
        vid = add_cage(map_name, *args[:3], half)
        print(f"+ {map_name}: volume {vid} ({args[0]},{args[1]},{args[2]}) half={half} [CAGE]")
    elif cmd == "rm":
        if not rest:
            sys.exit("usage: rm <Map> <id-or-name>...")
        for line in remove_markers(map_name, set(rest)):
            print(f"- {map_name}: {line}")
    elif cmd == "harvest":
        if not rest:
            sys.exit("usage: harvest <Map> <TAG> [--prefix spawn_kwee] [--volumes] [--live DIR] [--dry-run]")
        tag, args = rest[0], list(rest[1:])
        prefix, kind, live, dry = "spawn_kwee", "points", None, False
        if "--prefix" in args:
            i = args.index("--prefix"); prefix = args[i + 1]; del args[i:i + 2]
        if "--live" in args:
            i = args.index("--live"); live = args[i + 1]; del args[i:i + 2]
        if "--volumes" in args:
            kind = "volumes"
        if "--dry-run" in args:
            dry = True
        added, live_dir = harvest(map_name, tag, prefix, kind, live, dry)
        print(f"live world: {live_dir}")
        for line in added:
            print(f"+ {line}")
        print(f"{len(added)} new {kind}" + (" (dry run)" if dry else ""))
    elif cmd == "tag":
        if len(rest) < 2:
            sys.exit("usage: tag <Map> <point-name> <TAG>")
        hits = retag_points(map_name, rest[0], rest[1])
        print(f"~ {map_name}: tagged {hits} point(s) named {rest[0]} as {rest[1]}")
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
