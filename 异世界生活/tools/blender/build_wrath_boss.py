"""Reproducible Wrath asset build. Run with Blender --background --python.
Uses the installed Epic Fight BIPED bind matrices, never inferred joint order.
Blender Z-up metres, row-major local matrices; EF loader performs axis conversion.
"""
import bpy, json, math, zipfile
from pathlib import Path
from mathutils import Matrix, Vector, Euler

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'src/main/resources/assets/isekai_life'
HERE = Path(__file__).resolve().parent
JAR = next(Path('D:/mc').glob('*/versions/*/mods/epic-fight-20.14.17-*.jar'))
with zipfile.ZipFile(JAR) as z:
    reference = json.loads(z.read('assets/epicfight/animmodels/entity/biped.json'))
armature = reference['armature']
# Rotate the complete bind space, not just the visible mesh. Runtime registers
# this HumanoidArmature rather than using the unrotated BIPED inverse bind.
TURN = Matrix.Rotation(math.pi, 4, 'Z')
root_node=armature['hierarchy'][0]
a=root_node['transform']
root_node['transform']=[v for row in TURN @ Matrix([a[i:i+4] for i in range(0,16,4)]) for v in row]
names = armature['joints']
rest, parents, local = {}, {}, {}
def visit(node, parent=None):
    n = node['name']; a = node['transform']
    local[n] = Matrix([a[i:i+4] for i in range(0,16,4)])
    rest[n] = rest[parent] @ local[n] if parent else local[n]
    parents[n] = parent
    for child in node['children']: visit(child,n)
visit(armature['hierarchy'][0])
bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete(use_global=False)
data=bpy.data.armatures.new('EpicFight_BIPED'); rig=bpy.data.objects.new('Wrath_BIPED',data)
bpy.context.collection.objects.link(rig); bpy.context.view_layer.objects.active=rig; rig.select_set(True)
bpy.ops.object.mode_set(mode='EDIT')
for n in names:
    b=data.edit_bones.new(n); b.matrix=rest[n]; b.length=.18
    if parents[n]: b.parent=data.edit_bones[parents[n]]
bpy.ops.object.mode_set(mode='OBJECT'); rig.select_set(False)

# Material atlas: each polygon receives a real UV tile with forged grain.
colors=[(.29,.105,.055),(.075,.085,.10),(.22,.035,.018),(.95,.19,.018),(.64,.46,.24),(.025,.012,.009),(.98,.67,.15)]
size=512
img=bpy.data.images.new('Wrath forged atlas',width=size,height=size)
pixels=[]
for y in range(size):
    for x in range(size):
        tile=min(x//64,6); c=colors[tile];u=(x%64)/64;v=y/512
        grain=.70+.16*math.sin(x*13.7+y*7.3)+.09*math.sin(y*.38)
        if tile==1: grain+=.65*abs(math.sin(u*math.pi))**12+.16*math.sin(y*1.7+x*.1)**24
        if tile in (0,2): grain+=.16*math.sin(v*65+math.sin(u*12)*2)
        if tile==3: grain=.65+.6*abs(math.sin(v*20+u*7))**8
        pixels.extend([min(1,v*grain) for v in c]+[1])
img.pixels=pixels
tex=OUT/'textures/entity/boss/wrath_blacksmith_ef.png';tex.parent.mkdir(parents=True,exist_ok=True)
img.filepath_raw=str(tex);img.file_format='PNG';img.save();img.pack()
mat=bpy.data.materials.new('Forged iron / bare hide / magma');mat.use_nodes=True
node=mat.node_tree.nodes.new('ShaderNodeTexImage');node.image=img
bsdf=next(n for n in mat.node_tree.nodes if n.type=='BSDF_PRINCIPLED')
mat.node_tree.links.new(node.outputs['Color'],bsdf.inputs['Base Color'])
objects=[]
def finish(o,name,bone,tile):
    o.name=name;bpy.context.view_layer.objects.active=o
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    o.data.materials.append(mat)
    uv=o.data.uv_layers.active or o.data.uv_layers.new()
    for poly in o.data.polygons:
        for i,li in enumerate(poly.loop_indices):
            # Ordered polygon corners; avoid the old bow-tie UV mapping.
            corner=[(0,0),(1,0),(1,1),(0,1)][i%4]
            uv.data[li].uv=((tile*64+4+corner[0]*56)/512,(8+corner[1]*496)/512)
    vg=o.vertex_groups.new(name=bone);vg.add(list(range(len(o.data.vertices))),1,'REPLACE')
    mod=o.modifiers.new('BIPED skin','ARMATURE');mod.object=rig;o.parent=rig;objects.append(o)
    return o
def ell(name,p,s,bone,tile=0):
    detail=max(s)>.06
    bpy.ops.mesh.primitive_uv_sphere_add(segments=16 if detail else 8,ring_count=10 if detail else 4,location=p)
    o=bpy.context.object;o.scale=s;return finish(o,name,bone,tile)
def box(name,p,s,bone,tile=1):
    bpy.ops.mesh.primitive_cube_add(size=1,location=p);o=bpy.context.object;o.scale=s
    bevel=o.modifiers.new('Forged bevel','BEVEL');bevel.width=.025;bevel.segments=1
    bpy.ops.object.modifier_apply(modifier=bevel.name)
    return finish(o,name,bone,tile)
def rod(name,a,b,r1,r2,bone,tile):
    a,b=Vector(a),Vector(b);d=b-a
    bpy.ops.mesh.primitive_cone_add(vertices=10,radius1=r1,radius2=r2,depth=d.length,location=(a+b)/2)
    o=bpy.context.object;o.rotation_euler=d.to_track_quat('Z','Y').to_euler();return finish(o,name,bone,tile)
ell('Broad ribcage',(0,0,1.24),(.39,.23,.35),'Chest')
ell('Waist',(0,0,.91),(.28,.19,.23),'Torso')
for side,sgn in [('R',1),('L',-1)]:
    x=.125*sgn
    ell('Thigh '+side,(x,0,.58),(.15,.16,.25),'Thigh_'+side)
    box('Heavy boot '+side,(x,-.065,.19),(.29,.40,.35),'Leg_'+side)
    box('Boot toe '+side,(x,-.17,.075),(.30,.27,.14),'Leg_'+side)
    ell('Deltoid '+side,(sgn*.375,0,1.39),(.19,.19,.20),'Arm_'+side)
    ell('Biceps '+side,(sgn*.375,0,1.24),(.155,.155,.21),'Arm_'+side)
    ell('Forearm '+side,(sgn*.375,-.02,.99),(.145,.145,.19),'Hand_'+side)
    box('Iron cuff '+side,(sgn*.375,-.02,.90),(.27,.28,.13),'Hand_'+side)
    ell('Fist '+side,(sgn*.375,-.035,.82),(.14,.14,.12),'Hand_'+side)
ell('Bull neck',(0,0,1.54),(.20,.17,.17),'Head')
ell('Bare bull face',(0,-.025,1.73),(.235,.20,.255),'Head')
ell('Exposed muzzle',(0,-.205,1.65),(.20,.13,.115),'Head',0)
for s in [-1,1]:
    ell('Nostril',(s*.083,-.325,1.67),(.026,.012,.019),'Head',5)
    ell('Amber eye',(s*.115,-.193,1.79),(.045,.022,.026),'Head',6)
    box('Brow',(s*.115,-.18,1.835),(.115,.065,.04),'Head',0)
    ell('Ear',(s*.26,0,1.78),(.11,.065,.055),'Head')
    pts=[(s*.18,.02,1.88),(s*.32,.03,1.98),(s*.43,-.01,2.12),(s*.42,-.14,2.23),(s*.34,-.25,2.24)]
    for i in range(4):rod('Curved horn',pts[i],pts[i+1],.075*(1-i/4),.075*(1-(i+1)/4),'Head',4)
ell('Asymmetric black iron pauldron',(.39,0,1.49),(.25,.25,.15),'Arm_R',1)
for x in [.28,.40,.52]:rod('Pauldron spike',(x,.02,1.56),(x+.04,.02,1.75),.055,0,'Arm_R',1)
box('Left shoulder strap',(-.28,-.17,1.36),(.09,.08,.32),'Chest',2)
box('Apron bib',(0,-.232,1.18),(.44,.055,.44),'Chest',2)
box('Apron belt',(0,-.203,.91),(.56,.10,.10),'Torso',1)
box('Buckle',(0,-.267,.91),(.11,.035,.09),'Torso',4)
for s in [-1,1]:
    box('Split apron skirt',(s*.13,-.19,.70),(.25,.065,.34),'Thigh_R' if s>0 else 'Thigh_L',2)
for i in range(7):
    x=(i-3)*.052
    box('Magma inlay',(x,-.264,1.14+.05*math.sin(i)),(.018,.012,.25),'Chest',3)
# Anatomical and forged details, authored in the original modelling space.
for s in [-1,1]:
    ell('Pectoral',(s*.17,-.19,1.40),(.19,.09,.13),'Chest')
    rod('Ivory tusk',(s*.15,-.27,1.58),(s*.17,-.30,1.68),.033,0,'Head',4)
    ell('Cheek plane',(s*.16,-.16,1.69),(.09,.07,.11),'Head')
    rod('Lower eyelid',(s*.08,-.209,1.765),(s*.15,-.204,1.768),.015,.018,'Head',5)
    for k in range(3):
        box('Boot layered toe',(s*.125,-.23+k*.065,.13+k*.025),(.29,.07,.055),'Leg_R' if s>0 else 'Leg_L',1)
        box('Wrist band',(s*.375,-.02,.85+k*.055),(.29,.30,.022),'Hand_R' if s>0 else 'Hand_L',4)
    for k in range(3):
        box('Apron overlap',(s*.13,-.237-k*.004,.79-k*.09),(.245,.035,.10),'Thigh_R' if s>0 else 'Thigh_L',2)
for i in range(12):
    a=i*2*math.pi/12
    ell('Shoulder rivet',(.39+.21*math.cos(a),.21*math.sin(a),1.49),(.024,.024,.024),'Arm_R',4)
    rod('Shoulder rim',(.39+.235*math.cos(a),.235*math.sin(a),1.47),(.39+.235*math.cos(a+math.pi/6),.235*math.sin(a+math.pi/6),1.47),.027,.027,'Arm_R',1)
for i in range(9):
    x=-.27+i*.06;z=1.49-i*.047
    box('Diagonal leather harness',(x,-.257,z),(.08,.035,.095),'Chest',2)
    ell('Harness stud',(x,-.282,z),(.012,.012,.012),'Chest',4)
bpy.ops.mesh.primitive_torus_add(major_segments=20,minor_segments=6,location=(0,-.337,1.60),major_radius=.064,minor_radius=.013,rotation=(math.pi/2,0,0))
finish(bpy.context.object,'Bronze nose ring','Head',4)
# Sword basis derived at the grip in bind space:
# Build blade vertically along +Z (pommel at -Z, blade tip at +Z) with a natural
# slight forward/outward tilt so the greatsword is held upright in Rest/Idle/Walk
# instead of sticking out horizontally. Skinning still follows Tool_R.
grip=(TURN.inverted() @ rest['Tool_R']).translation
tilt=Euler((math.radians(12),math.radians(6),0),'XYZ').to_matrix().to_4x4()
tool=Matrix.Translation(grip) @ tilt
def weapon_box(name,p,s,tile):
    o=box(name,p,s,'Tool_R',tile)
    for v in o.data.vertices:v.co=tool @ v.co
weapon_box('Greatsword grip',(0,0,0),(.075,.075,.36),2)
weapon_box('Crossguard',(0,0,.20),(.58,.14,.09),4)
weapon_box('Black iron greatblade',(0,0,.86),(.29,.10,1.25),1)
weapon_box('Molten fuller',(0,-.057,.86),(.055,.018,1.20),3)
weapon_box('Molten fuller reverse',(0,.057,.86),(.055,.018,1.20),3)
weapon_box('Pommel',(0,0,-.22),(.15,.15,.16),4)
for s in [-1,1]:
    for k in range(3):weapon_box('Winged guard',(s*(.18+k*.065),0,.20+k*.025),(.09,.17,.12),1)
    for k in range(7):weapon_box('Serrated edge',(s*(.15+(k%2)*.025),0,.34+k*.15),(.065,.075,.11),4)
for k in range(6):weapon_box('Grip wrap',(0,0,.13-k*.05),(.09,.09,.018),4)
# Tapered sword tip along +Z.
o=rod('Blade point',(0,0,1.46),(0,0,1.68),.14,0,'Tool_R',1)
for v in o.data.vertices:v.co=tool @ v.co
# Bake one rigid 180-degree basis change into every mesh and the bind hierarchy.
for o in objects:
    for v in o.data.vertices:v.co=TURN @ v.co
    o.data.update()

def flat(m):return [round(v,6) for row in m for v in row]
def arr(stride,a):return dict(stride=stride,count=len(a)//stride,array=a)
pos=[];uvs=[];norm=[];indices=[];vi=[]
for o in objects:
    me=o.data;me.calc_loop_triangles();offset=len(pos)//3
    for v in me.vertices:pos.extend(v.co);vi.extend([names.index(o.vertex_groups[0].name),0])
    for tri in me.loop_triangles:
        for li in tri.loops:
            loop=me.loops[li];ui=len(uvs)//2;ni=len(norm)//3
            uv=me.uv_layers.active.data[li].uv;uvs.extend([uv.x,1-uv.y]);norm.extend(tri.normal)
            indices.extend([offset+loop.vertex_index,ui,ni])
vertices=dict(positions=arr(3,pos),uvs=arr(2,uvs),normals=arr(3,norm),vcounts=arr(1,[1]*(len(pos)//3)),weights=arr(1,[1.0]),vindices=arr(1,vi),parts={'noGroups':arr(3,indices)})
model=OUT/'animmodels/entity/wrath_blacksmith.json';model.parent.mkdir(parents=True,exist_ok=True)
model.write_text(json.dumps(dict(vertices=vertices,armature=armature),separators=(',',':')))

# Author six actions in Blender, then sample the actual evaluated pose matrices.
scene=bpy.context.scene;scene.render.fps=20
def pose(t,kind,duration):
    q=t/duration; angles={'Arm_R':(-8,0,-6),'Hand_R':(-12,0,0),'Arm_L':(-12,0,10),'Hand_L':(-18,0,0)};drop=0
    if kind=='idle': angles['Chest']=(2*math.sin(q*2*math.pi),0,0)
    elif kind=='walk':
        a=math.sin(q*2*math.pi);angles.update(Thigh_R=(22*a,0,0),Thigh_L=(-22*a,0,0),Leg_R=(max(0,-a)*28,0,0),Leg_L=(max(0,a)*28,0,0));drop=.025*(math.cos(q*4*math.pi)-1)
    elif kind=='stagger':
        a=min(t/.35,1,max(0,(duration-t)/.35));drop=-.30*a
        angles.update(Thigh_R=(-70*a,0,0),Leg_R=(100*a,0,0),Thigh_L=(15*a,0,0),Leg_L=(75*a,0,0),Chest=(30*a,0,0),Head=(20*a,0,0))
    else:
        hit={'heavy_sweep':1.2,'sword_plant':1.5,'overhead_cleave':1.9}[kind]
        a=min(t/(hit-.15),1);strike=max(0,min((t-hit+.15)/.15,1));recover=max(0,(t-hit)/(duration-hit));hold=1-recover
        if kind=='heavy_sweep':
            angles.update(Chest=(0,(55*a-115*strike)*hold,0),Arm_R=(-70*a*hold,0,-45*a*hold),Hand_R=(-40,0,0))
        else:
            lift=(-150*a+205*strike)*hold
            angles.update(Arm_R=(lift,0,-20*hold),Arm_L=(lift,0,20*hold),Hand_R=(-30*hold,0,0),Hand_L=(-30*hold,0,0),Chest=(30*strike*hold,0,0));drop=-.12*strike*hold
    for b in rig.pose.bones:
        b.rotation_mode='XYZ';b.rotation_euler=Euler(tuple(math.radians(v) for v in angles.get(b.name,(0,0,0))));b.location=(0,0,0)
    rig.pose.bones['Root'].location.y=drop
clips={ 'idle':3.2,'walk':1.6,'heavy_sweep':2.15,'sword_plant':2.65,'overhead_cleave':3.25,'stagger':4.5 }
ad=OUT/'animmodels/animations/boss/wrath';ad.mkdir(parents=True,exist_ok=True)
for kind,duration in clips.items():
    rig.animation_data_clear();action=bpy.data.actions.new('wrath_'+kind);rig.animation_data_create();rig.animation_data.action=action;action.use_fake_user=True
    frames=range(round(duration*20)+1)
    for f in frames:
        scene.frame_set(f);pose(f/20,kind,duration)
        for b in rig.pose.bones:
            b.keyframe_insert('rotation_euler',frame=f,group=b.name);b.keyframe_insert('location',frame=f,group=b.name)
    tracks={n:dict(name=n,time=[],transform=[]) for n in names}
    for f in frames:
        scene.frame_set(f);bpy.context.view_layer.update()
        for n in names:
            b=rig.pose.bones[n];m=b.parent.matrix.inverted() @ b.matrix if b.parent else b.matrix
            tracks[n]['time'].append(f/20);tracks[n]['transform'].append(flat(m))
    (ad/('wrath_'+kind+'.json')).write_text(json.dumps({'animation':list(tracks.values())},separators=(',',':')))
rig.animation_data.action=bpy.data.actions['wrath_idle'];scene.frame_set(0)
scene.frame_end=64
for o in bpy.context.selected_objects:o.select_set(False)
rig.select_set(True);bpy.context.view_layer.objects.active=rig
bpy.ops.wm.save_as_mainfile(filepath=str(HERE/'wrath_blacksmith.blend'))
report={'source_jar':JAR.name,'vertices':len(pos)//3,'triangles':len(indices)//9,'joints':len(names),'clips':clips,'texture':[size,size]}
(HERE/'export_report.json').write_text(json.dumps(report,indent=2));print('WRATH_EXPORT_OK',report)
