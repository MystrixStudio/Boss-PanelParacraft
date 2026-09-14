#!/usr/bin/env python3
from pathlib import Path
import json, re, subprocess
ROOT=Path(__file__).resolve().parents[1]
checks=[]
def check(name, cond, detail=''): checks.append((name,bool(cond),detail))
def text(rel): return (ROOT/rel).read_text(encoding='utf-8')
manager='src/client/java/com/bossmystrix/submarine/client/SubmarineVeilLightManager.java'
boot='src/client/java/com/bossmystrix/submarine/client/SubmarineClientBootstrap.java'
color='src/main/java/com/bossmystrix/submarine/SubmarineColor.java'
for f in [manager,boot,color]: check('file:'+f,(ROOT/f).is_file())
M=text(manager); B=text(boot); C=text(color)
check('Veil AreaLight used','AreaLightData' in M and 'LightRenderHandle<AreaLightData>' in M)
check('one area light per rig','LightRenderHandle<AreaLightData> area;' in M)
check('two near accent point lights','PointLightData> bow' in M and 'PointLightData> stern' in M)
check('entity load event','ClientEntityEvents.ENTITY_LOAD' in B)
check('entity unload event','ClientEntityEvents.ENTITY_UNLOAD' in B)
check('no world entity scan','getEntitiesOfClass' not in M and 'entitiesForRendering' not in M)
check('10Hz update budget','UPDATE_INTERVAL_TICKS = 2' in M)
check('112 block area LOD','AREA_DISTANCE_SQ = 112.0 * 112.0' in M)
check('52 block accent LOD','ACCENT_DISTANCE_SQ = 52.0 * 52.0' in M)
check('adaptive DDA occlusion','OCCLUSION_DISTANCE_SQ = 48.0 * 48.0' in M)
check('area rig global cap','MAX_AREA_RIGS = 12' in M)
check('accent rig global cap','MAX_ACCENT_RIGS = 6' in M)
check('occlusion global cap','MAX_OCCLUDED_AREA_RIGS = 2' in M)
check('nearest-first overload LOD','Comparator.comparingDouble' in M and 'CANDIDATES.sort' in M)
check('raymarch disabled','setInscatteringStrength(0.0f)' in M)
check('no perspective dependency',all(x not in M for x in ['getCameraType(','getPerspective(','isFirstPerson','CameraType']))
check('no logging spam','LOGGER.' not in M and 'HydraDiagnostics.' not in M)
check('color-aware light rig',all(name in M for name in ['ROJO','AZUL','VERDE','MORADO','CYAN_TURQUESA','NARANJA','ROSA_MAGENTA','BLANCO_PLATA','CARMESI_OSCURO','MULTICOLOR','ORIGINAL']))
check('all enum colors represented',len(re.findall(r'^\s*[A-Z_]+\("',C,re.M))==11)
for p in ROOT.rglob('*.json'):
    try: json.loads(p.read_text(encoding='utf-8')); ok=True
    except Exception: ok=False
    check('json:'+str(p.relative_to(ROOT)),ok)
try:
    proc=subprocess.run(['javac','--release','21','-proc:none','-d','/tmp/sub_veil_syntax',str(ROOT/manager),str(ROOT/boot)],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=30)
    out=proc.stdout
    bad=[x for x in ["';' expected",'illegal start','reached end of file while parsing','not a statement','class, interface, enum, or record expected',"')' expected",'unclosed'] if x in out]
    check('javac parse smoke: no syntax diagnostics',not bad,','.join(bad))
except Exception as ex: check('javac parse smoke: no syntax diagnostics',False,str(ex))
passed=sum(ok for _,ok,_ in checks); failed=len(checks)-passed
lines=['BossMystrix Submarine - Veil light validation','Date: 2026-08-27',f'Result: {passed}/{len(checks)} PASS' if not failed else f'Result: {passed}/{len(checks)} PASS, {failed} FAIL','']
for n,ok,d in checks: lines.append(f"[{'PASS' if ok else 'FAIL'}] {n}"+(f' :: {d}' if d else ''))
(ROOT/'VALIDATION_REPORT_SUBMARINE_VEIL_LIGHTS_2026-08-27.txt').write_text('\n'.join(lines)+'\n',encoding='utf-8')
print('\n'.join(lines[:5]))
if failed:
    for n,ok,d in checks:
        if not ok: print('FAIL',n,d)
    raise SystemExit(1)
