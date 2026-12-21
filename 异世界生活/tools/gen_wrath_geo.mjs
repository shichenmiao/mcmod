// wrath_geo_v2. One unit = 1/16 block. Integer box nets, fractional trim offsets.
import assert from 'node:assert/strict';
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
// 1. Shelf Box-UV Packer & 256x256 Pixel Art Texture Painter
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


const mask = new Uint8Array(rgba.length);
const colors = {
  hide:'a34c33', muscle:'ba603c', muzzle:'77362b', mane:'301b20', coal:'1c1219',
  iron:'424454', steel:'74788a', edge:'abb6c5', bronze:'d18a39', gold:'ffc567',
  ox:'6d2028', apron:'922632', wrap:'522b25', horn:'ab7951', ivory:'f6d79c',
  eye:'ffbd26', fire:'ff6620', crack:'e6481b'
};
const bones=[], nets=[], lit={};
let current;
function bone(name,parent,...pivot){
  current={name,parent,pivot,cubes:[]};
  bones.push(current);
}
// Centered boxes keep opposing details and rotational axes symmetric.
function box(mat,x,y,z,w,h,d,rz=0,rx=0,ry=0){
  const c={origin:[x-w/2,y-h/2,z-d/2],size:[w,h,d]};
  if(rz||rx||ry) Object.assign(c,{pivot:[x,y,z],rotation:[rx,ry,rz]});
  current.cubes.push(c);
  nets.push({c,mat,width:2*(w+d),height:h+d});
}
function face(u,v,w,h,mat,shade){
  const base=colors[mat].match(/../g).map(s=>parseInt(s,16));
  for(let y=0;y<h;y++) for(let x=0;x<w;x++){
    const i=4*((v+y)*256+u+x), noise=hash2d(u+x,v+y);
    const seam=x===w-1||y===h-1, rim=x===0||y===0;
    const t=y/Math.max(1,h-1), arc=Math.sin(Math.PI*(x+.5)/w);
    let f=shade*(.9+.16*noise)*(rim?1.14:seam?.69:1);
    if(['hide','muscle','muzzle'].includes(mat))
      f*=.72+.37*arc+.13*Math.sin(5*t)-.14*t;
    if(['iron','bronze','steel','gold','edge'].includes(mat)){
      f*=rim?1.28:noise<.11?.62:(x+y)%7<2?1.15:.91;
      if(y===h-1 && h>2) f*=.75;
    }
    if(mat==='horn'||mat==='ivory') f*=1.12-.36*t;
    if(mat==='wrap' && (y+Math.floor(x/2))%3===0) f*=.59;
    if(mat==='apron') f*=.75+.23*Math.cos(x*2)-.15*t;
    let rgb=base.map(n=>Math.min(255,Math.round(n*f)));
    if(mat==='apron' && ((x===1||x===w-2)&&y%2 || y===h-2&&x%2))
      rgb=[210,134,72];
    if(mat==='crack' && x===Math.floor(w/2)+y%2) rgb=[255,118,32];
    if(mat==='eye') rgb=x===0?[255,149,8]:[255,244,133];
    if(mat==='fire') rgb=noise<.15?[186,32,9]:noise<.48?[255,84,8]:
      noise<.78?[255,171,19]:[255,246,169];
    rgba.set([...rgb,255],i);
    if(mat==='eye'||mat==='fire'){
      mask.set([...rgb,255],i);
      lit[mat]=(lit[mat]||0)+1;
    }
  }
}
let used=0;
function atlas(){
  nets.sort((a,b)=>b.height-a.height||b.width-a.width);
  for(const {c,mat,width,height} of nets){
    if(curX+width>256){curY+=rowH;curX=rowH=0}
    assert(curY+height<=256 && width<=256);
    const [w,h,d]=c.size, x=curX,y=curY;
    c.uv=[x,y];
    face(x+d,y,w,d,mat,1.17);
    face(x+d+w,y,w,d,mat,.58);
    face(x,y+d,d,h,mat,.89);
    face(x+d,y+d,w,h,mat,1);
    face(x+d+w,y+d,d,h,mat,.89);
    face(x+d+w+d,y+d,w,h,mat,.81);
    curX+=width; rowH=Math.max(rowH,height); used+=width*height;
  }
}

bone('root',undefined,0,0,0);
bone('hips','root',0,17,0);
box('ox',0,17,0,13,5,8);
box('iron',0,19,0,15,3,10);
box('bronze',0,19,-5,5,3,1);
box('coal',0,19,-5.6,3,1,1);
// Crossed tong handles and hinge
for(const s of [-1,1]){
  box('steel',5+s*.6,17,-5.7,1,6,1,s*19);
  box('gold',s*6,19,-5,1,1,1);
}
box('bronze',5,18,-6.3,1,1,1);
for(const s of [-1,1]){
  bone(s<0?'apron_front':'apron_back','hips',0,18,s*5.5);
  box('apron',0,14,s*5.5,11,8,1);
  box('ox',0,9.5,s*5.5,9,1,1);
  box('bronze',0,10,s*6,3,1,1);
}
bone('torso','hips',0,19,0);
box('hide',0,24,0,13,8,9);
box('hide',0,29,0,17,8,10);
box('mane',0,33,1,10,4,8);
for(const s of [-1,1]){
  box('muscle',s*5,30,-4.5,7,5,3,s*7);
  box('hide',s*6,32,0,8,4,8,-s*18);
  box('muscle',s*6,28,4,6,7,3,-s*12);
  box('wrap',s*6,26,-4.5,2,5,1);
}
box('wrap',0,27,-6.2,20,3,1,-35);
box('bronze',-5,30.5,-6.8,4,4,1,-35);
box('iron',-5,30.5,-7.4,2,2,1,-35);
box('bronze',0,25,-6.5,6,6,1,45);
box('iron',0,25,-7,6,6,1);
box('coal',0,25,-7.6,5,4,1);
for(const s of [-1,0,1]) box('fire',2*s,25,-7.8,1,s?2:4,1);

bone('head','torso',0,33,-2);
box('hide',0,36.5,-4,10,9,8);
box('mane',0,40,-2,5,4,7);
box('mane',0,37,1,7,6,3);
box('muzzle',0,33,-8,7,3,5);
box('coal',0,34,-10,6,1,2);
box('muzzle',0,35,-9,7,2,5);
box('bronze',0,32,-12,3,1,1);
for(const s of [-1,1]){
  box('hide',s*4,35,-7,3,4,3);
  box('coal',s*2.5,37,-8,4,2,1);
  box('eye',s*2.5,37,-8.25,2,1,1);
  box('muscle',s*2.5,38.35,-8.5,5,2,2,s*14);
  box('coal',s*2,35,-11.2,1,1,1);
  box('gold',s*1.35,33.5,-12,1,3,1);
  box('horn',s*3.7,33.5,-10,2,2,2);
  box('ivory',s*4,35,-10.5,1,3,1,s*12);
  box('hide',s*6.5,36,-3,4,2,2,-s*19);
  box('mane',s*4,33,-5,2,5,3,-s*10);
  box('mane',s*5,39,-3,4,4,4);
  box('horn',s*7,39.5,-3,4,3,3,s*18);
  box('bronze',s*7,39.5,-3,1,4,4,s*18);
  box('horn',s*9,41,-3,3,3,3,s*42);
  box('ivory',s*10,43,-3.5,2,3,2,s*12,15);
  box('ivory',s*10,45,-4,1,2,1,-s*14,20);
}

for(const s of [-1,1]){
  const side=s<0?'right_':'left_', x=s*11, l=s*4;
  bone(side+'thigh','hips',l,16,0);
  box('ox',l,13,0,6,8,7);
  box('wrap',l,11,0,7,2,8);
  bone(side+'shin',side+'thigh',l,9,0);
  box('iron',l,6,0,6,8,7);
  box('steel',l,7,-3.5,5,5,2);
  box('bronze',l,9,-4,3,3,2,45);
  box('bronze',l,4,0,7,1,8);
  box('iron',l,2,-1,7,4,10);
  box('coal',l,.5,-1,7,1,10);
  box('steel',l,2,-5,7,2,3);

  bone(side+'arm','torso',x,31,0);
  box('hide',x,27.5,0,6,9,6);
  box('muscle',x+s,27,-1,5,6,6,-s*9);
  box('wrap',x,24,0,7,2,7);
  if(s>0){
    box('muscle',x,31,0,7,5,7);
    box('wrap',x,30,0,8,2,8);
    box('bronze',x,30,-4,3,2,1);
  }else{
    bone('pauldron','right_arm',x,31,0);
    box('iron',-12,31,0,10,6,11);
    box('bronze',-12,28,0,11,1,12);
    box('steel',-12,34,0,9,2,10);
    box('iron',-13,35,0,7,2,8);
    box('iron',-17,30,0,2,5,9,-12);
    for(const z of [-3,0,3]){
      box('steel',-16,36,z,2,5,2,32);
      box('edge',-17.5,38,z,1,2,1,32);
      box('bronze',-18,30,z,1,1,1);
    }
    for(const a of [-16,-9]) box('bronze',a,32,-5.7,1,1,1);
    for(let i=0;i<5;i++) box('crack',-14+i%2+Math.floor(i/2),29+i,-5.6,1,1,1);
  }
  bone(side+'forearm',side+'arm',x,23,0);
  box('hide',x,20,0,5,7,5);
  box('iron',x,19.5,0,6,5,6);
  box('steel',x+s*3,20,0,1,4,5);
  for(const y of [17.5,21.5]) box('bronze',x,y,0,7,1,7);
  bone(side+'hand',side+'forearm',x,14,0);
  box('wrap',x,14,0,5,6,5);
  for(const y of [12,14,16]) box('muzzle',x+s*2, y,-1,2,2,4);
  box('hide',x-s*2,15,-2,2,3,2,-s*15);
}

bone('greatsword','right_hand',-11,14,0);
const sword=(mat,y,z,w,h,d)=>box(mat,-11,14+y,z,w,h,d);
sword('wrap',0,0,2,10,2);
sword('bronze',-5,0,3,1,3);
sword('iron',-6.5,0,3,2,4);
sword('gold',-8,0,2,1,2);
sword('bronze',5,0,3,1,3);
sword('iron',6.5,0,4,2,13);
sword('bronze',7.5,0,3,1,11);
sword('steel',8,0,2,2,7);
for(const s of [-1,1]){
  box('iron',-11,22,s*6,3,5,2,0,s*32);
  sword('bronze',10,s*7,2,2,1);
  box('bronze',-11+s*2,21,0,1,4,4,0,45);
  box('gold',-11+s*2,20.5,4,1,1,1);
  box('gold',-11+s*2,20.5,-4,1,1,1);
}
sword('iron',18,0,2,19,5);
sword('edge',18,-3,1,19,1);
for(const y of [10,14,18,22,26]) sword('steel',y,3,1,3,1);
for(const s of [-1,1]){
  for(const z of [-1.8,1.8]) box('steel',-11+s,32,z,1,19,1);
  box('fire',-11+s*.65,32,0,1,18,1);
  for(const y of [25,31,37]){
    box('fire',-11+s*.7,y,-.8,1,2,1);
    box('fire',-11+s*.7,y+1,.8,1,2,1);
  }
}
sword('steel',29,0,2,3,4);
sword('edge',31.5,0,1,2,3);
sword('edge',33.5,0,1,2,1);
atlas();
const geoJson = {
  format_version: '1.12.0',
  'minecraft:geometry': [
    {
      description: {
        identifier: 'geometry.wrath_blacksmith',
        texture_width: TEX_W,
        texture_height: TEX_H,
        visible_bounds_width: 8,
        visible_bounds_height: 7,
        visible_bounds_offset: [0, 1.8, 0],
      },
      bones,
    },
  ],
};


// In-place poses. World travel and hit detection belong to the entity.
// With the blade pitched 90 degrees, yaw turns it around the fist into reverse grip.
const animations={};
const animJson={format_version:'1.8.0',animations};
const rest={lean:7,turn:0,roll:0,nod:-5,arm:-18,elbow:-38,spread:10,
  pitch:94,yaw:0,off:-7,bend:-20,drop:0,front:-10,back:9,shift:0};
function clip(name,length,loop,frames){
  const tracks={};
  for(const [time,pose={},ease='easeInOutSine'] of frames){
    const {lean,turn,roll,nod,arm,elbow,spread,pitch,yaw,off,bend,drop,
      front,back,shift,r=0,l=0,rk=0,lk=0,lift=0,look=0}= {...rest,...pose};
    function key(b,x,y=0,z=0,channel='rotation'){
      const track=(tracks[b]??={})[channel]??={};
      track[time.toFixed(2)]={vector:[x,y,z].map(n=>Number(n.toFixed(3)) || 0),easing:ease};
    }
    key('hips',shift,drop,0,'position');
    key('torso',0,lift,0,'position');
    key('torso',lean,turn,roll);
    key('head',nod,look-turn*.62,-roll*.55);
    key('right_arm',arm,0,spread);
    key('right_forearm',elbow);
    key('greatsword',pitch,yaw);
    key('left_arm',off,0,-13-Math.abs(turn)*.32);
    key('left_forearm',bend);
    key('apron_front',Math.min(front,r-9,l-9));
    key('apron_back',Math.max(back,r+9,l+9));
    key('right_thigh',r); key('left_thigh',l);
    key('right_shin',rk); key('left_shin',lk);
  }
  for(const [b,channels] of Object.entries(tracks)){
    assert(bones.some(o=>o.name===b));
    for(const [ch,track] of Object.entries(channels)){
      const values=Object.values(track).map(k=>k.vector);
      if(loop===true) assert.deepEqual(values[0],values.at(-1));
      if(values.flat().every(n=>!n)) delete channels[ch];
    }
    if(!Object.keys(channels).length) delete tracks[b];
  }
  animations[name]={animation_length:length,loop,bones:tracks};
}
clip('idle',2.4,true,[
  [0],[.62,{lean:5,lift:.38,arm:-20,elbow:-39,turn:2,nod:-4,off:-5,back:12}],
  [1.12,{lean:4,lift:.66,arm:-21,elbow:-40,turn:3,nod:-2,off:-4,bend:-24,front:-14}],
  [1.74,{lean:6,lift:.2,arm:-19,elbow:-40,turn:1,nod:-3,front:-13,back:11}],[2.4]
]);
const stride=[];
for(let i=0;i<=8;i++){
  const a=i*Math.PI/4, c=Math.cos(a), p=Math.sin(a);
  stride.push([i/8,{r:-27*c,l:27*c,rk:Math.max(0,-p)*35,lk:Math.max(0,p)*35,
    lean:9+2*Math.sin(2*a),turn:-10*c,roll:3*p,shift:1.1*p,
    drop:-.65*Math.sin(2*a)-.15,arm:-18+12*c,elbow:-39-7*c,
    pitch:94-3*c,off:-12-26*c,bend:-23-9*p,nod:-7-2*p,
    front:-20-20*c*c-3*p,back:24+18*c*c+3*p}]);
}
clip('walk',1,true,stride);

// Each strike passes through the hit sample before braking into follow-through.
const cross={lean:18,turn:-56,arm:-24,elbow:-25,yaw:-34,off:29,roll:9,front:-25};
const brace={lean:13,arm:-32,elbow:-45,off:-28,bend:-48,front:-19};
const load='easeInCubic', brake='easeOutCubic';
clip('basic_slash_right',1.4,false,[
  [0],[.22,{...brace,turn:25,yaw:15}],
  [.49,{lean:-7,turn:54,roll:-12,arm:-92,elbow:-42,yaw:28,off:-39,bend:-55}],
  [.7,{lean:12,turn:-12,arm:-49,elbow:-31,yaw:-8,off:14},load],
  [.85,cross,brake],[1.06,{...cross,turn:-48,lean:15}],[1.4]
]);
clip('basic_slash_combo',1.5,false,[
  [0,cross],[.36,{...cross,turn:-66,arm:-57,elbow:-34,yaw:-26,off:39}],
  [.6,{lean:10,arm:-68,elbow:-31,turn:8,off:-30},load],
  [.8,{lean:5,turn:60,arm:-63,elbow:-27,yaw:32,roll:-9,off:-59},brake],
  [1.09,{...brace,turn:37,yaw:24}],[1.5]
]);
clip('heavy_sweep',2.1,false,[
  [0],[.42,{...brace,turn:28,roll:-7}],
  [.88,{lean:17,turn:70,arm:-58,elbow:-45,off:-68,bend:-45,front:-29}],
  [1.03,{lean:16,turn:62,arm:-63,elbow:-42,off:-57}],
  [1.2,{lean:12,turn:0,arm:-70,elbow:-33,off:16},load],
  [1.43,{...cross,turn:-70,arm:-62,elbow:-38,yaw:0,roll:4},brake],
  [1.7,{...cross,turn:-60,yaw:0}],[2.1]
]);
const high={lean:-12,arm:-142,elbow:-26,spread:5,off:-89,bend:-42,nod:-15};
const plant={lean:20,arm:-113,elbow:-13,spread:0,pitch:74,yaw:180,
  off:24,nod:11,front:-29};
clip('sword_plant_magma',2.6,false,[
  [0],[.36,{...brace,arm:-68,spread:26,yaw:42}],
  [.85,{...high,arm:-112,yaw:150,pitch:90,spread:17}],
  [1.21,{...high,arm:-115,elbow:-20,yaw:180,pitch:90,spread:0}],
  [1.5,plant,load],[1.65,{...plant,lean:24,arm:-117,nod:19,off:36},brake],
  [1.97,{...plant,off:4}],[2.23,{...high,arm:-95,yaw:140,spread:22}],
  [2.45,{...brace,yaw:46,spread:25}],[2.6]
]);
const slam={lean:27,arm:-16,elbow:-19,pitch:119,spread:4,nod:12,off:42,front:-31};
clip('overhead_cleave',3.2,false,[
  [0],[.45,{...brace,lean:17}],[1.12,{...high,arm:-120,turn:12}],
  [1.54,{...high,arm:-154,turn:6,off:-118}],
  [1.9,slam,load],[2.05,{...slam,lean:30,pitch:113,nod:20},brake],
  [2.36,{...slam,off:17}],[2.73,{...brace,lean:18,pitch:109}],[3.2]
]);
const knee={drop:-4,lean:22,nod:23,roll:3,off:0,bend:-12,arm:-16,elbow:-22,
  pitch:90,yaw:180,spread:6,r:0,rk:100,l:-65,lk:65,front:-82,back:65};
clip('stagger',4.5,'hold_on_last_frame',[
  [0],[.24,{lean:-11,nod:-24,arm:-36,yaw:67,spread:25,off:-49}],
  [.52,{...knee,drop:-1,lean:12,rk:46,l:-42,lk:42,yaw:153}],
  [.78,knee,brake],[1.13,{...knee,nod:31,lean:25,arm:-19}],
  ...[1.65,2.2,2.8,3.36,3.95,4.5].map((t,i)=>[t,i%2?knee:
    {...knee,lean:18,nod:16,arm:-12,off:-6,lift:.45,front:-86}])
]);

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
fs.writeFileSync(texPath.replace('.png','_glowmask.png'),encodePNG(256,256,mask));
console.log({used,lit});
