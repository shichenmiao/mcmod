"""Run from Nunchaku with Python + numpy. Uses only the EF joint bind transforms."""
import json, zipfile, math
from pathlib import Path
import numpy as np

out = Path("src/main/resources/assets/efnunchaku")
def write(name, data):
    path = out / (name + ".json")
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(",",":")), encoding="utf8")

jar = next(f for d in ("libs","../TachiAddon/libs") for f in Path(d).glob("epic-fight-20.14.17*.jar"))
with zipfile.ZipFile(jar) as z:
    rig = json.loads(z.read("assets/epicfight/animmodels/entity/biped.json"))["armature"]
rest, parent = {}, {}
def visit(j, p=None):
    name = j["name"]
    rest[name] = np.array(j["transform"]).reshape(4,4)
    parent[name] = p
    for child in j["children"]: visit(child,name)
visit(rig["hierarchy"][0])

def rotate(axis, degrees):
    a = np.deg2rad(degrees)
    c,s = np.cos(a),np.sin(a)
    m = np.eye(3)
    i,j = (axis+1)%3,(axis+2)%3
    m[i,i],m[j,j],m[i,j],m[j,i] = c,c,-s,s
    return m
def X(a): return rotate(0,a)
def Y(a): return rotate(1,a)
def Z(a): return rotate(2,a)

# Absolute headings in Z-up space. Forearm leads the delayed wrist rotation.
# torso yaw, lean, upper arm yaw/elevation, elbow flexion, tool yaw/elevation
guard = (0,4,-12,-55,72,12,54)
actions = {
 "cross":[(-32,4,-69,2,52,-120,36),(-8,9,-24,3,20,-60,25),
          (30,13,31,-9,12,8,-8),(53,14,74,-28,25,88,-32),(29,8,51,-43,52,110,-40)],
 "back":[(48,11,78,-34,32,112,-46),(32,10,48,-27,12,74,-31),
         (9,9,3,-14,20,13,4),(-32,5,-58,2,27,-65,26),(-22,3,-71,-12,42,-114,36)],
 "drop":[(-24,-6,-33,51,48,-25,126),(-7,1,-13,44,16,-6,79),
         (17,11,11,-1,10,14,8),(31,21,33,-42,17,36,-61),(19,14,27,-58,32,39,-103)]
}
times = [0,.13,.19,.25,.32,.43,.7]
def pose(data):
    yaw,lean,az,el,bend,heading,pitch = data
    world, local = {None:np.eye(4)}, {}
    for n,r in rest.items():
        p = world[parent[n]]
        m = r.copy()
        if n == "Root": m[:3,3] = [0,0,.719]
        if n.startswith("Thigh"):
            side = 1 if n.endswith("R") else -1
            m[:3,:3] = Y(-side*12) @ X(-15-side*11) @ X(180)
        if n.startswith("Leg"): m[:3,:3] = X(30)
        if n == "Torso": m[:3,:3] = Y(yaw*.45) @ X(-lean)
        if n == "Chest": m[:3,:3] = Y(yaw*.55)
        goal = None
        if n == "Head": goal = Z(yaw*.14) @ X(88)
        if n == "Arm_R": goal = Z(az) @ X(el)
        if n == "Hand_R": goal = Z(az) @ X(el+bend)
        if n == "Tool_R": goal = Z(heading) @ X(90+pitch)
        if n == "Arm_L": goal = Z(22+yaw*.5) @ X(-64+lean)
        if n == "Hand_L": goal = Z(-24+yaw*.5) @ X(39)
        if goal is not None: m[:3,:3] = np.linalg.solve(p[:3,:3],goal)
        local[n] = m
        world[n] = p @ m
    return local, world

for name,keys in actions.items():
    poses = [guard,*keys,guard]
    frames = []
    for t in np.linspace(0,.7,43):
        i = min(5,max(0,np.searchsorted(times,t)-1))
        u = (t-times[i])/(times[i+1]-times[i])
        # Cubic Hermite with zero velocity at anticipation and recovery.
        def tangent(k):
            if k in (0,1,5,6): return np.zeros(7)
            return (np.array(poses[k+1])-poses[k-1])/(times[k+1]-times[k-1])
        a,b = map(np.array,poses[i:i+2])
        v = a+(b-a)*u*u*(3-2*u)+(times[i+1]-times[i])*u*(1-u)*((1-u)*tangent(i)-u*tangent(i+1))
        local, world = pose(v)
        frames.append(local)
        if abs(t-.25)<.001:
            tip = world["Tool_R"] @ [0,0,-1,1]
            print(name,"contact",tip[:3].round(3))
            assert tip[1]>1.15 and abs(tip[0])<.6
    tracks = []
    for n in rest:
        ms = np.stack([f[n] for f in frames])
        assert np.allclose(ms[0],ms[-1])
        assert np.allclose(np.linalg.det(ms[:,:3,:3]),1,atol=.002)
        tracks.append(dict(name=n,time=np.linspace(0,.7,43).round(5).tolist(),
                           transform=ms.reshape(-1,16).round(6).tolist()))
    write("animmodels/animations/biped/"+name,dict(animation=tracks))

for lang,words in [("zh_cn",["铁双截棍","起拍","合拍","过早","过晚","出招"]),
                   ("en_us",["Iron Nunchaku","Start","Good","Early","Late","Go!"])]:
    write("lang/"+lang,dict(zip(["item.efnunchaku.iron_nunchaku"]+
        ["beat.efnunchaku."+s for s in ["start","good","early","late","now"]],words)))

# Five linkage positions. Each baton carries brass collars and a red grip.
textures = {k:"minecraft:block/"+v for k,v in
            dict(wood="dark_oak_planks",wrap="red_wool",gold="gold_block",steel="iron_block",particle="dark_oak_planks").items()}
for step,angle in enumerate([180,135,90,45,0]):
    parts = []
    def box(x,y,z,w,h,d,tex,rot=0):
        part = {"from":[x-w/2,y-h/2,z-d/2],"to":[x+w/2,y+h/2,z+d/2],
                "faces":{s:{"texture":"#"+tex,"uv":[1,1,13,13]} for s in
                         ["up","down","north","south","west","east"]}}
        if rot: part["rotation"] = dict(origin=[x,y,z],axis="z",angle=rot)
        parts.append(part)
    def baton(x,y,deg):
        a = math.radians(deg)
        for t,h,w,tex in [(4,8,1.45,"wood"),(.5,1,1.6,"steel"),(7.5,1,1.6,"steel"),
                          (1.25,.5,1.55,"gold"),(6.75,.5,1.55,"gold"),(4,3,1.5,"wrap")]:
            horizontal = deg in (90,135)
            box(x-t*math.sin(a),y+t*math.cos(a),8,h if horizontal else w,
                w if horizontal else h,w,tex,deg-90 if horizontal else deg%180)
    baton(8,2,0)
    a = math.radians(angle/2)
    for i in range(1,6):
        x,y = 8-i*.78*math.sin(a),10+i*.78*math.cos(a)
        box(x,y,8,.95 if i%2 else .52,.9,.55 if i%2 else 1,"steel" if i%2 else "gold")
    baton(x,y,angle)
    model = dict(textures=textures,elements=parts,display={
        "gui":dict(rotation=[12,25,-32],translation=[1.5,1,0],scale=[1.1]*3),
        "firstperson_righthand":dict(rotation=[0,-35,-18],translation=[1,2,0],scale=[.8]*3)})
    if not step:
        model["overrides"] = [{"predicate":{"efnunchaku:extension":i/4},
                               "model":"efnunchaku:item/swing_"+str(i)} for i in range(1,5)]
    write("models/item/"+("swing_"+str(step) if step else "iron_nunchaku"),model)
