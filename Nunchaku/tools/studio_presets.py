"""Build offline editable poses from the three EF animation clips."""
from pathlib import Path
import sys, json, math
root = Path(__file__).resolve().parents[1]
studio = root.parent / 'TachiAddon/tools/stickman_studio'
sys.path.insert(0, str(studio))
from ef_to_stickman import PARENTS, mat_mul, mat_point

def pose(tracks, i, label, bend):
    w = {}
    for name, parent in PARENTS.items():
        local = tracks[name]['transform'][i]
        w[name] = mat_mul(w[parent], local) if parent else local
    def pt(name, y=0, z=0):
        return mat_point(w[name], (0,y,z))
    def yaw(name):
        m = w[name]
        return round(math.degrees(math.atan2(-m[4], m[0])),2)
    return dict(time=tracks['Root']['time'][i], label=label, easing='smooth',
        pelvis=pt('Root'), chest=pt('Chest',.28), chestYawDeg=yaw('Chest'),
        headYawDeg=yaw('Head')-yaw('Chest'), headPitchDeg=-2,
        handR=pt('Tool_R'), handL=pt('Tool_L'), swordTip=pt('Tool_R',0,-1),
        elbowR=pt('Hand_R'), elbowL=pt('Hand_L'), kneeL=pt('Leg_L'), kneeR=pt('Leg_R'),
        footL=pt('Leg_L',.375), footR=pt('Leg_R',.375),
        weaponRollDeg=90, chainBendDeg=bend, trail=10<=i<19, fracture=False)

presets = {}
for name in ('cross','back','drop'):
    path = root / f'src/main/resources/assets/efnunchaku/animmodels/animations/biped/{name}.json'
    tracks = {j['name']:j for j in json.loads(path.read_text())['animation']}
    keys = [(0,'起势',180),(5,'引棍',135),(8,'蓄势',90),(10,'出手',45),
            (13,'展开',0),(15,'击中',0),(19,'随挥',45),(25,'回带',90),
            (32,'收棍',135),(42,'归位',180)]
    frames = [pose(tracks,*key) for key in keys]
    presets[name] = dict(name=name,weapon='nunchaku',weaponLength=1,fps=60,keyframes=frames)
    if name=='cross':
        presets['ready'] = dict(presets[name],name='nunchaku_custom',
            keyframes=[dict(frames[0],time=t,label=s) for t,s in
                [(0,'起势'),(.15,'蓄势'),(.25,'击中'),(.4,'随挥'),(.7,'归位')]])
(studio/'nunchaku.js').write_text('window.nunchakuPresets = '+json.dumps(presets,ensure_ascii=False,indent=1)+';\n',encoding='utf8')
