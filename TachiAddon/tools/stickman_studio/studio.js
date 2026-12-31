(() => {
  "use strict";

  const WEAPON_LEN = { greatsword: 1.62, tachi: 1.25, none: 0.0 };
  const HANDLES = [
    { key: "pelvis", label: "骨盆", color: "#b975ff", r: 9 },
    { key: "chest", label: "胸口", color: "#38d9ff", r: 8 },
    { key: "handR", label: "右手", color: "#ff9f43", r: 8 },
    { key: "handL", label: "左手", color: "#74b9ff", r: 7 },
    { key: "swordTip", label: "剑尖", color: "#ffd32a", r: 9 },
    { key: "footL", label: "左脚", color: "#4dabf7", r: 8 },
    { key: "footR", label: "右脚", color: "#ff6b6b", r: 8 },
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

  // Analytic 2-bone IK solver
  function solveIK(root, target, l1, l2, poleDir) {
    const d = vsub(target, root);
    const maxLen = l1 + l2 - 0.002;
    const minLen = Math.abs(l1 - l2) + 0.002;
    const dist = Math.max(minLen, Math.min(maxLen, vlen(d)));
    const n = vnorm(d);
    let p = vsub(poleDir, vmul(n, vdot(poleDir, n)));
    if (vlen(p) < 1e-4) p = [0, 1, 0];
    p = vnorm(p);
    const along = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist);
    const perp = Math.sqrt(Math.max(0, l1 * l1 - along * along));
    const mid = vadd(vadd(root, vmul(n, along)), vmul(p, perp));
    const end = vadd(root, vmul(n, dist));
    return { mid, end };
  }

  function applyEasing(t, easing) {
    t = Math.max(0, Math.min(1, t));
    switch (easing) {
      case "linear": return t;
      case "easeOut": return 1 - Math.pow(1 - t, 3);
      case "easeIn": return t * t * t;
      case "hold": return t >= 0.999 ? 1 : 0;
      case "smooth":
      default: return t * t * (3 - 2 * t);
    }
  }

  // ---------------- Built-in Presets ----------------
  function makePreset(type) {
    if (type === "charge_pulse") {
      return {
        schema: "tachiaddon.stickman.v1",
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
            chestYawDeg: -28, trail: false, fracture: false,
          },
          {
            time: 0.12, label: "PULSE", easing: "easeOut",
            pelvis: [-0.16, -0.04, 0.48], chest: [-0.20, 0.02, 0.98],
            handR: [-0.42, 0.14, 1.16], handL: [-0.33, 0.19, 1.09],
            swordTip: [-1.62, -0.62, 1.96],
            footL: [-0.26, 0.18, 0.0], footR: [0.26, -0.22, 0.0],
            chestYawDeg: -42, trail: false, fracture: false,
          },
          {
            time: 0.34, label: "HOLD_END", easing: "smooth",
            pelvis: [-0.06, 0.0, 0.62], chest: [-0.08, 0.04, 1.16],
            handR: [-0.34, 0.24, 1.32], handL: [-0.26, 0.28, 1.24],
            swordTip: [-1.42, -0.42, 2.34],
            footL: [-0.24, 0.16, 0.0], footR: [0.24, -0.18, 0.0],
            chestYawDeg: -28, trail: false, fracture: false,
          },
        ],
      };
    }

    // Default: Left-top -> Right-bottom flying diagonal slash matching user's sketch
    return {
      schema: "tachiaddon.stickman.v1",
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
          chestYawDeg: -28, trail: false, fracture: false,
        },
        {
          time: 0.17, label: "LOAD", easing: "easeOut",
          pelvis: [-0.18, 0.0, 0.44], chest: [-0.22, 0.08, 0.94],
          handR: [-0.44, 0.16, 1.14], handL: [-0.36, 0.21, 1.07],
          swordTip: [-1.62, -0.62, 1.98],
          footL: [-0.28, 0.20, 0.0], footR: [0.28, -0.24, 0.0],
          chestYawDeg: -44, trail: false, fracture: false,
        },
        {
          time: 0.36, label: "LEAP", easing: "easeOut",
          pelvis: [-0.34, 2.70, 1.56], chest: [-0.28, 2.80, 2.08],
          handR: [-0.56, 2.88, 2.26], handL: [-0.48, 2.94, 2.18],
          swordTip: [-1.76, 2.22, 3.12],
          footL: [-0.62, 3.04, 1.12], footR: [0.32, 2.10, 0.92],
          chestYawDeg: -42, trail: false, fracture: false,
        },
        {
          time: 0.80, label: "HANG", easing: "easeIn",
          pelvis: [-0.42, 3.78, 1.66], chest: [-0.34, 3.88, 2.18],
          handR: [-0.62, 3.92, 2.34], handL: [-0.54, 3.98, 2.26],
          swordTip: [-1.88, 3.24, 3.14],
          footL: [-0.70, 4.10, 1.24], footR: [0.30, 3.10, 0.98],
          chestYawDeg: -46, trail: true, fracture: false,
        },
        {
          time: 1.00, label: "IMPACT", easing: "easeOut",
          pelvis: [0.06, 4.20, 0.44], chest: [0.14, 4.44, 0.86],
          handR: [0.32, 4.74, 0.62], handL: [0.22, 4.66, 0.68],
          swordTip: [1.18, 5.96, 0.02],
          footL: [-0.30, 4.52, 0.0], footR: [0.36, 3.86, 0.0],
          chestYawDeg: 32, trail: true, fracture: true,
        },
        {
          time: 1.33, label: "SETTLE", easing: "smooth",
          pelvis: [0.06, 4.68, 0.44], chest: [0.14, 4.92, 0.86],
          handR: [0.32, 5.22, 0.62], handL: [0.22, 5.14, 0.68],
          swordTip: [1.18, 6.44, 0.02],
          footL: [-0.30, 5.00, 0.0], footR: [0.36, 4.34, 0.0],
          chestYawDeg: 28, trail: false, fracture: false,
        },
        {
          time: 1.70, label: "RECOVER", easing: "smooth",
          pelvis: [0.0, 4.70, 0.68], chest: [0.0, 4.74, 1.24],
          handR: [0.22, 5.02, 1.18], handL: [0.12, 5.06, 1.12],
          swordTip: [0.58, 6.26, 2.16],
          footL: [-0.22, 4.82, 0.0], footR: [0.22, 4.58, 0.0],
          chestYawDeg: 0, trail: false, fracture: false,
        },
      ],
    };
  }

  // ---------------- App State ----------------
  let doc = makePreset("diagonal_slash");
  let selectedIdx = 3; // Start at HANG so user immediately sees the flying pose
  let currentTime = doc.keyframes[selectedIdx].time;
  let playing = false;
  let lastTs = 0;

  const cam = {
    yaw: Math.PI, // Behind player looking +Y
    pitch: 0.24,
    dist: 5.2,
    target: [0, 3.8, 1.15],
  };

  let dragMode = null; // null | "orbit" | "pan" | "handle"
  let dragHandleKey = null;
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
  const toastEl = $("toast");

  function showToast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(showToast._t);
    showToast._t = setTimeout(() => toastEl.classList.remove("show"), 2200);
  }

  // ---------------- Camera & Projection ----------------
  function getCamBasis() {
    const cy = Math.cos(cam.yaw), sy = Math.sin(cam.yaw);
    const cp = Math.cos(cam.pitch), sp = Math.sin(cam.pitch);
    // Camera offset from target: yaw=PI puts cam at (0, -dist, +z) looking +Y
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
    const sx = w * 0.5 + (vdot(rel, basis.right) / depth) * f;
    const sy = h * 0.5 - (vdot(rel, basis.up) / depth) * f;
    return { x: sx, y: sy, depth, scale: f / depth };
  }

  function setPresetView(viewName) {
    const pose = samplePose(currentTime);
    cam.target = [pose.pelvis[0], pose.pelvis[1], Math.max(0.9, pose.pelvis[2] + 0.35)];
    if (viewName === "back") { cam.yaw = Math.PI; cam.pitch = 0.24; cam.dist = 5.0; }
    else if (viewName === "side") { cam.yaw = Math.PI * 0.5; cam.pitch = 0.14; cam.dist = 5.4; }
    else if (viewName === "threeq") { cam.yaw = Math.PI * 0.25; cam.pitch = 0.28; cam.dist = 5.4; }
    else if (viewName === "front") { cam.yaw = 0.0; cam.pitch = 0.22; cam.dist = 5.0; }
  }

  // ---------------- Pose Sampling & Constraints ----------------
  function enforceWeaponConstraints(kf) {
    const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
    doc.weaponLength = wlen;
    if (wlen > 0) {
      const dir = vnorm(vsub(kf.swordTip, kf.handR));
      kf.swordTip = vadd(kf.handR, vmul(dir, wlen));
      if ($("chkTwoHand").checked) {
        // Place left hand cleanly on the grip just below right hand
        kf.handL = vsub(kf.handR, vmul(dir, 0.18));
      }
    }
  }

  function duration() {
    if (!doc.keyframes.length) return 1.0;
    return Math.max(0.1, doc.keyframes[doc.keyframes.length - 1].time);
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
        const out = {
          time: t,
          label: a.label,
          easing: a.easing,
          pelvis: vlerp(a.pelvis, b.pelvis, u),
          chest: vlerp(a.chest, b.chest, u),
          handR: vlerp(a.handR, b.handR, u),
          handL: vlerp(a.handL, b.handL, u),
          swordTip: vlerp(a.swordTip, b.swordTip, u),
          footL: vlerp(a.footL, b.footL, u),
          footR: vlerp(a.footR, b.footR, u),
          chestYawDeg: a.chestYawDeg + (b.chestYawDeg - a.chestYawDeg) * u,
          trail: a.trail,
          fracture: a.fracture,
        };
        const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
        if (wlen > 0) {
          const dir = vnorm(vsub(out.swordTip, out.handR));
          out.swordTip = vadd(out.handR, vmul(dir, wlen));
        }
        return out;
      }
    }
    return cloneKf(last);
  }

  function cloneKf(k) {
    return {
      time: k.time, label: k.label, easing: k.easing,
      pelvis: clonePt(k.pelvis), chest: clonePt(k.chest),
      handR: clonePt(k.handR), handL: clonePt(k.handL),
      swordTip: clonePt(k.swordTip), footL: clonePt(k.footL), footR: clonePt(k.footR),
      chestYawDeg: k.chestYawDeg, trail: !!k.trail, fracture: !!k.fracture,
    };
  }

  // ---------------- Stickman Drawing ----------------
  function buildSkeleton(pose) {
    const yawRad = (pose.chestYawDeg * Math.PI) / 180;
    // Right axis rotated by yaw (negative yaw = twist left)
    const rightAxis = [Math.cos(yawRad), -Math.sin(yawRad), 0];
    const fwdAxis = [Math.sin(yawRad), Math.cos(yawRad), 0];
    const spineDir = vnorm(vsub(pose.chest, pose.pelvis));

    const head = vadd(pose.chest, vmul(spineDir, 0.34));
    const shL = vsub(pose.chest, vmul(rightAxis, 0.24));
    const shR = vadd(pose.chest, vmul(rightAxis, 0.24));
    const hipL = vsub(pose.pelvis, vmul(rightAxis, 0.14));
    const hipR = vadd(pose.pelvis, vmul(rightAxis, 0.14));

    // Pole vectors: knees bend forward (+fwdAxis), elbows bend backward/outward
    const legL = solveIK(hipL, pose.footL, 0.42, 0.42, vadd(fwdAxis, vmul(rightAxis, -0.25)));
    const legR = solveIK(hipR, pose.footR, 0.42, 0.42, vadd(fwdAxis, vmul(rightAxis, 0.25)));
    const armL = solveIK(shL, pose.handL, 0.34, 0.34, vadd(vmul(fwdAxis, -0.8), vmul(rightAxis, -0.6)));
    const armR = solveIK(shR, pose.handR, 0.34, 0.34, vadd(vmul(fwdAxis, -0.8), vmul(rightAxis, 0.6)));

    return {
      head, shL, shR, hipL, hipR,
      kneeL: legL.mid, ankleL: legL.end,
      kneeR: legR.mid, ankleR: legR.end,
      elbowL: armL.mid, wristL: armL.end,
      elbowR: armR.mid, wristR: armR.end,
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

    // Ground shadow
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

    // Spine & hips & shoulders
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

    // Head
    const ph = project(sk.head, basis, w, h);
    if (ph) {
      ctx.fillStyle = "#c8dcff";
      ctx.beginPath();
      ctx.arc(ph.x, ph.y, Math.max(5, ph.scale * 0.14), 0, Math.PI * 2);
      ctx.fill();
    }

    // Weapon
    const wlen = WEAPON_LEN[doc.weapon] ?? 1.62;
    if (wlen > 0) {
      const dir = vnorm(vsub(pose.swordTip, pose.handR));
      const pommel = vsub(pose.handR, vmul(dir, 0.28));
      const guard = vadd(pose.handR, vmul(dir, 0.12));
      const tip = vadd(pose.handR, vmul(dir, wlen));
      seg(pommel, guard, "#c99738", 4.5);
      // Crossguard
      let side = vcross(dir, [0, 0, 1]);
      if (vlen(side) < 0.1) side = vcross(dir, [1, 0, 0]);
      side = vnorm(side);
      const gw = doc.weapon === "greatsword" ? 0.20 : 0.11;
      seg(vsub(guard, vmul(side, gw)), vadd(guard, vmul(side, gw)), "#f5b841", 5);
      seg(guard, tip, doc.weapon === "greatsword" ? "#e9f0fa" : "#d0e4ff", doc.weapon === "greatsword" ? 9 : 4.5);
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
    // +Y Forward arrow at origin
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
    for (let i = 0; i <= steps; i++) {
      const t = (dur * i) / steps;
      const p = samplePose(t);
      const pr = project(p.swordTip, basis, w, h);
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

    const pose = playing ? samplePose(currentTime) : doc.keyframes[selectedIdx] || samplePose(currentTime);
    if (!pose) return;

    if ($("chkFollow").checked) {
      cam.target[0] += (pose.pelvis[0] - cam.target[0]) * 0.18;
      cam.target[1] += (pose.pelvis[1] - cam.target[1]) * 0.18;
    }

    drawRefVideo(w, h);
    const basis = getCamBasis();
    drawGrid(basis, w, h);
    drawSwordTrail(basis, w, h);

    // Onion skin of previous keyframe when editing
    if (!playing && $("chkOnion").checked && selectedIdx > 0) {
      drawStickman(doc.keyframes[selectedIdx - 1], basis, w, h, 0.25);
    }
    drawStickman(pose, basis, w, h, 1.0);

    // Draw interactive handles when paused
    screenHandles = [];
    if (!playing) {
      const twoHand = $("chkTwoHand").checked && (WEAPON_LEN[doc.weapon] ?? 0) > 0;
      for (const hd of HANDLES) {
        if (hd.key === "swordTip" && (WEAPON_LEN[doc.weapon] ?? 0) <= 0) continue;
        if (hd.key === "handL" && twoHand) continue;
        const pr = project(pose[hd.key], basis, w, h);
        if (!pr) continue;
        screenHandles.push({ ...hd, x: pr.x, y: pr.y, depth: pr.depth });
      }
      screenHandles.sort((a, b) => b.depth - a.depth);
      for (const sh of screenHandles) {
        ctx.fillStyle = sh.color;
        ctx.strokeStyle = dragHandleKey === sh.key ? "#ffffff" : "#11161f";
        ctx.lineWidth = dragHandleKey === sh.key ? 3 : 2;
        ctx.beginPath();
        ctx.arc(sh.x, sh.y, sh.r, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
      }
    }

    // Update HUD & playhead
    const dur = duration();
    playhead.style.left = `${Math.min(100, Math.max(0, (currentTime / dur) * 100))}%`;
    hud.textContent =
      `时间: ${currentTime.toFixed(3)}s / ${dur.toFixed(2)}s  |  前冲 Y: ${pose.pelvis[1].toFixed(2)} 格  |  骨盆 Z: ${pose.pelvis[2].toFixed(2)} 格  |  剑尖 Z: ${pose.swordTip[2].toFixed(2)} 格`;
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
    if (!kf) return;
    $("inpTime").value = kf.time;
    $("inpLabel").value = kf.label;
    $("selEasing").value = kf.easing;
    $("inpYaw").value = kf.chestYawDeg;
    $("chkKfTrail").checked = !!kf.trail;
    $("chkKfFracture").checked = !!kf.fracture;
  }

  function selectKeyframe(idx) {
    selectedIdx = Math.max(0, Math.min(doc.keyframes.length - 1, idx));
    playing = false;
    updatePlayButton();
    currentTime = doc.keyframes[selectedIdx].time;
    syncVideoTime();
    refreshTimeline();
    refreshSidebar();
  }

  function updatePlayButton() {
    $("btnPlay").textContent = playing ? "⏸ 暂停 (Space)" : "▶ 播放 (Space)";
  }

  // ---------------- Mouse & Keyboard Interaction ----------------
  canvas.addEventListener("contextmenu", (e) => e.preventDefault());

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
      // Pick closest handle (front-most)
      for (let i = screenHandles.length - 1; i >= 0; i--) {
        const sh = screenHandles[i];
        if (Math.hypot(mx - sh.x, my - sh.y) <= sh.r + 5) {
          dragMode = "handle";
          dragHandleKey = sh.key;
          canvas.classList.add("dragging");
          return;
        }
      }
    }
    if (e.button === 0) {
      dragMode = "orbit";
      canvas.classList.add("dragging");
    }
  });

  window.addEventListener("mousemove", (e) => {
    if (!dragMode) return;
    const rect = canvas.getBoundingClientRect();
    const mx = e.clientX - rect.left, my = e.clientY - rect.top;
    const dx = mx - lastMouse[0], dy = my - lastMouse[1];
    lastMouse = [mx, my];

    if (dragMode === "orbit") {
      cam.yaw -= dx * 0.008;
      cam.pitch = Math.max(-0.45, Math.min(1.35, cam.pitch + dy * 0.008));
    } else if (dragMode === "pan") {
      const basis = getCamBasis();
      const s = cam.dist * 0.002;
      cam.target = vadd(cam.target, vadd(vmul(basis.right, -dx * s), vmul(basis.up, dy * s)));
    } else if (dragMode === "handle" && dragHandleKey) {
      const kf = doc.keyframes[selectedIdx];
      if (!kf) return;
      const basis = getCamBasis();
      const w = canvas.clientWidth, h = canvas.clientHeight;
      const pr = project(kf[dragHandleKey], basis, w, h);
      const scale = pr ? 1 / pr.scale : cam.dist * 0.002;

      let delta;
      if (e.shiftKey) {
        // Shift locks drag to pure vertical Z axis
        delta = [0, 0, -dy * scale];
      } else {
        delta = vadd(vmul(basis.right, dx * scale), vmul(basis.up, -dy * scale));
      }

      if (dragHandleKey === "pelvis" && $("chkMoveWhole").checked) {
        for (const hd of HANDLES) {
          kf[hd.key] = vadd(kf[hd.key], delta);
        }
      } else {
        kf[dragHandleKey] = vadd(kf[dragHandleKey], delta);
      }
      enforceWeaponConstraints(kf);
    }
  });

  window.addEventListener("mouseup", () => {
    dragMode = null;
    dragHandleKey = null;
    canvas.classList.remove("dragging");
  });

  canvas.addEventListener("wheel", (e) => {
    e.preventDefault();
    cam.dist = Math.max(1.8, Math.min(16, cam.dist * (e.deltaY > 0 ? 1.09 : 0.92)));
  }, { passive: false });

  timeline.addEventListener("click", (e) => {
    const rect = timeline.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    playing = false;
    updatePlayButton();
    currentTime = ratio * duration();
    syncVideoTime();
  });

  window.addEventListener("keydown", (e) => {
    if (e.target.tagName === "INPUT" || e.target.tagName === "SELECT") return;
    if (e.code === "Space") {
      e.preventDefault();
      playing = !playing;
      if (playing && currentTime >= duration() - 0.005) currentTime = 0;
      updatePlayButton();
    } else if (e.key === "1") setPresetView("back");
    else if (e.key === "2") setPresetView("side");
    else if (e.key === "3") setPresetView("threeq");
    else if (e.key === "4") setPresetView("front");
  });

  // ---------------- UI Bindings ----------------
  document.querySelectorAll("button[data-view]").forEach((btn) => {
    btn.addEventListener("click", () => setPresetView(btn.dataset.view));
  });

  $("btnPlay").addEventListener("click", () => {
    playing = !playing;
    if (playing && currentTime >= duration() - 0.005) currentTime = 0;
    updatePlayButton();
  });

  $("btnLoadPreset").addEventListener("click", () => {
    doc = makePreset($("selPreset").value);
    selectKeyframe(0);
    setPresetView("back");
    showToast("已载入预设：" + doc.name);
  });

  $("btnAddKf").addEventListener("click", () => {
    const base = samplePose(currentTime) || doc.keyframes[selectedIdx];
    const next = cloneKf(base);
    next.time = Math.round((doc.keyframes[doc.keyframes.length - 1].time + 0.25) * 100) / 100;
    next.label = "KF" + doc.keyframes.length;
    doc.keyframes.push(next);
    selectKeyframe(doc.keyframes.length - 1);
  });

  $("btnDupKf").addEventListener("click", () => {
    const cur = doc.keyframes[selectedIdx];
    const copy = cloneKf(cur);
    copy.time = Math.round((cur.time + 0.15) * 100) / 100;
    copy.label = cur.label + "_2";
    doc.keyframes.splice(selectedIdx + 1, 0, copy);
    selectKeyframe(selectedIdx + 1);
  });

  $("btnDelKf").addEventListener("click", () => {
    if (doc.keyframes.length <= 1) return showToast("至少保留 1 个关键帧");
    doc.keyframes.splice(selectedIdx, 1);
    selectKeyframe(Math.max(0, selectedIdx - 1));
  });

  $("btnSortKf").addEventListener("click", () => {
    const curRef = doc.keyframes[selectedIdx];
    doc.keyframes.sort((a, b) => a.time - b.time);
    selectKeyframe(Math.max(0, doc.keyframes.indexOf(curRef)));
    showToast("已按时间排序");
  });

  $("inpAnimName").addEventListener("input", (e) => { doc.name = e.target.value.trim() || "custom_anim"; });
  $("selWeapon").addEventListener("change", (e) => {
    doc.weapon = e.target.value;
    doc.keyframes.forEach(enforceWeaponConstraints);
  });
  $("inpTime").addEventListener("change", (e) => {
    const kf = doc.keyframes[selectedIdx];
    kf.time = Math.max(0, parseFloat(e.target.value) || 0);
    currentTime = kf.time;
    refreshTimeline();
  });
  $("inpLabel").addEventListener("input", (e) => {
    doc.keyframes[selectedIdx].label = e.target.value;
    refreshTimeline();
  });
  $("selEasing").addEventListener("change", (e) => { doc.keyframes[selectedIdx].easing = e.target.value; });
  $("inpYaw").addEventListener("input", (e) => { doc.keyframes[selectedIdx].chestYawDeg = parseFloat(e.target.value) || 0; });
  $("chkKfTrail").addEventListener("change", (e) => { doc.keyframes[selectedIdx].trail = e.target.checked; });
  $("chkKfFracture").addEventListener("change", (e) => {
    doc.keyframes[selectedIdx].fracture = e.target.checked;
    refreshTimeline();
  });

  // Reference Video (Plan C zero-dependency overlay)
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

  // Import / Export JSON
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
        selectKeyframe(0);
        setPresetView("back");
        showToast("已导入：" + file.name + "（" + doc.keyframes.length + " 帧）");
      } catch (err) {
        showToast("导入失败：" + err.message);
      }
    };
    reader.readAsText(file, "utf-8");
    e.target.value = "";
  });

  function buildExportObject() {
    return {
      schema: "tachiaddon.stickman.v1",
      name: doc.name,
      fps: doc.fps || 60,
      weapon: doc.weapon,
      weaponLength: WEAPON_LEN[doc.weapon] ?? 1.62,
      keyframes: doc.keyframes.map((k) => ({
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
        chestYawDeg: Math.round(k.chestYawDeg * 10) / 10,
        trail: !!k.trail,
        fracture: !!k.fracture,
      })),
    };
  }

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
    const text = `请把导出的火柴人动作文件 \`${doc.name}.stickman.json\` 交给 GPT-6.3，严格按其中的关键帧坐标、剑尖方向（官方 Tool_R 剑轴）与缓动节奏重定向到 Epic Fight 模板并导出游戏动画。关键帧流程：${kfs}`;
    navigator.clipboard?.writeText(text).then(() => showToast("已复制转换指令到剪贴板")).catch(() => showToast("请先导出 JSON 发给 AGY"));
  });

  // ---------------- Boot ----------------
  window.addEventListener("resize", resizeCanvas);
  resizeCanvas();
  selectKeyframe(selectedIdx);
  setPresetView("back");
  requestAnimationFrame(render);
})();
