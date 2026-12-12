import numpy as np
from efanim_lib import EFAnimation, find

a = EFAnimation(find('battojutsu_dash'))

def world(t, mode):
    out = {}
    def rec(n):
        if n in out: return out[n]
        p = a.parent[n]
        base = np.eye(4) if p is None else rec(p)
        anim = a._sample(n, t)
        if mode == 'add':
            m = base @ a.rest_local[n] @ anim
        else:
            m = base @ anim
        out[n] = m
        return m
    for n in a.joints: rec(n)
    return out

def skin(t, mode):
    pose = world(t, mode)
    rest = a.rest_world()
    mats = {j: pose[j] @ np.linalg.inv(rest[j]) for j in a.joints}
    out = np.empty_like(a.positions)
    for i,(js,ws) in enumerate(a.influences):
        v = np.append(a.positions[i],1.0); acc = np.zeros(3)
        for j,w in zip(js,ws):
            acc += w * (mats[a.joints[int(j)]] @ v)[:3]
        out[i]=acc
    return out

for mode in ('add','replace'):
    for t in (0.0, 0.75):
        p = skin(t, mode)
        print(mode, 't=%.2f' % t,
              'x[%.2f,%.2f] y[%.2f,%.2f] z[%.2f,%.2f]' % (
              p[:,0].min(),p[:,0].max(),p[:,1].min(),p[:,1].max(),p[:,2].min(),p[:,2].max()))
