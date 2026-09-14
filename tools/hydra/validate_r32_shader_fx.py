#!/usr/bin/env python3
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[2]
checks=[]

def check(name, cond):
    ok=bool(cond)
    checks.append((name,ok))
    print(('PASS' if ok else 'FAIL') + ' - ' + name)

def read(rel):
    return (root/rel).read_text(encoding='utf-8')

def balanced(text, left='{', right='}'):
    bal=0
    low=0
    for ch in text:
        if ch==left: bal+=1
        elif ch==right: bal-=1
        low=min(low,bal)
    return bal==0 and low>=0

bootstrap=read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
client=read('src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java')
manager=read('src/client/java/com/bossmystrix/hydra/client/HydraPostFxManager.java')
payload=read('src/main/java/com/bossmystrix/hydra/network/HydraScreenFxPayload.java')
invoker=read('src/client/java/com/bossmystrix/client/mixin/GameRendererInvoker.java')
mixins=read('src/client/resources/bossmystrix.client.mixins.json')
combat=read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
slash=read('src/main/java/com/bossmystrix/hydra/entity/HydraPlayerSlashFxEntity.java')
screen=read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
flame=read('src/main/java/com/bossmystrix/hydra/combat/HydraFlameManager.java')
minion=read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

program_rel='src/main/resources/assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.json'
vsh_rel='src/main/resources/assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.vsh'
fsh_rel='src/main/resources/assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.fsh'
program=read(program_rel)
vsh=read(vsh_rel)
fsh=read(fsh_rel)
post_rels={
    'roar':'src/main/resources/assets/bossmystrix/shaders/post/hydra_roar.json',
    'impact':'src/main/resources/assets/bossmystrix/shaders/post/hydra_impact.json',
    'corruption':'src/main/resources/assets/bossmystrix/shaders/post/hydra_corruption.json',
}
posts={name:read(path) for name,path in post_rels.items()}

check('revision R32', 'HYDRA_PORT_REVISION = "R32"' in bootstrap)
check('screen FX S2C payload registered', 'PayloadTypeRegistry.playS2C().register(HydraScreenFxPayload.TYPE, HydraScreenFxPayload.CODEC)' in bootstrap)
check('payload has impact + corruption ids', 'EFFECT_IMPACT = 1' in payload and 'EFFECT_CORRUPTION = 2' in payload)
check('payload intensity clamped/encoded', 'intensityPermille / 1000.0f' in payload and 'Math.min(1.35f' in payload)
check('client roar starts camera shake and shader', 'CameraShakeManager.triggerGlobalRoar();' in client and 'HydraPostFxManager.triggerRoar();' in client)
check('client receives generic shader packet', 'registerGlobalReceiver(HydraScreenFxPayload.TYPE' in client and 'HydraPostFxManager.trigger(payload)' in client)
check('post FX ticks client-side', 'ClientTickEvents.END_CLIENT_TICK.register(HydraPostFxManager::tick)' in client)

check('GameRenderer private loader bridge exists', '@Invoker("loadEffect")' in invoker and 'bossmystrix$loadEffect(ResourceLocation location)' in invoker)
check('GameRenderer invoker enabled in client mixins', '"GameRendererInvoker"' in mixins)
check('manager uses full post resource ids', 'shaders/post/hydra_roar.json' in manager and 'shaders/post/hydra_impact.json' in manager and 'shaders/post/hydra_corruption.json' in manager)
check('roar shader exact 20 tick window', 'start(ROAR, 20, 1.0f, 100)' in manager)
check('FX priority ordering roar > impact > corruption', '100)' in manager and 'payload.intensity(), 80' in manager and 'payload.intensity(), 40' in manager)
check('manager dynamically drives Phase + Strength', 'chain.setUniform("Phase", phase)' in manager and 'chain.setUniform("Strength", active.intensity * envelope)' in manager)
check('manager fail-soft disables broken shader session', 'disabledForSession = true' in manager and 'falling back to particles/camera shake' in manager)
check('manager avoids stealing unrelated post chain', 'currentEffect() != null' in manager and 'Skipped Hydra post effect' in manager)

check('1.21.1-compatible custom program is in minecraft namespace', (root/program_rel).is_file() and 'bossmystrix_hydra_screen_fx' in program)
check('custom program vertex file present', (root/vsh_rel).is_file())
check('custom program fragment file present', (root/fsh_rel).is_file())
check('program references unique unnamespaced 1.21.1 effect shader name', '"vertex": "bossmystrix_hydra_screen_fx"' in program and '"fragment": "bossmystrix_hydra_screen_fx"' in program)
check('all three post chains use custom program', all('"name": "bossmystrix_hydra_screen_fx"' in text for text in posts.values()))
check('all three post chains blit back to main', all('"name": "blit"' in text and '"outtarget": "minecraft:main"' in text for text in posts.values()))
check('roar mode = 0', '"Mode", "values": [ 0.0 ]' in posts['roar'])
check('impact mode = 1', '"Mode", "values": [ 1.0 ]' in posts['impact'])
check('corruption mode = 2', '"Mode", "values": [ 2.0 ]' in posts['corruption'])

check('fragment shader GLSL 150', fsh.lstrip().startswith('#version 150'))
check('vertex shader GLSL 150', vsh.lstrip().startswith('#version 150'))
check('fragment has no blur sampling loop', 'for (' not in fsh and all('blur' not in text.lower() for text in posts.values()))
check('roar uses radial distortion', 'float wave = sin(radius * 45.0 - Phase * 44.0)' in fsh and 'uv += direction * wave' in fsh)
check('roar uses restrained chromatic separation', 'float chroma' in fsh and 'vec3(red, base.g, blue)' in fsh)
check('impact uses expanding screen ring', 'ringCenter = mix(0.04, 0.92' in fsh and 'float ring = exp(' in fsh)
check('corruption uses purple grade + UV noise', 'vec3 infected = vec3(0.38, 0.025, 0.62)' in fsh and 'float noise = hash21' in fsh)
check('shader braces balanced', balanced(fsh) and balanced(vsh))

check('landing center sends shader impact pulse', 'sendLandingImpactPulse(level, center);' in combat and 'HydraScreenFxPayload.impact(8, intensity)' in combat)
check('moving shockwave hit sends stronger impact pulse', 'HydraScreenFxPayload.impact(12, 1.08f)' in combat)
check('Tower Skeleton summon wave sends corruption pulse', 'sendSummonCorruptionPulse(level, 46.0, 14, 0.48f)' in combat)
check('Dragon Fireball barrage warns targets with corruption', 'HydraScreenFxPayload.corruption(16, 0.62f)' in combat)
check('Candle Warrior ambush sends strong corruption pulse', 'HydraScreenFxPayload.corruption(22, 0.92f)' in combat)
check('ground 3x3 slash hit sends corruption pulse', 'HydraScreenFxPayload.corruption(9, 0.72f)' in slash)

check('R31 blocked flamethrower retained', 'ClipContext.Block.COLLIDER' in flame and 'FLAG_SEE_THROUGH' not in flame)
check('R31 10+ fireball barrage retained', 'DRAGON_FIREBALL_BARRAGE_MIN_SHOTS = 10' in combat)
check('R28 64 block shockwave retained', 'LANDING_WAVE_MAX_RADIUS = 64.0' in combat)
check('R29 violent vertical launch retained', 'Math.max(2.10, motion.y + 1.75)' in combat)
check('R23 panel explicit no-blur retained', 'renderBackground' in screen and ('no-op' in screen.lower() or 'intentionally empty' in screen.lower()))
check('R18 save method visibility retained', 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion)
check('R20 ServerLevel pattern binding retained', 'level() instanceof ServerLevel serverLevel' in minion)

check('combat Java braces balanced', balanced(combat))
check('manager Java braces balanced', balanced(manager))
check('payload Java braces balanced', balanced(payload))
check('slash Java braces balanced', balanced(slash))

json_files=list((root/'src').rglob('*.json'))
ok=True
for f in json_files:
    try:
        json.loads(f.read_text(encoding='utf-8'))
    except Exception as exc:
        print('JSON ERROR', f, exc)
        ok=False
check(f'all {len(json_files)} JSON resources parse', ok)

# Cross-check post program names against the physically supplied 1.21.1 program asset.
try:
    pj=json.loads(program)
    post_ok=True
    for text in posts.values():
        obj=json.loads(text)
        first=obj['passes'][0]['name']
        if first != 'bossmystrix_hydra_screen_fx': post_ok=False
    post_ok = post_ok and pj['vertex']=='bossmystrix_hydra_screen_fx' and pj['fragment']=='bossmystrix_hydra_screen_fx'
except Exception:
    post_ok=False
check('post/program cross references resolve internally', post_ok)

notice=root/'THIRD_PARTY_NOTICES/UserProvidedShaderPack-technique-note.txt'
check('user shader reference provenance note exists', notice.is_file() and 'does not copy or redistribute' in notice.read_text(encoding='utf-8'))

failed=[name for name,ok in checks if not ok]
if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R32 shader-enhanced boss FX validated ({len(checks)} checks).')
