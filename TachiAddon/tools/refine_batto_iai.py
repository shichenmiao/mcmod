"""python -B tools/refine_batto_iai.py [--write] (NumPy, Pillow, original git blob)."""
import copy
import json
from pathlib import Path
import subprocess
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import efanim_lib as ef

base = Path(__file__).resolve().parents[1]
folder = base / 'src/main/resources/assets/tachiaddon/animmodels/animations/biped'
path = folder / 'battojutsu_dash.json'
mesh = next(base.parent.glob('*/tools/blender/reference/biped.json'), ef.EF_BIPED_MESH)
idle = ef.EFAnimation(folder / 'sheath_idle.json', mesh)
sheath = ef.EFAnimation(folder / 'sheath.json', mesh)
original = json.loads(subprocess.check_output(
    ['git', 'cat-file', 'blob', '2f460fbb12f9e53764f210bd2a8663e8e623142c'], cwd=base))


def clip(data):
    anim = copy.copy(idle)
    anim.tracks = {r['name']: (np.array(r['time']), np.array(r['transform']).reshape(-1,4,4))
                   for r in data['animation']}
    anim.duration = max(t[-1] for t, _ in anim.tracks.values())
    return anim


old = clip(original)
end = idle.duration
h = .01


def mix(a, b, w):
    x, q, _ = ef._decompose(a)
    y, r, _ = ef._decompose(b)
    return ef._compose(x + w*(y-x), ef._slerp(q, r, w), np.ones(3))


def ease(t):
    x = np.clip(t, 0, 1)
    return x*x*(3-2*x)


def rigid(m):
    u, _, v = np.linalg.svd(m[:3,:3])
    out = m.copy()
    out[:3,:3] = u @ v
    return out


def pose(k, t):
    if t == 0:
        return rigid(idle._sample(k, end))
    # Continue breathing for one sample, then ease into the draw.
    if t < .12:
        carry = mix(rigid(idle._sample(k, end-h)), rigid(idle._sample(k, end)), 1+t/h)
        m = mix(carry, old._sample(k, .0333), ease((t-h)/.11))
    else:
        source = np.interp(t, [.12,.18,.24,.34,.46,.5833], [.0333,.0667,.1,.1833,.3,.5833])
        m = old._sample(k, source).copy()
    if k == 'Root':
        m[1,3] = idle._sample(k,end)[1,3] + 4*ease((t-.07)/.22)
    return rigid(m)


def refined(k,t):
    # Round sharp changes of direction at the draw and follow-through keys.
    if not .09 <= t <= .37:
        return pose(k,t)
    m = pose(k,t)
    for step, weight in [(1,8), (2,5), (3,2)]:
        pair = mix(pose(k,t-step*h), pose(k,t+step*h), .5)
        m = mix(m,pair,weight/{1:13,2:18,3:20}[step])
    if k == 'Root':
        m[1,3] = pose(k,t)[1,3]
    return m


def build():
    times = [i/100 for i in range(38)] + [.46,.5833]
    return {'animation': [dict(name=k, time=times,
            transform=[refined(k,t).round(8).flatten().tolist() for t in times])
            for k in old.tracks]}


def check(data):
    assert set(data) == {'animation'}
    a = clip(data)
    assert len(data['animation']) == len(old.tracks) and a.tracks.keys() == old.tracks.keys()
    assert a.duration == old.duration
    error = 0
    for k,(ts,ms) in a.tracks.items():
        assert len(ts)==len(ms) and ts[0]==0 and np.isfinite(ts).all() and (np.diff(ts)>0).all()
        assert np.isfinite(ms).all() and (ms[:,3,:]==[0,0,0,1]).all()
        r = ms[:,:3,:3]
        error = max(error, abs(r.transpose(0,2,1)@r-np.eye(3)).max())
        assert error < 1e-5 and abs(np.linalg.det(r)-1).max()<1e-5
        assert np.allclose(ms[-1],old.tracks[k][1][-1],atol=4e-6)
    print('max orthogonality error', error)
    return a


def seam(a,b):
    rows = []
    for k in b.tracks:
        p,q = a._sample(k,a.duration),b._sample(k,0)
        v = (p-a._sample(k,a.duration-h))/h
        u = (b._sample(k,h)-q)/h
        rows.append([np.linalg.norm(p-q),np.linalg.norm(u-v)])
    return np.array(rows)


def root(a,t):
    return a._sample('Root',t)[1,3]-a._sample('Root',0)[1,3]


def tool(a,t):
    m = a.pose_world(t)['Tool_R'].copy()
    m[1,3] -= root(a,t)
    return m


data = build() if '--write' in sys.argv else json.loads(path.read_text())
new = check(data)
before,after = seam(idle,old),seam(idle,new)
print('joint: pose and velocity error before | after')
for k,x,y in zip(old.tracks,before,after):
    print(k,x.round(5),y.round(6))
for a in [seam(sheath,idle),before,after]:
    print('mean/max',a.mean(0),a.max(0))
for a in [old,new]:
    print('root',np.round([root(a,i/20) for i in range(8)],5))
curve = np.array([root(new,i/100) for i in range(35)])
assert np.all(np.diff(curve)>=0) and np.isclose(curve[-1],4)
assert after[:,0].max()<.001 and after[:,1].max()<.03
for i in range(1,36):
    t = i/100
    m,n = tool(new,t-h),tool(new,t)
    angle = np.arccos(np.clip((np.trace(m[:3,:3].T@n[:3,:3])-1)/2,-1,1))
    print(i, n[:3,3].round(2), round(np.linalg.norm(n[:3,3]-m[:3,3])/h,2), round(np.degrees(angle),2))
if '--write' in sys.argv:
    path.write_text(json.dumps(data,separators=(',',':'),allow_nan=False),encoding='utf8')

trail = json.loads((folder/'data'/path.name).read_text())['trail_effects'][0]
assert (trail['start_time'],trail['end_time']) == (.12,.27)
assert tool(new,.17)[0,3] < 0 < tool(new,.18)[0,3]
assert all(np.linalg.norm(tool(new,t)[:3,3]-tool(new,t-h)[:3,3])/h>10
           for t in np.arange(13,27)/100)


def preview():
    im = Image.new('RGB',(3200,1480),'#101822')
    d = ImageDraw.Draw(im)

    def label(x,y,s,size,color='#dce8f0'):
        font = ImageFont.truetype('arialbd.ttf',size*2)
        d.text((2*x,2*y),s,font=font,fill=color)

    label(40,24,'IAI   /   DASH CUT',30)
    label(430,33,'ROOT-RELATIVE VIEW     /     DOT = TOOL_R     /     DISTANCE IN BLOCKS',16,'#97abbf')
    times = [None,0,.05,.12,.18,.24,.29,.46]
    for col,t in enumerate(times):
        cx = 112+col*196
        label(cx-34,85,'IDLE' if t is None else f'{t:.2f} s',17)
        for row,a in enumerate([old,new]):
            b,s = (idle,end) if t is None else (a,t)
            cy = 303+row*264
            color = '#ffab74' if not row else '#54e1ce'
            d.rounded_rectangle(((cx-94)*2,(cy-190)*2,(cx+94)*2,(cy+42)*2),16,'#192737')
            def project(v):
                x,y,z = v.T
                depth = .44*x+.898*y
                return np.stack([2*cx+153*(-.898*x+.44*y),
                                 2*cy-30-153*(.96*z-.28*depth),depth],axis=-1)
            pts = project(b.skin(s)-[0,root(b,s),0])
            for tri in sorted(pts[b.faces],key=lambda f:f[:,2].mean()):
                u,v,w = tri
                normal = np.cross((v-u)/[153,153,1],(w-u)/[153,153,1])
                normal /= max(np.linalg.norm(normal),1e-8)
                light = .47+.53*abs(normal @ [-.35,-.75,.56])
                d.polygon([tuple(p[:2]) for p in tri],tuple(int(c*light) for c in (182,207,229)))
            trace = [tuple(project(tool(b,q)[:3,3])[:2]) for q in np.linspace(max(0,s-.055),s,12)]
            d.line(trace,fill=color,width=5)
            x,y = trace[-1]
            d.ellipse((x-9,y-9,x+9,y+9),color)
            label(cx-74,cy+10,('OLD' if not row else 'R1')+f'     +{root(b,s):.2f}',15,color)
    for row,(name,start,stop) in enumerate([('CONTACT',.10,.29),('TRAIL',.12,.27)]):
        y = 630+row*38
        label(36,y,f'{name}    {start:.2f} - {stop:.2f} s',16)
        d.rectangle((600,2*y,3000,2*y+30),'#263949')
        d.rectangle((600+start*4000,2*y,600+stop*4000,2*y+30),['#70a8ec','#54e1ce'][row])
    for tick in range(13):
        x=300+100*tick
        d.line((x*2,1252,x*2,1370),fill='#101822',width=3)
        label(x-15,693,f'{tick*.05:.2f}',13,'#99afc3')
    im.resize((1600,740),Image.Resampling.LANCZOS).save(base/'preview/iai_refine_compare.png')


preview()
