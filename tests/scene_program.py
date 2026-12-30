"""Exercise shader-authored graphs without Gradle or a local game installation."""
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "tools"))
from characters import read_shader, scene_shader, validate_scene, restyle


def program(text):
    return json.loads(text.splitlines()[1].split(" ", 2)[2])


clips = ["Rest", "Wave", "Wave_End", "Move_Start", "Move_Loop", "Move_End"]
sample = scene_shader(clips)
validate_scene(sample, clips)
rules = program(sample)
assert rules["next"]["Rest"] == "-"
assert rules["next"]["Wave"] == "Wave_End"
assert rules["next"]["Wave_End"] == "Rest"
assert rules["next"]["Move_Start"] == "Move_Loop"
assert rules["next"]["Move_Loop"] == "Move_Loop"
assert rules["entry"]["Move_Loop"] == "Move_Start"
assert rules["exit"]["Move_Loop"] == "Move_End"
try:
    validate_scene(sample.replace('"Wave_End"', '"Missing"'), clips)
except ValueError:
    pass
else:
    raise AssertionError("Unknown clip accepted")

text = read_shader(root / "examples/Pheony.frag")
rules = program(text)
assert len(text.encode()) <= 16384
assert len(rules["next"]) == 78
assert rules["next"]["MC_Run_End_L"] == "MC_Idle_Loop"
assert rules["next"]["Idle_AFK"] == "Idle_Loop"
assert rules["next"]["Attack_Normal_01 _End"] == "Idle_Loop"
for field in ("entry", "exit"):
    assert rules[field].keys() == rules["next"].keys()
validate_scene(text, list(rules["next"]))
if len(sys.argv) == 3:
    with TemporaryDirectory() as tmp:
        built = restyle(Path(sys.argv[1]), root / "examples/Pheony.frag", Path(tmp), "Pheony · Sequences")
        with ZipFile(built) as a, ZipFile(sys.argv[2]) as b, ZipFile(sys.argv[1]) as old:
            assert a.testzip() is None and b.testzip() is None
            assert a.namelist() == b.namelist()
            for path in a.namelist():
                assert a.read(path) == b.read(path)
                if path not in ("scene.frag", "scene.json"):
                    assert a.read(path) == old.read(path)
print("Scene graphs OK")
