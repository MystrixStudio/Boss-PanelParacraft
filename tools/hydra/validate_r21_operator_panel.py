#!/usr/bin/env python3
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]

def read(rel):
    return (root / rel).read_text(encoding='utf-8')

bootstrap = read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
commands = read('src/main/java/com/bossmystrix/hydra/debug/HydraDebugCommands.java')
entity = read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
combat = read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
client_bootstrap = read('src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
actions = read('src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java')
action_payload = read('src/main/java/com/bossmystrix/hydra/network/HydraControlActionPayload.java')
open_payload = read('src/main/java/com/bossmystrix/hydra/network/HydraControlOpenPayload.java')
hole = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonHoleEntity.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

checks = {
    'current Hydra revision is R21': 'HYDRA_PORT_REVISION = "R21"' in bootstrap,
    'S2C open payload registered before client receiver': 'PayloadTypeRegistry.playS2C().register(HydraControlOpenPayload.TYPE' in bootstrap and 'registerGlobalReceiver(HydraControlOpenPayload.TYPE' in client_bootstrap,
    'C2S action payload registered': 'PayloadTypeRegistry.playC2S().register(HydraControlActionPayload.TYPE' in bootstrap,
    'server C2S receiver registered': 'ServerPlayNetworking.registerGlobalReceiver(HydraControlActionPayload.TYPE' in bootstrap,
    'network receiver rejects non-OP senders': 'if (!player.hasPermissions(2))' in bootstrap,
    'network receiver resolves exact entity id': 'player.level().getEntity(payload.hydraId())' in bootstrap,
    'network receiver validates Hydra type': 'entity instanceof HydraEntity hydra' in bootstrap,
    'network receiver validates action id': 'HydraControlAction.fromNetworkId(payload.actionId())' in bootstrap,
    'entity dispatcher repeats OP check': 'operator.hasPermissions(2)' in entity,
    'entity dispatcher repeats same-dimension check': 'operator.level() != serverLevel' in entity,
    'AI pause is synchronized': 'ADMIN_AI_PAUSED' in entity and 'builder.define(ADMIN_AI_PAUSED, false)' in entity,
    'AI pause is persisted': 'tag.putBoolean("AdminAiPaused"' in entity and 'tag.getBoolean("AdminAiPaused")' in entity,
    'paused AI exits only after active timelines tick': re.search(r'tickCounters\(\);\s*tickGroundWave\(level\);\s*tickHeadTimelines\(level\);\s*tickBody\(level\);.*?if \(hydra\.isAdminAiPaused\(\)\) return;', combat, re.S) is not None,
    'panel command exists': 'Commands.literal("panel").executes(ctx -> panel(ctx.getSource()))' in commands,
    'panel command sends exact Hydra id': 'new HydraControlOpenPayload(hydra.getId())' in commands,
    'client panel sends C2S action payload': 'ClientPlayNetworking.send(new HydraControlActionPayload(hydraId, action.networkId()))' in screen,
    'panel contains roar/ground/summon controls': all(x in screen for x in ('HydraControlAction.ROAR', 'HydraControlAction.GROUND_ATTACK', 'HydraControlAction.SUMMON_WAVE')),
    'panel contains movement/body controls': all(x in screen for x in ('HydraControlAction.LEAP_LEFT', 'HydraControlAction.LEAP_RIGHT', 'HydraControlAction.STOMP_LEFT', 'HydraControlAction.STOMP_RIGHT', 'HydraControlAction.TAIL_LEFT', 'HydraControlAction.TAIL_RIGHT')),
    'panel contains flame/target controls': all(x in screen for x in ('HydraControlAction.FLAME_HEAD_1', 'HydraControlAction.FLAME_HEAD_4', 'HydraControlAction.TARGET_NEXT')),
    'panel contains admin utility controls': all(x in screen for x in ('HydraControlAction.TOGGLE_AI', 'HydraControlAction.HEAL_25', 'HydraControlAction.KILL_SUMMONS', 'HydraControlAction.RESET_ACTIONS')),
    'explicit stable network action ids': 'ROAR(1)' in actions and 'RESET_ACTIONS(16)' in actions and 'fromNetworkId(int id)' in actions,
    'action packet contains only entity + action ids': 'record HydraControlActionPayload(int hydraId, int actionId)' in action_payload,
    'open packet contains concrete entity id': 'record HydraControlOpenPayload(int hydraId)' in open_payload,
    'forced ground action targets eligible players': 'public int adminForceGroundAttack(ServerLevel level)' in combat and 'spawnPlayerSlash(level, player)' in combat,
    'forced summon wave preserves hard cap 16': 'Math.max(0, 16 - active)' in combat,
    'forced flame auto-acquires a valid target': 'nearestAdminTarget(level)' in combat and 'if (target == null) return false;' in combat,
    'kill summons is owner-scoped': 'minion -> minion.isOwnedBy(hydra)' in combat and 'hole -> hole.isOwnedBy(hydra)' in combat,
    'summon hole owner predicate exists': 'boolean isOwnedBy(HydraEntity owner)' in hole,
    'R20 bound ServerLevel particle scope preserved': 'if (level() instanceof ServerLevel serverLevel)' in minion and 'serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH' in minion,
    'R18 public save-data visibility preserved': re.search(r'@Override\s+public void addAdditionalSaveData\(CompoundTag tag\)', minion) is not None and re.search(r'@Override\s+public void readAdditionalSaveData\(CompoundTag tag\)', minion) is not None,
}

failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
if failed:
    print('\nFAILED CHECKS:')
    for name in failed:
        print('- ' + name)
    raise SystemExit(1)
print(f'PASS: R21 operator-panel contract validated ({len(checks)} checks).')
