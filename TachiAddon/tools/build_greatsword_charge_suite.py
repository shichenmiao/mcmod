"""D:/blender.exe -b --factory-startup --python-exit-code 1 -P tools/build_greatsword_charge_suite.py
Analytic IK baked to template deform bones. +Y forward, +X right, +Z up.
"""
import json, math, hashlib
from pathlib import Path
import bpy
import numpy as np
from mathutils import Matrix, Vector

BASE = Path(__file__).resolve().parents[1]
TEMPLATE = Path(r'D:\Epicfight_Blender\Epicfight_Blender\IKBipedCombatAnimations-V1.1.blend')
EXPORTER = TEMPLATE.parent / 'mc-efm-export-blender3_IK/export_mc_json.py'
ASSET = BASE / 'src/main/resources/assets/tachiaddon/animmodels/animations/biped'
OUT = BASE / 'preview/greatsword_charge_suite'
BLEND = BASE / 'preview/blend/greatsword_charge_suite.blend'
FPS, END = 60, 102
import zipfile
BEGIN=Vector((0,0,-.2))
TIP=Vector((0,-.24,-1.8))

def calibrate(bones):
    with zipfile.ZipFile(BASE/'libs/epic-fight-20.14.17-mc1.20.1-forge.jar') as jar:
        skin=json.loads(jar.read('assets/epicfight/item_skins/iron_greatsword.json'))['trail']
        assert Vector(skin['begin_pos'])==BEGIN and Vector(skin['end_pos'])==TIP
        tracks=json.loads(jar.read('assets/epicfight/animmodels/animations/biped/living/hold_greatsword.json'))['animation']
    local={j['name']:Matrix([j['transform'][0][i:i+4] for i in range(0,16,4)]) for j in tracks}
    m=Matrix.Identity(4)
    bone=bones['Tool_R']
    while bone:
        m=local[bone.name]@m
        bone=bone.parent
    rise=(m.to_3x3()@TIP).z
    print('EF calibration',rise,m@TIP,flush=True)
    assert rise>.4 and (m@(TIP)-m@BEGIN).z>0
    return rise,(m@TIP).z

def tool_rotation(az,el):
    # Azimuth from forward toward actor right. Map the exact tip ray to d.
    d=Vector((math.sin(az)*math.cos(el), math.cos(az)*math.cos(el),math.sin(el)))
    x=Vector((math.cos(az),-math.sin(az),0))
    up=x.cross(d)
    y=(up*1.8-d*.24).normalized()
    return Matrix((x,y,x.cross(y))).transposed().to_4x4()

def smooth(t):
    t=max(0,min(1,t)); return t*t*(3-2*t)
def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def flat(m): return [round(x,6) for row in m for x in row]
def write(p,v): p.write_text(json.dumps(v,indent=2,allow_nan=False)+'\n',encoding='utf-8')
def orient(pos, direction):
    y=Vector(direction).normalized(); x=Vector((1,0,0))
    x=(x-y*x.dot(y)).normalized(); z=x.cross(y)
    m=Matrix((x,y,z)).transposed().to_4x4(); m.translation=pos
    return m
def solve(a,b,l1,l2,pole):
    d=b-a; length=min(d.length,l1+l2-0.0001); n=d.normalized()
    p=Vector(pole); p=(p-n*p.dot(n)).normalized()
    along=(l1*l1-l2*l2+length*length)/(2*length)
    elbow=a+n*along+p*math.sqrt(max(0,l1*l1-along*along))
    return elbow,a+n*length

def main():
    OUT.mkdir(parents=True,exist_ok=True); BLEND.parent.mkdir(parents=True,exist_ok=True)
    hashes={str(p):digest(p) for p in (TEMPLATE,EXPORTER)}
    bpy.ops.wm.open_mainfile(filepath=str(TEMPLATE))
    scene=bpy.context.scene
    rig=next(o for o in scene.objects if o.type=='ARMATURE')
    bones=rig.data.bones
    rise,official_z=calibrate(bones)
    names=[b.name for b in bones if b.use_deform]
    assert len(names)==20
    bpy.context.view_layer.objects.active=rig
    rig.select_set(True)
    bpy.ops.object.mode_set(mode='EDIT')
    for b in rig.data.edit_bones: b.use_connect=False
    bpy.ops.object.mode_set(mode='OBJECT')
    rest={b.name:(b.parent.matrix_local.inverted()@b.matrix_local if b.parent else b.matrix_local.copy()) for b in bones}
    rig.animation_data_clear(); rig.location=(0,0,0)
    for pb in rig.pose.bones:
        for c in pb.constraints: c.mute=True
        pb.rotation_mode='QUATERNION'
    scene.render.fps=FPS; scene.render.fps_base=1; scene.frame_start=0; scene.frame_end=END

    # Frame, travel, height, lean, left yaw, wrist XYZ, azimuth, elevation,
    # flight blend, hip X, spine side bend.
    ready=(0,0,.575,12,28,-.315,.32,.065,-118,38,0,-.065,5)
    load=(7,0,.438,17,41,-.365,.175,.15,-134,32,0,-.164,12)
    clips={
      'hold':[ready,(36,0,.546,14,29,-.323,.30,.043,-120,35,0,-.078,6),(72,*ready[1:])],
      'pulse':[ready,load,(10,0,.453,17,40,-.355,.19,.14,-135,31,0,-.16,11),
               (16,0,.589,11,26,-.305,.33,.07,-115,40,0,-.058,4),(20,*ready[1:])],
      'slash':[ready,(10,0,.39,23,44,-.36,.18,.17,-137,32,0,-.17,13),
        (14,1.45,1.08,15,41,-.33,.23,.22,-128,35,.69,-.26,17),
        (20,3.06,1.59,9,40,-.34,.26,.25,-115,37,1,-.34,21),
        (34,3.57,1.675,6,43,-.35,.24,.27,-120,35,1,-.39,24),
        (48,3.8,1.645,5,45,-.36,.22,.28,-124,33,1,-.42,26),
        (51,3.89,1.51,14,32,-.31,.365,.23,-86,41,.91,-.32,19),
        (54,4.01,1.15,30,4,-.04,.48,.015,-13,21,.63,-.10,4),
        (57,4.12,.68,46,-19,.215,.41,-.22,29,-4,.28,.06,-8),
        (60,4.2,.395,54,-32,.34,.275,-.31,56,-16,0,.135,-12),
        (63,4.35,.335,59,-37,.35,.24,-.32,61,-14,0,.155,-14),
        (70,4.61,.36,55,-34,.335,.25,-.32,60,-15,0,.143,-12),
        (80,4.70,.405,51,-31,.33,.26,-.32,56,-16,0,.124,-10),
        (87,4.70,.495,41,-24,.30,.30,-.31,48,-12,0,.09,-7),
        (97,4.70,.64,14,-9,.15,.38,-.165,25,15,0,.02,-1),
        (102,4.70,.68,6,-5,.10,.39,-.12,15,38,0,0,0)]}

    def sample(keys,f):
        # Shape-preserving Hermite. Keep momentum through intermediate keys.
        if f==keys[-1][0]: return keys[-1][1:]
        i=next(i for i,k in enumerate(keys) if k[0]>f)-1
        a,b=keys[i:i+2]
        h=b[0]-a[0]; t=(f-a[0])/h
        def slope(i,j):
            if i==0 or i==len(keys)-1: return 0
            x,y,z=keys[i-1:i+2]
            u=(y[j]-x[j])/(y[0]-x[0]); v=(z[j]-y[j])/(z[0]-y[0])
            return 2*u*v/(u+v) if u*v>0 else 0
        return [a[j]+(b[j]-a[j])*smooth(t)+h*t*(1-t)*((1-t)*slope(i,j)-t*slope(i+1,j))
                for j in range(1,len(a))]

    def limb(name,start,direction):
        # Parallel transport the transverse axis through near-horizontal arm poses.
        if name not in axes:
            m=orient(start,direction)
        else:
            prev=axes[name]
            m=prev.col[1].xyz.rotation_difference(direction.normalized()).to_matrix().to_4x4()@prev
            m.translation=start
        axes[name]=m
        return m

    def pose(clip,f):
        y,z,lean,yaw,gx,gy,gz,az,el,air,hx,bend=sample(clips[clip],f)
        root=Vector((hx,y,z)); w={}
        def rot(deg,axis): return Matrix.Rotation(math.radians(deg),4,axis)
        w['Root']=rot(-9*air,'Y')@bones['Root'].matrix_local.copy(); w['Root'].translation=root
        for n in ('Torso','Chest','Head','Shoulder_R','Shoulder_L'):
            m=w[bones[n].parent.name]@rest[n]
            pos=m.translation.copy()
            if n in ('Torso','Chest','Head'):
                weight={'Torso':.49,'Chest':1,'Head':.23}[n]
                pitch=lean if n!='Head' else lean*.53
                m=rot(bend*(.25 if n=='Head' else 1),'Y')@rot(-pitch,'X')@rot(yaw*weight,'Z')@bones[n].matrix_local
            elif n=='Shoulder_R':
                m=rot(min(38,max(8,yaw*.98)),'Z')@m
            else:
                m=rot(-min(32,max(8,-yaw*.9)),'Z')@m
            w[n]=m; m.translation=pos
        grip=w['Head'].translation+Vector((gx,gy,gz))
        az,el=map(math.radians,(az,el))
        starts={s:(w['Shoulder_'+s]@rest['Arm_'+s]).translation for s in 'RL'}
        for _ in range(18):
            pitch=el
            if clip=='slash' and 57<f<87:
                weight=min(smooth((f-57)/3),1-smooth((f-80)/7))
                pitch+=(math.asin((.012-grip.z)/TIP.length)-el)*weight
            rotation=tool_rotation(az,pitch)
            blade=-rotation.col[2].xyz
            for s in 'LR':
                center=starts[s]+blade*(.186 if s=='L' else 0)
                delta=grip-center
                if delta.length>.566: grip=center+delta.normalized()*.566
        for side,sign in [('R',1),('L',-1)]:
            arm='Arm_'+side; hand='Hand_'+side; tool='Tool_'+side
            start=starts[side]
            wrist=grip-blade*(0 if side=='R' else .186)
            elbow,end=solve(start,wrist,bones[arm].length,bones[hand].length,(sign,-.36,-.65) if side=="R" else (-.7,-.08,-1.3))
            assert (end-wrist).length<.0001,(clip,f,side)
            w[arm]=limb(arm,start,elbow-start); w[hand]=limb(hand,elbow,wrist-elbow)
            w[tool]=rotation.copy(); w[tool].translation=wrist
            w['Elbow_'+side]=w[arm]@rest['Elbow_'+side]
            thigh='Thigh_'+side; leg='Leg_'+side
            hip=(w['Root']@rest[thigh]).translation
            ankle=Vector((sign*.30,y-sign*.215,.055))
            flight=hip+Vector((-.365,.30,-.17) if side=='L' else (.53,-.38,-.367))
            if air>0: ankle.z=max(ankle.z,z-.48)
            ankle=ankle.lerp(flight,air)
            pole=Vector((sign*.46,1,.05)).lerp(Vector((-1.12,1.45,1.5) if side=='L' else (.24,1,.04)),air)
            knee,ankle=solve(hip,ankle,bones[thigh].length,bones[leg].length,pole)
            w[thigh]=orient(hip,knee-hip); w[leg]=orient(knee,ankle-knee)
            w['Knee_'+side]=w[thigh]@rest['Knee_'+side]
        return w

    prefix='greatsword_charge_'
    def path(c): return ASSET/(prefix+c+'.json')
    for c,keys in clips.items():
        rig.animation_data_clear()
        previous={}; axes={}
        for f in range(keys[-1][0]+1):
            w=pose(c,f)
            if f==0: first=w
            if c in ("pulse","hold") and f==keys[-1][0]: w=first
            for n in names:
                p=bones[n].parent
                local=w[p.name].inverted()@w[n] if p else w[n]
                pb=rig.pose.bones[n]
                pb.matrix_basis=rest[n].inverted()@local
                q=pb.rotation_quaternion.copy()
                if n in previous and previous[n].dot(q)<0: q.negate()
                previous[n]=q; pb.rotation_quaternion=q; pb.scale=(1,1,1)
                for prop in ('location','rotation_quaternion'): pb.keyframe_insert(prop,frame=f,group=n)
        action=rig.animation_data.action
        action.name=prefix+c; action.use_fake_user=True
        scene.frame_set(0)
        times=[round(i/FPS,6) for i in range(keys[-1][0]+1)]
        tracks=[dict(name=n,time=times,transform=[]) for n in names]
        for f in range(len(times)):
            scene.frame_set(f)
            for j in tracks: j['transform'].append(flat(relative(rig.pose.bones[j['name']])))
        write(path(c),dict(animation=tracks))
        mask=dict(layer='COMPOSITE_LAYER',priority='HIGH',masks=[dict(livingmotion='ALL',type='root_upper_joints')])
        trail=dict(trail_effects=[dict(start_time=times[48],end_time=times[60],joint='Tool_R',item_skin_hand='main_hand')]) if c=='slash' else None
        write(ASSET/'data'/path(c).name,trail or mask)
    scene.timeline_markers.clear()
    for f,label in [(0,'READY'),(10,'TAKEOFF'),(20,'HANG'),(48,'RELEASE'),(60,'IMPACT'),(80,'LIFT'),(102,'END')]:
        scene.timeline_markers.new(label,frame=f)
    setup(scene,rig)
    scene.frame_set(48); bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND))
    bpy.ops.wm.open_mainfile(filepath=str(BLEND))
    scene=bpy.context.scene
    rig=next(o for o in scene.objects if o.type=='ARMATURE')
    report=[]; joins={}; contacts=[]; angles=[]
    for c in clips:
        select(rig,c)
        tracks=json.loads(path(c).read_text())['animation']
        def frame(i): return np.array([j['transform'][i] for j in tracks])
        if c=='hold': initial=frame(0)
        for i in ([0,-1] if c!='slash' else [0]):
            joins[c+str(i)]=float(np.max(abs(frame(i)-initial)))
        error=0; twists=[]; roots=[]; gap=0; step=0
        for f in range(clips[c][-1][0]+1):
            scene.frame_set(f)
            pb=rig.pose.bones
            matrices=[relative(pb[n]) for n in names]
            error=max(error,float(np.max(abs(np.array([list(x for row in m for x in row) for m in matrices])-frame(f)))))
            if f:
                for a,b in zip(last,matrices):
                    dot=abs(a.to_quaternion().dot(b.to_quaternion()))
                    step=max(step,math.degrees(2*math.acos(min(1,dot))))
            last=matrices
            axis=pb['Chest'].matrix.col[0]
            twists.append(math.degrees(math.atan2(axis.y,axis.x)))
            roots.append(pb['Root'].head.copy())
            tool=pb['Tool_R'].matrix
            gap=max(gap,(tool@Vector((0,0,.186))-pb['Hand_L'].tail).length)
            tip=tool@TIP
            preview=scene.objects['EF blade'].matrix_world
            assert (preview@TIP-tip).length<1e-5 and (preview@BEGIN-tool@BEGIN).length<1e-5
            if c=='slash':
                contacts.append(tip)
                if 20<=f<=48:
                    def knee(s):
                        leg=pb['Leg_'+s]
                        return math.degrees((pb['Thigh_'+s].head-leg.head).angle(leg.tail-leg.head))
                    angles.append((knee('L'),knee('R')))
            else:
                assert tip.z>tool.translation.z+.6 and tip.x<-.8
        assert step<32 and len(tracks)==20
        if c=='pulse': assert 12<=twists[7]-twists[0]<=15
        print(c,error,max(twists),gap,step,flush=True)
        assert error<1e-4 and gap<1e-4
        report.append(f'| {c} | {len(tracks)} | {f+1} | {f/FPS:.6f} | {max(twists):.2f}° | {error:.8f} | {gap:.7f} |')
    print(angles[0],contacts[48],contacts[54],contacts[60],flush=True)
    assert abs(roots[48].y-3.8)<1e-4 and abs(roots[80].y-roots[60].y-.5)<1e-4
    assert max(joins.values())==0
    assert all(l<90 and r>168 for l,r in angles)
    assert contacts[48].x<-1 and contacts[60].x>1 and contacts[54].y>roots[54].y+1.5
    assert min(v.z for v in contacts[:60])>.03 and all(abs(v.z-.012)<.001 for v in contacts[60:81])
    assert all(digest(Path(p))==h for p,h in hashes.items())
    left,right=zip(*angles)
    (OUT/'README.md').write_text(f"""# 大剑蓄力组 · 60 FPS

在项目根目录执行 `D:/blender.exe -b --factory-startup --python-exit-code 1 -P tools/build_greatsword_charge_suite.py`。
工程中选择骨架，Action Editor 切换 greatsword_charge_ 前缀的三个动作，分别播放 F0–72、0–20、0–102。原模板和导出脚本 SHA-256 前后未变。

|动作|关节|每关节采样|时长 s|胸部最大左转|工程回读最大误差|左手离柄最大距离|
|---|---:|---:|---:|---:|---:|---:|
{chr(10).join(report)}

逐帧比较保存工程与磁盘 JSON 的父相对矩阵，Root 用骨架空间。相对 hold F0 的最大元素误差为 hold 末 {joins['hold-1']}，pulse 首/末 {joins['pulse0']} / {joins['pulse-1']}，slash 首 {joins['slash0']}。只保证这些采样点完全重合，循环中途切换仍有呼吸幅度差。root_upper_joints 下实际腿姿取决于游戏底层动作。

## 官方轴校准与左上至右下斜劈

从 20.14.17 JAR 读取 iron_greatsword 的 trail，Tool_R 局部 (0,0,-0.2) → (0,-0.24,-1.8)。按模板父链合成 hold_greatsword F0，剑尖相对腕部向量世界 Z = {rise:.6f} > 0.4，世界高度 {official_z:.6f}。工程回读逐帧核验预览网格两端与骨骼变换差小于 1e-5。示意剑外形按拖尾端点构造，未做游戏实测。

F10 起跳 0.166667 s，F20 慢放 0.333333 s，F48 爆发 0.800 s，**F60 砸地开裂 1.000 s**，F80 稳身 1.333333 s，F102 结束 1.700 s。
建议 Java Phase 用 start 0，antic 10/60，preDelay 0.8，contact 1.033333，recovery 80/60，end 1.7。跨过 1.0 s 时单次触发开裂，拖尾 F48–60。未改 Java。

- F20–48 左膝 {min(left):.2f}–{max(left):.2f}°，右膝 {min(right):.2f}–{max(right):.2f}°（180° 伸直）。F48 胯 X {roots[48].x:.3f} 格，相对 F0 左移 {roots[0].x-roots[48].x:.3f} 格。
- Root 最大抬升 {max(v.z for v in roots)-roots[0].z:.3f} 格。F20、48、60、80 前进量 {tuple(round(roots[i].y,3) for i in (20,48,60,80))} 格，落地滑行 {roots[80].y-roots[60].y:.3f} 格。
- F48、54、60 剑尖世界 XYZ（右、前、上）依次为 {[tuple(round(x,4) for x in contacts[i]) for i in (48,54,60)]}。F60 尖端 Z {contacts[60].z:.6f}，F60–80 最低 {min(v.z for v in contacts[60:81]):.6f}。
""",encoding='utf8')
    sheets(scene,rig)

def relative(pb):
    return pb.parent.matrix.inverted_safe()@pb.matrix if pb.parent else pb.matrix.copy()

def select(rig,c):
    action=bpy.data.actions['greatsword_charge_'+c]
    rig.animation_data.action=action
    rig.animation_data.action_slot=action.slots[0]

def setup(scene,rig):
    scene.render.engine='BLENDER_WORKBENCH'
    scene.render.resolution_x=560; scene.render.resolution_y=560; scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='PNG'
    sh=scene.display.shading; sh.light='STUDIO'; sh.color_type='MATERIAL'
    sh.show_shadows=True; sh.show_cavity=True; sh.cavity_type='BOTH'
    sh.background_type='WORLD'; scene.world.color=(.025,.035,.055)
    def material(name,color):
        m=bpy.data.materials.new(name); m.diffuse_color=(*color,1); return m
    body=material('Actor - teal',(.08,.48,.58)); steel=material('Blade - pale steel',(.7,.83,.92))
    gold=material('Grip - amber',(1,.48,.06)); grid=material('Grid',(.18,.23,.29))
    for o in list(scene.objects):
        if o.type=='MESH':
            o.data.materials.clear(); o.data.materials.append(body)
    def cube(name,loc,scale,material):
        bpy.ops.mesh.primitive_cube_add(size=1,location=loc); o=bpy.context.object
        o.name=name; o.scale=scale; o.data.materials.append(material); return o

    # Vertex coordinates are exact Tool_R coordinates. A tapered tip makes
    # the measured endpoint the physical point of contact.
    axis=(TIP-BEGIN).normalized()
    across=Vector((1,0,0)); normal=axis.cross(across)
    verts=[p+across*x+normal*z for p in (BEGIN,TIP-axis*.20)
           for x,z in [(-.115,-.03),(.115,-.03),(.115,.03),(-.115,.03)]]
    faces=[(3,2,1,0)]
    for i in range(4):
        j=(i+1)%4
        faces.extend([(i,j,j+4,i+4),(i+4,j+4,8)])
    mesh=bpy.data.meshes.new('EF blade')
    mesh.from_pydata(verts+[TIP],[],faces)
    blade=bpy.data.objects.new('EF blade',mesh)
    scene.collection.objects.link(blade); mesh.materials.append(steel)
    for o in (blade,cube('Guard',BEGIN,(.455,.085,.07),gold),
              cube('Grip',(0,0,.05),(.075,.075,.5),gold)):
        o.parent=rig; o.parent_type='BONE'; o.parent_bone='Tool_R'
        o.location.y-=rig.data.bones['Tool_R'].length
    cube('Ground',(0,3,-.025),(14,16,.05),material('Floor',(.055,.075,.10)))
    for y in range(-4,11): cube('1 block grid Y',(0,y,.0005),(12,.012,.001),grid)
    for x in range(-6,7): cube('1 block grid X',(x,3,.0005),(.012,14,.001),grid)
    bpy.ops.object.camera_add(); cam=bpy.context.object; scene.camera=cam; cam.data.type='ORTHO'; cam.data.ortho_scale=7.0
    bpy.ops.object.text_add(); label=bpy.context.object; label.name='Frame label'; label.data.size=.145
    label.data.materials.append(material('Label',(.95,.8,.4)))
    label.parent=cam; label.location=(-3.3,2.22,-6); label.rotation_euler=(0,0,0)

    cam.location=(6,9,4); cam.rotation_euler=(Vector((0,4,2))-cam.location).to_track_quat('-Z','Y').to_euler()
    label.hide_render=True; label.hide_viewport=True
    bpy.ops.object.select_all(action='DESELECT')
    rig.select_set(True); bpy.context.view_layer.objects.active=rig

def sheets(scene,rig):
    import tempfile
    cam=scene.camera; label=scene.objects['Frame label']
    label.hide_render=False; label.hide_viewport=False
    views={'side':(9,0,1),'threequarter':(7,7,2.4),'back':(0,-9,2.9)}
    def panel(view,c,f,title):
        select(rig,c); scene.frame_set(f)
        y=rig.pose.bones['Root'].head.y
        target=Vector((-.64,y-.26,1.28)); scale=3.55
        if c=='slash':
            if 20<=f<=48: target=Vector((-.66,y-.32,2.14)); scale=4.35
            if f==54: target=Vector((0,y+1,1.52)); scale=4.25
            if 60<=f<=80: target=Vector((1,y+.85,.88)); scale=3.8
            if f==102: target=Vector((.25,y+1,1.33)); scale=3.8
        cam.data.ortho_scale=scale
        cam.location=target+Vector(views[view])
        cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler()
        label.location=(-.46*scale,.43*scale,-5); label.data.size=scale*.034
        label.data.body=f'{title}   /   F{f:02d}    {f/FPS:.3f}s    {y:+.2f} blocks'
        bpy.ops.render.render(write_still=True)
        im=bpy.data.images.load(scene.render.filepath,check_existing=False)
        a=np.empty(560*560*4,dtype=np.float32); im.pixels.foreach_get(a)
        bpy.data.images.remove(im)
        return a.reshape(560,560,4)
    def save(name,rows):
        arr=np.vstack([np.hstack(row) for row in reversed(rows)])
        im=bpy.data.images.new(name,width=arr.shape[1],height=arr.shape[0])
        im.pixels.foreach_set(arr.ravel()); im.filepath_raw=str(OUT/f'sheet_{name}.png')
        im.file_format='PNG'; im.save(); bpy.data.images.remove(im)
    with tempfile.TemporaryDirectory() as tmp:
        scene.render.filepath=str(Path(tmp)/'pose.png')
        save('hold_pulse',[[panel(v,c,f,c.upper()+' '+v.upper()) for f in frames]
            for c,frames in [('hold',[0,36,72]),('pulse',[0,7,20])] for v in ('back','side')])
        for view in views:
            panels=[panel(view,'slash',f,t) for f,t in [(0,'READY'),(10,'LOAD'),(20,'LEAP'),(48,'HANG'),(54,'CUT'),(60,'IMPACT'),(80,'SETTLE'),(102,'RECOVER')]]
            save('slash_'+view,[panels[:4],panels[4:]])

if __name__=='__main__': main()
