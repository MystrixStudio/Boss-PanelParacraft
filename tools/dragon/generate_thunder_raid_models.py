"""R101: reproducible, code-authored 3D effects. Bedrock 1.12 geometry, editable in Blockbench."""
from pathlib import Path
import json, math
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'src/main/resources/assets/bossmystrix/geo/thunder_fx'
OUT.mkdir(parents=True,exist_ok=True)
MODELS={}
def cube(x,y,z,w,h,d,angle=0,axis='z',pivot=(0,0,0)):
 c={'origin':[x,y,z],'size':[w,h,d],'uv':[0,0]}
 if angle:
  c['pivot']=list(pivot);c['rotation']=[angle if axis=='x' else 0,angle if axis=='y' else 0,angle if axis=='z' else 0]
 return c
def radial(n,r,y,w,h,d,offset=0):
 return [cube(r-w/2,y,-d/2,w,h,d,360*i/n+offset,'y') for i in range(n)]
def torus(n,r,y,thick=2):
 return radial(n,r,y,thick,thick,2*r*math.tan(math.pi/n)+0.5)
def add(name,shell,accent,core):MODELS[name]={'shell':shell,'accent':accent,'core':core}
add('storm_lance', [cube(-2,-20,-2,4,32,4),cube(-5,5,-2,10,4,4),cube(-2,13,-2,4,9,4,45)], radial(4,5,0,2,12,2), [cube(-.8,-22,-.8,1.6,43,1.6)])
add('ion_chakram',torus(12,13,0,3), torus(8,8,-1,2)+radial(8,14,-2,3,6,3,22.5), [cube(-2,-3,-2,4,6,4)]+radial(4,7,0,10,1,1))
add('cross_prism',[cube(-3,-12,-3,6,24,6)]+radial(4,12,-2,15,4,4),radial(4,8,-8,2,16,2,45),[cube(-1,-15,-1,2,30,2),cube(-19,-.5,-.5,38,1,1),cube(-.5,-.5,-19,1,1,38)])
add('rift_blade',[cube(-2,-18,-2,4,32,4),cube(-13,0,-2,26,4,4),cube(-2,10,-2,4,12,4,35)], [cube(1,-12,-1,3,30,2,-16),cube(-4,-8,-1,3,18,2,20)], [cube(-.5,-18,-.5,1,34,1),cube(-11,1,-.5,22,1,1)])
add('thunder_hammer',[cube(-2,-23,-2,4,30,4),cube(-14,3,-6,28,12,12)], [cube(-17,2,-7,4,14,14),cube(13,2,-7,4,14,14)]+torus(8,5,-8,1.5),[cube(-12,7,-6.2,24,3,12.4),cube(-.7,-23,-.7,1.4,32,1.4)])
add('orbital_crown',torus(10,12,-4,3)+radial(5,12,-3,3,14,3),torus(10,12,1,1.4)+radial(5,12,8,3,8,3,36),[cube(-3,-7,-3,6,14,6,45)]+radial(5,12,-1,1,13,1))
add('arc_trident',[cube(-2,-22,-2,4,38,4),cube(-12,2,-2,24,4,4),cube(-12,2,-2,4,18,4),cube(8,2,-2,4,18,4)], [cube(-15,14,-1,3,8,2,-25),cube(12,14,-1,3,8,2,25)], [cube(-.6,-24,-.6,1.2,46,1.2),cube(-10.5,5,-.6,1,16,1.2),cube(9.5,5,-.6,1,16,1.2)])
add('plasma_scythe',[cube(-2,-24,-2,4,42,4),cube(0,10,-2,22,5,4,-20),cube(16,2,-2,5,14,4,-35)], [cube(0,15,-1,18,3,2,-20),cube(15,5,-1,3,12,2,-35)], [cube(-.7,-22,-.7,1.4,41,1.4),cube(2,11,-.6,18,1,1.2,-20)])
add('storm_totem',[cube(-6,-12,-6,12,24,12),cube(-9,-13,-9,18,3,18),cube(-9,10,-9,18,3,18)],radial(4,8,-7,3,14,3,45)+torus(8,13,0,1.5),[cube(-2,-15,-6.1,4,30,12.2),cube(-6.1,-1,-2,12.2,2,4)])
add('gyre_cage',torus(8,12,-10,2)+torus(8,12,10,2)+radial(8,12,-10,2,22,2),torus(12,17,0,1.5)+radial(4,16,-3,4,6,4,45),[cube(-3,-3,-3,6,6,6,45)]+torus(8,7,0,1))
add('star_shuriken',radial(8,10,-1,19,3,4,22.5)+[cube(-5,-3,-5,10,6,10)],radial(8,17,-.5,8,2,2,22.5),[cube(-2,-4,-2,4,8,4)]+radial(8,7,0,16,1,1,22.5))
add('void_drill',[cube(-5,-10,-5,10,20,10)]+[cube(-8+i,-8+i*4,-8+i,16-i*2,3,16-i*2,i*25,'y') for i in range(5)],radial(4,8,-12,3,25,3,45),[cube(-1,-18,-1,2,36,2)]+torus(8,11,-8,1))
for name,groups in MODELS.items():
 bones=[{'name':'root','pivot':[0,0,0]}]+[{'name':role,'parent':'root','pivot':[0,0,0],'cubes':cubes} for role,cubes in groups.items()]
 data={'format_version':'1.12.0','minecraft:geometry':[{'description':{'identifier':'geometry.bossmystrix.'+name,'texture_width':16,'texture_height':16,'visible_bounds_width':8,'visible_bounds_height':8,'visible_bounds_offset':[0,0,0]},'bones':bones}]}
 (OUT/(name+'.geo.json')).write_text(json.dumps(data,indent=2)+'\n')
print('Generated',len(MODELS),'distinct meshes;',sum(sum(len(c) for c in m.values()) for m in MODELS.values()),'cuboids total')
