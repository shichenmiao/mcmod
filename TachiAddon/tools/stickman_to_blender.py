"""Bake Stickman Studio poses into the Steve template and EF local matrices."""
import argparse
import json
import math
import sys
from decimal import Decimal
from pathlib import Path

import bpy
from mathutils import Vector, Matrix

sys.path.insert(0, str(Path(__file__).resolve().parent))
import retarget_stickman_to_ef as ef
from stickman_studio.studio_server import ROOT, safe_name

FPS = 60
SKINS = {
    'greatsword': (-.24, -1.8), 'tachi': (.4, -1.75), 'uchigatana': (-.22, -1.25),
    'longsword': (.2, -1.5), 'sword': (0, -1.15), 'dual_sword': (0, -1.15),
    'dagger': (.1, -.7), 'dual_dagger': (.1, -.7), 'spear': (.25, -2),
    'scythe': (.7, -2.4), 'wom_staff': (0, -1.9), 'axe': (0, -1.15),
    'nunchaku': (0, -1), 'none': (0, 0),
}
START = {'spear': (0,.2,-.9), 'scythe': (0,.3,-1.6), 'wom_staff': (0,0,1.9),
         'nunchaku': (0,0,0), 'axe': (0,0,0)}


def skin(doc):
    kind = doc['weapon']
    meta = doc.get('weaponMeta') or {}
    begin = Vector(meta.get('begin') or START.get(kind, (0,0,-.2)))
    tip = Vector(meta.get('end') or (0, *SKINS[kind]))
    axis = (tip-begin).normalized()
    edge = Vector((0, axis.z, -axis.y)).normalized()
    frame = Matrix((edge.cross(axis), edge, axis)).transposed()
    return begin, tip, frame


def tool(p, side, calibration):
    _, tip, frame = calibration
    hand = p['hand'+(p.get('carrier','R') if side=='R' else side)]
    target = p['swordTip' if side == 'R' else 'offhandTip']
    roll = p['weaponRollDeg' if side == 'R' else 'offhandRollDeg']
    if (target-hand).length < 1e-6:
        target = hand + Vector((0,1,0))
    d, edge = ef.basis(dict(handR=hand, swordTip=target, weaponRollDeg=roll))
    world = Matrix((edge.cross(d), edge, d)).transposed()
    rotation = world @ frame.transposed()
    m = rotation.to_4x4()
    m.translation = target - rotation @ tip
    return m


def prepare(doc):
    keys = sorted(doc['keyframes'], key=lambda k:k['time'])
    dual = doc['weapon'].startswith('dual_') or any('offhandTip' in k for k in keys)
    if len(keys) == 1:
        keys = [dict(keys[0], time=t) for t in (0, .1)]
    if not keys or keys[0]['time'] < 0 or any(a['time'] >= b['time'] for a,b in zip(keys,keys[1:])):
        raise ValueError('Expected increasing nonnegative times')
    fields = ef.VECTORS + ef.ANGLES + ['bodyYawDeg', 'chainBendDeg']
    fields.append('hipYawDeg')
    if dual:
        fields += ['offhandTip', 'offhandRollDeg']
    poses = []
    for src in keys:
        p = dict(src)
        p.setdefault('hipYawDeg',0)
        p['carrier']=p.get('handMode','R')[0] if doc['weapon']=='nunchaku' else 'R'
        for n in ef.ANGLES + ['bodyYawDeg', 'chainBendDeg', 'offhandRollDeg']:
            p.setdefault(n, 0)
        for n in ef.VECTORS + (['offhandTip'] if dual else []):
            if p.get(n) is not None:
                p[n] = Vector(p[n])
        for side, sign in [('R',1),('L',-1)]:
            if not p.get('elbow'+side):
                p['elbow'+side] = p['chest'] + Vector((sign*.55,-.3,-.25))
            if not p.get('knee'+side):
                p['knee'+side] = p['pelvis'] + Vector((sign*.25,.5,-.4))
        poses.append(p)

    def sample(t):
        for a,b in zip(poses,poses[1:]):
            if t <= b['time']:
                x = max(0, (t-a['time'])/(b['time']-a['time']))
                u = {'linear':x,'easeIn':x**3,'easeOut':1-(1-x)**3,
                     'hold':float(x>=.999)}.get(a.get('easing'),ef.smooth(x))
                yaw_a, yaw_b = a['bodyYawDeg'], b['bodyYawDeg']
                body_yaw = yaw_a + (yaw_b - yaw_a) * u
                pelvis = a['pelvis'] + (b['pelvis'] - a['pelvis']) * u
                spin_active = abs(yaw_b - yaw_a) >= 1e-4
                ra = Matrix.Rotation(math.radians(yaw_a), 3, 'Z')
                rb = Matrix.Rotation(math.radians(yaw_b), 3, 'Z')
                rc = Matrix.Rotation(-math.radians(body_yaw), 3, 'Z')
                vec_fields = set(ef.VECTORS) | ({'offhandTip'} if dual else set())
                p = {}
                for n in fields:
                    if n == 'pelvis':
                        p[n] = pelvis
                    elif n == 'bodyYawDeg':
                        p[n] = body_yaw
                    elif spin_active and n in vec_fields:
                        la = ra @ (a[n] - a['pelvis'])
                        lb = rb @ (b[n] - b['pelvis'])
                        p[n] = pelvis + rc @ (la + (lb - la) * u)
                    else:
                        delta = b[n]-a[n]
                        if n.endswith('RollDeg') and doc['schema'].endswith('v3'):
                            delta = (delta+180)%360-180
                        p[n] = a[n]+delta*u
                mode=(b if t>=b['time'] else a)
                p['carrier']=mode['carrier']
                if a['carrier']!=b['carrier'] and t<b['time']:
                    key='hand'+p['carrier']
                    p['swordTip']=p[key]+(a['swordTip']-a[key])
                for side,n in [('R','swordTip'),('L','offhandTip')]:
                    if n not in p:
                        continue
                    hand = 'hand'+(p['carrier'] if side=='R' else side)
                    length = doc.get('weaponLength', (a[n]-a[hand]).length)
                    p[n] = p[hand]+(p[n]-p[hand]).normalized()*length
                return p
        return poses[-1]
    return keys, dual, sample


def source_hash(doc):
    # Match JS JSON.stringify numeric spelling and FNV over UTF-16 code units.
    def encode(v):
        if isinstance(v, dict):
            return '{'+','.join(encode(k)+':'+encode(x) for k,x in v.items())+'}'
        if isinstance(v, list):
            return '['+','.join(map(encode,v))+']'
        if isinstance(v,float):
            if v == 0:
                return '0'
            if 1e-6 <= abs(v) < 1e21:
                return str(int(v)) if v.is_integer() and abs(v)<1e16 else format(Decimal(str(v)), 'f')
            return repr(v).replace('e-0','e-')
        return json.dumps(v,ensure_ascii=False,allow_nan=False)
    data = encode([doc['weapon'],doc.get('gravityScale',1),doc.get('damping',.018),doc['keyframes']])
    h = 2166136261
    for c in memoryview(data.encode('utf-16-le')).cast('H'):
        h = ((h ^ c)*16777619) & 0xffffffff
    return format(h,'x')


def kinematic(t,p):
    grip = p['hand'+p.get('carrier','R')]
    d,e = ef.basis(dict(p,handR=grip))
    r = math.radians(p['chainBendDeg'])
    def axis(a):
        return d*math.cos(a)+e*math.sin(a)
    pin = grip+d*.255
    nodes = [pin+axis(r/2)*(3.9/64*i) for i in range(5)]
    return dict(time=t, chainNodes=list(map(list,nodes)), hinge=list(nodes[-1]),
                end=list(nodes[-1]+axis(r)*.5))


def chain_track(doc,times,sample):
    bake = doc.get('bakedChain') or {}
    frames = bake.get('frames',[])
    if (bake.get('fps') == FPS and bake.get('sourceHash') == source_hash(doc)
            and len(frames)==len(times)):
        try:
            for f,t in zip(frames,times):
                nodes = f['chainNodes']
                if (abs(f['time']-t)>1e-5 or len(nodes)!=5 or f['hinge']!=nodes[-1]
                        or any(len(v)!=3 or not all(map(math.isfinite,v)) for v in nodes+[f['end']])):
                    break
            else:
                return frames
        except (KeyError,TypeError,ValueError):
            pass
    return [kinematic(t,sample(t)) for t in times]

def preview(scene,rig,kind,dual,calibration,frames):
    def material(name,color):
        m = bpy.data.materials.new(name)
        m.diffuse_color = (*color,1)
        return m
    steel = material('Steel',(.58,.75,.88))
    gold = material('Brass',(.95,.48,.07))
    wood = material('Walnut',(.19,.065,.032))
    red = material('Crimson',(.74,.04,.035))
    begin,tip,frame = calibration
    normal,edge,axis = frame.col
    # Sections: center, half-width vector, half-thickness vector.
    def mesh(name,sections,mat,bone=None):
        verts = [c+x*u+y*v for c,u,v in sections for x,y in ((1,1),(-1,1),(-1,-1),(1,-1))]
        faces = [(3,2,1,0),tuple(range(len(verts)-4,len(verts)))]
        for j in range(4,len(verts),4):
            for i in range(4):
                a,b = j+i,j+(i+1)%4
                faces.append((a-4,b-4,b,a))
        data = bpy.data.meshes.new(name)
        data.from_pydata(verts,[],faces)
        obj = bpy.data.objects.new(name,data)
        scene.collection.objects.link(obj)
        data.materials.append(mat)
        if bone:
            obj.parent, obj.parent_type, obj.parent_bone = rig,'BONE',bone
            obj.location.y = -rig.data.bones[bone].length
        return obj

    for side in ('RL' if dual else 'R'):
        def part(name,mat,sections,thick=.02):
            return mesh(name,[(axis*z+edge*y,normal*thick,edge*w) for z,y,w in sections],
                        mat,'Tool_'+side)
        def rod(name,a,b,r,mat):
            return part(name,mat,[(a,0,r),(b,0,r)],r)
        if kind=='none':
            continue
        if kind=='nunchaku':
            rod('Nunchaku_Main',-.245,.255,.034,red)
            for z in (-.23,.22):
                rod('Ferrule',z,z+.028,.037,steel)
            break
        if kind in ('wom_staff','spear','scythe','axe'):
            rear = {'wom_staff':1.9,'spear':.65,'scythe':.35,'axe':.15}[kind]
            reach = {'wom_staff':1.9,'spear':2,'scythe':2.2,'axe':1.15}[kind]
            rod(kind,-rear,reach,.029,wood)
            rod('Pommel',-rear,-rear+.11,.04,steel)
            rod('Wrap',-.12,.13,.035,red)
            if kind=='wom_staff':
                rod('Cap',1.79,1.9,.04,steel)
                for z in (-1.76,1.71):
                    rod('Band',z,z+.05,.041,gold)
            if kind=='spear':
                part('Spearhead',steel,[(1.55,0,.03),(1.68,0,.105),(2,0,.002)])
            if kind in ('scythe','axe'):
                curve = []
                for i in range(13):
                    u = i/12
                    z,y,w = ((2.2-.54*u*u,.98*u,.11*(1-u)+.002) if kind=='scythe'
                             else (1-.06*u,.42*u,.11+.14*u*u))
                    curve.append((axis*z+edge*y,axis*w,normal*.022))
                mesh('Crescent',curve,steel,'Tool_'+side)
            continue
        start,end = begin.dot(axis),tip.dot(axis)
        width = .12 if kind=='greatsword' else .035 if 'dagger' in kind else .055
        rod('Grip',-.12,start,.033,wood)
        part('Guard',gold,[(start-.045,0,width*2),(start,0,width*2)],.04)
        part(kind,steel,[(start,0,width),(end-.13,0,width*.82),
                         (end,.065 if kind in ('tachi','uchigatana') else 0,.002)])

    if not frames:
        return
    for i in range(5):
        r = .034 if i==4 else .012
        obj = mesh('Nunchaku_Free' if i==4 else f'Nunchaku_Chain_{i}',
                   [(Vector((0,0,z)),Vector((r,0,0)),Vector((0,r,0))) for z in (0,1)],
                   gold if i==4 else steel)
        obj.rotation_mode = 'QUATERNION'
        prev = None
        for f in frames:
            pts = f['chainNodes']+[f['end']]
            obj.location = pts[i]
            delta = Vector(pts[i+1])-Vector(pts[i])
            q = delta.to_track_quat('Z','Y')
            if prev and prev.dot(q)<0:
                q.negate()
            prev = q
            obj.rotation_quaternion = q
            obj.scale.z = delta.length
            for prop in ('location','rotation_quaternion','scale'):
                obj.keyframe_insert(prop,frame=f['time']*FPS)


def stage(scene,rig,keys):
    points = [Vector(k['pelvis']) for k in keys]
    center = sum(points,Vector())/len(points)+Vector((0,0,.35))
    span = max((p-center).length for p in points)*2+5
    scene.render.fps = FPS
    scene.render.resolution_x = scene.render.resolution_y = 960
    scene.render.resolution_percentage = 100
    camera = bpy.data.cameras.new('Studio')
    camera.type = 'ORTHO'
    camera.ortho_scale = span
    cam = bpy.data.objects.new('Studio',camera)
    scene.collection.objects.link(cam)
    scene.camera = cam
    cam.location = center+Vector((5,7,3))
    cam.rotation_euler = (center-cam.location).to_track_quat('-Z','Y').to_euler()
    for x,y,power in [(3,4,650),(-3,-2,420)]:
        light = bpy.data.lights.new('Softbox','AREA')
        light.energy,light.size = power,4
        obj = bpy.data.objects.new('Softbox',light)
        scene.collection.objects.link(obj)
        obj.location = center+Vector((x,y,4))
        obj.rotation_euler = (center-obj.location).to_track_quat('-Z','Y').to_euler()
    for area in bpy.context.screen.areas:
        if area.type=='VIEW_3D':
            view = area.spaces.active
            view.region_3d.view_perspective = 'CAMERA'
            view.shading.color_type = 'MATERIAL'
            view.overlay.show_overlays = False
    bpy.context.view_layer.objects.active = rig
    rig.select_set(True)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('input',type=Path)
    for arg in ('blend','ef','chain'):
        parser.add_argument('--out-'+arg,type=Path)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:])
    doc = json.loads(args.input.read_text(encoding='utf-8-sig'))
    if doc.get('schema') not in ('tachiaddon.stickman.v2','tachiaddon.stickman.v3'):
        raise ValueError('Unsupported schema')
    name = safe_name(doc.get('name',''))
    folder = ROOT/name
    blend = args.out_blend or folder/(name+'_steve.blend')
    output = args.out_ef or folder/(name+'.json')
    chain = (args.out_chain or folder/(name+'.chain.json')) if doc['weapon']=='nunchaku' else None
    paths = [p.resolve() for p in (blend,output,chain) if p]
    if len(set(paths))!=len(paths) or any(p in (ef.TEMPLATE.resolve(),args.input.resolve()) for p in paths):
        raise ValueError('Output paths must be distinct from template and source')
    for path in paths:
        path.parent.mkdir(parents=True,exist_ok=True)
    keys,dual,sample = prepare(doc)
    calibration = skin(doc)
    duration = keys[-1]['time']
    END = math.ceil(duration*FPS)
    grid = [i/FPS for i in range(END)]+[duration]
    times = ([0,.1] if len(doc['keyframes'])==1 else
             sorted({round(t,8) for t in grid+[k['time'] for k in keys]}))
    frames = chain_track(doc,grid,sample) if chain else None
    TEMPLATE = ef.TEMPLATE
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

    def limb(name,start,direction):
        # Parallel transport the transverse axis through near-horizontal arm poses.
        if name not in axes:
            m=ef.orient(start,direction)
        else:
            prev=axes[name]
            m=prev.col[1].xyz.rotation_difference(direction.normalized()).to_matrix().to_4x4()@prev
            m.translation=start
        axes[name]=m
        return m



    def pose(p):
        pelvis,chest=p['pelvis'],p['chest']
        body_yaw=math.radians(p['bodyYawDeg'])
        hips=body_yaw+math.radians(p['hipYawDeg'])
        hip_axis=Vector((math.cos(hips),-math.sin(hips),0))
        yaw=body_yaw+math.radians(p['chestYawDeg'])
        right=Vector((math.cos(yaw),-math.sin(yaw),0))
        spine=(chest-pelvis).normalized()
        up=(spine-right*right.dot(spine)).normalized()
        w={}
        def place(n,m,pos):
            w[n]=m.copy(); w[n].translation=pos
        place('Root',Matrix.Rotation(-hips,4,'Z')@bones['Root'].matrix_local,pelvis)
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
                ('Thigh','Leg','Knee','foot','knee',pelvis+hip_axis*(sign*.14))]:
                a,b=upper+'_'+s,lower+'_'+s
                goal=p[target+s]
                l1,l2=bones[a].length,bones[b].length
                delta=goal-origin
                # Slide the shoulder girdle for unreachable handles. Keep legs rigid.
                if upper=='Arm' and delta.length>l1+l2-.003:
                    origin=goal-delta.normalized()*(l1+l2-.003)
                mid,end=ef.solve(origin,goal,l1,l2,p[pole+s]-origin)
                w[a]=limb(a,origin,mid-origin)
                w[b]=limb(b,mid,end-mid)
                h=helper+'_'+s
                w[h]=w[a]@rest[h]
            if doc['weapon']!='none' and (s=='R' or dual):
                w['Tool_'+s]=tool(p,s,calibration)
            else:
                w['Tool_'+s]=w['Hand_'+s]@rest['Tool_'+s]
        return w


    previous, axes = {}, {}
    for t in times:
        f = round(t*FPS,6)
        w = pose(sample(t))
        for n in names:
            p=bones[n].parent
            local=w[p.name].inverted()@w[n] if p else w[n]
            pb=rig.pose.bones[n]
            pb.matrix_basis=rest[n].inverted()@local
            q=pb.rotation_quaternion.copy()
            if n in previous and previous[n].dot(q)<0: q.negate()
            previous[n]=q; pb.rotation_quaternion=q; pb.scale=(1,1,1)
            for prop in ('location','rotation_quaternion'): pb.keyframe_insert(prop,frame=f,group=n)

    action = rig.animation_data.action
    action.name = doc.get('name') or name
    action.use_fake_user = True
    scene.timeline_markers.clear()
    for k in doc['keyframes']:
        scene.timeline_markers.new(k.get('label') or 'KEY',frame=round(k['time']*FPS))
    preview(scene,rig,doc['weapon'],dual,calibration,frames)
    stage(scene,rig,keys)
    scene.frame_set(0)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(blend.resolve()))
    tracks = [dict(name=n,time=times,transform=[]) for n in names]
    for t in times:
        ef.at(scene,t)
        for j in tracks:
            j['transform'].append(ef.flat(ef.relative(rig.pose.bones[j['name']])))
    ef.write(output,dict(animation=tracks))
    if chain:
        ef.write(chain,dict(fps=FPS,frames=frames))
    saved = json.loads(output.read_text(encoding='utf8'))['animation']
    bpy.ops.wm.open_mainfile(filepath=str(blend.resolve()))
    scene = bpy.context.scene
    rig = next(o for o in scene.objects if o.type=='ARMATURE')
    error = 0
    for i,t in enumerate(times):
        ef.at(scene,t)
        for j in saved:
            actual = ef.relative(rig.pose.bones[j['name']])
            expected = j['transform'][i]
            error = max(error,*(abs(actual[k//4][k%4]-v) for k,v in enumerate(expected)))
    if error >= 1e-4:
        raise ValueError(f'Round-trip matrix error {error}')
    print('STICKMAN_BLENDER_RESULT: '+json.dumps(dict(
        blend=str(blend.resolve()),efJson=str(output.resolve()),
        chainJson=str(chain.resolve()) if chain else None,frames=len(times),maxError=error)),flush=True)


if __name__=='__main__':
    main()
