(() => {
  "use strict";
  const blade = (label,length,y,z,twoHandDefault,style,dual=false) =>
    ({label,length,begin:[0,0,-.2],end:[0,y,z],twoHandDefault,style,dual});
  const WEAPONS = {
    nunchaku: {label:"双截棍 (展开 1 格)",length:1,twoHandDefault:false,dual:false,style:"nunchaku"},
    greatsword: blade("大剑 (1.62 格)",1.62,-.24,-1.8,true,"greatsword"),
    tachi: blade("大太刀 (1.60 格)",1.6,.4,-1.75,true,"tachi"),
    uchigatana: blade("打刀 / 太刀 (1.07 格)",1.07,-.22,-1.25,false,"tachi"),
    longsword: blade("长剑 (1.32 格)",1.32,.2,-1.5,true,"sword"),
    sword: blade("单手剑 (0.95 格)",.95,0,-1.15,false,"sword"),
    dual_sword: blade("双剑 (左右手独立)",.95,0,-1.15,false,"sword",true),
    dagger: blade("单匕首 (0.51 格)",.51,.1,-.7,false,"dagger"),
    dual_dagger: blade("双匕首 (左右手独立)",.51,.1,-.7,false,"dagger",true),
    spear: {label:"长枪 (2.0 格)",length:2,begin:[0,.2,-.9],end:[0,.25,-2],backLen:.65,twoHandDefault:true,style:"spear"},
    axe: {label:"战斧 (1.15 格)",length:1.15,twoHandDefault:false,style:"axe"},
    wom_staff: {label:"WoM 长棍 (前后各 1.9 格)",length:1.9,backLen:1.9,begin:[0,0,1.9],end:[0,0,-1.9],twoHandDefault:true,style:"staff"},
    scythe: {label:"WoM 镰刀 (2.2 格)",length:2.2,backLen:.35,begin:[0,.3,-1.6],end:[0,.7,-2.4],twoHandDefault:true,style:"scythe"},
    none: {label:"空手 / 拳套",length:0,twoHandDefault:false,style:"none"}
  };
  for (const w of Object.values(WEAPONS)) w.dual ??= false;

  function createStarterDoc(name,weaponId,templateType) {
    const w = WEAPONS[weaponId];
    const extend = (p,d,len=w.length) => p.map((x,i)=>x+d[i]*len/Math.hypot(...d));
    const times = ["single","stand","inherit"].includes(templateType) ? [0] : [0,.18,.32,.42,.78];
    const keyframes = times.map((time,i)=>{
      const x = [.24,.41,.29,.04,.16][i], reach = [.32,.14,.42,.56,.34][i];
      const handR = [x,3.8+reach,[1.14,1.52,1.42,1.19,1.06][i]];
      const axis = [[.5,.7,.48],[.9,-.35,.64],[.72,.85,.24],[-.42,1,-.18],[-.68,.7,.12]][i];
      if (w.style==="staff") axis[2] *= .35;
      const handL = w.twoHandDefault ? extend(handR,axis,-.18) : [-.32,4.21-reach*.28,1.24];
      return {time,label:times.length===1?"待机":["起势","蓄力","出手","击中","收招"][i],
        easing:["smooth","easeIn","linear","easeOut","smooth"][i],trail:i===3,fracture:false,
        pelvis:[0,3.8,.82],chest:[0,3.84,1.35],footL:[-.22,4,.02],footR:[.22,3.6,.02],
        chestYawDeg:[0,24,10,-18,0][i],headYawDeg:0,headPitchDeg:0,
        handR,handL,swordTip:extend(handR,axis),weaponRollDeg:w.style==="scythe"?-90:0,
        ...(w.dual?{offhandTip:extend(handL,[-.45,.8,.35-axis[2]]),offhandRollDeg:-35}:{}),
        ...(weaponId==="nunchaku"?{gripEnd:"A",chainBendDeg:[-100,-145,-60,0,-90][i]}:{})};
    });
    if (templateType==="stand") {
      const k=keyframes[0], handR=[.36,3.94,.896], axis=[.24,.95,-.19];
      Object.assign(k,{label:"站立",pelvis:[0,3.8,.762],chest:[0,3.8,1.38],
        footL:[-.18,3.8,.016],footR:[.18,3.8,.016],handR,
        handL:w.twoHandDefault?extend(handR,axis,-.18):[-.36,3.94,.896],
        swordTip:extend(handR,axis)});
      if(w.dual) k.offhandTip=extend(k.handL,[-.24,.95,-.19]);
      if(weaponId==="nunchaku") Object.assign(k,{handMode:"R",chainBendDeg:110,weaponRollDeg:180});
    }
    return {schema:"tachiaddon.stickman.v3",name,weapon:weaponId,weaponLength:w.length,fps:60,keyframes};
  }
  window.StickmanWeapons = {WEAPONS,createStarterDoc};
})();