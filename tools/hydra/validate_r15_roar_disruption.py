#!/usr/bin/env python3
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def main():
    boot_path = ROOT / 'src/main/java/com/bossmystrix/hydra/HydraBootstrap.java'
    payload_path = ROOT / 'src/main/java/com/bossmystrix/hydra/network/HydraRoarPayload.java'
    combat_path = ROOT / 'src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java'
    client_boot_path = ROOT / 'src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java'
    shake_path = ROOT / 'src/client/java/com/bossmystrix/hydra/client/CameraShakeManager.java'

    for path in (boot_path, payload_path, combat_path, client_boot_path, shake_path):
        require(path.exists(), f'Missing R15 file: {path.relative_to(ROOT)}')

    boot = boot_path.read_text(encoding='utf-8')
    payload = payload_path.read_text(encoding='utf-8')
    combat = combat_path.read_text(encoding='utf-8')
    client_boot = client_boot_path.read_text(encoding='utf-8')
    shake = shake_path.read_text(encoding='utf-8')

    require('HYDRA_PORT_REVISION = "R17"' in boot, 'Current Hydra revision must be R17 while retaining R15 roar behavior')
    require('PayloadTypeRegistry.playS2C().register(HydraRoarPayload.TYPE, HydraRoarPayload.CODEC);' in boot,
            'R15 S2C payload must be registered')
    require('HydraBootstrap.id("hydra_roar_effect")' in payload, 'Roar payload id missing')
    require('StreamCodec.unit(INSTANCE)' in payload, 'Parameter-free roar codec missing')

    spot_start = combat.index('private void startSpot(ServerLevel level)')
    spot_end = combat.index('private void checkBites(ServerLevel level)')
    spot = combat[spot_start:spot_end]
    require('ModSounds.SPOTTED_ROAR, 32f' in spot, 'Spotted roar volume must be 32')
    require('for (ServerPlayer player : level.players())' in spot, 'Roar must iterate all players in Hydra dimension')
    require('!player.isAlive() || player.isSpectator()' in spot, 'Roar must skip dead/spectator players')
    require('shuffleMainInventory(player);' in spot, 'Roar must shuffle player inventory')
    require('ServerPlayNetworking.send(player, HydraRoarPayload.INSTANCE);' in spot,
            'Roar must send camera shake event to every affected player')

    require('List<ItemStack> shuffled = new ArrayList<>(inventory.items);' in spot,
            'Shuffle must operate on the 36 normal inventory slots')
    require('for (int i = shuffled.size() - 1; i > 0; i--)' in spot and 'nextInt(i + 1)' in spot,
            'Shuffle must use Fisher-Yates')
    require('inventory.setChanged();' in spot, 'Inventory must be marked dirty')
    require('player.containerMenu.broadcastChanges();' in spot, 'Active menu must be synchronized')
    require('player.inventoryMenu.broadcastChanges();' in spot, 'Inventory menu must be synchronized')
    require('inventory.armor' not in spot and 'inventory.offhand' not in spot,
            'Armor/offhand must stay untouched by R15 shuffle')

    require('ClientPlayNetworking.registerGlobalReceiver(HydraRoarPayload.TYPE' in client_boot,
            'Client roar receiver missing')
    require('CameraShakeManager.triggerGlobalRoar()' in client_boot, 'Client receiver must trigger shake')

    pitch = re.search(r'ROAR_PITCH\s*=\s*\{([^}]*)\}', shake)
    yaw = re.search(r'ROAR_YAW\s*=\s*\{([^}]*)\}', shake)
    require(pitch and yaw, 'Roar pitch/yaw sequences missing')
    pvals = [float(x.strip().rstrip('f')) for x in pitch.group(1).split(',') if x.strip()]
    yvals = [float(x.strip().rstrip('f')) for x in yaw.group(1).split(',') if x.strip()]
    require(len(pvals) == 12 and len(yvals) == 12, 'Roar shake must last exactly 12 ticks')
    require(abs(sum(pvals)) < 1e-6 and abs(sum(yvals)) < 1e-6,
            'Roar shake sequence must be zero-sum to avoid authored view drift')
    require(max(abs(x) for x in pvals) >= 9.0 and max(abs(x) for x in yvals) >= 7.0,
            'Roar shake is not strong enough for R15 contract')

    print('R15 roar disruption validation: PASS')
    print('- spotted roar volume: 32.0')
    print('- all alive non-spectator players in Hydra dimension are affected')
    print('- 36-slot hotbar/storage Fisher-Yates shuffle; armor/offhand preserved')
    print('- inventory/menu synchronization present')
    print('- Fabric S2C payload registered and client receiver present')
    print('- global camera disruption: 12 ticks, strong zero-sum pitch/yaw pulse')


if __name__ == '__main__':
    main()
