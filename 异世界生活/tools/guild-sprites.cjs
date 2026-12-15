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

 const pixels=Buffer.alloc((w*4+1)*h)
 function box(x,y,a,b,c){for(let j=y;j<y+b;j++)for(let i=x;i<x+a;i++)pixels.writeUInt32BE(c*256+255,j*(w*4+1)+1+i*4)}
 paint(box)
 fs.writeFileSync(dir+name+'.png',Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',Buffer.concat([int(w),int(h),Buffer.from([8,6,0,0,0])])),chunk('IDAT',z.deflateSync(pixels)),chunk('IEND',Buffer.alloc(0))]))
}
fs.mkdirSync(dir+'../entity/companions/',{recursive:true})

const palette={o:0x261e30,s:0x465270,t:0x754235,b:0xad6341,c:0xe08c57,g:0xeeb654,y:0xffe6a3,w:0xfff8e6,
    i:0x9fcee7,d:0x294269,l:0x588ec1,a:0x34cdc3,h:0xacfff0,p:0x733ba0,v:0xc778e9,r:0xb43244,f:0xff6d59}
function sprite(id,draw){
 png('../item/'+id,16,16,b=>{
   const rect=(x,y,w,h,key)=>b(x,y,w,h,palette[key])
   function row(x,y,pattern){[...pattern].forEach((k,i)=>{if(k!=='.')rect(x+i,y,1,1,k)})}
   draw(rect,row)
 })
 const anchor=id.endsWith('_anchor')
 const model=anchor?{parent:'isekai_life:block/'+id}:{parent:'minecraft:item/'+(id==='guild_blade'?'handheld':'generated'),textures:{layer0:'isekai_life:item/'+id}}
 const write=(f,m)=>fs.writeFileSync(dir+'../../'+f+'.json',JSON.stringify(m,null,2)+'\n')
 write('models/item/'+id,model)
 if(anchor){
   write('models/block/'+id,{parent:'minecraft:block/cube_all',textures:{all:'isekai_life:item/'+id}})
   write('blockstates/'+id,{variants:{'':{model:'isekai_life:block/'+id}}})
 }
}
for(const [metal,pal,seal] of [
 ['copper','tbcgy',['..x..','.xxx.','xx.xx','.xxx.','..x..']],
 ['silver','dsliw',['.xxx.','x...x','x.x.x','x...x','.xxx.']],
 ['gold','tbgyw',['..x..','..x..','xxxxx','..x..','..x..']],
 ['platinum','dlaiw',['..x..','.x.x.','x.x.x','.x.x.','..x..']]
])sprite(metal+'_coin',(b,row)=>{
 for(let y=0;y<16;y++)for(let x=0;x<16;x++){
  const r=Math.hypot(x-7,y-7),lit=x+y<13
  if(r<=7 || Math.hypot(x-8,y-8)<=7)
   b(x,y,1,1,r>6.3?'o':r>5.3?pal[lit?4:1]:r>4.4?pal[lit?2:3]:r>3.5?pal[0]:pal[lit?1:2])
 }
 seal.forEach((s,y)=>row(5,y+5,s.replaceAll('x',pal[4])))
 row(3,3,pal[4]+pal[4])
})
const art={
 starter:['....oo..oo','...oygoocgo','...obcggcto','....otbbto','...oogyygoo','..ogtbbbbgyo','.ogcyccccbto','ogyccgyggcbo','ogccygbgccbo','ogccgggycbbo','ogbcgbgycbto','otbbgyggbto.','.ottbbbtto..','..ooooooo...'],
 guild_blade:['.............ooo','............owio','...........owilo','..........owilo','.........owilo','........owilo','...oo..owilo','...oyoowilo','...oggioio','....oghaooo','....ogddgyyo','...ogotoooo','..ogto','oogto','oygo','ooo'],
 guild_charm:['.oo.......oo','.ogo.....ogo','..oyo...ogo.','...ogo.oyo..','....ogygo...','...ooygyoo..','..ogyldlygo.','.oydlhhldgo.','ogdahwwhadgo','.ogdahhadgo.','..ogdaadgo..','...ogddgo...','....oygo....','.....oo.....'],
 guild_scroll:['..oooooooooo','.owyyyyyygogo','.oyggggggbogo','.obyyyyyygto','..owgtttgyo.','..oyyyyyygo.','..ogddddddo.','..odliygldo.','..oygllggy o.'.replace(' ',''),'..owydgdgyo.','.ooogdydgoo.','ogyggdydgggo','ogyyyyyyybgo','.oooooooooo.'],
 appraisal_voucher:['.oooooooooooo.','oywwwwwwwwyygo','owggggggggggbo','owgyyyyyyyygbo','oygbbbbyyyygbo','.oyyyyyrrrygo.','oygbbbrffrrgbo','oygyyyrgyrrgbo','oyggggtrrrtgbo','ogygggrbbrggbo','.ooooorrooroo.','.....oro.ro...'],
 unidentified_relic:['..oooooooooo..','.osliisssilso.','oslbbccccbbiso','oibctbbttbciso','olbbtbbttbbllo','ossllliilllsso','ottttsggstttto','olbbsgyygsbilo','olcbtsgotbcilo','olcbttbbtbcilo','olbbttbbtbbllo','osslllllllisso','.oooooooooooo.'],
 monster_core:['.....oo.....','....ovpo....','...ovwvio...','..opihvvpo..','.opvhwwivpo.','opvhiwhavpdo','odpvhhavppdo','odpvaavppddo','.odpvvppddo.','..odpppddo..','...odppdo...','....oddo....','.....oo.....'],
 rare_catalyst:['....oooo....','...ogyygo...','...otbbto...','...owiiio...','....oilo....','...owido....','..owllido...','.owihhaaldo.','oihahgyahlso','olhhgygaaldo','olaaagaaaddo','odlaaahadddo','.odlllllddo.','..oooooooo..']
}
for(const [id,rows] of Object.entries(art))sprite(id,(b,row)=>{
 const x=Math.floor((16-Math.max(...rows.map(r=>r.length)))/2)
 rows.forEach((s,i)=>row(x,Math.floor((16-rows.length)/2)+i,s))
})
for(const id of ['guild_module_anchor','receptionist_anchor'])sprite(id,(b,row)=>{
 const stone=id.startsWith('guild')
 b(0,0,16,16,'o');b(1,1,14,14,stone?'s':'t');b(2,2,12,12,stone?'d':'b')
 b(3,3,10,10,stone?'s':'t')
 for(const x of [1,13])for(const y of [1,13]){b(x,y,2,2,'g');b(x,y,1,1,'w')}
 const emblem=stone?['...yy...','..gaag..','.ga..ag.','ga.hh.ag','ga.hh.ag','.ga..ag.','..gaag..','...gg...']:
 ['ww....ww','wyy..yyw','wyyggyww','wbgwgybw','wygyygyw','wbgyygbw','wyyggyww','.yy..yy.']
 emblem.forEach((s,i)=>row(4,4+i,s))
})
// A 64x64 player atlas. Independent limb faces and head overlays.
const dark=0x292332,boot=0x422d33
for(const [i,hair,skin,coat,shade,trim,eye] of [
 [0,0x552c2c,0xd4936c,0x657997,0x374568,0xf7bf62,0x55bdc4],
 [1,0x7c412b,0xf2bd88,0x468366,0x24453b,0xd7bd7a,0x4b8c70],
 [2,0xcfc3e9,0xf7c5af,0x664696,0x332854,0x6ce1ec,0xb164e8],
 [3,0x433345,0xb67051,0xf2e4ca,0xb89988,0xdeaa43,0x2ba29b]
])png('../entity/companions/generic_'+i,64,64,b=>{
 b(0,0,32,16,hair);b(8,9,8,7,skin);b(8,9,8,1,hair);b(9,10,3,1,hair)
 for(const x of [9,13]){b(x,12,2,1,0xfff8ed);b(x+(x===9?1:0),12,1,2,eye);b(x,11,2,1,dark)}
 b(11,14,2,1,0xa7534c)
 b(16,16,24,16,shade);b(20,20,8,12,coat);b(32,20,8,12,coat)
 b(20,20,8,1,trim);b(23,20,2,2,skin);b(16,28,24,2,boot);b(23,28,2,2,trim)
 for(const [x,y] of [[0,16],[16,48]]){b(x,y,16,16,shade);b(x+4,y+4,4,7,coat);b(x,y+10,16,6,boot);b(x,y+11,16,1,trim);b(x,y+15,16,1,dark)}
 for(const [x,y] of [[40,16],[32,48]]){b(x,y,16,16,coat);b(x,y+4,16,2,shade);b(x,y+6,16,1,trim);b(x,y+13,16,3,skin);b(x,y+11,16,2,boot)}
 if(i===0){
  b(32,0,32,10,coat);b(32,9,32,1,trim);b(40,10,1,5,shade);b(47,10,1,5,shade)
  for(let j=0;j<3;j++){b(20+j,22+j,8-2*j,1,shade);b(21+j,22+j,6-2*j,1,trim)}
 }else if(i===1){
  b(32,0,32,10,shade);b(40,9,8,1,coat);b(40,10,1,6,coat);b(47,10,1,6,coat);b(40,14,8,2,shade)
  for(let j=0;j<8;j++)b(20+j,21+j,1,2,boot)
  b(23,24,2,2,trim)
 }else if(i===2){
  b(32,0,32,9,shade);b(32,9,32,1,trim);b(43,9,2,2,eye);b(23,22,2,6,shade)
  for(let j=0;j<3;j++){b(20+j,21+j,1,2,trim);b(27-j,21+j,1,2,trim)}
  b(23,24,2,2,trim);b(32,21,8,9,shade);b(35,23,2,5,trim)
 }else{
  b(32,0,32,10,coat);b(32,9,32,1,trim);b(43,8,2,3,trim)
  b(21,20,1,12,trim);b(26,20,1,12,trim);b(23,23,2,4,eye);b(22,24,4,1,eye)
 }
})
