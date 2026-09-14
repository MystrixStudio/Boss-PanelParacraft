#!/usr/bin/env python3
from pathlib import Path
import json, re, subprocess

ROOT = Path(__file__).resolve().parents[1]
checks=[]

def check(name, cond, detail=''):
    checks.append((name, bool(cond), detail))

def text(rel):
    return (ROOT/rel).read_text(encoding='utf-8')

post='src/client/java/com/bossmystrix/hydra/client/HydraPostFxManager.java'
lights='src/client/java/com/bossmystrix/hydra/client/HydraVeilLightManager.java'
presence='src/client/java/com/bossmystrix/hydra/client/HydraPresenceLightManager.java'
boot='src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java'
payload='src/main/java/com/bossmystrix/hydra/network/HydraAttackVfxPayload.java'
dispatch='src/main/java/com/bossmystrix/hydra/network/HydraVfxDispatcher.java'
combat='src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java'
entity='src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java'
modjson='src/main/resources/fabric.mod.json'
shader='src/main/resources/assets/bossmystrix/pinwheel/shaders/program/hydra_screen_fx.fsh'
postjson='src/main/resources/assets/bossmystrix/pinwheel/post/hydra_screen_fx.json'
programjson='src/main/resources/assets/bossmystrix/pinwheel/shaders/program/hydra_screen_fx.json'
mixinjson='src/client/resources/bossmystrix.client.mixins.json'

for rel in [post, lights, presence, boot, payload, dispatch, combat, entity, modjson, shader, postjson, programjson, mixinjson]:
    check(f'file:{rel}', (ROOT/rel).is_file())

# Parse every JSON resource/config.
json_files=list(ROOT.rglob('*.json'))
for p in json_files:
    try:
        json.loads(p.read_text(encoding='utf-8'))
        ok=True
    except Exception:
        ok=False
    check(f'json:{p.relative_to(ROOT)}', ok)

P=text(post); L=text(lights); Pr=text(presence); B=text(boot); C=text(combat); E=text(entity); Pay=text(payload)
Build=text('build.gradle.kts'); Props=text('gradle.properties'); Mod=text(modjson); Mix=text(mixinjson); Sh=text(shader)

# Veil dependency/API plumbing.
check('veil version 4.1.4', 'veil_version=4.1.4' in Props)
check('BlameJared repository', 'maven.blamejared.com' in Build)
check('Veil modImplementation', 'foundry.veil:veil-fabric-' in Build)
check('fabric.mod requires Veil 4.1.4', '"veil": "4.1.4"' in Mod)
check('VLU optional suggestion', '"veil-light-utility": "*"' in Mod)
check('S2C attack VFX registered', 'HydraAttackVfxPayload.TYPE, HydraAttackVfxPayload.CODEC' in text('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java'))
check('S2C attack VFX receiver', 'HydraVeilLightManager.trigger(payload)' in B)
check('S2C post VFX receiver', 'HydraPostFxManager.trigger(payload)' in B)

# Perspective/F5 resilience.
combined=P+'\n'+L+'\n'+Mix
for forbidden in ['GameRendererInvoker', 'currentEffect', 'getCameraType(', 'getPerspective(', 'isFirstPerson', 'CameraType']:
    check(f'no camera/post-slot dependency:{forbidden}', forbidden not in combined)
check('Veil PostProcessingManager used', 'PostProcessingManager' in P and '.getPostProcessingManager()' in P)
check('pipeline re-health-check', 'pipelineHealthCheckTicks' in P and 'ensurePipeline();' in P)
check('old GameRenderer invoker file removed', not (ROOT/'src/client/java/com/bossmystrix/client/mixin/GameRendererInvoker.java').exists())
check('old GameRenderer mixin registration removed', 'GameRendererInvoker' not in Mix)

# Performance budget.
check('one Hydra client tick listener', B.count('ClientTickEvents.') == 1, str(B.count('ClientTickEvents.')))
check('persistent Hydra presence rig ticked', 'HydraPresenceLightManager.tick(client)' in B)
check('persistent presence hard cap', 'MAX_TOTAL_LIGHTS = 12' in Pr)
check('persistent presence LOD 6-3-1', all(x in Pr for x in ['? 6', '? 3', '? 1']))
check('persistent presence 10Hz', 'UPDATE_INTERVAL_TICKS = 2' in Pr)
check('persistent presence no world scan', 'getEntitiesOfClass' not in Pr and 'entitiesForRendering' not in Pr)
check('persistent presence no logging', 'LOGGER.' not in Pr and 'HydraDiagnostics.' not in Pr)
check('tracking-player attack multicast', 'PlayerLookup.tracking(hydra)' in text(dispatch))
check('no START_CLIENT_TICK', 'START_CLIENT_TICK' not in B)
check('max twelve transient attack lights', 'MAX_ACTIVE_LIGHTS = 12' in L)
check('pending queue bounded', 'MAX_PENDING_EVENTS = 24' in L)
check('light GPU update 10Hz', 'UPDATE_INTERVAL_TICKS = 2' in L)
check('attack light LOD tiers', all(x in L for x in ['FULL_LIGHT_DISTANCE_SQ = 44.0 * 44.0','HIGH_LIGHT_DISTANCE_SQ = 68.0 * 68.0','MID_LIGHT_DISTANCE_SQ = 92.0 * 92.0']))
check('light track cutoff 120 blocks', 'MAX_TRACK_DISTANCE_SQ = 120.0 * 120.0' in L)
check('in-scattering disabled', 'setInscatteringStrength(0.0f)' in L)
check('no VFX logger in light manager', 'HydraDiagnostics.' not in L and 'LOGGER.' not in L)
check('no VFX logger in post manager', 'HydraDiagnostics.' not in P and 'LOGGER.' not in P)
check('post menu cleanup transition-gated', 'lastLevel != null || active != null || stunRequested || pipelineRegistered' in P)
check('post remove pipeline state-gated', 'if (!pipelineRegistered) return;' in P)
check('light menu cleanup transition-gated', 'lastLevel != null || !ACTIVE.isEmpty() || !PENDING.isEmpty()' in L)
check('lights mutate handle data', 'active.handle.getLightData()' in L)
check('lights freed', 'handle.free()' in L)
check('no client world entity scan', 'getEntitiesOfClass' not in L and 'entitiesForRendering' not in L)
check('packet callback queues only', 'PENDING.addLast(payload)' in L)
check('Veil allocation deferred to tick', 'drainPending(minecraft);' in L)
check('single post pipeline', P.count('ResourceLocation PIPELINE') == 1)
check('no multi-pass blur stage', 'blur' not in text(postjson).lower() and len(json.loads(text(postjson)).get('stages', [])) == 1)
check('post uses single blit stage', json.loads(text(postjson)).get('stages',[{}])[0].get('type') == 'veil:blit' and len(json.loads(text(postjson)).get('stages',[])) == 1)

# Attack coverage.
constants=['BITE','STOMP','TAIL','LEAP','FLAMETHROWER','LANDING','ROAR','SUMMON','FIREBALL_CHARGE','HEAD_BREAK','DEATH']
for c in constants:
    check(f'payload constant:{c}', re.search(rf'public static final int {c} =', Pay) is not None)
    check(f'attack dispatch:{c}', f'HydraAttackVfxPayload.{c}' in (C+'\n'+E))
check('stomp impact post pulse', 'HydraScreenFxPayload.impact(7, 0.42f)' in C)
check('bite victim post pulse', 'HydraScreenFxPayload.corruption(6, 0.30f)' in C)
check('tail victim post pulse', 'HydraScreenFxPayload.impact(6, 0.36f)' in C)
check('flamethrower heat post', 'HydraScreenFxPayload.heat(26, 0.48f)' in C)

# Shader modes / cheap sampling model.
for token in ['ROAR','IMPACT/LANDING','CORRUPTION','STUN/QTE','FLAMETHROWER HEAT']:
    check(f'shader mode:{token}', token in Sh)
check('shader has Strength uniform', 'uniform float Strength;' in Sh)
check('shader has Phase uniform', 'uniform float Phase;' in Sh)
check('shader has Mode uniform', 'uniform float Mode;' in Sh)
check('shader no loops', not re.search(r'\b(for|while)\s*\(', Sh))
check('shader no depth dependency', 'DiffuseDepthSampler' not in Sh)
check('Veil program uses blit_screen', '"vertex": "veil:blit_screen"' in text(programjson))

# Old vanilla post assets are absent.
old_dirs=[ROOT/'src/main/resources/assets/bossmystrix/shaders/post', ROOT/'src/main/resources/assets/minecraft/shaders/program']
check('old vanilla post assets removed', all(not d.exists() or not any(d.rglob('*')) for d in old_dirs))

# Lightweight javac parse smoke test. Missing MC/Veil classpath is expected; syntax diagnostics are not.
changed=[post, lights, boot, 'src/client/java/com/bossmystrix/hydra/client/HydraPresenceLightManager.java', payload, dispatch,
         'src/main/java/com/bossmystrix/hydra/network/HydraScreenFxPayload.java', combat, entity]
try:
    proc=subprocess.run(['javac','--release','21','-proc:none','-d','/tmp/hydra_vfx_syntax']+[str(ROOT/x) for x in changed],
                        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=30)
    out=proc.stdout
    syntax_patterns=["';' expected", 'illegal start', 'reached end of file while parsing', 'not a statement',
                     'class, interface, enum, or record expected', "')' expected", 'unclosed']
    syntax_bad=[x for x in syntax_patterns if x in out]
    check('javac parse smoke: no syntax diagnostics', not syntax_bad, ','.join(syntax_bad))
except Exception as ex:
    check('javac parse smoke: no syntax diagnostics', False, str(ex))

passed=sum(1 for _,ok,_ in checks if ok)
failed=len(checks)-passed
report=[
    'BossMystrix Hydra - Veil VFX validation',
    'Date: 2026-08-27',
    f'Result: {passed}/{len(checks)} PASS' if not failed else f'Result: {passed}/{len(checks)} PASS, {failed} FAIL',
    '',
]
for name,ok,detail in checks:
    report.append(f"[{'PASS' if ok else 'FAIL'}] {name}" + (f' :: {detail}' if detail else ''))
report += ['', 'Build note:', '- Full Gradle build cannot run from this checkout because gradle/wrapper/gradle-wrapper.jar is absent in the supplied project.', '- javac smoke test intentionally has no Minecraft/Veil classpath; it is used only to detect Java syntax errors.', '- All JSON files are parsed independently above.']
(ROOT/'VALIDATION_REPORT_HYDRA_VEIL_VFX_2026-08-27.txt').write_text('\n'.join(report)+'\n', encoding='utf-8')
print('\n'.join(report[:6]))
if failed:
    for name,ok,detail in checks:
        if not ok: print('FAIL',name,detail)
    raise SystemExit(1)
