(() => {
  "use strict";
  const MAIN_BUTT=.245, MAIN_PIN=.255, CHAIN_LEN=3.9/16, FREE_LEN=.5, CHAIN_SEGMENTS=4;
  const DT=1/120, rad=Math.PI/180;
  const add=(a,b,s=1)=>a.map((x,i)=>x+s*b[i]);
  const sub=(a,b)=>add(a,b,-1);
  const dot=(a,b)=>a.reduce((s,x,i)=>s+x*b[i],0);
  const norm=a=>Math.hypot(...a);
  const unit=(a,fallback)=>{
    const l=norm(a);
    return l>1e-10 ? a.map(x=>x/l) : fallback;
  };
  const clamp=(x,a,b)=>Math.max(a,Math.min(b,x));
  const wrap=x=>((x+180)%360+360)%360-180;

  const anchor=p=>p.handMode?.startsWith("L")?p.handL:p.handR;
  function computeKinematicChain(p,basis) {
    const {dir,edgeDir}=basis(anchor(p),p.swordTip,p.weaponRollDeg||0);
    const bend=(p.chainBendDeg||0)*rad;
    const axis=t=>dir.map((x,i)=>x*Math.cos(t)+edgeDir[i]*Math.sin(t));
    const butt=add(anchor(p),dir,-MAIN_BUTT), pin=add(anchor(p),dir,MAIN_PIN);
    const chainNodes=Array.from({length:CHAIN_SEGMENTS+1},(_,i)=>add(pin,axis(bend/2),CHAIN_LEN*i/CHAIN_SEGMENTS));
    const hinge=chainNodes[CHAIN_SEGMENTS];
    return {locked:p.handMode?.length===2,hand:p.handMode?.[0]||"R",butt,pin,chainNodes,hinge,end:add(hinge,axis(bend),FREE_LEN),gripEnd:p.gripEnd||"A"};
  }

  function solveFromFreeEndDrag(p,target,basis) {
    const {dir,edgeDir,flatNormal}=basis(anchor(p),p.swordTip,0);
    const pin=add(anchor(p),dir,MAIN_PIN);
    const delta=sub(target,pin), ray=unit(delta,dir);
    const clampedTarget=add(pin,ray,clamp(norm(delta),.08,CHAIN_LEN+FREE_LEN));
    const axial=dot(ray,dir), transverse=add(ray,dir,-axial);
    const oldRoll=p.weaponRollDeg||0;
    // Equivalent signed bends let the roll stay continuous across the axis.
    let roll=oldRoll, sign=p.chainBendDeg<0?-1:1;
    if(norm(transverse)>1e-6) {
      roll=Math.atan2(dot(ray,flatNormal),dot(ray,edgeDir))/rad;
      sign=Math.abs(wrap(roll-oldRoll))>90?-1:1;
      if(sign<0) roll+=180;
    }
    // Invert the polar angle of the legacy half-bend chain plus full-bend rod.
    const theta=Math.atan2(norm(transverse),axial);
    let lo=0,hi=Math.PI;
    for(let i=0;i<28;i++) {
      const b=(lo+hi)/2;
      const angle=b/2+Math.atan2(FREE_LEN*Math.sin(b/2),CHAIN_LEN+FREE_LEN*Math.cos(b/2));
      if(angle<theta) lo=b; else hi=b;
    }
    p.chainBendDeg=sign*lo/rad;
    p.weaponRollDeg=wrap(roll);
    return {chainBendDeg:p.chainBendDeg,weaponRollDeg:p.weaponRollDeg,clampedTarget};
  }

  function computeSourceHash(doc) {
    const source=JSON.stringify([doc.weapon,doc.gravityScale??1,doc.damping??.018,doc.keyframes]);
    let hash=2166136261;
    for(let i=0;i<source.length;i++) hash=Math.imul(hash^source.charCodeAt(i),16777619);
    return (hash>>>0).toString(16);
  }

  class ChainSimulator {
    reset(chain) {
      this.hand=chain.hand;
      this.pos=[...chain.chainNodes,chain.end];
      this.prev=this.pos.slice();
    }

    step(chain,{gravityScale=1,damping=.018}={}) {
      if(!this.pos || chain.locked || this.hand!==chain.hand) {
        this.reset(chain);
        return {chainNodes:chain.chainNodes,hinge:chain.hinge,end:chain.end};
      }
      const {pin,butt}=chain, p=this.pos;
      const axis=unit(sub(pin,butt),[0,1,0]);
      p[0]=pin;
      for(let i=1;i<p.length;i++) {
        const old=p[i];
        p[i]=add(old,sub(old,this.prev[i]),1-damping);
        p[i][2]-=9.8*gravityScale*DT*DT;
        this.prev[i]=old;
      }
      const last=p.length-1;
      const link=i=>i===last?FREE_LEN:CHAIN_LEN/CHAIN_SEGMENTS;
      const tangent=unit(sub(p[last-1],p[last-2]),axis);
      p[last]=add(p[last],tangent,.00015);
      for(let pass=0;pass<8;pass++) {
        for(let i=1;i<=last;i++) {
          const rel=sub(p[i],butt);
          const nearest=add(butt,axis,clamp(dot(rel,axis),0,MAIN_BUTT+MAIN_PIN));
          const away=sub(p[i],nearest);
          if(norm(away)<.045) p[i]=add(nearest,unit(away,axis),.045);
          const d=sub(p[i],p[i-1]), n=unit(d,axis);
          const shift=(norm(d)-link(i))/(i===1?1:2);
          if(i>1) p[i-1]=add(p[i-1],n,shift);
          p[i]=add(p[i],n,-shift);
        }
      }
      // Project outward once to remove residual stretch after fast pin movement.
      for(let i=1;i<=last;i++) p[i]=add(p[i-1],unit(sub(p[i],p[i-1]),axis),link(i));
      return {chainNodes:p.slice(0,last),hinge:p[last-1],end:p[last]};
    }

    bakeTrajectory(doc,samplePoseFn,basis,opts=doc) {
      const duration=doc.keyframes.at(-1).time;
      const at=t=>computeKinematicChain(samplePoseFn(t),basis);
      const start=at(0), frames=[];
      this.reset(start);
      let state;
      for(let i=0;i<24;i++) state=this.step(start,opts);
      frames.push({time:0,...state});
      for(let tick=1;tick<=Math.ceil(duration*120);tick++) {
        const time=Math.min(duration,tick*DT);
        state=this.step(at(time),opts);
        if(tick%2===0 || tick===Math.ceil(duration*120)) frames.push({time,...state});
      }
      return {fps:60,sourceHash:computeSourceHash(doc),frames};
    }
  }
  window.NunchakuPhysics={MAIN_BUTT,MAIN_PIN,CHAIN_LEN,FREE_LEN,CHAIN_SEGMENTS,DT,
    computeKinematicChain,solveFromFreeEndDrag,computeSourceHash,ChainSimulator};
})();