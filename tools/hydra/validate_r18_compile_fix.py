#!/usr/bin/env python3
from pathlib import Path
import re

p = Path('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')
s = p.read_text(encoding='utf-8')
checks = {
    'addAdditionalSaveData is public': re.search(r'@Override\s+public void addAdditionalSaveData\(CompoundTag tag\)', s) is not None,
    'readAdditionalSaveData is public': re.search(r'@Override\s+public void readAdditionalSaveData\(CompoundTag tag\)', s) is not None,
    'owner UUID save preserved': 'tag.putUUID("HydraOwner", ownerId)' in s,
    'owner UUID load preserved': 'tag.hasUUID("HydraOwner") ? tag.getUUID("HydraOwner") : null' in s,
}
failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
if failed:
    raise SystemExit(1)
print('PASS: R18 fixes Mob save-data override visibility without changing summon-owner persistence.')
