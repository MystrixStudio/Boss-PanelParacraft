#!/usr/bin/env python3
from pathlib import Path
import json
import struct

root = Path(__file__).resolve().parents[2]
checks = []

def check(name, cond):
    ok = bool(cond)
    checks.append((name, ok))
    print(('PASS' if ok else 'FAIL') + ' - ' + name)

def read(rel):
    return (root / rel).read_text(encoding='utf-8')

def balanced(text):
    bal = 0
    low = 0
    for ch in text:
        if ch == '{': bal += 1
        elif ch == '}': bal -= 1
        low = min(low, bal)
    return bal == 0 and low >= 0

def png_size(rel):
    data = (root / rel).read_bytes()
    if data[:8] != b'\x89PNG\r\n\x1a\n' or data[12:16] != b'IHDR':
        return None
    return struct.unpack('>II', data[16:24])

bootstrap = read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
stun = read('src/main/java/com/bossmystrix/hydra/status/HydraStunManager.java')
client_stun = read('src/client/java/com/bossmystrix/hydra/client/HydraStunClientManager.java')
client_boot = read('src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java')
state_payload = read('src/main/java/com/bossmystrix/hydra/network/HydraStunStatePayload.java')
mash_payload = read('src/main/java/com/bossmystrix/hydra/network/HydraStunMashPayload.java')
post = read('src/client/java/com/bossmystrix/hydra/client/HydraPostFxManager.java')
shader = read('src/main/resources/assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.fsh')
stun_post = read('src/main/resources/assets/bossmystrix/shaders/post/hydra_stun.json')
friendly = read('src/main/java/com/bossmystrix/hydra/combat/HydraFriendlyFire.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')
candle = read('src/main/java/com/bossmystrix/hydra/entity/HydraCandleWarriorEntity.java')
combat = read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
flame = read('src/main/java/com/bossmystrix/hydra/combat/HydraFlameManager.java')
crack = read('src/main/java/com/bossmystrix/hydra/entity/HydraGroundCrackEntity.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
actions = read('src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java')

# Revision/network registration.
check('revision R34', 'HYDRA_PORT_REVISION = "R34"' in bootstrap)
check('stun S2C payload registered', 'PayloadTypeRegistry.playS2C().register(HydraStunStatePayload.TYPE, HydraStunStatePayload.CODEC)' in bootstrap)
check('stun mash C2S payload registered', 'PayloadTypeRegistry.playC2S().register(HydraStunMashPayload.TYPE, HydraStunMashPayload.CODEC)' in bootstrap)
check('server receiver routes mash to authoritative manager', 'HydraStunManager.onMash(context.player())' in bootstrap)
check('server stun tick registered', 'ServerTickEvents.END_SERVER_TICK.register(HydraStunManager::tick)' in bootstrap)
check('server stop clears stun state', 'HydraStunManager.clearAll(server)' in bootstrap)
check('state payload carries active/progress/required', 'activeFlag' in state_payload and 'presses' in state_payload and 'requiredPresses' in state_payload)
check('mash payload is unit packet', 'StreamCodec.unit(INSTANCE)' in mash_payload)

# Authoritative 15-mash movement lock.
check('exact 15 SPACE presses required', 'REQUIRED_SPACE_PRESSES = 15' in stun)
check('stun stores locked impact X/Z', 'lockX' in stun and 'lockZ' in stun and 'player.getX()' in stun and 'player.getZ()' in stun)
check('server pins player X/Z every tick', 'player.setPos(state.lockX, player.getY(), state.lockZ)' in stun)
check('server cancels horizontal velocity', 'player.setDeltaMovement(0.0, vertical, 0.0)' in stun)
check('server preserves launch/gravity while airborne', 'double vertical = player.onGround() ? Math.min(0.0, velocity.y) : velocity.y' in stun)
check('server blocks sprint escape', 'player.setSprinting(false)' in stun)
check('overlapping wave does not reset mash progress', 'Do not erase hard-earned mash progress' in stun and 'existing.lockX = player.getX()' in stun)
check('server releases only at required presses', 'state.presses >= state.requiredPresses' in stun and 'release(player, state, "escaped")' in stun)
check('server accepts max one mash per game tick', 'lastAcceptedMashTick == gameTime' in stun and 'state.lastAcceptedMashTick = gameTime' in stun)
check('stun releases safely on death/spectator/dimension change', '!player.isAlive() || player.isSpectator() || !player.level().dimension().equals(state.dimension)' in stun)

# Shockwave integration and previous game tuning.
check('64 block shockwave retained', 'LANDING_WAVE_MAX_RADIUS = 64.0' in combat)
check('moving shockwave applies stun only after dodge test', combat.find('if (feetAboveGround > LANDING_WAVE_DODGE_HEIGHT)') < combat.find('HydraStunManager.stun(player)'))
check('violent vertical launch retained', 'Math.max(2.10, motion.y + 1.75)' in combat)
check('shockwave stun hook present', 'HydraStunManager.stun(player);' in combat)
check('one wave hit per player retained', 'wave.hitPlayers.contains(player.getUUID())' in combat and 'wave.hitPlayers.add(player.getUUID())' in combat)

# Client physical-key handling / stable normalized HUD.
check('client receives authoritative stun state', 'registerGlobalReceiver(HydraStunStatePayload.TYPE' in client_boot and 'HydraStunClientManager.applyState(payload)' in client_boot)
check('client sends mash on physical SPACE edge', 'GLFW.GLFW_KEY_SPACE' in client_stun and 'spaceDown && !spaceWasDown' in client_stun and 'ClientPlayNetworking.send(HydraStunMashPayload.INSTANCE)' in client_stun)
check('local movement prediction suppressed', 'input.leftImpulse = 0.0f' in client_stun and 'input.forwardImpulse = 0.0f' in client_stun and 'input.jumping = false' in client_stun)
check('HUD callback registered', 'HudRenderCallback.EVENT.register' in client_boot and 'HydraStunClientManager.renderHud' in client_boot)
check('HUD center X normalized at 50 percent', 'HUD_CENTER_X = 0.50f' in client_stun)
check('HUD center Y normalized at 67.5 percent', 'HUD_CENTER_Y = 0.675f' in client_stun)
check('HUD width normalized at 14 percent', 'HUD_WIDTH_RATIO = 0.140f' in client_stun)
check('HUD has no fixed x/y pixel anchor', 'centerX = Math.round(guiWidth * HUD_CENTER_X)' in client_stun and 'centerY = Math.round(guiHeight * HUD_CENTER_Y)' in client_stun)
check('HUD dimensions follow canvas + sprite aspect', 'guiWidth * HUD_WIDTH_RATIO' in client_stun and 'TEXTURE_HEIGHT / (float)TEXTURE_WIDTH' in client_stun)
check('neutral supplied key sprite used', 'textures/gui/stun_key_base.png' in client_stun)
check('pressed red-wing supplied key sprite used', 'textures/gui/stun_key_space.png' in client_stun)
check('physical hold swaps sprite without moving prompt', 'promptTexture = isPhysicalSpaceDown(minecraft) ? SPACE_PROMPT : BASE_PROMPT' in client_stun)
check('HUD shows live n / required counter', 'presses + " / " + requiredPresses' in client_stun)
check('English SPACE localization exists', '"hud.bossmystrix.stun.space": "SPACE"' in read('src/main/resources/assets/bossmystrix/lang/en_us.json'))
check('Spanish ESPACIO localization exists', '"hud.bossmystrix.stun.space": "ESPACIO"' in read('src/main/resources/assets/bossmystrix/lang/es_es.json'))

check('base key PNG is exact 329x98', png_size('src/main/resources/assets/bossmystrix/textures/gui/stun_key_base.png') == (329, 98))
check('pressed key PNG is exact 329x98', png_size('src/main/resources/assets/bossmystrix/textures/gui/stun_key_space.png') == (329, 98))

# Persistent stun post effect.
check('stun post descriptor exists', (root/'src/main/resources/assets/bossmystrix/shaders/post/hydra_stun.json').is_file())
check('stun post selects shader mode 3', '"Mode", "values": [ 3.0 ]' in stun_post)
check('post manager has stun resource', 'shaders/post/hydra_stun.json' in post)
check('stun FX priority exceeds roar/impact', 'start(STUN, 80, 1.15f, 130, true)' in post)
check('stun post effect persists until clear', 'stunRequested = true' in post and 'if (!active.persistent)' in post and 'public static void clearStun()' in post)
check('client starts/clears shader on authoritative transition', 'HydraPostFxManager.triggerStun()' in client_stun and 'HydraPostFxManager.clearStun()' in client_stun)
check('shader has dedicated Mode 3 branch', 'if (Mode >= 2.5)' in shader)
check('stun shader uses radial wobble', 'radialWave' in shader and 'rotated' in shader)
check('stun shader uses double vision', 'ghostA' in shader and 'ghostB' in shader)
check('stun shader uses RGB split + infected purple vignette', 'split' in shader and 'vec3 infected = vec3(0.48, 0.055, 0.78)' in shader and 'vignette' in shader)
check('stun shader contains no blur sampling loop', 'for (' not in shader)

# Owned summon friendly-fire protection.
check('friendly-fire helper recognizes Tower Skeleton ownership', 'HydraSummonMinionEntity minion' in friendly and 'minion.isOwnedBy(hydra)' in friendly)
check('friendly-fire helper recognizes Candle ownership', 'HydraCandleWarriorEntity candle' in friendly and 'candle.isOwnedBy(hydra)' in friendly)
check('friendly-fire helper recognizes direct Hydra damage', 'entity instanceof HydraEntity hydra' in friendly)
check('friendly-fire helper recognizes multipart parent Hydra', 'entity instanceof HydraPartEntity part' in friendly and 'part.parentHydra()' in friendly)
check('friendly-fire helper recognizes Hydra-owned projectiles', 'entity instanceof Projectile projectile' in friendly and 'projectile.getOwner()' in friendly)
check('Tower summon hurt rejects owner damage', 'HydraFriendlyFire.isDamageFromOwner(source, ownerId)' in minion)
check('Candle summon hurt rejects owner damage', 'HydraFriendlyFire.isDamageFromOwner(source, ownerId)' in candle)
check('tail/generic combat broad scans exclude owned summons', combat.count('!HydraFriendlyFire.isOwnedSummon(e, hydra)') >= 2)
check('flamethrower excludes owned summons before damage/fire', '!HydraFriendlyFire.isOwnedSummon(e, owner)' in flame)
check('ground crack excludes owned summons before damage', '!HydraFriendlyFire.isOwnedSummon(e, owner)' in crack)

# Important regressions from current full project.
check('R33 mouth bite reach retained', 'BITE_TRIGGER_RADIUS = 7.0' in combat and 'BITE_DAMAGE = 14.0f' in combat)
check('R33 OP bite action retained', 'BITE(21)' in actions and '"BITE", HydraControlAction.BITE' in screen)
check('R31 10+ Dragon Fireball barrage retained', 'DRAGON_FIREBALL_BARRAGE_MIN_SHOTS = 10' in combat)
check('R31 wall-stopping flamethrower retained', 'ClipContext.Block.COLLIDER' in flame and 'FLAG_SEE_THROUGH' not in flame)
check('R23 operator panel remains explicit no-blur', 'void renderBackground' in screen and ('no-op' in screen.lower() or 'intentionally empty' in screen.lower()))
check('R18 save method visibility retained', 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion)
check('R20 ServerLevel pattern binding retained', 'level() instanceof ServerLevel serverLevel' in minion)

# Structural/resource sanity.
for name, text in [
    ('bootstrap', bootstrap), ('server stun manager', stun), ('client stun manager', client_stun),
    ('friendly-fire helper', friendly), ('combat controller', combat), ('post FX manager', post),
    ('Tower summon', minion), ('Candle summon', candle), ('flame manager', flame)
]:
    check(name + ' braces balanced', balanced(text))

json_files = list((root/'src').rglob('*.json'))
json_ok = True
for f in json_files:
    try:
        json.loads(f.read_text(encoding='utf-8'))
    except Exception as exc:
        print('JSON ERROR', f, exc)
        json_ok = False
check(f'all {len(json_files)} JSON resources parse', json_ok)

check('R34 patch notes exist', (root/'PATCH_NOTES_2026-08-23_R34.txt').is_file())
check('R34 design doc exists', (root/'docs/HYDRA_STUN_ESCAPE_R34.md').is_file())

failed = [name for name, ok in checks if not ok]
report = root/'VALIDATION_REPORT_R34.txt'
report.write_text('\n'.join((('PASS' if ok else 'FAIL') + ' - ' + name) for name, ok in checks) + '\n', encoding='utf-8')
if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R34 stun/friendly-fire full-project validation passed ({len(checks)} checks).')
