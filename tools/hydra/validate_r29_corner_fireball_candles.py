#!/usr/bin/env python3
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[2]

def read(rel):
    return (root / rel).read_text(encoding='utf-8')

def exists(rel):
    return (root / rel).is_file()

def balanced(text):
    bal = 0
    low = 0
    for ch in text:
        if ch == '{': bal += 1
        elif ch == '}': bal -= 1
        low = min(low, bal)
    return bal == 0 and low >= 0

bootstrap = read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
combat = read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
entity = read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
warrior = read('src/main/java/com/bossmystrix/hydra/entity/HydraCandleWarriorEntity.java')
registry = read('src/main/java/com/bossmystrix/hydra/registry/ModEntities.java')
actions = read('src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
client = read('src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java')
renderer = read('src/client/java/com/bossmystrix/hydra/client/render/HydraCandleWarriorRenderer.java')
model = read('src/client/java/com/bossmystrix/hydra/client/model/HydraCandleWarriorModel.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

checks = {
    'revision R29': 'HYDRA_PORT_REVISION = "R29"' in bootstrap,
    '64 block shockwave retained': 'LANDING_WAVE_MAX_RADIUS = 64.0' in combat,
    'high launch vertical velocity': 'Math.max(2.10, motion.y + 1.75)' in combat,
    'high launch horizontal explosion impulse': 'LANDING_WAVE_KNOCKBACK + 0.40' in combat,
    'moving wave hit band retained': 'wave.radius = wave.age * LANDING_WAVE_SPEED' in combat,
    'jump dodge retained': 'feetAboveGround > LANDING_WAVE_DODGE_HEIGHT' in combat,
    'vanilla DragonFireball imported': 'import net.minecraft.world.entity.projectile.DragonFireball;' in combat,
    'DragonFireball pressure timer': 'DRAGON_FIREBALL_INTERVAL_TICKS = 150' in combat,
    'DragonFireball max pressure range 96': 'DRAGON_FIREBALL_MAX_TARGET_DISTANCE = 96.0' in combat,
    'DragonFireball actual vanilla constructor': 'new DragonFireball(level, hydra, aim.normalize())' in combat,
    'DragonFireball emitted into world': 'level.addFreshEntity(fireball);' in combat,
    'DragonFireball lead targeting': 'victim.getDeltaMovement().scale(6.0 + shotIndex * 2.0)' in combat,
    'Dragon shoot sound': 'SoundEvents.ENDER_DRAGON_SHOOT' in combat,
    'purple muzzle breath': 'ParticleTypes.DRAGON_BREATH' in combat,
    'corner/hidden pressure candidates': 'horizontalWallCount(level, player)' in combat and '!hydra.hasLineOfSight(player)' in combat,
    'corner wall score': 'walls * 12.0' in combat,
    'hidden pressure bonus': 'hiddenBonus' in combat and '22.0' in combat,
    'two fireballs under half health': 'Math.min(2, candidates.size())' in combat,
    'Candle Warrior entity exists': exists('src/main/java/com/bossmystrix/hydra/entity/HydraCandleWarriorEntity.java'),
    'Candle Warrior registered': 'HYDRA_CANDLE_WARRIOR' in registry,
    'Candle Warrior attributes registered': 'HydraCandleWarriorEntity.createAttributes()' in registry,
    'Candle health 18': '.add(Attributes.MAX_HEALTH, 18.0)' in warrior,
    'Candle damage 4': '.add(Attributes.ATTACK_DAMAGE, 4.0)' in warrior,
    'Candle source spawn lock 50 ticks': 'SPAWN_LOCK_TICKS = 50' in warrior,
    'Candle owner self-clean': 'owner == null || !owner.isAlive()' in warrior,
    'Candle no drops': 'protected void dropAllDeathLoot(ServerLevel level, DamageSource source)' in warrior,
    'Candle purple aura': 'ParticleTypes.DRAGON_BREATH' in warrior,
    'Candle melee animations': 'triggerAnim("main", random.nextBoolean() ? "attack_1" : "attack_2")' in warrior,
    'Candle ambush cap 12': 'CANDLE_AMBUSH_CAP = 12' in combat,
    'Candle ambush around player': 'CANDLE_AMBUSH_MIN_RADIUS = 4.0' in combat and 'CANDLE_AMBUSH_MAX_RADIUS = 7.0' in combat,
    'Candle owner assigned': 'warrior.setOwner(hydra);' in combat,
    'Candle target assigned': 'warrior.setTarget(victim);' in combat,
    'Candle phase scaling': 'CANDLE_AMBUSH_BASE_COUNT + phaseBonus' in combat,
    'Admin FIREBALL action 18': 'DRAGON_FIREBALL(18)' in actions,
    'Admin CANDLES action 19': 'CANDLE_AMBUSH(19)' in actions,
    'Admin server handlers': 'case DRAGON_FIREBALL -> combat.adminForceDragonFireball(serverLevel);' in entity and 'case CANDLE_AMBUSH -> combat.adminForceCandleAmbush(serverLevel) > 0;' in entity,
    'Panel FIREBALL button': '"FIREBALL", HydraControlAction.DRAGON_FIREBALL' in screen,
    'Panel CANDLES button': '"CANDLES", HydraControlAction.CANDLE_AMBUSH' in screen,
    'Panel remains no-blur': re.search(r'public void renderBackground\([^)]*\)\s*\{\s*//', screen, re.S) is not None,
    'Client Candle renderer registration': 'EntityRendererRegistry.register(ModEntities.HYDRA_CANDLE_WARRIOR, HydraCandleWarriorRenderer::new)' in client,
    'Candle emissive layer': 'AutoGlowingGeoLayer' in renderer,
    'Candle model resource': 'hydra_candle_warrior.geo.json' in model,
    'Candle animation resource': 'hydra_candle_warrior.animation.json' in model,
    'Candle purple texture resource': 'hydra_candle_warrior.png' in model,
    'Candle source bbmodel retained': exists('reference/hydra/summons/archivist_candlewarrior.bbmodel'),
    'Candle conversion script retained': exists('tools/hydra/convert_archivist_candle_summon.py'),
    'Candle texture exists': exists('src/main/resources/assets/bossmystrix/textures/entity/hydra_candle_warrior.png'),
    'Candle glowmask exists': exists('src/main/resources/assets/bossmystrix/textures/entity/hydra_candle_warrior_glowmask.png'),
    'Candle geo exists': exists('src/main/resources/assets/bossmystrix/geo/entity/hydra_candle_warrior.geo.json'),
    'Candle animation exists': exists('src/main/resources/assets/bossmystrix/animations/entity/hydra_candle_warrior.animation.json'),
    'Admin clear removes both summon families': 'candles.forEach(Entity::discard);' in combat and 'minions.forEach(Entity::discard);' in combat,
    'Debug snapshot exposes new cooldowns': 'dragonFireballCd=' in combat and 'candleAmbushCd=' in combat,
    'R18 save visibility retained': 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion,
    'R20 ServerLevel binding retained': 'level() instanceof ServerLevel serverLevel' in minion,
    'combat braces balanced': balanced(combat),
    'warrior braces balanced': balanced(warrior),
    'screen braces balanced': balanced(screen),
}

# Parse and inspect converted GeckoLib assets.
geo = json.loads(read('src/main/resources/assets/bossmystrix/geo/entity/hydra_candle_warrior.geo.json'))
anim = json.loads(read('src/main/resources/assets/bossmystrix/animations/entity/hydra_candle_warrior.animation.json'))
anim_names = set(anim.get('animations', {}))
expected_anim = {
    'animation.hydra_candle_warrior.spawn',
    'animation.hydra_candle_warrior.idle',
    'animation.hydra_candle_warrior.walk',
    'animation.hydra_candle_warrior.attack_1',
    'animation.hydra_candle_warrior.attack_2',
    'animation.hydra_candle_warrior.death',
    'animation.hydra_candle_warrior.inair',
    'animation.hydra_candle_warrior.land',
}
checks['all 8 source Candle animations converted'] = expected_anim == anim_names
checks['Candle geometry has 13 bones'] = len(geo['minecraft:geometry'][0]['bones']) == 13

failed = []
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
    if not ok:
        failed.append(name)

if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R29 corner pressure + dragon fireball + infected Candle Warrior contract validated ({len(checks)} checks).')
