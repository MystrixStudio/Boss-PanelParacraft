#!/usr/bin/env python3
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
entity = ROOT / 'src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java'
hud = ROOT / 'src/client/java/com/bossmystrix/hydra/client/HydraBossHud.java'
client = ROOT / 'src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java'
frame = ROOT / 'src/main/resources/assets/bossmystrix/textures/gui/hydra_bossbar_frame.png'
fill = ROOT / 'src/main/resources/assets/bossmystrix/textures/gui/hydra_bossbar_fill.png'

checks = []
def check(name, ok):
    checks.append((name, bool(ok)))

entity_text = entity.read_text(encoding='utf-8')
hud_text = hud.read_text(encoding='utf-8')
client_text = client.read_text(encoding='utf-8')

check('HydraBossHud source exists', hud.exists())
check('HUD callback registered', 'HydraBossHud.render(graphics)' in client_text)
check('Vanilla ServerBossEvent removed', 'import net.minecraft.server.level.ServerBossEvent;' not in entity_text and 'private final ServerBossEvent' not in entity_text)
check('Vanilla BossEvent removed', 'import net.minecraft.world.BossEvent;' not in entity_text and 'BossEvent.BossBar' not in entity_text)
check('Vanilla boss player registration removed', 'bossBar.addPlayer' not in entity_text)
check('Health ratio uses getHealth/getMaxHealth', 'hydra.getHealth() / maxHealth' in hud_text)
check('Progress is clamped 0..1', 'Mth.clamp(hydra.getHealth() / maxHealth, 0.0f, 1.0f)' in hud_text)
check('Upper-left responsive anchor configured', 'HUD_MARGIN_X_RATIO' in hud_text and 'HUD_MARGIN_Y_RATIO' in hud_text)
check('HUD width is responsive', 'HUD_WIDTH_RATIO = 0.40f' in hud_text)
check('Original frame rendered as one composition', 'FRAME_TEXTURE_WIDTH = 1912' in hud_text and 'FRAME_TEXTURE_HEIGHT = 475' in hud_text)
check('Fill starts after Hydra portrait', '354.0f / FRAME_TEXTURE_WIDTH' in hud_text)
check('Fill matches original inner opening', '1454.0f / FRAME_TEXTURE_WIDTH' in hud_text and '92.0f / FRAME_TEXTURE_HEIGHT' in hud_text)
check('Nearest tracked Hydra selected', 'findHudHydra' in hud_text and 'nearestDistance' in hud_text)
check('64 chunk tracking range used', '64.0 * 16.0' in hud_text)
check('Smooth health interpolation present', 'Mth.lerp(0.18f' in hud_text)
check('Frame asset exists', frame.exists())
check('Fill asset exists', fill.exists())

if frame.exists():
    with Image.open(frame) as image:
        check('Frame texture dimensions 1912x475', image.size == (1912, 475))
        check('Frame has alpha channel', image.mode in ('RGBA', 'LA') or 'transparency' in image.info)
if fill.exists():
    with Image.open(fill) as image:
        check('Fill texture dimensions 1024x64', image.size == (1024, 64))
        check('Fill has alpha channel', image.mode in ('RGBA', 'LA') or 'transparency' in image.info)

passed = sum(ok for _, ok in checks)
for name, ok in checks:
    print(f"{'PASS' if ok else 'FAIL'} | {name}")
print(f"\n{passed}/{len(checks)} checks PASS")
raise SystemExit(0 if passed == len(checks) else 1)
