"""Run meaningful production-math tests and validate the exported model assets without game libraries."""
import subprocess, tempfile, pathlib, os, json, math, shutil
root=pathlib.Path(__file__).resolve().parents[2]
java_home=os.environ.get('JAVA_HOME')
javac=str(pathlib.Path(java_home)/'bin/javac') if java_home else shutil.which('javac')
java=str(pathlib.Path(java_home)/'bin/java') if java_home else shutil.which('java')
with tempfile.TemporaryDirectory() as out:
 subprocess.run([javac,'-d',out,str(root/'src/main/java/com/bossmystrix/dragon/combat/FairTargetRotation.java'),str(root/'src/main/java/com/bossmystrix/dragon/combat/ThunderStrikeMath.java'),str(root/'tools/dragon/ThunderRaidInvariants.java')],check=True)
 subprocess.run([java,'-cp',out,'ThunderRaidInvariants'],check=True)
paths=sorted((root/'src/main/resources/assets/bossmystrix/geo/thunder_fx').glob('*.geo.json'))
assert len(paths)==12
geometries=set();total=0
for p in paths:
 d=json.loads(p.read_text());g=d['minecraft:geometry'][0];geometries.add(json.dumps(g['bones'],sort_keys=True))
 count=0
 for bone in g['bones']:
  assert 'rotation' not in bone and bone['pivot']==[0,0,0], 'Baker requires identity bone transforms'
  for c in bone.get('cubes',[]):
   for key in ['origin','size','pivot','rotation']:
    if key in c:assert len(c[key])==3 and all(math.isfinite(v) for v in c[key])
   assert all(v>0 for v in c['size']), 'Degenerate cube'
   count+=1
 assert 0<count<=128
 total+=count
assert len(geometries)==12,'Duplicate meshes'
print(f'PASS: 12 distinct valid Blockbench geometries, {total} nondegenerate cuboids.')
