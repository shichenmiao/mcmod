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
FPS, END = 60, 96
BLADE_TIP = 1.525  # same schematic blade geometry used by render_preview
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

    # frame, travel, hip Z, lean, yaw right, grip XYZ from neck, pitch from vertical,
    # lateral blade component, flight blend
    ready=(0,0,.59,12,25,.315,.20,.015,-47,.72,0)
    load=(7,0,.456,19,39,.32,.045,-.105,-66,.59,0)
    clips={
      'hold':[ready,(36,0,.562,14,26.5,.316,.174,-.013,-50,.73,0),(72,*ready[1:])],
      'pulse':[ready,load,(10,0,.47,19,38,.32,.06,-.10,-69,.58,0),
               (16,0,.603,11,24,.31,.208,.028,-44,.74,0),(20,*ready[1:])],
      'slash':[ready,(10,0,.395,24,37,.31,.065,-.07,-64,.64,0),
        (14,1.03,.99,22,35,.31,.115,.13,-58,.58,.57),
        (22,2.88,1.56,12,36,.315,.165,.32,-58,.66,1),
        (33,3.55,1.71,7,38,.314,.15,.35,-63,.64,1),
        (43,3.8,1.74,4,39,.31,.145,.36,-66,.62,1),
        (47,3.92,1.57,14,30,.28,.27,.36,-43,.43,.89),
        (50,4.04,1.16,32,14,.105,.395,.22,18,.14,.60),
        (53,4.14,.65,51,3,.035,.46,-.10,82,.025,.19),
        (55,4.20,.385,61,0,0,.394,-.33,108,0,0),
        (58,4.34,.333,66,-4,-.02,.36,-.34,108,0,0),
        (66,4.62,.354,63,-3,-.02,.37,-.335,108,0,0),
        (75,4.70,.397,57,0,0,.36,-.32,108,0,0),
        (82,4.70,.48,43,5,.045,.32,-.315,99,0,0),
        (91,4.70,.635,14,10,.115,.35,-.175,60,.18,0),
        (96,4.70,.677,6,12,.14,.355,-.11,39,.31,0)]}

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
        y,z,lean,yaw,gx,gy,gz,angle,lateral,air=sample(clips[clip],f)
        root=Vector((0,y,z)); w={}
        def rot(deg,axis): return Matrix.Rotation(math.radians(deg),4,axis)
        w['Root']=bones['Root'].matrix_local.copy(); w['Root'].translation=root
        for n in ('Torso','Chest','Head','Shoulder_R','Shoulder_L'):
            m=w[bones[n].parent.name]@rest[n]
            pos=m.translation.copy()
            if n in ('Torso','Chest','Head'):
                weight={'Torso':.49,'Chest':1,'Head':.23}[n]
                pitch=lean if n!='Head' else lean*.53
                m=rot(-pitch,'X')@rot(-yaw*weight,'Z')@bones[n].matrix_local
            elif n=='Shoulder_L':
                m=rot(-min(32,max(8,yaw*.86)),'Z')@m
            w[n]=m; m.translation=pos
        grip=w['Head'].translation+Vector((gx,gy,gz))
        a=math.radians(angle)
        blade=Vector((lateral,math.sin(a),math.cos(a))).normalized()
        starts={s:(w['Shoulder_'+s]@rest['Arm_'+s]).translation for s in 'RL'}
        # Project the rigid handle into both arms' reach, leaving elbow flexion.
        for _ in range(12):
            for s in 'LR':
                center=starts[s]+blade*(.186 if s=='L' else 0)
                delta=grip-center
                if delta.length>.566: grip=center+delta.normalized()*.566
            if clip=='slash' and 53<f<82:
                weight=min(smooth((f-53)/2),1-smooth((f-75)/7))
                contact=math.acos((.002-grip.z)/math.hypot(BLADE_TIP,.0325))-math.atan2(.0325,BLADE_TIP)
                pitch=a+(contact-a)*weight
                blade=Vector((lateral,math.sin(pitch),math.cos(pitch))).normalized()
        for side,sign in [('R',1),('L',-1)]:
            arm='Arm_'+side; hand='Hand_'+side; tool='Tool_'+side
            start=starts[side]
            wrist=grip-blade*(0 if side=='R' else .186)
            elbow,end=solve(start,wrist,bones[arm].length,bones[hand].length,(sign,-.36,-.65) if side=="R" else (-.7,-.08,-1.3))
            assert (end-wrist).length<.0001,(clip,f,side)
            w[arm]=limb(arm,start,elbow-start); w[hand]=limb(hand,elbow,wrist-elbow)
            w[tool]=orient(wrist,-blade)
            w['Elbow_'+side]=w[arm]@rest['Elbow_'+side]
            thigh='Thigh_'+side; leg='Leg_'+side
            hip=(w['Root']@rest[thigh]).translation
            ankle=Vector((sign*.245,y-sign*.215,.055))
            flight=root+Vector((-.405,.24,-.225) if side=='L' else (.295,-.515,-.49))
            if air>0: ankle.z=max(ankle.z,z-.54)
            ankle=ankle.lerp(flight,air)
            pole=Vector((sign*.46,1,.05)).lerp(Vector((-.72,1,.94) if side=='L' else (.24,1,.04)),air)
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
        trail=dict(trail_effects=[dict(start_time=times[43],end_time=times[55],joint='Tool_R',item_skin_hand='main_hand')]) if c=='slash' else None
        write(ASSET/'data'/path(c).name,trail or mask)
    scene.timeline_markers.clear()
    for f,label in [(0,'READY'),(10,'TAKEOFF'),(22,'HANG'),(43,'RELEASE'),(55,'IMPACT'),(75,'LIFT'),(96,'END')]:
        scene.timeline_markers.new(label,frame=f)
    setup(scene,rig)
    scene.frame_set(43); bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND))
    bpy.ops.wm.open_mainfile(filepath=str(BLEND))
    scene=bpy.context.scene
    rig=next(o for o in scene.objects if o.type=='ARMATURE')
    report=[]; joins={}; contacts=[]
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
            twists.append(-math.degrees(math.atan2(axis.y,axis.x)))
            roots.append(pb['Root'].head.copy())
            tool=pb['Tool_R'].matrix
            gap=max(gap,(tool@Vector((0,.186,0))-pb['Hand_L'].tail).length)
            if c=='slash':
                if f==43:
                    knee=pb['Leg_L'].head-pb['Leg_R'].head
                    ankle=pb['Leg_L'].tail-pb['Leg_R'].tail
                tip=tool@Vector((0,-BLADE_TIP,0))
                edge=min((tool@Vector((x,-BLADE_TIP,z))).z for x in (-.1,.1) for z in (-.0325,.0325))
                contacts.append((tip.z,edge))
        print(c,error,max(twists),gap,step,flush=True)
        assert error<1e-4 and gap<1e-4
        report.append(f'| {c} | {len(tracks)} | {f+1} | {f/FPS:.6f} | {max(twists):.2f}° | {error:.8f} | {gap:.7f} |')
    assert max(joins.values())==0 and knee.z>.25 and ankle.y>.5
    assert min(e for _,e in contacts)>0 and all(abs(e-.002)<.001 for _,e in contacts[55:76])
    assert all(digest(Path(p))==h for p,h in hashes.items())
    (OUT/'README.md').write_text(f"""# 大剑蓄力组 · 60 FPS

在项目根目录执行 `D:/blender.exe -b --factory-startup --python-exit-code 1 -P tools/build_greatsword_charge_suite.py`。
工程中选择骨架，Action Editor 切换 greatsword_charge_ 前缀的三个动作，分别播放 F0–72、0–20、0–96。原模板和导出脚本 SHA-256 前后未变。

|动作|关节|每关节采样|时长 s|胸部最大右转|工程回读最大误差|左手离柄最大距离|
|---|---:|---:|---:|---:|---:|---:|
{chr(10).join(report)}

逐帧比较保存工程与磁盘 JSON 的父相对矩阵，Root 用骨架空间。相对 hold F0 的最大元素误差为 hold 末 {joins['hold-1']}，pulse 首/末 {joins['pulse0']} / {joins['pulse-1']}，slash 首 {joins['slash0']}。只保证这些采样点完全重合，循环中途切换仍有呼吸幅度差。root_upper_joints 下实际腿姿取决于游戏底层动作。

## 飞身重劈

F10 起跳 0.166667 s，F22 减速 0.366667 s，F43 爆发 0.716667 s，**F55 砸地开裂 55/60 = 0.916666… s**，F75 稳身 1.250000 s，F96 结束 1.600000 s。
建议 Java 按动画时间跨越 55.0F/60.0F 时单次触发。Phase 建议 start 0，antic 10/60，preDelay 43/60，contact 57/60，recovery 75/60，end 96/60。拖尾仅 F43–55。未修改 Java，未做游戏实测。

- Root 在 F22、43、55、75 的前进量分别为 {', '.join(f'{roots[i].y:.3f}' for i in (22,43,55,75))} 格。F43 抬升 {roots[43].z-roots[0].z:.3f} 格，落地滑行 {roots[75].y-roots[55].y:.3f} 格。
- F43 左减右，坐标按右、前、上排列。膝 {tuple(round(x,4) for x in knee)}，踝 {tuple(round(x,4) for x in ankle)}。
- Tool_R 局部 −Y 的 1.525 格示意剑，宽 0.20，厚 0.065。F55 尖端中心 Z {contacts[55][0]:.6f}，最低前刃 Z {contacts[55][1]:.6f}。F55–75 中心最低 {min(t for t,e in contacts[55:76]):.6f}，前刃范围 {min(e for t,e in contacts[55:76]):.6f}–{max(e for t,e in contacts[55:76]):.6f}。实际物品模型尺寸和握点会影响接地位置。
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

    for name,loc,scale,ma in [('Blade',(0,-.9,0),(.20,1.25,.065),steel),('Guard',(0,-.24,0),(.43,.07,.10),gold),('Grip',(0,.01,0),(.07,.50,.07),gold)]:
        o=cube(name,loc,scale,ma)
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
        target=Vector((0,y,1.24))
        scale=3.55
        if c=='slash':
            target.z=1.36
            scale=4.15
            if 20<=f<=50: target.z=2.35; scale=5.15
            if f>=50: target.y+=.76
            if 55<=f<=75: target.z=.78; scale=3.95
        cam.data.ortho_scale=scale
        cam.location=target+Vector(views[view])
        cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler()
        label.location=(-.46*scale,.43*scale,-5); label.data.size=scale*.038
        label.data.body=f'{title}   /   F{f:02d}    {f/FPS:.3f}s    {y:+.2f}m'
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
            panels=[panel(view,'slash',f,t) for f,t in [(0,'READY'),(10,'LOAD'),(22,'LEAP'),(43,'HANG'),(50,'CUT'),(55,'IMPACT'),(75,'SETTLE'),(96,'RECOVER')]]
            save('slash_'+view,[panels[:4],panels[4:]])

if __name__=='__main__': main()

