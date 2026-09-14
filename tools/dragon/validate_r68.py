from pathlib import Path
import json

root = Path(__file__).resolve().parents[2]
geo = root / "src/main/resources/assets/bossmystrix/geo/entity/crystal_boss_r68.geo.json"
model = root / "src/client/java/com/bossmystrix/dragon/client/model/CrystalDragonBossModel.java"
anim = root / "src/main/resources/assets/bossmystrix/animations/entity/crystal_boss_r68.animation.json"
tex = root / "src/main/resources/assets/bossmystrix/textures/entity/dragon/crystal_3_tamed_r68.png"
glow = root / "src/main/resources/assets/bossmystrix/textures/entity/dragon/crystal_3_tamed_r68_glowmask.png"
assert geo.exists(), f"Missing {geo}"
assert model.exists(), f"Missing {model}"
assert anim.exists(), f"Missing {anim}"
assert tex.exists(), f"Missing {tex}"
assert glow.exists(), f"Missing {glow}"
text = model.read_text(encoding="utf-8")
assert "crystal_boss_r68.geo.json" in text
assert "crystal_boss_r68.animation.json" in text
assert "crystal_3_tamed_r68.png" in text
data = json.loads(geo.read_text(encoding="utf-8"))
geom = data["minecraft:geometry"][0]
targets = {
    ("leftWing0ANIMATE", 1), ("aaa3", 1), ("bone3", 1), ("LeftWingFOLD", 4),
    ("rightWing0ANIMATE", 1), ("aaa2", 1), ("bone7", 1), ("RightWingFOLD", 4),
}
patched = 0
for bone in geom["bones"]:
    for idx, cube in enumerate(bone.get("cubes", [])):
        if (bone["name"], idx) not in targets:
            continue
        assert abs(cube["size"][1] - 0.05) < 1e-9
        assert isinstance(cube["uv"], dict)
        assert cube["uv"]["up"]["uv"] == cube["uv"]["down"]["uv"]
        assert cube["uv"]["up"]["uv_size"] == cube["uv"]["down"]["uv_size"]
        patched += 1
assert patched == 8, patched
print("R68 validation PASS: 8 wing membranes patched with underside UV fix.")
