"""D:/blender.exe -b --factory-startup --python-exit-code 1 -P tools/retarget_stickman_to_ef.py [-- file.stickman.json]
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
FPS=60
import sys
import zipfile
BEGIN=Vector((0,0,-.2))
TIP=Vector((0,-.24,-1.8))
AXIS=(TIP-BEGIN).normalized()
# In Minecraft item/generated + greatsword thirdperson_righthand [0,-90,55] + Epic Fight RenderItemBase Rx(-90):
# Tool_R local +X is the flat blade-face normal (thickness); the blade width/cutting edge lies in the local YZ plane.
EDGE_LOCAL=Vector((0,AXIS.z,-AXIS.y)).normalized()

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

def smooth(t):
    t=max(0,min(1,t)); return t*t*(3-2*t)
def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def flat(m): return [round(x,6) for row in m for x in row]
def write(p,v): p.write_text(json.dumps(v,indent=2,allow_nan=False)+'\n',encoding='utf-8')
def orient(pos, direction):
    y=Vector(direction).normalized(); x=Vector((1,0,0)) if abs(y.x)<.999 else Vector((0,1,0))
    x=(x-y*x.dot(y)).normalized(); z=x.cross(y)
    m=Matrix((x,y,z)).transposed().to_4x4(); m.translation=pos
    return m
def solve(a,b,l1,l2,pole):
    d=b-a; length=min(d.length,l1+l2-0.0001); n=d.normalized()
    if d.length<1e-5: raise ValueError("Coincident IK endpoints")
    length=max(abs(l1-l2)+.0001,length)
    if n.cross(Vector(pole)).length<1e-5:
        pole=(0,1,0) if abs(n.y)<.99 else (1,0,0)
    p=Vector(pole); p=(p-n*p.dot(n)).normalized()
    along=(l1*l1-l2*l2+length*length)/(2*length)
    elbow=a+n*along+p*math.sqrt(max(0,l1*l1-along*along))
    return elbow,a+n*length


VECTORS='pelvis chest handR handL swordTip footL footR elbowL elbowR kneeL kneeR'.split()
ANGLES='chestYawDeg headYawDeg headPitchDeg weaponRollDeg'.split()

def source():
    args=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
    path=Path(args[0]) if args else BASE/'tools/stickman_studio/user_greatsword_slash.stickman.json'
    doc=json.loads(path.read_text(encoding='utf-8-sig'))
    assert doc['schema']=='tachiaddon.stickman.v2'
    keys=doc['keyframes']
    for k in keys:
        for n in VECTORS: k[n]=Vector(k[n])
        for n in ANGLES: k.setdefault(n,0)
    if len(keys)<2: raise ValueError('Need at least two timed poses')
    assert keys[0]['time']==0 and all(a['time']<b['time'] for a,b in zip(keys,keys[1:]))
    return path,keys,doc.get('weaponLength',1.62)

def blend(a,b,u,length):
    p={n:a[n]+(b[n]-a[n])*u for n in VECTORS+ANGLES}
    d=(p['swordTip']-p['handR']).normalized()
    if not d.length: raise ValueError('Missing sword direction')
    p['swordTip']=p['handR']+d*length
    return p

def sample(keys,t,length):
    for a,b in zip(keys,keys[1:]):
        if t<=b['time']+1e-8:
            u=min(1,max(0,(t-a['time'])/(b['time']-a['time'])))
            u={'linear':u,'easeIn':u**3,'easeOut':1-(1-u)**3,
               'hold':float(u>=.999),'smooth':smooth(u)}[a.get('easing','smooth')]
            return blend(a,b,u,length)
    return keys[-1]

def basis(p):
    # studio.js getWeaponBasis, including the near-vertical reference switch.
    d=(p['swordTip']-p['handR']).normalized()
    side=d.cross(Vector((1,0,0) if abs(d.z)>.94 else (0,0,1))).normalized()
    r=math.radians(p['weaponRollDeg'])
    edge=side.cross(d)*math.cos(r)+side*math.sin(r)
    return d,edge

def weapon(p):
    d,edge=basis(p)
    # R maps local AXIS (guard->tip) to d, local EDGE_LOCAL (cutting edge in YZ plane) to studio edge,
    # and local +X (blade flat normal) to edge x d.
    x=edge.cross(d).normalized()
    y=(AXIS.y*d+EDGE_LOCAL.y*edge).normalized()
    m=Matrix((x,y,x.cross(y))).transposed().to_4x4()
    m.translation=p['swordTip']-m.to_3x3()@TIP
    return m

def at(scene,t):
    f=round(t*FPS,6)
    scene.frame_set(int(f),subframe=f-int(f))

def main():
    src,keys,length=source()
    duration=keys[-1]['time']
    END=math.ceil(duration*FPS)
    times=sorted({round(i/FPS,6) for i in range(END)}|{k['time'] for k in keys})
    clips={'hold':[i/FPS for i in range(73)],'pulse':[i/FPS for i in range(21)],'slash':times}
    marked=[k['time'] for k in keys if k.get('trail')]
    trail=[] if not marked else [dict(start_time=marked[0],end_time=float(marked[-1]) if len(marked)>1 else duration,
                                     joint='Tool_R',item_skin_hand='main_hand')]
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


    def controls(c,t):
        if c=='slash': return sample(keys,t,length)
        u=t/clips[c][-1]
        if c=='pulse':
            strength=smooth(u/.35) if u<=.35 else 1-smooth((u-.35)/.65)
            return blend(keys[0],keys[1],.76*strength,length)
        breath=math.sin(math.pi*u)**2
        p=blend(keys[0],keys[1],.034*breath,length)
        for n in ('pelvis','chest','handR','handL','swordTip','elbowL','elbowR'):
            p[n].z-=.014*breath
        return p

    def pose(p):
        pelvis,chest=p['pelvis'],p['chest']
        yaw=math.radians(p['chestYawDeg'])
        right=Vector((math.cos(yaw),-math.sin(yaw),0))
        spine=(chest-pelvis).normalized()
        up=(spine-right*right.dot(spine)).normalized()
        w={}
        def place(n,m,pos):
            w[n]=m.copy(); w[n].translation=pos
        place('Root',bones['Root'].matrix_local,pelvis)
        torso=Matrix((right,up,right.cross(up))).transposed().to_4x4()
        place('Torso',torso,pelvis+spine*.05)
        place('Chest',torso,chest-spine*.28)
        gaze=Matrix.Rotation(-yaw-math.radians(p['headYawDeg']),4,'Z')@Matrix.Rotation(math.radians(p['headPitchDeg']),4,'X')
        place('Head',gaze@bones['Head'].matrix_local,chest+spine*.12)
        for s,sign in [('R',1),('L',-1)]:
            shoulder='Shoulder_'+s
            w[shoulder]=w['Chest']@rest[shoulder]
            for upper,lower,helper,target,pole,origin in [
                ('Arm','Hand','Elbow','hand','elbow',chest+right*(sign*.24)),
                ('Thigh','Leg','Knee','foot','knee',pelvis+right*(sign*.14))]:
                a,b=upper+'_'+s,lower+'_'+s
                goal=p[target+s]
                l1,l2=bones[a].length,bones[b].length
                delta=goal-origin
                # Slide the shoulder girdle for unreachable handles. Keep legs rigid.
                if upper=='Arm' and delta.length>l1+l2-.003:
                    origin=goal-delta.normalized()*(l1+l2-.003)
                mid,end=solve(origin,goal,l1,l2,p[pole+s]-origin)
                w[a]=limb(a,origin,mid-origin)
                w[b]=limb(b,mid,end-mid)
                h=helper+'_'+s
                w[h]=w[a]@rest[h]
            w['Tool_'+s]=weapon(p)
            if s=='L': w['Tool_L'].translation=p['handL']
        return w

    prefix='greatsword_charge_'
    def path(c): return ASSET/(prefix+c+'.json')
    for c,ts in clips.items():
        rig.animation_data_clear()
        previous={}; axes={}
        for i,t in enumerate(ts):
            f=round(t*FPS,6)
            w=pose(controls(c,t))
            if not i: first=w
            if c!='slash' and t==ts[-1]: w=first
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
        tracks=[dict(name=n,time=ts,transform=[]) for n in names]
        for t in ts:
            at(scene,t)
            for j in tracks: j['transform'].append(flat(relative(rig.pose.bones[j['name']])))
        write(path(c),dict(animation=tracks))
        mask=dict(layer='COMPOSITE_LAYER',priority='HIGH',masks=[dict(livingmotion='ALL',type='root_upper_joints')])
        trail_data=dict(trail_effects=trail) if c=='slash' else None
        write(ASSET/'data'/path(c).name,trail_data or mask)
    scene.timeline_markers.clear()
    for k in keys:
        scene.timeline_markers.new(k.get('label','KEY'),frame=round(k['time']*FPS))
    setup(scene,rig)
    at(scene,marked[0] if marked else 0)
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND))
    bpy.ops.wm.open_mainfile(filepath=str(BLEND))
    scene=bpy.context.scene
    rig=next(o for o in scene.objects if o.type=='ARMATURE')
    report=[]; joins={}; rows=[]; mesh_error=0; roll_error=0; gaze_error=0; foot_error=0; shoulder_slide=0
    for c,ts in clips.items():
        select(rig,c)
        tracks=json.loads(path(c).read_text())['animation']
        def frame(i): return np.array([j['transform'][i] for j in tracks])
        if c=='hold': initial=frame(0)
        for i in ([0,-1] if c!='slash' else [0]):
            joins[c+str(i)]=float(np.max(abs(frame(i)-initial)))
        error=0
        for i,t in enumerate(ts):
            at(scene,t)
            pb=rig.pose.bones
            matrices=[relative(pb[n]) for n in names]
            error=max(error,float(np.max(abs(np.array([list(x for row in m for x in row) for m in matrices])-frame(i)))))
            tool=pb['Tool_R'].matrix
            preview=scene.objects['EF blade'].matrix_world
            for v in (BEGIN,TIP): mesh_error=max(mesh_error,(preview@v-tool@v).length)
            p=controls(c,t)
            yaw=math.radians(p['chestYawDeg'])
            look=yaw+math.radians(p['headYawDeg'])
            pitch=math.radians(p['headPitchDeg'])
            expected=Vector((math.sin(look)*math.cos(pitch),math.cos(look)*math.cos(pitch),math.sin(pitch)))
            gaze_error=max(gaze_error,(-pb['Head'].matrix.col[2].xyz-expected).length)
            for s,sign in [('L',-1),('R',1)]:
                origin=p['chest']+Vector((math.cos(yaw),-math.sin(yaw),0))*(sign*.24)
                shoulder_slide=max(shoulder_slide,(pb['Arm_'+s].head-origin).length)
                foot_error=max(foot_error,(pb['Leg_'+s].tail-p['foot'+s]).length)
            d,edge=basis(p)
            roll_error=max(roll_error,(tool.to_3x3()@EDGE_LOCAL-edge).length)
            assert ((tool@TIP-tool@BEGIN).normalized()-d).length<1e-4
            if c!='slash': continue
            for k in keys:
                if k['time']!=t: continue
                axis=pb['Chest'].matrix.col[0]
                yaw=-math.degrees(math.atan2(axis.y,axis.x))
                tip=tool@TIP
                diff=[(pb['Root'].head-k['pelvis']).length,(pb['Hand_R'].tail-k['handR']).length,
                      (tip-k['swordTip']).length,abs((yaw-k['chestYawDeg']+180)%360-180)]
                rows.append(f"| {k.get('label','KEY')} | {t:.3f} | "+' | '.join(f'{v:.6f}' for v in diff)+f" | {yaw:.3f} | {tip.z:.5f} |")
        print(c,error,flush=True)
        assert error<1e-4
        report.append(f'| {c} | {len(tracks)} | {len(ts)} | {ts[-1]:.6f} | {error:.8f} |')
    print(joins,mesh_error,roll_error,rows,flush=True)
    assert gaze_error<1e-4 and max(joins.values())==0 and mesh_error<1e-4 and roll_error<1e-4 and len(rows)==len(keys)
    assert all(digest(Path(p))==h for p,h in hashes.items())
    (OUT/'README.md').write_text(f"""# 火柴人重定向 v5 · 60 FPS

源文件 `{src.name}`，SHA-256 `{digest(src)}`。运行 `D:/blender.exe -b --factory-startup --python-exit-code 1 -P tools/retarget_stickman_to_ef.py`，可追加 `-- 文件.stickman.json` 替换输入。输出固定为大剑三支资源。工程在 Action Editor 切换 greatsword_charge_ 前缀动作。

|动作|关节|样本数|秒|工程回读与 JSON 最大元素误差|
|---|---:|---:|---:|---:|
{chr(10).join(report)}

全部关节相对 READY 的首尾最大误差为 hold 首尾 {joins['hold0']} / {joins['hold-1']}，pulse 首尾 {joins['pulse0']} / {joins['pulse-1']}，slash 首帧 {joins['slash0']}。工程逐样本回读，含整帧以外的原稿关键时间。按前一关键帧缓动插值，剑长归一为 {length} 格。拖尾标记 {marked}，开裂时间 {[k['time'] for k in keys if k.get('fracture')]} 秒。

## 原稿与工程

位置误差按世界空间欧氏距离（格），右手取 Hand_R 尾端，胸部偏航取 Chest 横轴，角度单位为度。剑尖取官方 Tool_R 端点。负高度保留原稿入地深度。

|姿势|秒|骨盆误差|右手误差|剑尖误差|胸偏航误差|实际胸偏航|实际剑尖 Z|
|---|---:|---:|---:|---:|---:|---:|---:|
{chr(10).join(rows)}

## 标定与限制

20.14.17 JAR 的 iron_greatsword 护手 (0,0,-0.2) 至剑尖 (0,-0.24,-1.8)。hold_greatsword 首帧剑尖相对手腕 Z {rise:.6f} > 0.4，世界 Z {official_z:.6f}。按工作室 getWeaponBasis 将官方 Tool_R 局部 YZ 刃面轴对齐刃宽方向（局部 X 为剑身厚度法线），以剑尖定位 Tool_R，护手靠近右手。预览两端与骨骼坐标最大差 {mesh_error:.8f}，刃宽单位向量最大差 {roll_error:.8f}。

四肢使用原稿世界极向点与模板骨长。超出臂展时移动肩部起点，最大补偿 {shoulder_slide:.5f} 格。脚超出腿长时限制到可达距离，最大偏差 {foot_error:.5f} 格。按胸偏航叠加头部偏航、独立俯仰计算视线，单位向量最大偏差 {gaze_error:.8f}。呼吸和顿挫由前两姿势派生。模板及导出脚本哈希未变。未做游戏实测。
""",encoding='utf8')
    sheets(scene,rig,keys)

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

    # Vertex coordinates are exact Tool_R coordinates (blade plane in YZ, thickness along X).
    axis=AXIS
    across=EDGE_LOCAL; normal=Vector((1,0,0))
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
    for o in (blade,cube('Guard',BEGIN,(.085,.455,.07),gold),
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

def sheets(scene,rig,keys):
    import tempfile
    cam=scene.camera; label=scene.objects['Frame label']
    label.hide_render=False; label.hide_viewport=False
    views={'side':(9,0,1),'threequarter':(7,7,2.4),'back':(0,-9,2.9)}
    def panel(view,c,f,title):
        select(rig,c); at(scene,f/FPS)
        y=rig.pose.bones['Root'].head.y
        direction=Vector(views[view]).normalized()
        q=(-direction).to_track_quat('-Z','Y')
        points=[q.inverted()@p for bone in rig.pose.bones if bone.bone.use_deform for p in (bone.head,bone.tail)]
        tip=rig.pose.bones['Tool_R'].matrix@TIP
        points.append(q.inverted()@tip)
        points.append(q.inverted()@Vector((0,y,0)))
        low,high=np.min(points,axis=0),np.max(points,axis=0)
        scale=max(2.7,(high[0]-low[0]+.55)*1.1,(high[1]-low[1]+.45)*1.22)
        if c!='slash': scale=3.6
        target=q@Vector((low+high)/2)+q@Vector((0,scale*.045,0))
        cam.data.ortho_scale=scale
        cam.location=target+direction*10
        cam.rotation_euler=q.to_euler()
        label.location=(-.46*scale,.43*scale,-5); label.data.size=scale*.034
        label.data.body=f'{title}   /   F{f:g}    {f/FPS:.3f}s    {y:+.2f} blocks'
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
            picks=[(k['time'],k.get('label','KEY')) for k in keys]
            if len(keys)==7:
                picks.insert(4,((keys[3]['time']+keys[4]['time'])/2,'CUT'))
            else:
                picks=[(t,'POSE') for t in np.linspace(0,keys[-1]['time'],8)]
            panels=[panel(view,'slash',round(t*FPS,6),title) for t,title in picks]
            save('slash_'+view,[panels[:4],panels[4:]])

if __name__=='__main__': main()


