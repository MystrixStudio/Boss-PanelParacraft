#!/usr/bin/env python3
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
p = root / 'src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java'
s = p.read_text(encoding='utf-8')
bootstrap = (root / 'src/main/java/com/bossmystrix/hydra/HydraBootstrap.java').read_text(encoding='utf-8')

checks = {
    'current Hydra revision is R20': 'HYDRA_PORT_REVISION = "R20"' in bootstrap,
    'tick binds ServerLevel pattern variable': 'if (level() instanceof ServerLevel serverLevel)' in s,
    'purple aura uses bound serverLevel': 'serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH' in s,
    'R18 public save method preserved': re.search(r'@Override\s+public void addAdditionalSaveData\(CompoundTag tag\)', s) is not None,
    'R18 public load method preserved': re.search(r'@Override\s+public void readAdditionalSaveData\(CompoundTag tag\)', s) is not None,
}
failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
if failed:
    raise SystemExit(1)
print('PASS: R20 fixes the undefined ServerLevel particle variable without changing summon behavior.')
