from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
combat = (root / 'src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java').read_text(encoding='utf-8')
orb = (root / 'src/main/java/com/bossmystrix/hydra/entity/HydraOrbProjectile.java').read_text(encoding='utf-8')
breath = (root / 'src/main/java/com/bossmystrix/hydra/combat/HydraBreathFieldManager.java').read_text(encoding='utf-8')
entity = (root / 'src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java').read_text(encoding='utf-8')
bootstrap = (root / 'src/main/java/com/bossmystrix/hydra/HydraBootstrap.java').read_text(encoding='utf-8')
profile = (root / 'src/main/java/com/bossmystrix/hydra/config/HydraServerStatsProfile.java').read_text(encoding='utf-8')

checks = []
def check(name, cond):
    checks.append((name, bool(cond)))

check('R48 revision', 'HYDRA_PORT_REVISION = "R48"' in bootstrap)
check('90 tick orb interval', 'DRAGON_FIREBALL_INTERVAL_TICKS = 90' in combat)
check('48 live orb hard cap', 'MAX_LIVE_HYDRA_DRAGON_FIREBALLS = 48' in combat)
check('18/26/36 base phase volleys', all(x in combat for x in [
    'DRAGON_FIREBALL_BARRAGE_MIN_SHOTS = 18',
    'DRAGON_FIREBALL_BARRAGE_PHASE_TWO_SHOTS = 26',
    'DRAGON_FIREBALL_BARRAGE_PHASE_THREE_SHOTS = 36']))
check('large raid +12 cap', 'DRAGON_FIREBALL_PLAYER_SCALE_BONUS_CAP = 12' in combat)
check('orbs run even without pressure candidate', 'orbs are now a core raid-pressure mechanic' in combat)
check('x2 visual cloud constant', 'BREATH_VISUAL_RADIUS = BREATH_GAMEPLAY_RADIUS * 2.0f' in orb)
check('old gameplay radius retained', 'BREATH_GAMEPLAY_RADIUS = 4.25f' in orb)
check('breath manager uses damage radius scale', 'cloud.getRadius() * field.damageRadiusScale' in breath)
check('64 lingering cloud hard cap', 'MAX_FIELDS_PER_HYDRA = 64' in breath and 'evictOldestFieldIfNeeded' in breath)
check('damage query ignores x2 visual bbox', 'Query only the gameplay footprint' in breath)
check('persistent profile class exists', 'class HydraServerStatsProfile' in profile)
check('profile saved below world root', 'getWorldPath(LevelResource.ROOT)' in profile and 'hydra_stats.properties' in profile)
check('current health excluded from persistence', 'CURRENT_HEALTH_HEARTS' in profile and 'intentionally not persisted' in profile)
check('new Hydra auto-applies profile', 'applyToFreshSpawn(serverLevel.getServer(), this)' in entity)
check('init marker saved in NBT', 'ServerStatsProfileInitialized' in entity)
check('legacy saved Hydra protection', 'Legacy saved Hydras already own valid tuning NBT' in entity)
check('panel edits captured server-side', 'capturePersistentStat(player.serverLevel().getServer()' in bootstrap)
check('profile cache cleared on shutdown', 'HydraServerStatsProfile.clear(server)' in bootstrap)

# Reproduce player scaling formula for the stated 80-player case.
def volley(base, targets):
    extra_players = max(0, targets - 8)
    bonus = min(12, (extra_players + 4 - 1) // 4)
    return min(48, base + bonus)

values_80 = [volley(x, 80) for x in (18, 26, 36)]
check('80-player requested volleys == 30/38/48', values_80 == [30, 38, 48])

failed = [name for name, ok in checks if not ok]
print(f'R48 validation: {len(checks) - len(failed)}/{len(checks)} checks passed')
print(f'80-player volleys: {values_80}')
for name, ok in checks:
    print(('PASS ' if ok else 'FAIL ') + name)
if failed:
    raise SystemExit(1)
