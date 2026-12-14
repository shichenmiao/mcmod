const fs=require('node:fs'),z=require('node:zlib')
const dir='src/main/resources/assets/isekai_life/textures/guild/'
fs.mkdirSync(dir,{recursive:true})
const int=n=>{let b=Buffer.alloc(4);b.writeUInt32BE(n>>>0);return b}
function chunk(type,data){
 const b=Buffer.concat([Buffer.from(type),data])
 let crc=-1
 for(const byte of b){crc^=byte;for(let i=0;i<8;i++)crc=(crc>>>1)^((crc&1)?0xedb88320:0)}
 return Buffer.concat([int(data.length),b,int(~crc)])
}
function png(name,w,h,paint){
 if(w===48){
   const [base,mood]=[name.slice(0,10),name.slice(11)]
   const folder='../gui/portraits/receptionist/'+base+'/'
   fs.mkdirSync(dir+folder,{recursive:true})
   const scale=n=>Math.round(n*128/48)
   png(folder+mood,128,128,b=>paint((x,y,a,h,c)=>b(scale(x),scale(y),scale(x+a)-scale(x),scale(y+h)-scale(y),c)))
 }
 const pixels=Buffer.alloc((w*4+1)*h)
 function box(x,y,a,b,c){for(let j=y;j<y+b;j++)for(let i=x;i<x+a;i++)pixels.writeUInt32BE(c*256+255,j*(w*4+1)+1+i*4)}
 paint(box)
 fs.writeFileSync(dir+name+'.png',Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',Buffer.concat([int(w),int(h),Buffer.from([8,6,0,0,0])])),chunk('IDAT',z.deflateSync(pixels)),chunk('IEND',Buffer.alloc(0))]))
}
fs.mkdirSync(dir+'../entity/companions/',{recursive:true})
const cast=[
 ['mikasaoka',0x714343,0xe6ddc1,0x80cda0],
 ['qishuang',0xcbebfa,0x285580,0x91fcff],
 ['noah',0x382534,0x461528,0xed3333],
 ['lan_xinghai',0x2a325c,0x347990,0xf5e3af],
 ['shichen_clone',0x211b28,0x423355,0xffad41]
]
for(const [id,hairColor,coat,trim] of cast)png('../entity/companions/'+id,64,64,b=>{
 b(0,0,32,16,hairColor);b(9,10,6,6,0xf2c198);b(10,10,3,1,hairColor)
 for(const x of [9,13]){b(x,12,2,1,0x271929);b(x,13,1,1,trim)}
 b(11,14,2,1,0xb8706b);b(14,10,2,1,trim)
 b(0,16,56,16,coat);b(16,48,32,16,coat)
 for(const [x,y] of [[0,16],[16,48]]){b(x,y+11,16,5,0x221f2d);b(x,y+11,16,1,trim)}
 for(const [x,y] of [[40,16],[32,48]]){b(x,y+13,16,3,0xf2c198);b(x,y+12,16,1,trim)}
 b(16,28,24,2,0x231926);b(23,28,2,2,trim);b(20,20,8,1,trim)
 for(let i=0;i<7;i++)b(id==='shichen_clone'?20+i:23,21+i,2,1,trim)
 if(id==='noah')b(22,23,4,2,trim)
})
require("./guild-models.cjs")(png)
const hair=0x653846,light=0xaf5860,skin=0xf6c39b,gold=0xf5bf53,white=0xffefcc,ink=0x291e32
for(const [level,cloth] of [[1,0x216668],[3,0x354c96],[5,0x882f58]]){
 const base='outfit_lv'+level
 png(base,64,64,b=>{
  b(0,0,32,16,hair);b(9,10,6,6,skin);b(9,12,2,1,ink);b(13,12,2,1,ink);b(11,14,2,1,light);b(9,10,3,1,hair);b(8,10,1,2,gold)
  b(0,16,56,16,cloth);b(16,48,32,16,cloth);b(0,29,16,3,ink);b(16,61,16,3,ink)
  b(40,29,16,3,skin);b(32,61,16,3,skin);b(20,20,8,2,white);b(23,22,2,8,white);b(16,28,24,2,ink);b(23,28,2,2,gold)
  for(let i=0;i<level;i++)b(21+i,24,1,1,gold)
 })
 for(const mood of ['normal','smile','surprised','worried','serious'])png(base+'_'+mood,48,48,b=>{
  b(10,5,28,36,ink);b(7,13,34,28,ink);b(9,11,30,29,hair);b(12,5,24,9,hair);b(16,3,16,4,hair)
  b(14,13,20,18,skin);b(17,30,14,3,skin);b(21,32,6,4,skin)
  b(11,8,26,7,hair);b(13,14,7,4,hair);b(20,14,4,2,hair);b(31,14,4,5,hair);b(15,7,13,2,light);b(12,10,6,2,light)
  for(const x of [17,27]){
   b(x,21,5,2,ink)
   if(mood!=='smile'){b(x+1,22,3,mood==='surprised'?5:4,0x20535b);b(x+1,22,1,2,white)}
   b(x-1,26,4,1,0xef917c)
   if(mood==='worried'||mood==='serious')b(x+((x===17)===(mood==='serious')?3:0),19,2,1,ink)
  }
  b(23,28,3,mood==='surprised'?3:1,light)
  if(mood==='smile'){b(22,27,1,1,light);b(26,27,1,1,light)}
  b(34,13,5,2,gold);b(35,11,2,6,white)
  b(10,36,28,12,cloth);b(6,40,36,8,cloth);b(14,35,7,3,white);b(27,35,7,3,white);b(19,38,10,3,white)
  b(21,40,6,5,gold);b(23,41,2,3,cloth)
  for(let i=0;i<level;i++)b(9+i*2,44,1,2,gold)
 })
}
