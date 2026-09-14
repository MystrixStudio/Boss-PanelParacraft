from __future__ import annotations

from colorsys import rgb_to_hsv, hsv_to_rgb
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TEX = ROOT / 'src/main/resources/assets/bossmystrix/textures/entity'

PURPLE_HUE = 282.0 / 360.0
DARK_PURPLE = (62, 24, 86)


def clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return max(lo, min(hi, v))


def infected_pixel(r: int, g: int, b: int, a: int, *, full_recolor: bool) -> tuple[int, int, int, int]:
    if a == 0:
        return 0, 0, 0, 0

    rf, gf, bf = r / 255.0, g / 255.0, b / 255.0
    h, s, v = rgb_to_hsv(rf, gf, bf)

    # Energy / colored regions become strongly violet while retaining their original shading.
    if full_recolor or s >= 0.18:
        sat = clamp(0.72 + s * 0.28, 0.72, 1.0)
        # Pull dim regions slightly upward so the corrupted veins remain readable in caves.
        val = clamp(v * 0.94 + 0.04, 0.0, 1.0)
        nr, ng, nb = hsv_to_rgb(PURPLE_HUE, sat, val)
        return round(nr * 255), round(ng * 255), round(nb * 255), a

    # Neutral stone/metal is not left untouched: give it a restrained purple contamination tint.
    tint_strength = 0.24 if v < 0.55 else 0.18
    nr = round(r * (1.0 - tint_strength) + DARK_PURPLE[0] * tint_strength)
    ng = round(g * (1.0 - tint_strength) + DARK_PURPLE[1] * tint_strength)
    nb = round(b * (1.0 - tint_strength) + DARK_PURPLE[2] * tint_strength)
    return nr, ng, nb, a


def recolor(src: Path, *, full_recolor: bool) -> Image.Image:
    image = Image.open(src).convert('RGBA')
    pixels = [infected_pixel(*px, full_recolor=full_recolor) for px in image.getdata()]
    out = Image.new('RGBA', image.size)
    out.putdata(pixels)
    return out


def glow_mask(base: Image.Image, *, minion: bool) -> Image.Image:
    out = Image.new('RGBA', base.size, (0, 0, 0, 0))
    result = []
    for r, g, b, a in base.getdata():
        if a == 0:
            result.append((0, 0, 0, 0))
            continue
        _, s, v = rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)

        # Minion: keep the brightest corrupted bone/energy glowing, not every shadowed pixel.
        # Hole: only the saturated runes/energy glow, leaving the infected stone readable.
        threshold = 0.48 if minion else 0.60
        qualifies = (s >= 0.55 and v >= threshold)
        if not qualifies:
            result.append((0, 0, 0, 0))
            continue

        # Preserve the exact purple from the base texture. Alpha scales with luminance for softer glow.
        glow_alpha = round(a * clamp((v - threshold) / max(1e-6, 1.0 - threshold), 0.28, 1.0))
        result.append((r, g, b, glow_alpha))
    out.putdata(result)
    return out


def main() -> None:
    minion_path = TEX / 'hydra_summon_minion.png'
    hole_path = TEX / 'hydra_summon_hole.png'

    minion = recolor(minion_path, full_recolor=True)
    hole = recolor(hole_path, full_recolor=False)

    minion.save(minion_path)
    hole.save(hole_path)
    glow_mask(minion, minion=True).save(TEX / 'hydra_summon_minion_glowmask.png')
    glow_mask(hole, minion=False).save(TEX / 'hydra_summon_hole_glowmask.png')

    print('R19 infected-purple summon textures written:')
    for name in (
        'hydra_summon_minion.png',
        'hydra_summon_minion_glowmask.png',
        'hydra_summon_hole.png',
        'hydra_summon_hole_glowmask.png',
    ):
        print(' -', TEX / name)


if __name__ == '__main__':
    main()
