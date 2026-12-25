"""Regenerate the original articulated mannequin using Python 3."""
import json
from pathlib import Path

bones = []


def joint(name, parent, x, y, size=None, z=0):
    bone = dict(name=name, pivot=[x, y, z])
    if parent:
        bone["parent"] = parent
    if size:
        w, h, d = size
        bone["cubes"] = [dict(origin=[x-w/2, y-h, z-d/2], size=size, uv=[0, 0])]
    bones.append(bone)


joint("root", None, 0, 0)
joint("pelvis", "root", 0, 16, [8, 3, 5])
joint("waist", "pelvis", 0, 19, [6, 3, 4])
joint("chest", "waist", 0, 25, [9, 6, 5])
joint("neck", "chest", 0, 26, [3, 1, 3])
joint("head", "neck", 0, 32, [6, 6, 6])
for prefix, sign in (("right_", -1), ("left_", 1)):
    joint(prefix+"clavicle", "chest", 4*sign, 25)
    joint(prefix+"arm", prefix+"clavicle", 6*sign, 25, [3, 6, 3])
    joint(prefix+"forearm", prefix+"arm", 6*sign, 19, [3, 5, 3])
    joint(prefix+"hand", prefix+"forearm", 6*sign, 14, [3, 3, 3])
    joint(prefix+"socket", prefix+"hand", 6*sign, 13, z=-1)
    joint(prefix+"leg", "pelvis", 2*sign, 16, [3, 7, 4])
    joint(prefix+"knee", prefix+"leg", 2*sign, 9, [3, 7, 3])
    joint(prefix+"foot", prefix+"knee", 2*sign, 2, [3, 2, 5])

description = dict(identifier="geometry.demo_fighter", texture_width=32, texture_height=32)
data = {"format_version": "1.12.0", "minecraft:geometry": [dict(description=description, bones=bones)]}
path = Path(__file__).resolve().parents[1] / "src/main/resources/assets/prismkinetic/geo/demo_fighter.geo.json"
path.parent.mkdir(parents=True, exist_ok=True)
path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")
