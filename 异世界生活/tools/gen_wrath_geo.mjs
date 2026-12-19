#!/usr/bin/env node
/**
 * Generate Blockbench / GeckoLib 4 assets for Wrath Blacksmith Boss:
 *  - src/main/resources/assets/isekai_life/geo/entity/boss/wrath_blacksmith.geo.json
 *  - src/main/resources/assets/isekai_life/animations/entity/boss/wrath_blacksmith.animation.json
 *  - src/main/resources/assets/isekai_life/textures/entity/boss/wrath_blacksmith_geo.png (128x128)
 *
 * Orientation convention (MC / Bedrock / GeckoLib):
 *   - Front = -Z, Back = +Z
 *   - Entity Right = -X, Entity Left = +X
 *   - Feet at Y = 0, Head top around Y = 43 (~2.7 blocks tall)
 *   - Greatsword is a strict child bone of right_forearm, pivoted at the right fist center [-11, 14, -1].
 */
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const ASSETS = path.join(ROOT, 'src', 'main', 'resources', 'assets', 'isekai_life');

const TEX_W = 256;
const TEX_H = 256;

// ---------------------------------------------------------------------------
// 1. Shelf Box-UV Packer & 128x128 Pixel Art Texture Painter
// ---------------------------------------------------------------------------
const rgba = new Uint8Array(TEX_W * TEX_H * 4);
let curX = 0;
let curY = 0;
let rowH = 0;

function hash2d(x, y, seed = 17) {
  let n = (x * 374761393 + y * 668265263 + seed * 1442695041) | 0;
  n = (n ^ (n >>> 13)) * 1274126177;
  return ((n ^ (n >>> 16)) >>> 0) / 4294967295;
}

const PALETTES = {
  skin:      { base: [118, 60, 42],  hi: [148, 80, 56],  lo: [76, 36, 25]  },
  skin_dark: { base: [88, 44, 31],   hi: [112, 58, 41],  lo: [58, 27, 19]  },
  iron:      { base: [48, 52, 60],   hi: [84, 92, 104],  lo: [26, 28, 34]  },
  blade:     { base: [38, 42, 50],   hi: [112, 122, 138],lo: [20, 22, 28]  },
  bronze:    { base: [186, 136, 62], hi: [232, 188, 102],lo: [118, 80, 32] },
  leather:   { base: [84, 24, 20],   hi: [116, 36, 28],  lo: [48, 13, 11]  },
  lava:      { base: [248, 104, 18], hi: [255, 218, 72], lo: [184, 34, 8]  },
  horn:      { base: [206, 186, 148],hi: [236, 224, 196],lo: [128, 104, 74]},
  tusk:      { base: [235, 228, 208],hi: [252, 248, 238],lo: [176, 164, 138]},
  eye:       { base: [255, 192, 42], hi: [255, 244, 150],lo: [216, 112, 12]},
  nostril:   { base: [28, 16, 14],   hi: [46, 26, 22],   lo: [14, 8, 8]    },
};

function setPixel(x, y, r, g, b, a = 255) {
  if (x < 0 || y < 0 || x >= TEX_W || y >= TEX_H) return;
  const idx = (y * TEX_W + x) * 4;
  rgba[idx] = Math.max(0, Math.min(255, Math.round(r)));
  rgba[idx + 1] = Math.max(0, Math.min(255, Math.round(g)));
  rgba[idx + 2] = Math.max(0, Math.min(255, Math.round(b)));
  rgba[idx + 3] = a;
}

function paintFace(fx, fy, fw, fh, mat, faceShade, seed) {
  const pal = PALETTES[mat] || PALETTES.iron;
  for (let dy = 0; dy < fh; dy++) {
    for (let dx = 0; dx < fw; dx++) {
      const px = fx + dx;
      const py = fy + dy;
      const border = dx === 0 || dy === 0 || dx === fw - 1 || dy === fh - 1;
      const topEdge = dy === 0;
      const botEdge = dy === fh - 1;
      const n = (hash2d(px, py, seed) - 0.5) * 0.18;

      let c = pal.base;
      if (mat === 'lava') {
        const cx = fw > 2 ? Math.abs((dx + 0.5) / fw - 0.5) * 2 : 0;
        const pulse = Math.sin(dy * 0.7 + dx * 0.5) * 0.5 + 0.5;
        c = cx < 0.45 && pulse > 0.35 ? pal.hi : border ? pal.lo : pal.base;
      } else if (mat === 'blade') {
        c = (dx === 0 || dx === fw - 1) ? pal.hi : border ? pal.lo : pal.base;
      } else if (mat === 'iron' || mat === 'bronze') {
        c = topEdge ? pal.hi : botEdge ? pal.lo : border ? pal.lo : pal.base;
      } else if (mat === 'horn') {
        const t = fh > 1 ? 1 - dy / (fh - 1) : 0.5;
        c = [
          pal.lo[0] + (pal.hi[0] - pal.lo[0]) * t,
          pal.lo[1] + (pal.hi[1] - pal.lo[1]) * t,
          pal.lo[2] + (pal.hi[2] - pal.lo[2]) * t,
        ];
      } else if (mat === 'leather') {
        const stitch = (dx === 1 || dx === fw - 2) && dy % 2 === 0;
        c = stitch ? pal.hi : border ? pal.lo : pal.base;
      } else {
        c = topEdge ? pal.hi : botEdge ? pal.lo : pal.base;
      }

      const factor = faceShade + n;
      setPixel(px, py, c[0] * factor, c[1] * factor, c[2] * factor, 255);
    }
  }
}

let cubeSeed = 1;
function allocBoxUV(size, mat) {
  const w = Math.max(1, Math.ceil(size[0]));
  const h = Math.max(1, Math.ceil(size[1]));
  const d = Math.max(1, Math.ceil(size[2]));
  const bw = 2 * d + 2 * w;
  const bh = d + h;

  if (curX + bw > TEX_W) {
    curX = 0;
    curY += rowH;
    rowH = 0;
  }
  if (curY + bh > TEX_H) {
    throw new Error(`Texture atlas ${TEX_W}x${TEX_H} overflow at y=${curY}, need +${bh}`);
  }

  const u = curX;
  const v = curY;
  curX += bw;
  rowH = Math.max(rowH, bh);

  const s = cubeSeed++;
  // Standard Minecraft Box UV layout:
  // Top:    (u + d,         v,     w, d)
  // Bottom: (u + d + w,     v,     w, d)
  // Right:  (u,             v + d, d, h)
  // Front:  (u + d,         v + d, w, h)
  // Left:   (u + d + w,     v + d, d, h)
  // Back:   (u + 2*d + w,   v + d, w, h)
  paintFace(u + d,         v,     w, d, mat, 1.10, s + 1);
  paintFace(u + d + w,     v,     w, d, mat, 0.78, s + 2);
  paintFace(u,             v + d, d, h, mat, 0.92, s + 3);
  paintFace(u + d,         v + d, w, h, mat, 1.02, s + 4);
  paintFace(u + d + w,     v + d, d, h, mat, 0.92, s + 5);
  paintFace(u + 2 * d + w, v + d, w, h, mat, 0.86, s + 6);

  return [u, v];
}

function cube(origin, size, mat, extra = {}) {
  const uv = allocBoxUV(size, mat);
  return { origin, size, uv, ...extra };
}

// ---------------------------------------------------------------------------
// 2. Wrath Blacksmith Voxel Geometry (format_version 1.12.0)
// ---------------------------------------------------------------------------
const bones = [
  {
    name: 'root',
    pivot: [0, 0, 0],
  },
  // ---- Legs (feet at Y=0, hips at Y=16) ----
  {
    name: 'right_leg',
    parent: 'root',
    pivot: [-4.5, 16, 0],
    cubes: [
      cube([-8, 7, -3.5],  [7, 9, 7],   'skin_dark'),
      cube([-8.5, 0, -4.5],[8, 7, 9],   'iron'),
      cube([-8.5, 0, -6.5],[8, 4, 2.5], 'iron'),
      cube([-8.5, 6, -4.8],[8, 1.5, 9.5],'bronze'),
    ],
  },
  {
    name: 'left_leg',
    parent: 'root',
    pivot: [4.5, 16, 0],
    cubes: [
      cube([1, 7, -3.5],   [7, 9, 7],   'skin_dark'),
      cube([0.5, 0, -4.5], [8, 7, 9],   'iron'),
      cube([0.5, 0, -6.5], [8, 4, 2.5], 'iron'),
      cube([0.5, 6, -4.8], [8, 1.5, 9.5],'bronze'),
    ],
  },
  // ---- Waist, Belt & Split Apron ----
  {
    name: 'waist',
    parent: 'root',
    pivot: [0, 16, 0],
    cubes: [
      cube([-7.5, 15, -4.5], [15, 4, 9],   'skin_dark'),
      cube([-8, 15.5, -5.2], [16, 3, 10.4],'iron'),
      cube([-2.5, 15, -5.8], [5, 4, 1.2],  'bronze'),
      // Front & back leather blacksmith apron skirts
      cube([-6.5, 9.5, -5.4], [6, 6, 1.2], 'leather'),
      cube([0.5, 9.5, -5.4],  [6, 6, 1.2], 'leather'),
      cube([-6.5, 10, 4.4],   [13, 5.5, 1.2],'leather'),
    ],
  },
  // ---- Broad Bull-Orc Torso & Magma Apron Bib ----
  {
    name: 'torso',
    parent: 'waist',
    pivot: [0, 18.5, 0],
    cubes: [
      cube([-8.5, 18.5, -5],  [17, 13.5, 10], 'skin'),
      // Sculpted pec blocks
      cube([-7.5, 25.5, -6],  [6.5, 5, 1.5],  'skin'),
      cube([1, 25.5, -6],     [6.5, 5, 1.5],  'skin'),
      // Blacksmith apron bib & glowing magma inlays
      cube([-5.5, 18.5, -5.6],[11, 9, 1],     'leather'),
      cube([-3.5, 19.5, -6.0],[1.2, 6.5, 0.8],'lava'),
      cube([-0.6, 19.0, -6.0],[1.2, 7.5, 0.8],'lava'),
      cube([2.3, 19.5, -6.0], [1.2, 6.5, 0.8],'lava'),
      // Shoulder leather harness strap
      cube([4.5, 26.5, -5.7], [3, 6, 11.4],   'leather'),
      cube([5.2, 29, -6.1],   [1.6, 1.6, 0.8],'bronze'),
    ],
  },
  // ---- Bare Bull-Orc Head (NO MASK!) ----
  {
    name: 'head',
    parent: 'torso',
    pivot: [0, 32, 0],
    cubes: [
      // Thick neck + square bull skull
      cube([-4.5, 31.5, -4], [9, 3, 8],    'skin_dark'),
      cube([-5, 33.5, -5],   [10, 9.5, 10],'skin'),
      // Prominent bull muzzle on front (-Z)
      cube([-4.5, 33.5, -8.5],[9, 4.5, 4], 'skin_dark'),
      // Nostrils
      cube([-3.2, 35.4, -8.9],[1.4, 1.4, 0.6],'nostril'),
      cube([1.8, 35.4, -8.9], [1.4, 1.4, 0.6],'nostril'),
      // Bronze nose ring
      cube([-2, 32.8, -9.2],  [4, 1, 1],   'bronze'),
      cube([-2.3, 33.6, -9.2],[1, 1.4, 1], 'bronze'),
      cube([1.3, 33.6, -9.2], [1, 1.4, 1], 'bronze'),
      // Lower tusks
      cube([-4.2, 35.5, -7.8],[1.2, 2.6, 1.2],'tusk'),
      cube([3.0, 35.5, -7.8], [1.2, 2.6, 1.2],'tusk'),
      // Heavy brow ridge + glowing amber eyes
      cube([-4.8, 39.8, -5.8],[9.6, 1.8, 1.4],'skin_dark'),
      cube([-3.8, 38.2, -5.4],[2.2, 1.4, 0.8],'eye'),
      cube([1.6, 38.2, -5.4], [2.2, 1.4, 0.8],'eye'),
      // Bull ears
      cube([-7.5, 38.5, -1.5],[2.5, 2, 2.5],'skin_dark'),
      cube([5.0, 38.5, -1.5], [2.5, 2, 2.5],'skin_dark'),
      // Segmented curved horns (Right -X, Left +X)
      cube([-8.5, 40.5, -1.5],[4, 3, 3],   'horn', { pivot: [-5, 41.5, 0], rotation: [0, 0, -22] }),
      cube([-11.5, 42.5, -2.5],[3.5, 2.5, 2.5],'horn', { pivot: [-8.5, 43, -1], rotation: [-18, 0, -45] }),
      cube([-12.5, 45, -4.5], [2.2, 2.2, 3.2],'horn', { pivot: [-11.5, 45, -3], rotation: [-32, 14, -18] }),
      cube([4.5, 40.5, -1.5], [4, 3, 3],   'horn', { pivot: [5, 41.5, 0], rotation: [0, 0, 22] }),
      cube([8.0, 42.5, -2.5], [3.5, 2.5, 2.5],'horn', { pivot: [8.5, 43, -1], rotation: [-18, 0, 45] }),
      cube([10.3, 45, -4.5],  [2.2, 2.2, 3.2],'horn', { pivot: [11.5, 45, -3], rotation: [-32, -14, 18] }),
    ],
  },
  // ---- Right Arm + Asymmetric Black-Iron Spiked Pauldron (-X) ----
  {
    name: 'right_arm',
    parent: 'torso',
    pivot: [-11, 30, 0],
    cubes: [
      cube([-14, 21.5, -3],  [6, 9.5, 6],  'skin'),
      // Heavy forged iron pauldron with 3 spikes & bronze rim
      cube([-15.5, 27.5, -4.2],[8, 5, 8.4],'iron'),
      cube([-15.8, 27.0, -4.5],[8.4, 1.2, 9],'bronze'),
      cube([-14.5, 32.5, -2.8],[1.6, 3.5, 1.6],'iron'),
      cube([-12.2, 32.5, -0.8],[1.8, 4.2, 1.8],'iron'),
      cube([-14.5, 32.5, 1.2], [1.6, 3.5, 1.6],'iron'),
    ],
  },
  // ---- Right Forearm & Fist (fist center = [-11, 14, -1]) ----
  {
    name: 'right_forearm',
    parent: 'right_arm',
    pivot: [-11, 22, 0],
    cubes: [
      cube([-13.8, 12.5, -3.5],[5.6, 9.5, 5.6],'skin'),
      cube([-14.3, 15.5, -4.0],[6.6, 3.2, 6.6],'iron'),
      cube([-14.5, 16.5, -4.2],[7.0, 1.0, 7.0],'bronze'),
    ],
  },
  // ---- Black-Iron Molten Greatsword (strict child of right_forearm, blade edge facing forward -Z!) ----
  {
    name: 'greatsword',
    parent: 'right_forearm',
    pivot: [-11.0, 13.8, -2.0],
    cubes: [
      // Grip nested cleanly inside the right fist [-11.0, 13.8, -2.0]
      cube([-12.0, 10.8, -3.0], [2.0, 6.2, 2.0],  'leather'),
      // Heavy bronze pommel below fist
      cube([-12.5, 8.2, -3.5],  [3.0, 2.6, 3.0],  'bronze'),
      // Winged forged crossguard aligned so blade edge faces forward (-Z) and back (+Z)
      cube([-12.6, 17.0, -7.0], [3.2, 2.4, 10.0], 'iron'),
      cube([-12.9, 16.6, -5.2], [3.8, 1.2, 6.4],  'bronze'),
      // Massive vertical greatsword blade (+Y) with sharp cutting edge along -Z / +Z
      cube([-11.9, 19.4, -4.5], [1.8, 21.5, 5.0], 'blade'),
      // Glowing molten fuller on left & right broad faces of blade
      cube([-12.3, 20.3, -2.7], [0.6, 19.0, 1.4], 'lava'),
      cube([-10.3, 20.3, -2.7], [0.6, 19.0, 1.4], 'lava'),
      // Forged teeth / notches along front (-Z) & back (+Z) edges
      cube([-11.6, 21.8, -5.3], [1.2, 2.0, 1.0],  'bronze'),
      cube([-11.6, 26.8, -5.3], [1.2, 2.0, 1.0],  'bronze'),
      cube([-11.6, 31.8, -5.3], [1.2, 2.0, 1.0],  'bronze'),
      cube([-11.6, 24.3,  0.3], [1.2, 2.0, 1.0],  'bronze'),
      cube([-11.6, 29.3,  0.3], [1.2, 2.0, 1.0],  'bronze'),
      cube([-11.6, 34.3,  0.3], [1.2, 2.0, 1.0],  'bronze'),
      // Tapered sword tip (+Y)
      cube([-11.8, 40.9, -3.8], [1.6, 2.6, 3.6],  'blade'),
      cube([-11.6, 43.5, -3.0], [1.2, 2.2, 2.0],  'blade'),
    ],
  },
  // ---- Left Arm & Forearm (+X) ----
  {
    name: 'left_arm',
    parent: 'torso',
    pivot: [11, 30, 0],
    cubes: [
      cube([8, 21.5, -3], [6, 9.5, 6], 'skin'),
    ],
  },
  {
    name: 'left_forearm',
    parent: 'left_arm',
    pivot: [11, 22, 0],
    cubes: [
      cube([8.2, 12.5, -3.5], [5.6, 9.5, 5.6], 'skin'),
      cube([7.7, 15.5, -4.0], [6.6, 3.2, 6.6], 'iron'),
      cube([7.5, 16.5, -4.2], [7.0, 1.0, 7.0], 'bronze'),
    ],
  },
];

const geoJson = {
  format_version: '1.12.0',
  'minecraft:geometry': [
    {
      description: {
        identifier: 'geometry.wrath_blacksmith',
        texture_width: TEX_W,
        texture_height: TEX_H,
        visible_bounds_width: 4,
        visible_bounds_height: 4.5,
        visible_bounds_offset: [0, 1.8, 0],
      },
      bones,
    },
  ],
};

// ---------------------------------------------------------------------------
// 3. Six GeckoLib 4 Animations (format_version 1.8.0)
// ---------------------------------------------------------------------------
const animJson = {
  format_version: '1.8.0',
  animations: {
    idle: {
      loop: true,
      animation_length: 2.4,
      bones: {
        torso: {
          rotation: {
            '0.0': [2, 0, 0],
            '1.2': [5, 0, 0],
            '2.4': [2, 0, 0],
          },
          position: {
            '0.0': [0, 0, 0],
            '1.2': [0, 0.5, 0],
            '2.4': [0, 0, 0],
          },
        },
        head: {
          rotation: {
            '0.0': [0, 0, 0],
            '1.2': [-3, 4, 0],
            '2.4': [0, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-18, 0, 14],
            '1.2': [-22, 0, 16],
            '2.4': [-18, 0, 14],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-24, 0, 0],
            '1.2': [-28, 0, 0],
            '2.4': [-24, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [74, 0, -10],
            '1.2': [78, 0, -10],
            '2.4': [74, 0, -10],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [-8, 0, -8],
            '1.2': [-11, 0, -10],
            '2.4': [-8, 0, -8],
          },
        },
        left_forearm: {
          rotation: {
            '0.0': [-16, 0, 0],
            '1.2': [-20, 0, 0],
            '2.4': [-16, 0, 0],
          },
        },
      },
    },

    walk: {
      loop: true,
      animation_length: 1.0,
      bones: {
        waist: {
          position: {
            '0.0': [0, 0, 0],
            '0.25': [0, 1.0, 0],
            '0.5': [0, 0, 0],
            '0.75': [0, 1.0, 0],
            '1.0': [0, 0, 0],
          },
        },
        torso: {
          rotation: {
            '0.0': [6, -5, 0],
            '0.5': [6, 5, 0],
            '1.0': [6, -5, 0],
          },
        },
        right_leg: {
          rotation: {
            '0.0': [-24, 0, 0],
            '0.5': [24, 0, 0],
            '1.0': [-24, 0, 0],
          },
        },
        left_leg: {
          rotation: {
            '0.0': [24, 0, 0],
            '0.5': [-24, 0, 0],
            '1.0': [24, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-20, 0, 14],
            '0.5': [-12, 0, 14],
            '1.0': [-20, 0, 14],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-26, 0, 0],
            '0.5': [-20, 0, 0],
            '1.0': [-26, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [76, 0, -10],
            '0.5': [68, 0, -10],
            '1.0': [76, 0, -10],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [18, 0, -10],
            '0.5': [-22, 0, -10],
            '1.0': [18, 0, -10],
          },
        },
        left_forearm: {
          rotation: {
            '0.0': [-14, 0, 0],
            '0.5': [-24, 0, 0],
            '1.0': [-14, 0, 0],
          },
        },
      },
    },

    basic_slash_right: {
      loop: false,
      animation_length: 1.4,
      bones: {
        torso: {
          rotation: {
            '0.0': [2, 0, 0],
            '0.55': [4, 32, 0],
            '0.75': [14, -38, 0],
            '1.05': [10, -24, 0],
            '1.4': [2, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-18, 0, 14],
            '0.55': [-95, 18, 36],
            '0.75': [-24, -42, 8],
            '1.05': [-22, -24, 10],
            '1.4': [-18, 0, 14],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-24, 0, 0],
            '0.55': [-32, 0, 0],
            '0.75': [-10, 0, 0],
            '1.4': [-24, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [74, 0, -10],
            '0.55': [30, 0, -12],
            '0.75': [98, 0, 10],
            '1.4': [74, 0, -10],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [-8, 0, -8],
            '0.55': [-24, 18, -16],
            '0.75': [18, -18, -14],
            '1.4': [-8, 0, -8],
          },
        },
      },
    },

    basic_slash_combo: {
      loop: false,
      animation_length: 1.5,
      bones: {
        torso: {
          rotation: {
            '0.0': [10, -30, 0],
            '0.45': [8, -48, 0],
            '0.65': [14, 42, 0],
            '1.05': [8, 22, 0],
            '1.5': [2, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-24, -36, 8],
            '0.45': [-46, -54, -8],
            '0.65': [-58, 42, 48],
            '1.05': [-36, 20, 26],
            '1.5': [-18, 0, 14],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-14, 0, 0],
            '0.45': [-26, 0, 0],
            '0.65': [-12, 0, 0],
            '1.5': [-24, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [92, 0, 12],
            '0.45': [84, 0, 28],
            '0.65': [88, 0, -24],
            '1.5': [74, 0, -10],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [16, -16, -14],
            '0.45': [22, -24, -18],
            '0.65': [-26, 22, -16],
            '1.5': [-8, 0, -8],
          },
        },
      },
    },

    heavy_sweep: {
      loop: false,
      animation_length: 2.1,
      bones: {
        torso: {
          rotation: {
            '0.0': [2, 0, 0],
            '1.05': [8, 48, 0],
            '1.25': [16, -62, 0],
            '1.65': [12, -45, 0],
            '2.1': [2, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-12, 0, 8],
            '1.05': [-42, 35, 68],
            '1.25': [-68, -58, 12],
            '1.65': [-50, -35, 16],
            '2.1': [-12, 0, 8],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-18, 0, 0],
            '1.05': [-28, 0, 0],
            '1.25': [-12, 0, 0],
            '2.1': [-18, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [12, 0, -6],
            '1.05': [58, 0, -25],
            '1.25': [72, 0, 15],
            '2.1': [12, 0, -6],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [-8, 0, -8],
            '1.05': [-28, 22, -25],
            '1.25': [24, -24, -18],
            '2.1': [-8, 0, -8],
          },
        },
      },
    },

    sword_plant_magma: {
      loop: false,
      animation_length: 2.6,
      bones: {
        waist: {
          position: {
            '0.0': [0, 0, 0],
            '1.3': [0, 1.5, 0],
            '1.5': [0, -3.5, 0],
            '2.25': [0, -3.0, 0],
            '2.6': [0, 0, 0],
          },
        },
        torso: {
          rotation: {
            '0.0': [2, 0, 0],
            '1.3': [-16, 0, 0],
            '1.5': [28, 0, 0],
            '2.25': [22, 0, 0],
            '2.6': [2, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-12, 0, 8],
            '1.3': [-148, 0, 18],
            '1.5': [-42, 0, 4],
            '2.25': [-38, 0, 4],
            '2.6': [-12, 0, 8],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-18, 0, 0],
            '1.3': [-24, 0, 0],
            '1.5': [-14, 0, 0],
            '2.6': [-18, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [12, 0, -6],
            '1.3': [155, 0, 0],
            '1.5': [175, 0, 0],
            '2.25': [170, 0, 0],
            '2.6': [12, 0, -6],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [-8, 0, -8],
            '1.3': [-135, 0, -18],
            '1.5': [-40, 0, -12],
            '2.25': [-35, 0, -12],
            '2.6': [-8, 0, -8],
          },
        },
      },
    },

    overhead_cleave: {
      loop: false,
      animation_length: 3.2,
      bones: {
        waist: {
          position: {
            '0.0': [0, 0, 0],
            '1.75': [0, 1.8, 0],
            '1.95': [0, -4.0, 0],
            '2.65': [0, -3.0, 0],
            '3.2': [0, 0, 0],
          },
        },
        torso: {
          rotation: {
            '0.0': [2, 0, 0],
            '1.75': [-22, 0, 0],
            '1.95': [34, 0, 0],
            '2.65': [28, 0, 0],
            '3.2': [2, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-12, 0, 8],
            '1.75': [-165, 0, 14],
            '1.95': [-26, 0, 4],
            '2.65': [-24, 0, 4],
            '3.2': [-12, 0, 8],
          },
        },
        right_forearm: {
          rotation: {
            '0.0': [-18, 0, 0],
            '1.75': [-28, 0, 0],
            '1.95': [-8, 0, 0],
            '3.2': [-18, 0, 0],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [12, 0, -6],
            '1.75': [-18, 0, 0],
            '1.95': [78, 0, 0],
            '2.65': [74, 0, 0],
            '3.2': [12, 0, -6],
          },
        },
        left_arm: {
          rotation: {
            '0.0': [-8, 0, -8],
            '1.75': [-155, 0, -16],
            '1.95': [-28, 0, -14],
            '3.2': [-8, 0, -8],
          },
        },
      },
    },

    stagger: {
      loop: 'hold_on_last_frame',
      animation_length: 4.5,
      bones: {
        waist: {
          position: {
            '0.0': [0, 0, 0],
            '0.35': [0, -6.5, 0],
            '4.15': [0, -6.5, 0],
            '4.5': [0, 0, 0],
          },
        },
        torso: {
          rotation: {
            '0.0': [2, 0, 0],
            '0.35': [28, 0, 0],
            '2.2': [33, 0, 0],
            '4.15': [28, 0, 0],
            '4.5': [2, 0, 0],
          },
        },
        head: {
          rotation: {
            '0.0': [0, 0, 0],
            '0.35': [24, 0, 0],
            '4.15': [24, 0, 0],
            '4.5': [0, 0, 0],
          },
        },
        right_leg: {
          rotation: {
            '0.0': [0, 0, 0],
            '0.35': [-52, 0, 0],
            '4.15': [-52, 0, 0],
            '4.5': [0, 0, 0],
          },
        },
        left_leg: {
          rotation: {
            '0.0': [0, 0, 0],
            '0.35': [36, 0, 0],
            '4.15': [36, 0, 0],
            '4.5': [0, 0, 0],
          },
        },
        right_arm: {
          rotation: {
            '0.0': [-12, 0, 8],
            '0.35': [-24, 0, 14],
            '4.15': [-24, 0, 14],
            '4.5': [-12, 0, 8],
          },
        },
        greatsword: {
          rotation: {
            '0.0': [12, 0, -6],
            '0.35': [42, 0, -10],
            '4.15': [42, 0, -10],
            '4.5': [12, 0, -6],
          },
        },
      },
    },
  },
};

// ---------------------------------------------------------------------------
// 4. Minimal Standard PNG Encoder (zero external deps)
// ---------------------------------------------------------------------------
function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c ^= buf[i];
    for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
  }
  return (c ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function encodePNG(width, height, pixels) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  const raw = Buffer.alloc((width * 4 + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (width * 4 + 1)] = 0;
    Buffer.from(pixels.buffer, y * width * 4, width * 4).copy(raw, y * (width * 4 + 1) + 1);
  }
  const idat = zlib.deflateSync(raw, { level: 9 });
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}

// ---------------------------------------------------------------------------
// 5. Write Outputs
// ---------------------------------------------------------------------------
const geoPath = path.join(ASSETS, 'geo', 'entity', 'boss', 'wrath_blacksmith.geo.json');
const animPath = path.join(ASSETS, 'animations', 'entity', 'boss', 'wrath_blacksmith.animation.json');
const texPath = path.join(ASSETS, 'textures', 'entity', 'boss', 'wrath_blacksmith_geo.png');

for (const p of [geoPath, animPath, texPath]) {
  fs.mkdirSync(path.dirname(p), { recursive: true });
}

fs.writeFileSync(geoPath, JSON.stringify(geoJson, null, 2), 'utf8');
fs.writeFileSync(animPath, JSON.stringify(animJson, null, 2), 'utf8');
fs.writeFileSync(texPath, encodePNG(TEX_W, TEX_H, rgba));

const totalCubes = bones.reduce((sum, b) => sum + (b.cubes ? b.cubes.length : 0), 0);
console.log(
  `WRATH_GEO_OK bones=${bones.length} cubes=${totalCubes} uvHeightUsed=${curY + rowH}/${TEX_H} texBytes=${fs.statSync(texPath).size}`
);
