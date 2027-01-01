(() => {
  "use strict";

  const {WEAPONS, createStarterDoc} = window.StickmanWeapons;
  const physics = window.NunchakuPhysics;
  const weapon = () => WEAPONS[doc.weapon] || WEAPONS.greatsword;
  const WEAPON_LEN = Object.fromEntries(Object.entries(WEAPONS).map(([id,w])=>[id,w.length]));
  const lerpRoll = (a=0,b=0,u) => a + ((b-a+540)%360-180)*u;
  const CORE_POINT_KEYS = [
    "pelvis", "chest", "handR", "handL", "swordTip", "footL", "footR", "offhandTip",
    "elbowL", "elbowR", "kneeL", "kneeR",
  ];
  const HANDLES = [
    { key:"offhandTip", label:"副手轴端", color:"#48dbfb", r:8 },
    { key:"offhandBladeEdge", label:"副手刃面", color:"#c8f7ff", r:7 },
    { key:"nunchakuFreeEnd", label:"副棍末端", color:"#53ffe2", r:8 },
    { key: "pelvis", label: "骨盆", color: "#b975ff", r: 9, extra: false },
    { key: "chest", label: "胸口", color: "#38d9ff", r: 8, extra: false },
    { key: "handR", label: "右手/握点", color: "#ff9f43", r: 8, extra: false },
    { key: "handL", label: "左手", color: "#74b9ff", r: 7, extra: false },
    { key: "swordTip", label: "武器轴端", color: "#ffd32a", r: 9, extra: false },
    { key: "footL", label: "左脚", color: "#4dabf7", r: 8, extra: false },
    { key: "footR", label: "右脚", color: "#ff6b6b", r: 8, extra: false },
    { key: "elbowL", label: "左肘", color: "#22b8cf", r: 6.5, extra: true },
    { key: "elbowR", label: "右肘", color: "#ffa94d", r: 6.5, extra: true },
    { key: "kneeL", label: "左膝", color: "#339af0", r: 7, extra: true },
    { key: "kneeR", label: "右膝", color: "#fa5252", r: 7, extra: true },
    { key: "headLook", label: "头部视线", color: "#51cf66", r: 6.5, extra: true, virtual: true },
    { key: "bladeEdge", label: "旋转方向", color: "#fff3bf", r: 6.5, extra: true, virtual: true },
  ];

  // ---------------- 3D Vector Math (+X right, +Y forward, +Z up) ----------------
  const vadd = (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
  const vsub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
  const vmul = (a, s) => [a[0] * s, a[1] * s, a[2] * s];
  const vdot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  const vcross = (a, b) => [
    a[1] * b[2] - a[2] * b[1],
    a[2] * b[0] - a[0] * b[2],
    a[0] * b[1] - a[1] * b[0],
  ];
  const vlen = (a) => Math.hypot(a[0], a[1], a[2]);
  const vnorm = (a) => {
    const l = vlen(a);
    return l < 1e-6 ? [0, 1, 0] : [a[0] / l, a[1] / l, a[2] / l];
  };
  const vlerp = (a, b, t) => [
    a[0] + (b[0] - a[0]) * t,
    a[1] + (b[1] - a[1]) * t,
    a[2] + (b[2] - a[2]) * t,
  ];
  const clonePt = (p) => [p[0], p[1], p[2]];
  const roundPt = (p) => [
    Math.round(p[0] * 10000) / 10000,
    Math.round(p[1] * 10000) / 10000,
    Math.round(p[2] * 10000) / 10000,
  ];
  const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));

  function solveIK(root, target, l1, l2, poleTargetOrDir, isWorldPoint) {
    const d = vsub(target, root);
    const maxLen = l1 + l2 - 0.002;
    const minLen = Math.abs(l1 - l2) + 0.002;
    const dist = clamp(vlen(d), minLen, maxLen);
    const n = vnorm(d);
    const midChord = vadd(root, vmul(n, dist * 0.5));
    let poleDir = isWorldPoint ? vsub(poleTargetOrDir, midChord) : poleTargetOrDir;
    let p = vsub(poleDir, vmul(n, vdot(poleDir, n)));
    if (vlen(p) < 1e-4) {
      p = vsub([0, 1, 0], vmul(n, vdot([0, 1, 0], n)));
      if (vlen(p) < 1e-4) p = [1, 0, 0];
    }
    p = vnorm(p);
    const along = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist);
    const perp = Math.sqrt(Math.max(0, l1 * l1 - along * along));
    const mid = vadd(vadd(root, vmul(n, along)), vmul(p, perp));
    const end = vadd(root, vmul(n, dist));
    return { mid, end };
  }

  function applyEasing(t, easing) {
    t = clamp(t, 0, 1);
    switch (easing) {
      case "linear": return t;
      case "easeOut": return 1 - Math.pow(1 - t, 3);
      case "easeIn": return t * t * t;
      case "hold": return t >= 0.999 ? 1 : 0;
      case "smooth":
      default: return t * t * (3 - 2 * t);
    }
  }

  function getWeaponBasis(handR, swordTip, rollDeg) {
    const dir = vnorm(vsub(swordTip, handR));
    let ref = [0, 0, 1];
    if (Math.abs(vdot(dir, ref)) > 0.94) ref = [1, 0, 0];
    const side0 = vnorm(vcross(dir, ref));
    const up0 = vnorm(vcross(side0, dir));
    const r = ((rollDeg || 0) * Math.PI) / 180;
    const c = Math.cos(r), s = Math.sin(r);
    // edgeDir = blade sharp edge / wide plane direction; flatNormal = perpendicular to flat side
    const edgeDir = vnorm(vadd(vmul(up0, c), vmul(side0, s)));
    const flatNormal = vnorm(vcross(dir, edgeDir));
    return { dir, edgeDir, flatNormal, side0, up0 };
  }

  function getHeadLookDir(chestYawDeg, headYawDeg, headPitchDeg) {
    const totalYaw = (((chestYawDeg || 0) + (headYawDeg || 0)) * Math.PI) / 180;
    const pitch = ((headPitchDeg || 0) * Math.PI) / 180;
    const cp = Math.cos(pitch);
    // +Y is forward, +X is right, +Z is up
    return [Math.sin(totalYaw) * cp, Math.cos(totalYaw) * cp, Math.sin(pitch)];
  }

  function rotYaw(pt, pivot, deg) {
    if (!deg) return clonePt(pt);
    const r = (deg * Math.PI) / 180;
    const c = Math.cos(r), s = Math.sin(r);
    const dx = pt[0] - pivot[0], dy = pt[1] - pivot[1];
    return [pivot[0] + dx * c + dy * s, pivot[1] - dx * s + dy * c, pt[2]];
  }

  function setBodyYaw(kf, nextYaw) {
    const prev = kf.bodyYawDeg || 0;
    const target = clamp(Math.round(nextYaw * 10) / 10, -1080, 1080);
    const delta = target - prev;
    if (Math.abs(delta) > 1e-4) {
      for (const k of CORE_POINT_KEYS) {
        if (k !== "pelvis" && kf[k]) kf[k] = rotYaw(kf[k], kf.pelvis, delta);
      }
    }
    kf.bodyYawDeg = target;
  }

  // Fill in default elbow/knee pole points for v1 keyframes or freshly created frames
  function ensureExtraJoints(kf) {
    kf.bodyYawDeg = typeof kf.bodyYawDeg === "number" ? kf.bodyYawDeg : 0;
    kf.chestYawDeg = typeof kf.chestYawDeg === "number" ? kf.chestYawDeg : 0;
    kf.headYawDeg = typeof kf.headYawDeg === "number" ? kf.headYawDeg : 0;
    kf.headPitchDeg = typeof kf.headPitchDeg === "number" ? kf.headPitchDeg : 0;
    kf.weaponRollDeg = typeof kf.weaponRollDeg === "number" ? kf.weaponRollDeg : 0;

    const yawRad = ((kf.bodyYawDeg + kf.chestYawDeg) * Math.PI) / 180;
    const rightAxis = [Math.cos(yawRad), -Math.sin(yawRad), 0];
    const fwdAxis = [Math.sin(yawRad), Math.cos(yawRad), 0];
    const shL = vsub(kf.chest, vmul(rightAxis, 0.24));
    const shR = vadd(kf.chest, vmul(rightAxis, 0.24));
    const hipL = vsub(kf.pelvis, vmul(rightAxis, 0.14));
    const hipR = vadd(kf.pelvis, vmul(rightAxis, 0.14));

    if (!kf.kneeL) {
      kf.kneeL = solveIK(hipL, kf.footL, 0.42, 0.42, vadd(fwdAxis, vmul(rightAxis, -0.35)), false).mid;
    }
    if (!kf.kneeR) {
      kf.kneeR = solveIK(hipR, kf.footR, 0.42, 0.42, vadd(fwdAxis, vmul(rightAxis, 0.35)), false).mid;
    }
    if (!kf.elbowL) {
      kf.elbowL = solveIK(shL, kf.handL, 0.34, 0.34, vadd(vmul(fwdAxis, -0.8), vmul(rightAxis, -0.65)), false).mid;
    }
    if (!kf.elbowR) {
      kf.elbowR = solveIK(shR, kf.handR, 0.34, 0.34, vadd(vmul(fwdAxis, -0.8), vmul(rightAxis, 0.65)), false).mid;
    }
    return kf;
  }

  // ---------------- Built-in Presets ----------------
  function makePreset(type) {
    if (Object.hasOwn(window.womPresets || {}, type)) {
      const preset = JSON.parse(JSON.stringify(window.womPresets[type]));
      preset.keyframes.forEach(ensureExtraJoints);
      return preset;
    }
    if (Object.hasOwn(window.nunchakuPresets, type)) {
      const preset = JSON.parse(JSON.stringify(window.nunchakuPresets[type]));
      preset.schema = "tachiaddon.stickman.v2";
      preset.keyframes.forEach(ensureExtraJoints);
      return preset;
    }
    let raw;
    if (type === "charge_pulse") {
      raw = {
        schema: "tachiaddon.stickman.v2",
        name: "greatsword_charge_pulse",
        fps: 60,
        weapon: "greatsword",
        weaponLength: 1.62,
        keyframes: [
          {
            time: 0.0, label: "HOLD", easing: "easeIn",
            pelvis: [-0.06, 0.0, 0.62], chest: [-0.08, 0.04, 1.16],
            handR: [-0.34, 0.24, 1.32], handL: [-0.26, 0.28, 1.24],
            swordTip: [-1.42, -0.42, 2.34],
            footL: [-0.24, 0.16, 0.0], footR: [0.24, -0.18, 0.0],
            chestYawDeg: -28, headYawDeg: 24, headPitchDeg: -4, weaponRollDeg: -20,
            trail: false, fracture: false,
          },
          {
            time: 0.12, label: "PULSE", easing: "easeOut",
            pelvis: [-0.16, -0.04, 0.48], chest: [-0.20, 0.02, 0.98],
            handR: [-0.42, 0.14, 1.16], handL: [-0.33, 0.19, 1.09],
            swordTip: [-1.62, -0.62, 1.96],
            footL: [-0.26, 0.18, 0.0], footR: [0.26, -0.22, 0.0],
            chestYawDeg: -42, headYawDeg: 36, headPitchDeg: -8, weaponRollDeg: -30,
            trail: false, fracture: false,
          },
          {
            time: 0.34, label: "HOLD_END", easing: "smooth",
            pelvis: [-0.06, 0.0, 0.62], chest: [-0.08, 0.04, 1.16],
            handR: [-0.34, 0.24, 1.32], handL: [-0.26, 0.28, 1.24],
            swordTip: [-1.42, -0.42, 2.34],
            footL: [-0.24, 0.16, 0.0], footR: [0.24, -0.18, 0.0],
            chestYawDeg: -28, headYawDeg: 24, headPitchDeg: -4, weaponRollDeg: -20,
            trail: false, fracture: false,
          },
        ],
      };
    } else {
      raw = {
        schema: "tachiaddon.stickman.v2",
        name: "greatsword_flying_diagonal_slash",
        fps: 60,
        weapon: "greatsword",
        weaponLength: 1.62,
        keyframes: [
          {
            time: 0.0, label: "READY", easing: "easeIn",
            pelvis: [-0.06, 0.0, 0.62], chest: [-0.08, 0.04, 1.16],
            handR: [-0.34, 0.24, 1.32], handL: [-0.26, 0.28, 1.24],
            swordTip: [-1.42, -0.42, 2.34],
            footL: [-0.24, 0.16, 0.0], footR: [0.24, -0.18, 0.0],
            chestYawDeg: -28, headYawDeg: 24, headPitchDeg: 0, weaponRollDeg: -20,
            trail: false, fracture: false,
          },
          {
            time: 0.17, label: "LOAD", easing: "easeOut",
            pelvis: [-0.18, 0.0, 0.44], chest: [-0.22, 0.08, 0.94],
            handR: [-0.44, 0.16, 1.14], handL: [-0.36, 0.21, 1.07],
            swordTip: [-1.62, -0.62, 1.98],
            footL: [-0.28, 0.20, 0.0], footR: [0.28, -0.24, 0.0],
            chestYawDeg: -44, headYawDeg: 38, headPitchDeg: -6, weaponRollDeg: -30,
            trail: false, fracture: false,
          },
          {
            time: 0.36, label: "LEAP", easing: "easeOut",
            pelvis: [-0.34, 2.70, 1.56], chest: [-0.28, 2.80, 2.08],
            handR: [-0.56, 2.88, 2.26], handL: [-0.48, 2.94, 2.18],
            swordTip: [-1.76, 2.22, 3.12],
            footL: [-0.62, 3.04, 1.12], footR: [0.32, 2.10, 0.92],
            kneeL: [-0.74, 3.38, 1.50], kneeR: [0.10, 2.42, 1.24],
            chestYawDeg: -42, headYawDeg: 38, headPitchDeg: -10, weaponRollDeg: -25,
            trail: false, fracture: false,
          },
          {
            time: 0.80, label: "HANG", easing: "easeIn",
            pelvis: [-0.42, 3.78, 1.66], chest: [-0.34, 3.88, 2.18],
            handR: [-0.62, 3.92, 2.34], handL: [-0.54, 3.98, 2.26],
            swordTip: [-1.88, 3.24, 3.14],
            footL: [-0.70, 4.10, 1.24], footR: [0.30, 3.10, 0.98],
            kneeL: [-0.84, 4.46, 1.64], kneeR: [0.06, 3.44, 1.32],
            chestYawDeg: -46, headYawDeg: 42, headPitchDeg: -12, weaponRollDeg: -25,
            trail: true, fracture: false,
          },
          {
            time: 1.00, label: "IMPACT", easing: "easeOut",
            pelvis: [0.06, 4.20, 0.44], chest: [0.14, 4.44, 0.86],
            handR: [0.32, 4.74, 0.62], handL: [0.22, 4.66, 0.68],
            swordTip: [1.18, 5.96, 0.02],
            footL: [-0.30, 4.52, 0.0], footR: [0.36, 3.86, 0.0],
            chestYawDeg: 32, headYawDeg: -22, headPitchDeg: -24, weaponRollDeg: 0,
            trail: true, fracture: true,
          },
          {
            time: 1.33, label: "SETTLE", easing: "smooth",
            pelvis: [0.06, 4.68, 0.44], chest: [0.14, 4.92, 0.86],
            handR: [0.32, 5.22, 0.62], handL: [0.22, 5.14, 0.68],
            swordTip: [1.18, 6.44, 0.02],
            footL: [-0.30, 5.00, 0.0], footR: [0.36, 4.34, 0.0],
            chestYawDeg: 28, headYawDeg: -20, headPitchDeg: -20, weaponRollDeg: 0,
            trail: false, fracture: false,
          },
          {
            time: 1.70, label: "RECOVER", easing: "smooth",
            pelvis: [0.0, 4.70, 0.68], chest: [0.0, 4.74, 1.24],
            handR: [0.22, 5.02, 1.18], handL: [0.12, 5.06, 1.12],
            swordTip: [0.58, 6.26, 2.16],
            footL: [-0.22, 4.82, 0.0], footR: [0.22, 4.58, 0.0],
            chestYawDeg: 0, headYawDeg: 0, headPitchDeg: 0, weaponRollDeg: 0,
            trail: false, fracture: false,
          },
        ],
      };
    }
    raw.keyframes.forEach(ensureExtraJoints);
    return raw;
  }

  // ---------------- App State & Auto-Save / Undo ----------------
  const dedicated = location.hash === "#nunchaku";
  const DRAFT_KEY = dedicated ? "efnunchaku.studio.v1" : "tachiaddon.stickman.studio.draft.v2";
  const undoStack = [];
  let hasUnsavedChanges = false;

  function loadDraftOrDefault() {
    try {
      const raw = localStorage.getItem(DRAFT_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (parsed && Array.isArray(parsed.keyframes) && parsed.keyframes.length) {
          parsed.keyframes.forEach(ensureExtraJoints);
          return { doc: parsed, restored: true };
        }
      }
    } catch (_) {}
    return { doc: makePreset(dedicated ? "combo" : "diagonal_slash"), restored: false };
  }

  const bootState = loadDraftOrDefault();
  let doc = bootState.doc;
  let selectedIdx = doc.weapon === "nunchaku" ? doc.keyframes.findIndex(k => k.label === "击中") : Math.min(3, doc.keyframes.length - 1);
  selectedIdx = Math.max(0, selectedIdx);
  let currentTime = doc.keyframes[selectedIdx].time;
  let playing = false;
  let scrubbing = false;
  let lastTs = 0;

  const cam = { yaw: Math.PI, pitch: 0.24, dist: 5.2, target: [0, 3.8, 1.15] };

  let dragMode = null; // null | "orbit" | "pan" | "handle"
  let dragHandleKey = null;
  let hoverHandleKey = null;
  let lastMouse = [0, 0];
  let screenHandles = [];

  // ---------------- DOM Refs ----------------
  const $ = (id) => document.getElementById(id);
  const canvas = $("viewport");
  const ctx = canvas.getContext("2d");
  const refVideo = $("refVideo");
  const hud = $("hud");
  const timeline = $("timeline");
  const playhead = $("playhead");
  const lblStats = $("lblStats");
  const lblSaveState = $("lblSaveState");
  const toastEl = $("toast");

  function showToast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(showToast._t);
    showToast._t = setTimeout(() => toastEl.classList.remove("show"), 2200);
  }

  function pushUndo() {
    undoStack.push(JSON.stringify(buildExportObject()));
    if (undoStack.length > 40) undoStack.shift();
  }

  function saveDraft(silent = true) {
    try {
      localStorage.setItem(DRAFT_KEY, JSON.stringify(buildExportObject()));
      hasUnsavedChanges = true;
      const now = new Date();
      const hh = String(now.getHours()).padStart(2, "0");
      const mm = String(now.getMinutes()).padStart(2, "0");
      const ss = String(now.getSeconds()).padStart(2, "0");
      if (lblSaveState) lblSaveState.textContent = `已自动保存 ${hh}:${mm}:${ss}`;
      if (!silent) showToast("进度已保存到本地草稿");
    } catch (_) {}
  }

  function findKeyframeIndexAt(t) {
    for (let i = 0; i < doc.keyframes.length; i++) {
      if (Math.abs(doc.keyframes[i].time - t) < 0.005) return i;
    }
    return -1;
  }

  // ---------------- Camera & Projection ----------------
  function getCamBasis() {
    const cp = Math.cos(cam.pitch), sp = Math.sin(cam.pitch);
    const eye = [
      cam.target[0] + Math.sin(cam.yaw) * cp * cam.dist,
      cam.target[1] + Math.cos(cam.yaw) * cp * cam.dist,
      cam.target[2] + sp * cam.dist,
    ];
    const fwd = vnorm(vsub(cam.target, eye));
    const right = vnorm(vcross(fwd, [0, 0, 1]));
    const up = vcross(right, fwd);
    return { eye, fwd, right, up };
  }

  function project(pt, basis, w, h) {
    const rel = vsub(pt, basis.eye);
    const depth = vdot(rel, basis.fwd);
    if (depth <= 0.1) return null;
    const f = Math.min(w, h) * 0.92;
    return {
      x: w * 0.5 + (vdot(rel, basis.right) / depth) * f,
      y: h * 0.5 - (vdot(rel, basis.up) / depth) * f,
      depth,
      scale: f / depth,
    };
  }

  function setPresetView(viewName) {
    const pose = samplePose(currentTime);
    cam.target = [pose.pelvis[0], pose.pelvis[1], Math.max(0.9, pose.pelvis[2] + 0.35)];
    if (viewName === "back") { cam.yaw = Math.PI; cam.pitch = 0.24; cam.dist = 5.0; }
    else if (viewName === "side") { cam.yaw = Math.PI * 0.5; cam.pitch = 0.14; cam.dist = 5.4; }
    else if (viewName === "threeq") { cam.yaw = Math.PI * 0.25; cam.pitch = 0.28; cam.dist = 5.4; }
    else if (viewName === "front") { cam.yaw = 0.0; cam.pitch = 0.22; cam.dist = 5.0; }
    if (doc.weapon === "nunchaku") {
      cam.dist = 3.85;
      if (viewName === "threeq") cam.yaw = Math.PI * .38;
    }
  }

  // ---------------- Pose Sampling & Constraints ----------------
  const gripKey=p=>doc.weapon==="nunchaku" && p.handMode?.startsWith("L")?"handL":"handR";
  const anchor=p=>p[gripKey(p)];
  function lockCatch(p) {
    if(doc.weapon!=="nunchaku" || p.handMode?.length!==2) return;
    const c=chainPose(p);
    p[gripKey(p)==="handR"?"handL":"handR"]=vlerp(c.hinge,c.end,.49);
  }
  function enforceWeaponConstraints(kf) {
    const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
    doc.weaponLength = wlen;
    if (wlen > 0) {
      const dir = vnorm(vsub(kf.swordTip, anchor(kf)));
      kf.swordTip = vadd(anchor(kf), vmul(dir, wlen));
      lockCatch(kf);
      if (weapon().dual) {
        const left = kf.offhandTip ? vnorm(vsub(kf.offhandTip,kf.handL)) : vnorm([-.4,1,.3]);
        kf.offhandTip = vadd(kf.handL,vmul(left,wlen));
        kf.offhandRollDeg ??= 0;
      } else if (doc.weapon !== "nunchaku" && $("chkTwoHand").checked) {
        kf.handL = vsub(kf.handR, vmul(dir, 0.18));
      }
    }
  }

  function duration() {
    if (!doc.keyframes.length) return 1.0;
    return Math.max(0.1, doc.keyframes[doc.keyframes.length - 1].time);
  }

  function cloneKf(k) {
    const out = {
      time: k.time, label: k.label, easing: k.easing,
      pelvis: clonePt(k.pelvis), chest: clonePt(k.chest),
      handR: clonePt(k.handR), handL: clonePt(k.handL),
      swordTip: clonePt(k.swordTip), footL: clonePt(k.footL), footR: clonePt(k.footR),
      elbowL: k.elbowL ? clonePt(k.elbowL) : null,
      elbowR: k.elbowR ? clonePt(k.elbowR) : null,
      kneeL: k.kneeL ? clonePt(k.kneeL) : null,
      kneeR: k.kneeR ? clonePt(k.kneeR) : null,
      bodyYawDeg: k.bodyYawDeg || 0, hipYawDeg:k.hipYawDeg??k.chestYawDeg, handMode:k.handMode||"R",
      chestYawDeg: k.chestYawDeg || 0,
      headYawDeg: k.headYawDeg || 0,
      headPitchDeg: k.headPitchDeg || 0,
      weaponRollDeg: k.weaponRollDeg || 0,
      gripEnd:k.gripEnd || "A", offhandRollDeg:k.offhandRollDeg || 0,
      offhandTip:k.offhandTip?.slice(),
      chainBendDeg: k.chainBendDeg ?? 0, trail: !!k.trail, fracture: !!k.fracture,
    };
    return ensureExtraJoints(out);
  }

  function samplePose(t) {
    const kfs = doc.keyframes;
    if (!kfs.length) return null;
    if (t <= kfs[0].time || kfs.length === 1) return cloneKf(kfs[0]);
    const last = kfs[kfs.length - 1];
    if (t >= last.time) return cloneKf(last);
    for (let i = 0; i < kfs.length - 1; i++) {
      const a = kfs[i], b = kfs[i + 1];
      if (t >= a.time && t <= b.time) {
        const span = Math.max(1e-5, b.time - a.time);
        const u = applyEasing((t - a.time) / span, a.easing);
        const yawA = a.bodyYawDeg || 0, yawB = b.bodyYawDeg || 0;
        const bodyYaw = yawA + (yawB - yawA) * u;
        const pelvis = vlerp(a.pelvis, b.pelvis, u);
        const spinLerp = (pa, pb) => {
          if (!pa || !pb) return pa ? clonePt(pa) : (pb ? clonePt(pb) : null);
          if (Math.abs(yawB - yawA) < 1e-4) return vlerp(pa, pb, u);
          const la = rotYaw(vsub(pa, a.pelvis), [0, 0, 0], -yawA);
          const lb = rotYaw(vsub(pb, b.pelvis), [0, 0, 0], -yawB);
          return vadd(pelvis, rotYaw(vlerp(la, lb, u), [0, 0, 0], bodyYaw));
        };
        const out = {
          time: t, label: a.label, easing: a.easing,
          pelvis,
          chest: spinLerp(a.chest, b.chest),
          handR: spinLerp(a.handR, b.handR),
          handL: spinLerp(a.handL, b.handL),
          swordTip: spinLerp(a.swordTip, b.swordTip),
          footL: spinLerp(a.footL, b.footL),
          footR: spinLerp(a.footR, b.footR),
          elbowL: spinLerp(a.elbowL, b.elbowL),
          elbowR: spinLerp(a.elbowR, b.elbowR),
          kneeL: spinLerp(a.kneeL, b.kneeL),
          kneeR: spinLerp(a.kneeR, b.kneeR),
          bodyYawDeg: bodyYaw,
          hipYawDeg:(a.hipYawDeg??a.chestYawDeg)*(1-u)+(b.hipYawDeg??b.chestYawDeg)*u,
          handMode:(t>=b.time?b:a).handMode||"R",
          chestYawDeg: a.chestYawDeg + (b.chestYawDeg - a.chestYawDeg) * u,
          headYawDeg: (a.headYawDeg || 0) + ((b.headYawDeg || 0) - (a.headYawDeg || 0)) * u,
          headPitchDeg: (a.headPitchDeg || 0) + ((b.headPitchDeg || 0) - (a.headPitchDeg || 0)) * u,
          weaponRollDeg: lerpRoll(a.weaponRollDeg,b.weaponRollDeg,u),
          gripEnd:(t>=b.time?b:a).gripEnd || "A",
          offhandRollDeg: lerpRoll(a.offhandRollDeg,b.offhandRollDeg,u),
          chainBendDeg: (a.chainBendDeg ?? 0)*(1-u) + (b.chainBendDeg ?? 0)*u,
          trail: a.trail, fracture: a.fracture,
        };
        const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
        if (wlen > 0) {
          const dir = gripKey(a)!==gripKey(b) && t<b.time
            ? vnorm(vsub(a.swordTip,anchor(a))) : vnorm(vsub(out.swordTip, anchor(out)));
          out.swordTip = vadd(anchor(out), vmul(dir, wlen));
          lockCatch(out);
          if (weapon().dual) {
            const left = vsub(spinLerp(a.offhandTip, b.offhandTip), out.handL);
            out.offhandTip = vadd(out.handL, vmul(vnorm(left), wlen));
          }
        }
        return out;
      }
    }
    return cloneKf(last);
  }

  // ---------------- Skeleton & Virtual Handle Positions ----------------
  // Tool_R -Z is the extended axis. Local lengths match the item elements in pixels / 16.
  const chainPose = p => physics.computeKinematicChain(p,getWeaponBasis);
  const validBake = () => doc.weapon==="nunchaku" && doc.bakedChain?.frames?.length &&
    doc.bakedChain.sourceHash===physics.computeSourceHash(doc);
  let live, liveTick, track;

  function displayedChain(p,t,preview=false) {
    const chain = chainPose(p);
    if (track) {
      const i=Math.min(Math.floor(t*60),track.length-1);
      const a=track[i], b=track[i+1] || a;
      const u=a===b?0:clamp((t-a.time)/(b.time-a.time),0,1);
      const chainNodes=a.chainNodes.map((pt,j)=>vlerp(pt,b.chainNodes[j],u));
      chainNodes[0]=chain.pin;
      return {...chain,chainNodes,hinge:chainNodes.at(-1),end:vlerp(a.end,b.end,u)};
    }
    if (!preview || !playing || !doc.liveChain) return chain;
    const tick=Math.floor(t/physics.DT);
    if (!live || tick<liveTick || tick-liveTick>60) {
      live=new physics.ChainSimulator();
      liveTick=tick;
      live.reset(chain);
    }
    while(liveTick<tick) {
      liveTick++;
      live.step(chainPose(samplePose(liveTick*physics.DT)),doc);
    }
    return {...chain,chainNodes:[chain.pin,...live.pos.slice(1,5)],hinge:live.pos[4],end:live.pos[5]};
  }

  function buildSkeleton(pose) {
    ensureExtraJoints(pose);
    const totalYawDeg = (pose.bodyYawDeg || 0) + (pose.chestYawDeg || 0);
    const yawRad = (totalYawDeg * Math.PI) / 180;
    const rightAxis = [Math.cos(yawRad), -Math.sin(yawRad), 0];
    const spineDir = vnorm(vsub(pose.chest, pose.pelvis));

    const head = vadd(pose.chest, vmul(spineDir, 0.34));
    const headDir = getHeadLookDir(totalYawDeg, pose.headYawDeg, pose.headPitchDeg);
    const headLook = vadd(head, vmul(headDir, 0.55));

    const shL = vsub(pose.chest, vmul(rightAxis, 0.24));
    const shR = vadd(pose.chest, vmul(rightAxis, 0.24));
    const hipAngle=((pose.bodyYawDeg||0)+(pose.hipYawDeg??pose.chestYawDeg))*Math.PI/180;
    const hipAxis=[Math.cos(hipAngle),-Math.sin(hipAngle),0];
    const hipL = vsub(pose.pelvis, vmul(hipAxis, 0.14));
    const hipR = vadd(pose.pelvis, vmul(hipAxis, 0.14));

    const legL = solveIK(hipL, pose.footL, 0.42, 0.42, pose.kneeL, true);
    const legR = solveIK(hipR, pose.footR, 0.42, 0.42, pose.kneeR, true);
    const armL = solveIK(shL, pose.handL, 0.34, 0.34, pose.elbowL, true);
    const armR = solveIK(shR, pose.handR, 0.34, 0.34, pose.elbowR, true);

    const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
    let bladeEdge = null;
    let weaponBasis = null;
    if (wlen > 0) {
      weaponBasis = getWeaponBasis(anchor(pose), pose.swordTip, pose.weaponRollDeg);
      const bladeMid = vadd(anchor(pose), vmul(weaponBasis.dir, wlen * 0.55));
      bladeEdge = vadd(bladeMid, vmul(weaponBasis.edgeDir, 0.38));
    }

    return {
      head, headDir, headLook, shL, shR, hipL, hipR,
      kneeL: legL.mid, ankleL: legL.end,
      kneeR: legR.mid, ankleR: legR.end,
      elbowL: armL.mid, wristL: doc.weapon==="nunchaku"?pose.handL:armL.end,
      elbowR: armR.mid, wristR: doc.weapon === "nunchaku" ? pose.handR : armR.end,
      bladeEdge, weaponBasis,
    };
  }

  function drawStickman(pose, basis, w, h, alpha) {
    const sk = buildSkeleton(pose);
    ctx.save();
    ctx.globalAlpha = alpha;
    ctx.lineCap = "round";

    const seg = (a, b, color, width) => {
      const pa = project(a, basis, w, h);
      const pb = project(b, basis, w, h);
      if (!pa || !pb) return;
      ctx.strokeStyle = color;
      ctx.lineWidth = Math.max(2, width * ((pa.scale + pb.scale) * 0.5) * 0.012);
      ctx.beginPath();
      ctx.moveTo(pa.x, pa.y);
      ctx.lineTo(pb.x, pb.y);
      ctx.stroke();
    };

    const poly = (pts, fill, stroke) => {
      const projected = pts.map((p) => project(p, basis, w, h));
      if (projected.some((p) => !p)) return;
      ctx.beginPath();
      ctx.moveTo(projected[0].x, projected[0].y);
      for (let i = 1; i < projected.length; i++) ctx.lineTo(projected[i].x, projected[i].y);
      ctx.closePath();
      ctx.fillStyle = fill;
      ctx.fill();
      if (stroke) {
        ctx.strokeStyle = stroke;
        ctx.lineWidth = 1.5;
        ctx.stroke();
      }
    };

    if (alpha > 0.7) {
      const sp = project([pose.pelvis[0], pose.pelvis[1], 0.005], basis, w, h);
      if (sp) {
        const rad = Math.max(8, sp.scale * 0.28);
        ctx.fillStyle = "rgba(0,0,0,0.42)";
        ctx.beginPath();
        ctx.ellipse(sp.x, sp.y, rad, rad * 0.45, 0, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    // Spine, hips, shoulders
    seg(pose.pelvis, pose.chest, "#d8e6ff", 7);
    seg(sk.hipL, sk.hipR, "#9eb5d9", 5);
    seg(sk.shL, sk.shR, "#9eb5d9", 6);
    // Left side (cool blue)
    seg(sk.hipL, sk.kneeL, "#4dabf7", 6);
    seg(sk.kneeL, sk.ankleL, "#74c0fc", 5);
    seg(sk.shL, sk.elbowL, "#3bc9db", 5);
    seg(sk.elbowL, sk.wristL, "#66d9e8", 4.5);
    // Right side (warm orange/red)
    seg(sk.hipR, sk.kneeR, "#ff6b6b", 6);
    seg(sk.kneeR, sk.ankleR, "#ff8787", 5);
    seg(sk.shR, sk.elbowR, "#ff9f43", 5);
    seg(sk.elbowR, sk.wristR, "#ffc078", 4.5);

    // Head + gaze arrow
    const ph = project(sk.head, basis, w, h);
    if (ph) {
      ctx.fillStyle = "#c8dcff";
      ctx.beginPath();
      ctx.arc(ph.x, ph.y, Math.max(5, ph.scale * 0.14), 0, Math.PI * 2);
      ctx.fill();
    }
    seg(sk.head, sk.headLook, "#51cf66", 2.6);

    // 3D flat weapon with bright sharp edge showing roll orientation
    const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
    if (doc.weapon === "nunchaku") {
      const {butt,pin,chainNodes,hinge,end,gripEnd} = alpha===1 && (playing || findKeyframeIndexAt(currentTime)<0)
        ? displayedChain(pose,currentTime,true) : chainPose(pose);
      const baton = (a,b,isA) => {

        const part = (lo,hi,col,size) => seg(vlerp(a,b,lo), vlerp(a,b,hi),col,size);
        part(0,1,"#2a191b",8);
        part(.03,.97,"#754935",6);
        part(.31,.69,isA?"#e44138":"#ffc451",7);
        for (const t of [.14,.86]) part(t-.02,t+.02,"#ffc451",7);
        for (const t of [.03,.97]) part(t-.02,t+.02,"#bed3e2",7);
      };
      baton(butt,pin,gripEnd==="A");
      for (let i=1;i<chainNodes.length;i++)
        seg(chainNodes[i-1],chainNodes[i],i%2?"#edb758":"#e7effa",i%2?3:4.5);
      baton(hinge,end,gripEnd==="B");

      seg(end,end,"#53ffe2",6);
      if (!playing && alpha > .7) {
        seg(pin,pose.swordTip,"rgba(255,216,100,.42)",1);
        if ($("chkExtraHandles").checked) seg(vlerp(anchor(pose),pose.swordTip,.55),sk.bladeEdge,"#b8a878",1);
      }
    } else if (wlen > 0 && sk.weaponBasis) {
      const {style,backLen=.16,dual}=weapon();
      function drawTool(hand,tip,roll,left=false) {
        const {dir,edgeDir}=getWeaponBasis(hand,tip,roll);
        const pt=(along,across=0)=>vadd(vadd(hand,vmul(dir,along)),vmul(edgeDir,across));
        const light=left?"#c8f7ff":"#fff3bf";
        const metal="#bdcee6", gold="#f6b647";
        if (left || $("chkExtraHandles").checked)
          seg(pt(wlen*.55),pt(wlen*.55,.38),left?"#83bdcf":"#b8a878",1);
        if (["staff","spear","scythe","axe"].includes(style)) {
          seg(pt(-backLen),tip,"#372930",7);
          seg(pt(-backLen),tip,"#96613e",4.5);
          seg(pt(-backLen),pt(-backLen+.1),metal,7);
          seg(pt(-.23),pt(.22),"#303948",6);
          for(let i=-4;i<=4;i++) seg(pt(i*.05),pt(i*.05+.012),gold,6);
          if(style==="staff") {
            for(const x of [-1,1]) {
              seg(pt(x*1.69),pt(x*1.9),metal,7);
              seg(pt(x*1.62),pt(x*1.65),gold,7);
            }
          } else if(style==="spear") {
            poly([pt(1.6),pt(1.71,.085),tip,pt(1.71,-.085)],metal,"#8295ae");
            seg(pt(1.71,.085),tip,light,2);
          } else {
            const crescent=style==="scythe";
            const spine=[],cut=[];
            for(let i=0;i<=20;i++) {
              const u=i/20;
              if(crescent) {
                const x=wlen-.54*u*u;
                spine.push(pt(x,.98*u));
                cut.push(pt(x-.19*(1-u),.98*u));
              } else {
                spine.push(pt(wlen-.27*u,.045+.11*u));
                cut.push(pt(wlen+.06-.45*u,.32+.08*Math.sin(Math.PI*u)));
              }
            }
            poly([...spine,...cut.slice().reverse()],metal,"#8196ac");
            ctx.save();
            ctx.shadowColor="#74eaff"; ctx.shadowBlur=8;
            for(let i=1;i<cut.length;i++) seg(cut[i-1],cut[i],"#c8f7ff",2.5);
            ctx.restore();
          }
          return;
        }
        const bw={greatsword:.12,dagger:.038,tachi:.042,sword:.055}[style];
        const guard=style==="dagger" ? .065 : .12;
        const gw=bw*1.9;
        seg(pt(-Math.min(.27,wlen*.22)),pt(guard),gold,4);
        seg(pt(guard,-gw),pt(guard,gw),gold,5);
        const sharp=pt(guard,bw), bevel=pt(wlen*.86,bw*.8);
        poly([pt(guard,-bw*.65),sharp,bevel,tip,pt(wlen*.86,-bw*.48)],metal,"#7b93b5");
        seg(sharp,bevel,light,2.6);
        seg(bevel,tip,light,2.5);
      }
      drawTool(pose.handR,pose.swordTip,pose.weaponRollDeg);
      if(dual) drawTool(pose.handL,pose.offhandTip,pose.offhandRollDeg,true);

    }

    ctx.restore();
  }

  function drawGrid(basis, w, h) {
    const cx = Math.round(cam.target[0]);
    const cy = Math.round(cam.target[1]);
    ctx.lineWidth = 1;
    for (let i = -6; i <= 6; i++) {
      const a1 = project([cx + i, cy - 6, 0], basis, w, h);
      const b1 = project([cx + i, cy + 6, 0], basis, w, h);
      if (a1 && b1) {
        ctx.strokeStyle = cx + i === 0 ? "rgba(74,163,255,0.45)" : "rgba(120,145,180,0.16)";
        ctx.beginPath(); ctx.moveTo(a1.x, a1.y); ctx.lineTo(b1.x, b1.y); ctx.stroke();
      }
      const a2 = project([cx - 6, cy + i, 0], basis, w, h);
      const b2 = project([cx + 6, cy + i, 0], basis, w, h);
      if (a2 && b2) {
        ctx.strokeStyle = cy + i === 0 ? "rgba(255,107,107,0.45)" : "rgba(120,145,180,0.16)";
        ctx.beginPath(); ctx.moveTo(a2.x, a2.y); ctx.lineTo(b2.x, b2.y); ctx.stroke();
      }
    }
    const o = project([0, 0, 0.02], basis, w, h);
    const f = project([0, 1.2, 0.02], basis, w, h);
    if (o && f) {
      ctx.strokeStyle = "#3ad29f";
      ctx.lineWidth = 2;
      ctx.beginPath(); ctx.moveTo(o.x, o.y); ctx.lineTo(f.x, f.y); ctx.stroke();
    }
  }

  function drawSwordTrail(basis, w, h) {
    if (!$("chkTrail").checked || (WEAPON_LEN[doc.weapon] ?? 0) <= 0) return;
    const dur = duration();
    const steps = 64;
    let prev = null;
    let leftPrev=null;
    for (let i = 0; i <= steps; i++) {
      const t = (dur * i) / steps;
      const p = samplePose(t);
      if (weapon().dual) {
        const next=project(p.offhandTip,basis,w,h);
        if(leftPrev && next) {
          ctx.strokeStyle=p.trail?"#48dbfb":"#48dbfb55";
          ctx.lineWidth=p.trail?3:1.5;
          ctx.beginPath(); ctx.moveTo(leftPrev.x,leftPrev.y); ctx.lineTo(next.x,next.y); ctx.stroke();
        }
        leftPrev=next;
      }
      const pr = project(doc.weapon==="nunchaku"?displayedChain(p,t).end:p.swordTip,basis,w,h);
      if (prev && pr) {
        ctx.strokeStyle = p.trail ? "rgba(255, 211, 42, 0.85)" : "rgba(130, 180, 255, 0.25)";
        ctx.lineWidth = p.trail ? 3.2 : 1.5;
        ctx.beginPath();
        ctx.moveTo(prev.x, prev.y);
        ctx.lineTo(pr.x, pr.y);
        ctx.stroke();
      }
      prev = pr;
    }
  }

  function drawRefVideo(w, h) {
    if (!refVideo.src || refVideo.readyState < 2) return;
    const alpha = parseFloat($("rngVidAlpha").value);
    if (alpha <= 0.01) return;
    const sc = parseFloat($("rngVidScale").value);
    const vw = refVideo.videoWidth || 16;
    const vh = refVideo.videoHeight || 9;
    const fit = Math.min(w / vw, h / vh) * sc;
    const dw = vw * fit, dh = vh * fit;
    ctx.save();
    ctx.globalAlpha = alpha;
    ctx.drawImage(refVideo, (w - dw) * 0.5, (h - dh) * 0.5, dw, dh);
    ctx.restore();
  }

  // ---------------- Render Loop ----------------
  function resizeCanvas() {
    const rect = canvas.parentElement.getBoundingClientRect();
    const dpr = window.devicePixelRatio || 1;
    canvas.width = Math.max(1, Math.floor(rect.width * dpr));
    canvas.height = Math.max(1, Math.floor(rect.height * dpr));
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  function syncVideoTime() {
    if (!refVideo.src || refVideo.readyState < 1) return;
    const offset = parseFloat($("inpVidOffset").value) || 0;
    const target = Math.max(0, offset + currentTime);
    if (Math.abs(refVideo.currentTime - target) > 0.04) {
      try { refVideo.currentTime = target; } catch (_) {}
    }
  }

  function getHandleWorldPos(pose, sk, key) {
    // Keep the axis control separate from the free tip at full extension.
    if (key==="swordTip" && doc.weapon==="nunchaku") return vlerp(anchor(pose),pose.swordTip,.74);
    if (key==="nunchakuFreeEnd") return chainPose(pose).end;
    if (key==="offhandBladeEdge") {
      const b=getWeaponBasis(pose.handL,pose.offhandTip,pose.offhandRollDeg);
      return vadd(vlerp(pose.handL,pose.offhandTip,.55),vmul(b.edgeDir,.38));
    }
    if (key === "headLook") return sk.headLook;
    if (key === "bladeEdge") return sk.bladeEdge;
    if (key === "kneeL") return sk.kneeL;
    if (key === "kneeR") return sk.kneeR;
    if (key === "elbowL") return sk.elbowL;
    if (key === "elbowR") return sk.elbowR;
    return pose[key];
  }

  function render(ts) {
    requestAnimationFrame(render);
    if (playing) {
      const dt = lastTs ? Math.min(0.1, (ts - lastTs) / 1000) : 0;
      const speed = parseFloat($("selSpeed").value) || 1;
      currentTime += dt * speed;
      const dur = duration();
      if (currentTime > dur) {
        if ($("chkLoop").checked) currentTime = 0;
        else { currentTime = dur; playing = false; updatePlayButton(); }
      }
      syncVideoTime();
    }
    lastTs = ts;

    const w = canvas.clientWidth, h = canvas.clientHeight;
    ctx.clearRect(0, 0, w, h);

    // Always render the true interpolated pose at currentTime so pausing or scrubbing
    // anywhere on the timeline accurately shows the in-between motion!
    const activeKfIdx = playing ? -1 : findKeyframeIndexAt(currentTime);
    const onKeyframe = activeKfIdx >= 0;
    if (onKeyframe && activeKfIdx !== selectedIdx) {
      selectedIdx = activeKfIdx;
      refreshTimeline();
      refreshSidebar();
    }
    const pose = onKeyframe ? doc.keyframes[activeKfIdx] : samplePose(currentTime);
    if (!pose) return;

    if ($("chkFollow").checked) {
      cam.target[0] += (pose.pelvis[0] - cam.target[0]) * 0.18;
      cam.target[1] += (pose.pelvis[1] - cam.target[1]) * 0.18;
    }

    drawRefVideo(w, h);
    const basis = getCamBasis();
    drawGrid(basis, w, h);
    track=validBake()?doc.bakedChain.frames:null;
    if (doc.weapon!=="nunchaku" || !playing || track || !doc.liveChain) live=null;
    if (doc.weapon==="nunchaku") {
      const status=track?"已烘焙 (60fps)":doc.bakedChain?"源帧已改·需重烘焙":doc.liveChain?"实时物理":"关键帧控制";
      if ($("chainStatus").textContent!==status) $("chainStatus").textContent=status;
    }
    drawSwordTrail(basis, w, h);

    if (!playing && $("chkOnion").checked && onKeyframe && activeKfIdx > 0) {
      drawStickman(doc.keyframes[activeKfIdx - 1], basis, w, h, 0.25);
    }
    drawStickman(pose, basis, w, h, 1.0);

    screenHandles = [];
    if (!playing && onKeyframe) {
      const sk = buildSkeleton(pose);
      const showExtra = $("chkExtraHandles").checked;
      const hasWeapon = (WEAPON_LEN[doc.weapon] ?? 0) > 0;
      const twoHand = $("chkTwoHand").checked && hasWeapon;

      for (const hd of HANDLES) {
        if (hd.key.startsWith("offhand") && !weapon().dual) continue;
        if (hd.key==="nunchakuFreeEnd" && doc.weapon!=="nunchaku") continue;
        if (hd.extra && !showExtra) continue;
        if ((hd.key === "swordTip" || hd.key === "bladeEdge") && !hasWeapon) continue;
        if (hd.key === "handL" && twoHand) continue;
        if(doc.weapon==="nunchaku" && pose.handMode?.length===2 && hd.key.startsWith("hand") && hd.key!==gripKey(pose)) continue;
        const wp = getHandleWorldPos(pose, sk, hd.key);
        if (!wp) continue;
        const pr = project(wp, basis, w, h);
        if (!pr) continue;
        screenHandles.push({ ...hd, x: pr.x, y: pr.y, depth: pr.depth });
      }
      screenHandles.sort((a, b) => b.depth - a.depth);
      for (const sh of screenHandles) {
        const active = dragHandleKey === sh.key || hoverHandleKey === sh.key;
        ctx.fillStyle = sh.color;
        ctx.strokeStyle = active ? "#ffffff" : "#11161f";
        ctx.lineWidth = active ? 3 : 2;
        ctx.beginPath();
        ctx.arc(sh.x, sh.y, active ? sh.r + 1.5 : sh.r, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        if (active) {
          ctx.font = "12px 'Microsoft YaHei', sans-serif";
          const tw = ctx.measureText(sh.label).width;
          ctx.fillStyle = "rgba(17,22,31,0.86)";
          ctx.fillRect(sh.x + 10, sh.y - 11, tw + 10, 20);
          ctx.fillStyle = "#ffffff";
          ctx.fillText(sh.label, sh.x + 15, sh.y + 3);
        }
      }
    }

    const dur = duration();
    playhead.style.left = `${Math.min(100, Math.max(0, (currentTime / dur) * 100))}%`;
    const modeTag = playing ? "播放中" : (onKeyframe ? `关键帧 ${doc.keyframes[activeKfIdx].label || activeKfIdx}` : "中间过渡帧(点「此处插帧」可编辑)");
    hud.textContent =
      `[${modeTag}] 时间: ${currentTime.toFixed(3)}s / ${dur.toFixed(2)}s | 全身: ${Math.round(pose.bodyYawDeg || 0)}° | 前冲 Y: ${pose.pelvis[1].toFixed(2)} | 骨盆 Z: ${pose.pelvis[2].toFixed(2)} | 末端 Z: ${(doc.weapon === "nunchaku" ? (onKeyframe ? chainPose(pose) : displayedChain(pose,currentTime,true)).end : pose.swordTip)[2].toFixed(2)} | 武器自转: ${Math.round(pose.weaponRollDeg || 0)}°`;
  }

  // ---------------- Timeline & Sidebar Sync ----------------
  function refreshTimeline() {
    timeline.querySelectorAll(".kf-dot").forEach((n) => n.remove());
    const dur = duration();
    doc.keyframes.forEach((kf, idx) => {
      const el = document.createElement("div");
      el.className = "kf-dot" + (idx === selectedIdx ? " active" : "") + (kf.fracture ? " fracture" : "");
      el.style.left = `${Math.min(98, Math.max(2, (kf.time / dur) * 100))}%`;
      el.textContent = `${kf.label || "KF" + idx} (${kf.time.toFixed(2)}s)`;
      if (doc.weapon === "nunchaku") {
        el.title = el.textContent;
        el.textContent = kf.label || String(idx+1);
        el.style.top = idx%2 ? "72%" : "28%";
      }
      el.addEventListener("click", (e) => {
        e.stopPropagation();
        selectKeyframe(idx);
      });
      timeline.appendChild(el);
    });
    lblStats.textContent = `共 ${doc.keyframes.length} 帧 · 总长 ${dur.toFixed(2)}s`;
  }

  function refreshSidebar() {
    const kf = doc.keyframes[selectedIdx];
    $("inpAnimName").value = doc.name;
    $("selWeapon").value = doc.weapon;
    const chain = doc.weapon === "nunchaku";
    const grip = $("chkTwoHand");
    grip.disabled=chain || weapon().dual || !weapon().length;
    grip.checked=!grip.disabled && (doc.twoHand ?? weapon().twoHandDefault);
    $("offhandPanel").style.display=weapon().dual?"flex":"none";
    $("rngOffhandRoll").value=kf?.offhandRollDeg??0;
    $("liveChain").checked=!!doc.liveChain;
    $("gravityScale").value=doc.gravityScale??1;
    $("damping").value=doc.damping??.018;
    $("handMode").value=kf?.handMode||"R";
    $("hipYaw").value=kf?.hipYawDeg??kf?.chestYawDeg??0;
    $("gripLabel").textContent="握持 "+(kf?.gripEnd||"A");

    $("chainPanel").style.display = chain ? "block" : "none";
    $("rollTitle").textContent = chain ? "链面旋转 (°)" : "武器自转 (°)";
    $("bend").value = kf?.chainBendDeg ?? 0;
    $("bendValue").textContent = $("bend").value + "°";
    if (!kf) return;
    $("inpTime").value = kf.time;
    $("inpLabel").value = kf.label;
    $("selEasing").value = kf.easing;
    $("inpBodyYaw").value = Math.round(kf.bodyYawDeg || 0);
    $("inpYaw").value = Math.round(kf.chestYawDeg || 0);
    $("rngHeadYaw").value = Math.round(kf.headYawDeg || 0);
    $("rngHeadPitch").value = Math.round(kf.headPitchDeg || 0);
    $("rngWeaponRoll").value = Math.round(kf.weaponRollDeg || 0);
    $("chkKfTrail").checked = !!kf.trail;
    $("chkKfFracture").checked = !!kf.fracture;
  }

  function selectKeyframe(idx) {
    selectedIdx = clamp(idx, 0, doc.keyframes.length - 1);
    playing = false;
    updatePlayButton();
    currentTime = doc.keyframes[selectedIdx].time;
    syncVideoTime();
    refreshTimeline();
    refreshSidebar();
  }

  function updatePlayButton() {
    $("btnPlay").textContent = playing ? "⏸ 暂停 (Space)" : "▶ 继续播放 (Space)";
  }

  // Block accidental mouse side-button back/forward navigation & warn before closing
  window.addEventListener("mousedown", (e) => {
    if (e.button === 3 || e.button === 4) {
      e.preventDefault();
      e.stopPropagation();
      showToast("已拦截鼠标侧键，防止误退丢失进度");
    }
  }, true);
  window.addEventListener("mouseup", (e) => {
    if (e.button === 3 || e.button === 4) {
      e.preventDefault();
      e.stopPropagation();
    }
  }, true);
  try {
    history.pushState({ stickmanGuard: true }, "", location.href);
    window.addEventListener("popstate", () => {
      history.pushState({ stickmanGuard: true }, "", location.href);
      showToast("已阻止页面后退，你的动作草稿已自动保存");
    });
  } catch (_) {}
  window.addEventListener("beforeunload", (e) => {
    if (hasUnsavedChanges) {
      saveDraft(true);
      e.preventDefault();
      e.returnValue = "";
    }
  });

  // ---------------- Mouse & Keyboard Interaction ----------------
  canvas.addEventListener("contextmenu", (e) => e.preventDefault());

  function pickHandle(mx, my) {
    for (let i = screenHandles.length - 1; i >= 0; i--) {
      const sh = screenHandles[i];
      if (Math.hypot(mx - sh.x, my - sh.y) <= sh.r + 5) return sh.key;
    }
    return null;
  }

  canvas.addEventListener("mousedown", (e) => {
    const rect = canvas.getBoundingClientRect();
    const mx = e.clientX - rect.left, my = e.clientY - rect.top;
    lastMouse = [mx, my];

    if (e.button === 2) {
      dragMode = "pan";
      canvas.classList.add("dragging");
      return;
    }
    if (e.button === 0 && !playing) {
      const hit = pickHandle(mx, my);
      if (hit) {
        pushUndo();
        dragMode = "handle";
        dragHandleKey = hit;
        canvas.classList.add("dragging");
        return;
      }
    }
    if (e.button === 0) {
      dragMode = "orbit";
      canvas.classList.add("dragging");
    }
  });

  window.addEventListener("mousemove", (e) => {
    const rect = canvas.getBoundingClientRect();
    const mx = e.clientX - rect.left, my = e.clientY - rect.top;
    if (!dragMode) {
      hoverHandleKey = playing ? null : pickHandle(mx, my);
      canvas.style.cursor = hoverHandleKey ? "pointer" : "grab";
      return;
    }
    const dx = mx - lastMouse[0], dy = my - lastMouse[1];
    lastMouse = [mx, my];

    if (dragMode === "orbit") {
      cam.yaw -= dx * 0.008;
      cam.pitch = clamp(cam.pitch + dy * 0.008, -0.45, 1.35);
    } else if (dragMode === "pan") {
      const basis = getCamBasis();
      const s = cam.dist * 0.002;
      cam.target = vadd(cam.target, vadd(vmul(basis.right, -dx * s), vmul(basis.up, dy * s)));
    } else if (dragMode === "handle" && dragHandleKey) {
      const kf = doc.keyframes[selectedIdx];
      if (!kf) return;
      const sk = buildSkeleton(kf);
      const basis = getCamBasis();
      const w = canvas.clientWidth, h = canvas.clientHeight;
      const curWp = getHandleWorldPos(kf, sk, dragHandleKey);
      const pr = project(curWp, basis, w, h);
      const scale = pr ? 1 / pr.scale : cam.dist * 0.002;
      const delta = e.shiftKey
        ? [0, 0, -dy * scale]
        : vadd(vmul(basis.right, dx * scale), vmul(basis.up, -dy * scale));

      if (dragHandleKey === "headLook") {
        const nextLook = vadd(sk.headLook, delta);
        const dir = vnorm(vsub(nextLook, sk.head));
        const totalYaw = (Math.atan2(dir[0], dir[1]) * 180) / Math.PI;
        const pitch = (Math.asin(clamp(dir[2], -0.95, 0.95)) * 180) / Math.PI;
        const relYaw = ((totalYaw - ((kf.bodyYawDeg || 0) + (kf.chestYawDeg || 0)) + 180) % 360 + 360) % 360 - 180;
        kf.headYawDeg = clamp(relYaw, -85, 85);
        kf.headPitchDeg = clamp(pitch, -60, 60);
        refreshSidebar();
      } else if (dragHandleKey==="nunchakuFreeEnd") {
        physics.solveFromFreeEndDrag(kf,vadd(curWp,delta),getWeaponBasis);
        refreshSidebar();
      } else if (dragHandleKey==="offhandBladeEdge") {
        const b=getWeaponBasis(kf.handL,kf.offhandTip,0);
        const v=vsub(vadd(curWp,delta),vlerp(kf.handL,kf.offhandTip,.55));
        kf.offhandRollDeg=Math.atan2(vdot(v,b.side0),vdot(v,b.up0))*180/Math.PI;
        refreshSidebar();
      } else if (dragHandleKey === "bladeEdge" && sk.weaponBasis) {
        const nextPt = vadd(sk.bladeEdge, delta);
        const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
        const bladeMid = vadd(anchor(kf), vmul(sk.weaponBasis.dir, wlen * 0.55));
        let v = vsub(nextPt, bladeMid);
        v = vsub(v, vmul(sk.weaponBasis.dir, vdot(v, sk.weaponBasis.dir)));
        if (vlen(v) > 1e-4) {
          v = vnorm(v);
          const angle = Math.atan2(vdot(v, sk.weaponBasis.side0), vdot(v, sk.weaponBasis.up0));
          kf.weaponRollDeg = Math.round((angle * 180) / Math.PI);
          refreshSidebar();
        }
      } else if (dragHandleKey === "pelvis" && $("chkMoveWhole").checked) {
        for (const k of CORE_POINT_KEYS) {
          if (kf[k]) kf[k] = vadd(kf[k], delta);
        }
      } else if (kf[dragHandleKey]) {
        if (weapon().dual && dragHandleKey==="handL") kf.offhandTip=vadd(kf.offhandTip,delta);
        if (doc.weapon === "nunchaku" && dragHandleKey === gripKey(kf)) kf.swordTip = vadd(kf.swordTip, delta);
        kf[dragHandleKey] = vadd(kf[dragHandleKey], delta);
      }
      enforceWeaponConstraints(kf);
    }
  });

  window.addEventListener("mouseup", () => {
    if (dragMode === "handle") saveDraft(true);
    dragMode = null;
    dragHandleKey = null;
    scrubbing = false;
    canvas.classList.remove("dragging");
  });

  canvas.addEventListener("wheel", (e) => {
    e.preventDefault();
    cam.dist = clamp(cam.dist * (e.deltaY > 0 ? 1.09 : 0.92), 1.8, 16);
  }, { passive: false });

  function scrubTimelineFromEvent(e) {
    const rect = timeline.getBoundingClientRect();
    const ratio = clamp((e.clientX - rect.left) / rect.width, 0, 1);
    playing = false;
    updatePlayButton();
    currentTime = Math.round(ratio * duration() * 1000) / 1000;
    syncVideoTime();
  }

  timeline.addEventListener("mousedown", (e) => {
    if (e.target.classList.contains("kf-dot")) return;
    scrubbing = true;
    scrubTimelineFromEvent(e);
  });
  window.addEventListener("mousemove", (e) => {
    if (scrubbing) scrubTimelineFromEvent(e);
  });

  window.addEventListener("keydown", (e) => {
    if ($("newActionModal").open) return;
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
      e.preventDefault();
      saveDraft(false);
      return;
    }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "z") {
      e.preventDefault();
      undoLast();
      return;
    }
    if (e.target.tagName === "INPUT" || e.target.tagName === "SELECT") return;
    if (e.code === "Space") {
      e.preventDefault();
      playing = !playing;
      if (playing && currentTime >= duration() - 0.005) currentTime = 0;
      lastTs = 0;
      updatePlayButton();
    } else if (e.key === "ArrowLeft") {
      e.preventDefault();
      playing = false;
      updatePlayButton();
      currentTime = Math.max(0, Math.round((currentTime - 1 / 60) * 1000) / 1000);
      syncVideoTime();
    } else if (e.key === "ArrowRight") {
      e.preventDefault();
      playing = false;
      updatePlayButton();
      currentTime = Math.min(duration(), Math.round((currentTime + 1 / 60) * 1000) / 1000);
      syncVideoTime();
    } else if (e.key === "1") setPresetView("back");
    else if (e.key === "2") setPresetView("side");
    else if (e.key === "3") setPresetView("threeq");
    else if (e.key === "4") setPresetView("front");
  });

  function undoLast() {
    if (!undoStack.length) return showToast("没有可撤销的步骤");
    try {
      const prev = JSON.parse(undoStack.pop());
      prev.keyframes.forEach(ensureExtraJoints);
      doc = prev;
      selectKeyframe(Math.min(selectedIdx, doc.keyframes.length - 1));
      saveDraft(true);
      showToast("已撤销上一步");
    } catch (_) {}
  }
  for (const [id,w] of Object.entries(WEAPONS)) {
    for (const select of ["selWeapon","newWeapon"]) $(select).add(new Option(w.label,id));
  }
  $("btnNewAction").onclick=()=>{
    $("newWeapon").value=doc.weapon;
    $("newActionModal").showModal();
    $("newName").select();
  };
  $("cancelNew").onclick=()=>$("newActionModal").close();
  $("newActionForm").onsubmit=e=>{
    e.preventDefault();
    pushUndo();
    const previous=doc;
    doc=createStarterDoc($("newName").value.trim()||"custom_anim",$("newWeapon").value,$("newTemplate").value);
    doc.keyframes.forEach(ensureExtraJoints);
    if($("newTemplate").value==="inherit") {
      const k=cloneKf(previous.keyframes.at(-1));
      Object.assign(k,{time:0,label:"承接",trail:false,fracture:false});
      if(previous.weapon!==doc.weapon) {
        k.handMode="R"; k.chainBendDeg=0;
        k.swordTip=vadd(k.handR,vsub(doc.keyframes[0].swordTip,doc.keyframes[0].handR));
        if(weapon().dual) k.offhandTip=vadd(k.handL,[-.2,.7,.2]);
      }
      doc.keyframes=[k];
      selectedIdx=0; refreshSidebar(); enforceWeaponConstraints(k);
    }
    $("newActionModal").close();
    selectKeyframe(0);
    setPresetView("threeq");
    saveDraft();
  };
  $("chkTwoHand").onchange=e=>{
    pushUndo();
    doc.twoHand=e.target.checked;
    if(doc.twoHand) doc.keyframes.forEach(enforceWeaponConstraints);
    saveDraft();
  };
  $("rngOffhandRoll").onpointerdown=pushUndo;
  $("rngOffhandRoll").oninput=e=>{
    doc.keyframes[selectedIdx].offhandRollDeg=Number(e.target.value);
    saveDraft();
  };
  $("hipYaw").onchange=e=>{
    pushUndo(); doc.keyframes[selectedIdx].hipYawDeg=Number(e.target.value); saveDraft();
  };
  $("handMode").onchange=e=>{
    pushUndo();
    const k=doc.keyframes[selectedIdx], old=chainPose(k), oldKey=gripKey(k);
    k.handMode=e.target.value;
    if(oldKey!==gripKey(k)) {
      k.swordTip=vadd(anchor(k),vnorm(vsub(old.hinge,old.end)));
      k.gripEnd=k.gripEnd==="B"?"A":"B";
      k.chainBendDeg=0;
      physics.solveFromFreeEndDrag(k,old.butt,getWeaponBasis);
    }
    lockCatch(k); refreshSidebar(); saveDraft();
  };
  $("swapGrip").onclick=()=>{
    pushUndo();
    const k=doc.keyframes[selectedIdx];
    k.gripEnd=k.gripEnd==="B"?"A":"B";
    refreshSidebar();
    saveDraft();
  };
  for(const key of ["liveChain","gravityScale","damping"]) {
    $(key).oninput=e=>{
      doc[key]=key==="liveChain"?e.target.checked:Number(e.target.value);
      live=null;
      saveDraft();
    };
  }
  $("bakeChain").onclick=()=>{
    pushUndo();
    doc.bakedChain=new physics.ChainSimulator().bakeTrajectory(doc,samplePose,getWeaponBasis);
    saveDraft();
  };
  $("clearChain").onclick=()=>{
    pushUndo();
    delete doc.bakedChain;
    saveDraft();
  };

  // ---------------- UI Bindings ----------------
  document.querySelectorAll("button[data-view]").forEach((btn) => {
    btn.addEventListener("click", () => setPresetView(btn.dataset.view));
  });

  $("btnPlay").addEventListener("click", () => {
    playing = !playing;
    if (playing && currentTime >= duration() - 0.005) currentTime = 0;
    lastTs = 0;
    updatePlayButton();
  });

  $("btnReplay").addEventListener("click", () => {
    currentTime = 0;
    playing = true;
    lastTs = 0;
    syncVideoTime();
    updatePlayButton();
  });

  $("btnSaveDraft").addEventListener("click", () => saveDraft(false));
  $("btnUndo").addEventListener("click", undoLast);

  $("btnLoadPreset").addEventListener("click", () => {
    pushUndo();
    doc = makePreset($("selPreset").value);
    selectKeyframe(0);
    setPresetView(doc.weapon === "nunchaku" ? "threeq" : "back");
    saveDraft(true);
    showToast("已载入预设：" + doc.name);
  });

  $("btnInsertHere").addEventListener("click", () => {
    const existing = findKeyframeIndexAt(currentTime);
    if (existing >= 0) {
      selectKeyframe(existing);
      return showToast("当前时间已有关键帧");
    }
    pushUndo();
    const pose = samplePose(currentTime);
    if (!pose) return;
    const kf = cloneKf(pose);
    kf.time = Math.round(currentTime * 1000) / 1000;
    kf.label = "MID_" + doc.keyframes.length;
    doc.keyframes.push(kf);
    doc.keyframes.sort((a, b) => a.time - b.time);
    selectKeyframe(doc.keyframes.indexOf(kf));
    saveDraft(true);
    showToast(`已在 ${kf.time.toFixed(2)}s 插入新关键帧`);
  });

  $("btnAddKf").addEventListener("click", () => {
    pushUndo();
    const base = samplePose(currentTime) || doc.keyframes[selectedIdx];
    const next = cloneKf(base);
    next.time = Math.round((doc.keyframes[doc.keyframes.length - 1].time + 0.25) * 100) / 100;
    next.label = "KF" + doc.keyframes.length;
    doc.keyframes.push(next);
    selectKeyframe(doc.keyframes.length - 1);
    saveDraft(true);
  });

  $("btnDupKf").addEventListener("click", () => {
    pushUndo();
    const cur = doc.keyframes[selectedIdx];
    const copy = cloneKf(cur);
    copy.time = Math.round((cur.time + 0.15) * 100) / 100;
    copy.label = cur.label + "_2";
    doc.keyframes.splice(selectedIdx + 1, 0, copy);
    selectKeyframe(selectedIdx + 1);
    saveDraft(true);
  });

  $("btnDelKf").addEventListener("click", () => {
    if (doc.keyframes.length <= 1) return showToast("至少保留 1 个关键帧");
    pushUndo();
    doc.keyframes.splice(selectedIdx, 1);
    selectKeyframe(Math.max(0, selectedIdx - 1));
    saveDraft(true);
  });

  $("btnSortKf").addEventListener("click", () => {
    pushUndo();
    const curRef = doc.keyframes[selectedIdx];
    doc.keyframes.sort((a, b) => a.time - b.time);
    selectKeyframe(Math.max(0, doc.keyframes.indexOf(curRef)));
    saveDraft(true);
    showToast("已按时间排序");
  });

  $("inpAnimName").addEventListener("input", (e) => { doc.name = e.target.value.trim() || "custom_anim"; saveDraft(true); });
  $("selWeapon").addEventListener("change", (e) => {
    pushUndo();
    doc.weapon = e.target.value;
    doc.twoHand=weapon().twoHandDefault;
    refreshSidebar();
    doc.keyframes.forEach(enforceWeaponConstraints);
    saveDraft(true);
  });
  $("inpTime").addEventListener("change", (e) => {
    pushUndo();
    const kf = doc.keyframes[selectedIdx];
    kf.time = Math.max(0, parseFloat(e.target.value) || 0);
    currentTime = kf.time;
    refreshTimeline();
    saveDraft(true);
  });
  $("inpLabel").addEventListener("input", (e) => {
    doc.keyframes[selectedIdx].label = e.target.value;
    refreshTimeline();
    saveDraft(true);
  });
  $("selEasing").addEventListener("change", (e) => { doc.keyframes[selectedIdx].easing = e.target.value; saveDraft(true); });
  $("inpBodyYaw").addEventListener("change", (e) => {
    pushUndo();
    const kf = doc.keyframes[selectedIdx];
    setBodyYaw(kf, parseFloat(e.target.value) || 0);
    enforceWeaponConstraints(kf);
    refreshSidebar();
    saveDraft(true);
  });
  document.querySelectorAll("button[data-spin]").forEach((btn) => {
    btn.addEventListener("click", () => {
      pushUndo();
      const kf = doc.keyframes[selectedIdx];
      setBodyYaw(kf, (kf.bodyYawDeg || 0) + Number(btn.dataset.spin));
      enforceWeaponConstraints(kf);
      refreshSidebar();
      saveDraft(true);
    });
  });
  $("inpYaw").addEventListener("input", (e) => { doc.keyframes[selectedIdx].chestYawDeg = parseFloat(e.target.value) || 0; saveDraft(true); });
  $("rngHeadYaw").addEventListener("input", (e) => { doc.keyframes[selectedIdx].headYawDeg = parseFloat(e.target.value) || 0; saveDraft(true); });
  $("rngHeadPitch").addEventListener("input", (e) => { doc.keyframes[selectedIdx].headPitchDeg = parseFloat(e.target.value) || 0; saveDraft(true); });
  $("bend").addEventListener("pointerdown",pushUndo);
  $("bend").addEventListener("input", e => {
    doc.keyframes[selectedIdx].chainBendDeg = Number(e.target.value);
    lockCatch(doc.keyframes[selectedIdx]);
    $("bendValue").textContent = e.target.value + "°";
    saveDraft(true);
  });
  $("rngWeaponRoll").addEventListener("input", (e) => { doc.keyframes[selectedIdx].weaponRollDeg = parseFloat(e.target.value) || 0; lockCatch(doc.keyframes[selectedIdx]); saveDraft(true); });
  $("chkKfTrail").addEventListener("change", (e) => { doc.keyframes[selectedIdx].trail = e.target.checked; saveDraft(true); });
  $("chkKfFracture").addEventListener("change", (e) => {
    doc.keyframes[selectedIdx].fracture = e.target.checked;
    refreshTimeline();
    saveDraft(true);
  });

  $("btnLoadVideo").addEventListener("click", () => $("fileVideo").click());
  $("fileVideo").addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    if (refVideo.src) URL.revokeObjectURL(refVideo.src);
    refVideo.src = URL.createObjectURL(file);
    refVideo.load();
    showToast("已加载参考视频：" + file.name);
  });
  $("btnClearVideo").addEventListener("click", () => {
    if (refVideo.src) URL.revokeObjectURL(refVideo.src);
    refVideo.removeAttribute("src");
    refVideo.load();
    showToast("已清除参考视频");
  });

  $("btnImport").addEventListener("click", () => $("fileImport").click());
  $("fileImport").addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      try {
        const parsed = JSON.parse(reader.result);
        if (!Array.isArray(parsed.keyframes) || !parsed.keyframes.length) throw new Error("missing keyframes");
        doc = parsed;
        doc.weapon = doc.weapon || "greatsword";
        doc.weaponLength = WEAPON_LEN[doc.weapon] ?? 1.62;
        doc.keyframes.forEach(ensureExtraJoints);
        selectKeyframe(0);
        setPresetView(doc.weapon === "nunchaku" ? "threeq" : "back");
        showToast("已导入：" + file.name + "（" + doc.keyframes.length + " 帧）");
      } catch (err) {
        showToast("导入失败：" + err.message);
      }
    };
    reader.readAsText(file, "utf-8");
    e.target.value = "";
  });

  function buildExportObject() {
    const {begin=null,end=null,length,backLen=0,dual,style}=weapon();
    const result = {
      schema: "tachiaddon.stickman.v3",
      weaponMeta:{begin,end,length,backLen,dual,style},
      twoHand:doc.twoHand??weapon().twoHandDefault,
      ...(style==="nunchaku"?{gravityScale:doc.gravityScale??1,damping:doc.damping??.018,liveChain:!!doc.liveChain}:{}),

      name: doc.name,
      fps: doc.fps || 60,
      weapon: doc.weapon,
      weaponLength: WEAPON_LEN[doc.weapon] ?? 1.62,
      keyframes: doc.keyframes.map((k) => {
        const sk = buildSkeleton(k);
        return {
          time: Math.round(k.time * 10000) / 10000,
          label: k.label,
          easing: k.easing,
          pelvis: roundPt(k.pelvis),
          chest: roundPt(k.chest),
          handR: roundPt(k.handR),
          handL: roundPt(k.handL),
          swordTip: roundPt(k.swordTip),
          footL: roundPt(k.footL),
          footR: roundPt(k.footR),
          elbowL: roundPt(sk.elbowL),
          elbowR: roundPt(sk.elbowR),
          kneeL: roundPt(sk.kneeL),
          kneeR: roundPt(sk.kneeR),
          hipYawDeg:k.hipYawDeg??k.chestYawDeg,
          bodyYawDeg: Math.round((k.bodyYawDeg || 0) * 10) / 10,
          chestYawDeg: Math.round((k.chestYawDeg || 0) * 10) / 10,
          headYawDeg: Math.round((k.headYawDeg || 0) * 10) / 10,
          headPitchDeg: Math.round((k.headPitchDeg || 0) * 10) / 10,
          weaponRollDeg: Math.round((k.weaponRollDeg || 0) * 10) / 10,
          ...(dual?{offhandTip:roundPt(k.offhandTip),offhandRollDeg:k.offhandRollDeg??0}:{}),
          ...(doc.weapon === "nunchaku" ? {
            handMode:k.handMode||"R", gripEnd:k.gripEnd||"A",
            chainBendDeg: k.chainBendDeg ?? 0,
            chainPin: roundPt(chainPose(k).pin), freeGrip: roundPt(chainPose(k).hinge),
            freeTip: roundPt(chainPose(k).end),
          } : {}),
          trail: !!k.trail,
          fracture: !!k.fracture,
        };
      }),
    };
    // Export rounds coordinates and resolves IK poles. Hash the serialized source too.
    if(validBake()) result.bakedChain={...doc.bakedChain,sourceHash:physics.computeSourceHash(result)};
    return result;
  }

  $("btnExportBlender").onclick=async()=>{
    try {
      if(location.protocol==="file:") throw new Error("offline");
      const response=await fetch("/api/export-blender",{
        method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({doc:buildExportObject(),openBlender:true})
      });
      if(!response.ok) throw new Error(response.statusText);
      showToast("已提交 Blender (Steve) 导出");
    } catch {
      $("btnExport").click();
      showToast("当前为离线模式：请双击「启动动作工作室.bat」启用一键导入 Blender，已为你改为下载 JSON");
    }
  };

  $("btnExport").addEventListener("click", () => {
    const payload = JSON.stringify(buildExportObject(), null, 2) + "\n";
    const blob = new Blob([payload], { type: "application/json;charset=utf-8" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = `${doc.name || "stickman_motion"}.stickman.json`;
    a.click();
    URL.revokeObjectURL(a.href);
    showToast("已导出 " + a.download);
  });

  $("btnCopyPrompt").addEventListener("click", () => {
    const kfs = doc.keyframes.map((k) => `${k.label}@${k.time.toFixed(2)}s(${k.easing}${k.fracture ? ",砸地开裂" : ""})`).join(" -> ");
    const text = `请把导出的火柴人动作文件 \`${doc.name}.stickman.json\` 交给 GPT-6.3，严格按其中的关键帧坐标（含双肘/双膝极点、头部朝向与武器自转、Tool_R 轴向及双截棍折角与副棍末端）与缓动节奏重定向到 Epic Fight 模板并导出游戏动画。关键帧流程：${kfs}`;
    navigator.clipboard?.writeText(text).then(() => showToast("已复制转换指令到剪贴板")).catch(() => showToast("请先导出 JSON 发给 AGY"));
  });

  // ---------------- Boot ----------------
  window.addEventListener("resize", resizeCanvas);
  resizeCanvas();
  selectKeyframe(selectedIdx);
  $("selPreset").value = dedicated ? "combo" : "diagonal_slash";
  if (dedicated) {
    document.title = "双截棍 · 火柴人动作工作室";
    document.querySelector(".brand").textContent = "双截棍 · 动作工作室";
    $("chkOnion").checked = false;
  }
  setPresetView(doc.weapon === "nunchaku" ? "threeq" : "back");
  if (bootState.restored) {
    showToast("已自动恢复上次未完成的草稿进度");
  }
  requestAnimationFrame(render);
})();
