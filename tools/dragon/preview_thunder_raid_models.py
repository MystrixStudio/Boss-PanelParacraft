"""Orthographic preview of the exact exported meshes; this is not a Minecraft screenshot."""
from pathlib import Path
import math,json,numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.collections import PolyCollection
root=Path(__file__).resolve().parents[2]
names=['storm_lance','ion_chakram','cross_prism','rift_blade','thunder_hammer','orbital_crown','arc_trident','plasma_scythe','storm_totem','gyre_cage','star_shuriken','void_drill']
labels=['Lanza de tormenta','Chakram iónico','Prisma cruzado','Hoja de ruptura','Martillo del trueno','Corona orbital','Tridente de arco','Guadaña de plasma','Tótem de tormenta','Jaula giratoria','Shuriken estelar','Taladro del vacío']
faces=[[0,3,2,1],[4,5,6,7],[0,4,7,3],[1,2,6,5],[0,1,5,4],[3,7,6,2]]
def rot(x,y,z):
 x,y,z=np.deg2rad([x,y,z]);cx,sx,cy,sy,cz,sz=math.cos(x),math.sin(x),math.cos(y),math.sin(y),math.cos(z),math.sin(z)
 return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
view=rot(18,-30,-7)
fig,axes=plt.subplots(3,4,figsize=(14,11),facecolor='#080d21')
fig.suptitle('THUNDER / ARSENAL 3D',color='#eaf4ff',fontsize=24,weight='bold',y=.97)
fig.text(.5,.924,'12 modelos originales · geometría editable · Mystrix R101',ha='center',color='#8aace0',fontsize=11)
for ax,name,label in zip(axes.flat,names,labels):
 ax.set_facecolor('#0e1630');patches=[]
 d=json.loads((root/'src/main/resources/assets/bossmystrix/geo/thunder_fx'/f'{name}.geo.json').read_text())
 for bone in d['minecraft:geometry'][0]['bones']:
  role=bone['name'];color=np.array([.80,.94,1]) if role=='core' else np.array([.10,.56,1]) if role=='accent' else np.array([.62,.10,.95])
  for cube in bone.get('cubes',[]):
   o=np.array(cube['origin']);s=np.array(cube['size']);pivot=np.array(cube.get('pivot',[0,0,0]));r=rot(*cube.get('rotation',[0,0,0]))
   verts=np.array([[0,0,0],[1,0,0],[1,1,0],[0,1,0],[0,0,1],[1,0,1],[1,1,1],[0,1,1]])*s+o
   verts=((verts-pivot)@r.T+pivot)@view.T
   for i,face in enumerate(faces):
    v=verts[face];shade=1 if role=='core' else [.58,.80,.68,.88,.52,1][i]
    patches.append((v[:,2].mean(),v[:,:2],color*shade))
 patches.sort(key=lambda p:p[0])
 ax.add_collection(PolyCollection([p[1] for p in patches],facecolors=[p[2] for p in patches],edgecolors='none',antialiaseds=True))
 ax.set(xlim=(-34,34),ylim=(-31,31),aspect='equal');ax.set_xticks([]);ax.set_yticks([])
 for spine in ax.spines.values():spine.set_visible(False)
 ax.set_title(label,color='#ddeaff',fontsize=11,pad=2)
fig.text(.5,.035,'Vista de los archivos .geo.json. La iluminación y animación en juego dependen del render de Minecraft y Veil.',ha='center',color='#728eae',fontsize=10)
fig.subplots_adjust(top=.88,bottom=.08,hspace=.23,wspace=.08)
out=root/'docs/THUNDER_R101_MODELS.png';fig.savefig(out,dpi=150,facecolor=fig.get_facecolor());print(out)
