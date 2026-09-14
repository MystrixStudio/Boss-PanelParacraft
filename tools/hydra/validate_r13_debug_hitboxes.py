#!/usr/bin/env python3
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
part=(ROOT/'src/main/java/com/bossmystrix/hydra/entity/HydraPartEntity.java').read_text()
client=(ROOT/'src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java').read_text()
boot=(ROOT/'src/main/java/com/bossmystrix/hydra/HydraBootstrap.java').read_text()
checks={
    'no setInvisible(true)': 'setInvisible(true)' not in part,
    'constructor/config clears invisible': part.count('setInvisible(false)') >= 2,
    'isInvisible invariant': 'public boolean isInvisible()' in part and 'return false;' in part[part.index('public boolean isInvisible()'):part.index('public boolean isInvisible()')+180],
    'pickable': 'boolean isPickable() { return true; }' in part,
    'projectile hittable': 'boolean canBeHitByProjectile() { return true; }' in part,
    'NoopRenderer registered': 'EntityRendererRegistry.register(ModEntities.HYDRA_PART, NoopRenderer::new);' in client,
    'current R17 revision': 'HYDRA_PORT_REVISION = "R17"' in boot,
}
failed=[k for k,v in checks.items() if not v]
for k,v in checks.items(): print(('PASS' if v else 'FAIL'), '-', k)
if failed: raise SystemExit('R16 hitbox visibility validation failed: '+', '.join(failed))
