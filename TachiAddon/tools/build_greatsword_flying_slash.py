"""Rebuild Round 1, from the repository root:
  D:\\blender.exe --factory-startup -b --python tools/build_greatsword_flying_slash.py

No external Python packages required (numpy ships with Blender). Template is read
only. IK is solved analytically using the template's segment lengths and pole
directions, then baked to deform bones; original constraints are muted to avoid
double evaluation. Named IK controls receive matching targets for inspection.
Export uses export_mc_json.py's parent_pose.inverted() @ pose matrix formula,
sampling every frame (also works with Blender 5 layered actions).
"""
import json, math, hashlib, zipfile
from pathlib import Path
import bpy
import numpy as np
from mathutils import Matrix, Vector

BASE = Path(__file__).resolve().parents[1]
TEMPLATE = Path(r'D:\Epicfight_Blender\Epicfight_Blender\IKBipedCombatAnimations-V1.1.blend')
EXPORTER = TEMPLATE.parent / 'mc-efm-export-blender3_IK/export_mc_json.py'
ASSET = BASE / 'src/main/resources/assets/tachiaddon/animmodels/animations/biped'
OUT = BASE / 'preview/greatsword_charge_slash'
BLEND = BASE / 'preview/blend/greatsword_charge_slash.blend'
FPS, END = 60, 75
def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def mat(v): return Matrix([v[i:i+4] for i in range(0,16,4)])
def flat(m): return [round(x,6) for row in m for x in row]
def write(p,v): p.write_text(json.dumps(v,indent=2,allow_nan=False)+'\n',encoding='utf-8')
def mix(a,b,t):
    x,q,s=a.decompose(); y,r,u=b.decompose()
    return Matrix.LocRotScale(x.lerp(y,t),q.slerp(r,t),s.lerp(u,t))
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
    with zipfile.ZipFile(BASE/'libs/epic-fight-20.14.17-mc1.20.1-forge.jar') as z:
        auto=json.loads(z.read('assets/epicfight/animmodels/animations/biped/combat/greatsword_auto1.json'))
    hold=json.loads((ASSET/'greatsword_charge_hold.json').read_text())
    dash=json.loads((ASSET/'battojutsu_dash.json').read_text())
    names=[j['name'] for j in auto['animation']]
    assert len(names)==20 and set(names)=={b.name for b in bones if b.use_deform}
    assert set(names)=={j['name'] for j in dash['animation']}
    dr=next(j for j in dash['animation'] if j['name']=='Root')
    assert dr['transform'][-1][7]-dr['transform'][0][7]>3.9
    probe={'template_fps':scene.render.fps,'forward':'+Y','up':'+Z','matrix':'row major, translation 3/7/11',
           'armature':rig.name,'bones':[{'name':b.name,'parent':b.parent.name if b.parent else None,'deform':b.use_deform,
           'constraints':[c.type for c in rig.pose.bones[b.name].constraints]} for b in bones]}
    write(OUT/'template_probe.json',probe)
    bpy.context.view_layer.objects.active=rig
    rig.select_set(True)
    bpy.ops.object.mode_set(mode='EDIT')
    for b in rig.data.edit_bones: b.use_connect=False
    bpy.ops.object.mode_set(mode='OBJECT')
    rest={b.name:(b.parent.matrix_local.inverted()@b.matrix_local if b.parent else b.matrix_local.copy()) for b in bones}
    initial={j['name']:mat(j['transform'][0]) for j in hold['animation']}
    initial_world={}
    for n in names:
        p=bones[n].parent
        initial_world[n]=initial_world[p.name]@initial[n] if p else initial[n]
    y0=initial['Root'].translation.y
    rig.animation_data_clear(); rig.location=(0,0,0)
    for pb in rig.pose.bones:
        for c in pb.constraints: c.mute=True
        pb.rotation_mode='QUATERNION'
    scene.render.fps=FPS; scene.render.fps_base=1; scene.frame_start=0; scene.frame_end=END
    # frame, forward travel, hip height, torso lean, grip forward/up from shoulder,
    # blade angle from vertical toward forward, ankle forward/height relative hip.
    keys=[
      (0,0,.5413,-6,.20,-.10,-150,-.10,.04),
      (8,0,.43,-14,.08,.18,-70,-.12,.04),
      (10,.16,.57,5,.00,.27,-65,-.20,.08),
      (18,1.70,1.40,35,-.12,.34,-62,-.48,.92),
      (25,3.70,1.641302,45,-.10,.36,-55,-.50,1.15),
      (28,3.94,1.52,43,.06,.30,-15,-.38,.92),
      (32,4.12,1.02,48,.37,.04,65,-.16,.40),
      (36,4.20,.52,48,.38,-.27,118,.12,.04),
      (38,4.24,.40,42,.36,-.31,118,.14,.04),
      (43,4.43,.43,38,.35,-.29,121,.13,.04),
      (54,4.70,.50,25,.32,-.20,128,.04,.04),
      (64,4.70,.66,10,.30,-.08,65,-.03,.04),
      (75,4.70,.74,3,.28,-.04,25,-.05,.04)]
    def params(f):
        for a,b in zip(keys,keys[1:]):
            if a[0]<=f<=b[0]:
                t=(f-a[0])/(b[0]-a[0]); t=t*t*(3-2*t)
                return [a[i]+(b[i]-a[i])*t for i in range(1,len(a))]
        return keys[-1][1:]
    poses=[]; feet=[]
    for f in range(END+1):
        travel,height,lean,gy,gz,angle,fy,fz=params(f)
        root=Vector((0,y0+travel,height)); w={}
        rotation=Matrix.Rotation(math.radians(-lean),4,'X')
        w['Root']=rotation@bones['Root'].matrix_local; w['Root'].translation=root
        for n in ('Torso','Chest','Head','Shoulder_R','Shoulder_L'):
            w[n]=w[bones[n].parent.name]@rest[n]
        shoulder=(w['Chest']@rest['Head']).translation
        grip=shoulder+Vector((.04,gy,gz))
        blade=Vector((0,math.sin(math.radians(angle)),math.cos(math.radians(angle))))
        for side,sign in [('R',1),('L',-1)]:
            arm='Arm_'+side; hand='Hand_'+side; tool='Tool_'+side
            start=(w['Shoulder_'+side]@rest[arm]).translation
            wrist=grip-blade*(0 if side=='R' else .17)
            elbow,wrist=solve(start,wrist,bones[arm].length,bones[hand].length,(sign,-.35,-.2))
            w[arm]=orient(start,elbow-start); w[hand]=orient(elbow,wrist-elbow)
            w[tool]=orient(wrist,-blade)
            w['Elbow_'+side]=w[arm]@rest['Elbow_'+side]
            thigh='Thigh_'+side; leg='Leg_'+side
            hip=(w['Root']@rest[thigh]).translation
            ankle=Vector((sign*.23,y0+travel+fy+sign*.14,fz))
            knee,ankle=solve(hip,ankle,bones[thigh].length,bones[leg].length,(0,1,.15))
            w[thigh]=orient(hip,knee-hip); w[leg]=orient(knee,ankle-knee)
            w['Knee_'+side]=w[thigh]@rest['Knee_'+side]
        # Blend from the exact hold matrices over the compression stage.
        local={n:(w[bones[n].parent.name].inverted()@w[n] if bones[n].parent else w[n]) for n in names}
        if f<8:
            t=f/8; t=t*t*(3-2*t)
            local={n:mix(initial[n],local[n],t) for n in names}
        if f==0: local={n:m.copy() for n,m in initial.items()}
        scene.frame_set(f)
        for n in names:
            pb=rig.pose.bones[n]
            parent=bones[n].parent
            target=(rig.pose.bones[parent.name].matrix@local[n]) if parent else local[n]
            pb.matrix=target
            bpy.context.view_layer.update()
            for prop in ('location','rotation_quaternion','scale'): pb.keyframe_insert(prop,frame=f,group=n)
        bpy.context.view_layer.update()
        for side in ('R','L'):
            for ctrl,bn,tail in [('Hand','Hand',True),('Leg','Leg',True),('Elbow','Hand',False),('Knee','Leg',False)]:
                pb=rig.pose.bones[ctrl+'_'+side+'.KINEMATICS']; source=rig.pose.bones[bn+'_'+side]
                m=pb.bone.matrix_local.copy(); m.translation=source.tail if tail else source.head
                pb.matrix=m; pb.keyframe_insert('location',frame=f,group=pb.name)
        poses.append({n:rig.pose.bones[n].matrix.copy() for n in names})
        feet.append(min(rig.pose.bones['Leg_'+s].tail.z for s in ('R','L')))
    # Dense samples, linear between samples: no Bezier overshoot at impact.
    action=rig.animation_data.action; action.name='Greatsword_Flying_Slash_60fps_BakedIK'
    curves=[]
    for layer in action.layers:
        for strip in layer.strips:
            for slot in action.slots:
                bag=strip.channelbag(slot)
                if bag: curves.extend(bag.fcurves)
    for fc in curves:
        for k in fc.keyframe_points: k.interpolation='LINEAR'
    playback_error=0.0
    for f in range(END+1):
        scene.frame_set(f); bpy.context.view_layer.update()
        for n in names:
            playback_error=max(playback_error,max(abs(a-b) for a,b in zip(flat(rig.pose.bones[n].matrix),flat(poses[f][n]))))
    assert playback_error<.0001,playback_error
    tracks=[]
    for n in names:
        p=bones[n].parent
        tracks.append({'name':n,'time':[round(f/FPS,6) for f in range(END+1)],
          'transform':[flat(w[p.name].inverted()@w[n] if p else w[n]) for w in poses]})
    doc={'animation':tracks}
    for j in tracks:
        assert len(j['time'])==len(j['transform'])==76
        assert all(a<b for a,b in zip(j['time'],j['time'][1:]))
        assert all(math.isfinite(x) for m in j['transform'] for x in m)
    error=max(abs(x-y) for j in tracks for x,y in zip(j['transform'][0],flat(initial[j['name']])) )
    print('MATCH_ERRORS',[(j['name'],max(abs(x-y) for x,y in zip(j['transform'][0],flat(initial[j['name']])))) for j in tracks])
    assert error<.001,error
    write(ASSET/'greatsword_charge_slash.json',doc)
    trail=json.loads((ASSET/'data/greatsword_charge_slash.json').read_text())
    for entry in trail['trail_effects']: entry.update(start_time=round(25/FPS,6),end_time=.6)
    write(ASSET/'data/greatsword_charge_slash.json',trail)
    for f,label in [(0,'HOLD MATCH'),(8,'COMPRESS'),(10,'TAKEOFF'),(25,'APEX / TRAIL ON'),(36,'IMPACT / TRAIL OFF'),(38,'RECOIL'),(54,'LIFT'),(75,'READY')]:
        scene.timeline_markers.new(label,frame=f)
    report={'joints':len(tracks),'samples_per_joint':76,'fps':FPS,'duration_seconds':END/FPS,
       'forward_travel_blocks':round(poses[-1]['Root'].translation.y-poses[0]['Root'].translation.y,6),
       'flight_travel_at_apex':3.7,'landing_travel':4.2,'landing_slide':.5,
       'root_rise_from_hold':round(max(w['Root'].translation.z for w in poses)-poses[0]['Root'].translation.z,6),
       'max_root_z':round(max(w['Root'].translation.z for w in poses),6),
       'max_both_ankles_clearance':round(max(feet),6),'first_frame_max_matrix_error':error,
       'baked_playback_max_matrix_error':playback_error,
       'recommended_phase':{'start':0,'antic':.15,'preDelay':.416667,'contact':.6,'recovery':.9,'end':1.25},
       'RAW_COORD_required':True,'template_sha256':hashes,'validation':'finite, monotonic, 20 matching joints; source hashes unchanged; no game runtime test'}
    render_preview(scene,rig,poses)
    scene.frame_set(25); bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND))
    bpy.ops.wm.open_mainfile(filepath=str(BLEND))
    saved_rig=next(o for o in bpy.context.scene.objects if o.type=='ARMATURE')
    saved_error=0.0
    for f in range(END+1):
        bpy.context.scene.frame_set(f)
        for j in tracks:
            pb=saved_rig.pose.bones[j['name']]
            m=pb.parent.matrix.inverted()@pb.matrix if pb.parent else pb.matrix
            saved_error=max(saved_error,max(abs(a-b) for a,b in zip(flat(m),j['transform'][f])))
    assert saved_error<.0001,saved_error
    report['saved_blend_vs_json_max_matrix_error']=saved_error
    assert all(digest(Path(p))==h for p,h in hashes.items())
    write(OUT/'validation.json',report)
    print('FLYING_SLASH_OK',json.dumps(report))

def render_preview(scene,rig,poses):
    # The template's actual skinned character, plus a Tool_R-attached schematic
    # blade extending along -local Y, matching the held item direction.
    scene.render.engine='BLENDER_WORKBENCH'
    scene.render.resolution_x=720; scene.render.resolution_y=520; scene.render.resolution_percentage=100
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
    sword=[]
    for name,loc,scale,ma in [('Blade',(0,-.9,0),(.20,1.25,.065),steel),('Guard',(0,-.24,0),(.43,.07,.10),gold),('Grip',(0,-.04,0),(.07,.35,.07),gold)]:
        o=cube(name,loc,scale,ma); local=o.matrix_basis.copy(); sword.append((o,local))
        for f,w in enumerate(poses):
            o.matrix_world=w['Tool_R']@local
            o.keyframe_insert('location',frame=f); o.keyframe_insert('rotation_euler',frame=f)
    cube('Ground',(0,3,-.045),(14,16,.05),material('Floor',(.055,.075,.10)))
    for y in range(-4,11): cube('1 block grid Y',(0,y,-.014),(12,.012,.008),grid)
    for x in range(-6,7): cube('1 block grid X',(x,3,-.014),(.012,14,.008),grid)
    bpy.ops.object.camera_add(); cam=bpy.context.object; scene.camera=cam; cam.data.type='ORTHO'; cam.data.ortho_scale=7.0
    bpy.ops.object.text_add(); label=bpy.context.object; label.name='Frame label'; label.data.size=.19
    label.data.materials.append(material('Label',(.95,.8,.4)))
    label.parent=cam; label.location=(-3.3,2.22,-6); label.rotation_euler=(0,0,0)
    picks=[(0,'HOLD'),(8,'LOAD'),(18,'FLY'),(25,'APEX'),(32,'SLASH'),(38,'IMPACT'),(54,'SETTLE'),(75,'READY')]
    for view in ('side','threequarter'):
        panels=[]
        for f,title in picks:
            scene.frame_set(f)
            # Tracking camera keeps the pose large; stationary grid and travel
            # labels expose the actual world displacement (no in-place posing).
            y=poses[f]['Root'].translation.y
            target=Vector((0,y+.1,1.45))
            cam.location=target+Vector((9,0,.85) if view=='side' else (7,7,2.2))
            cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler()
            travel=y-poses[0]['Root'].translation.y
            label.data.body=f'{title}   F{f:02d}   {f/FPS:.3f}s\n+Y {travel:.2f} blocks | grid = 1 block'
            scene.render.filepath=str(OUT/f'{view}_{f:02d}.png'); bpy.ops.render.render(write_still=True)
            im=bpy.data.images.load(scene.render.filepath,check_existing=False)
            a=np.empty(720*520*4,dtype=np.float32); im.pixels.foreach_get(a)
            panels.append(a.reshape(520,720,4)); bpy.data.images.remove(im)
        sheet=np.zeros((1040,2880,4),dtype=np.float32)
        for i,p in enumerate(panels):
            row=1-i//4; col=i%4; sheet[row*520:(row+1)*520,col*720:(col+1)*720]=p
        im=bpy.data.images.new('sheet_'+view,width=2880,height=1040)
        im.pixels.foreach_set(sheet.ravel()); im.filepath_raw=str(OUT/f'sheet_{view}.png'); im.file_format='PNG'; im.save()
    label.hide_render=True; label.hide_viewport=True

if __name__=='__main__': main()
