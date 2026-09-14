#!/usr/bin/env python3
from __future__ import annotations

from colorsys import rgb_to_hsv
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/bossmystrix/textures/entity'
SRC = ROOT / 'src/main/java/com/bossmystrix/hydra'
CLIENT = ROOT / 'src/client/java/com/bossmystrix/hydra'

passed: list[str] = []
errors: list[str] = []

def require(ok: bool, message: str) -> None:
    (passed if ok else errors).append(message)

def read(path: Path) -> str:
    return path.read_text(encoding='utf-8')

bootstrap = read(SRC / 'HydraBootstrap.java')
minion_java = read(SRC / 'entity/HydraSummonMinionEntity.java')
hole_java = read(SRC / 'entity/HydraSummonHoleEntity.java')
minion_renderer = read(CLIENT / 'client/render/HydraSummonMinionRenderer.java')
hole_renderer = read(CLIENT / 'client/render/HydraSummonHoleRenderer.java')

import re
revision_match = re.search(r'HYDRA_PORT_REVISION\s*=\s*"R(\d+)"', bootstrap)
revision = int(revision_match.group(1)) if revision_match else -1
require(revision >= 19, f'current Hydra revision is R19 or newer (R{revision})')
require('ParticleTypes.DRAGON_BREATH' in minion_java, 'minion has purple corruption aura particles')
require(minion_java.count('sendParticles(ParticleTypes.DRAGON_BREATH') >= 1,
        'minion sends purple particles from the server')
require(hole_java.count('sendParticles(ParticleTypes.DRAGON_BREATH') >= 2,
        'summon hole uses purple particles for ambient and emergence burst')
require('ParticleTypes.SOUL' not in hole_java and 'ParticleTypes.SOUL_FIRE_FLAME' not in hole_java,
        'old cyan soul particles removed from summon hole')
require('AutoGlowingGeoLayer' in minion_renderer and 'AutoGlowingGeoLayer' in hole_renderer,
        'purple glow masks remain active on both summon renderers')

for base in ('hydra_summon_minion', 'hydra_summon_hole'):
    base_path = ASSETS / f'{base}.png'
    glow_path = ASSETS / f'{base}_glowmask.png'
    require(base_path.is_file(), f'base texture exists: {base}.png')
    require(glow_path.is_file(), f'glow mask exists: {base}_glowmask.png')
    if not (base_path.is_file() and glow_path.is_file()):
        continue

    image = Image.open(base_path).convert('RGBA')
    glow = Image.open(glow_path).convert('RGBA')
    require(image.size == glow.size, f'{base} glow mask preserves atlas dimensions {image.size}')

    opaque = [(r,g,b,a) for r,g,b,a in image.getdata() if a > 0]
    saturated = []
    cyan = 0
    purple = 0
    for r,g,b,a in opaque:
        h,s,v = rgb_to_hsv(r/255.0, g/255.0, b/255.0)
        if s >= 0.45 and v >= 0.20:
            saturated.append((h,s,v))
            deg = h * 360.0
            if 165 <= deg <= 205:
                cyan += 1
            if 260 <= deg <= 310:
                purple += 1
    require(purple > max(50, cyan * 20), f'{base} saturated energy is overwhelmingly purple (purple={purple}, cyan={cyan})')

    base_opaque = sum(1 for *_,a in image.getdata() if a > 0)
    glow_opaque = sum(1 for *_,a in glow.getdata() if a > 0)
    require(0 < glow_opaque < base_opaque, f'{base} glow mask is selective, not a full-texture fullbright copy')

for msg in passed:
    print('PASS -', msg)
for msg in errors:
    print('FAIL -', msg)
if errors:
    raise SystemExit(1)
print(f'PASS: R19 infected-purple summon contract satisfied ({len(passed)} checks).')
