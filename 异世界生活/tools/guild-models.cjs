// Original pixel textures and vanilla block models. Called by guild-portraits.cjs.
const fs=require('node:fs'), path=require('node:path')
module.exports=function generate(png){
 const root='src/main/resources/assets/isekai_life/'
 const write=(file,data)=>{
   fs.mkdirSync(path.dirname(root+file),{recursive:true})
   fs.writeFileSync(root+file+'.json',JSON.stringify(data,null,2)+'\n')
 }
 const tex=id=>'isekai_life:block/'+id
 const texture=(name,n,paint)=>png('../block/'+name,n,n,paint)
 const noise=(x,y)=>(x*27+y*53+x*y*17)%13
 const gold=0xf2bf58,edge=0x683923,ink=0x291e23
 function crest(b,x,y){
   for(let i=-5;i<=5;i++){
     const r=5-Math.abs(i)
     b(x-r,y+i,2*r+1,1,gold)
     if(r>1)b(x-r+1,y+i,2*r-1,1,0x183945)
   }
   b(x,y-3,1,7,0xd6fff6);b(x-2,y,5,1,0x55e4cf);b(x,y,1,1,0xffffff)
 }
 png('../item/isekai_ledger',16,16,b=>{
   const palette={k:0x172138,g:0xfac561,h:0xffefad,m:0x738da9,s:0xb5d4e0,b:0x25436a,d:0x182e50,t:0x07b2ca,c:0x6ffaff,w:0xffffff}
   const pixels=[
     '..kkkkkkkkkkkk..','.khhhhhgggggggk.','kgssssssssssssgk','kgsbbhbbbbbbbmgk',
     'kgmbhghbddddbmgk','kgmhgcghbsssbmgk','kgmbhghbddddbmgk','kgmbbhbbbbbbbmgk',
     'kgmddddddddgbmgk','kgmbsssssbgcgmgk','kgmdddddbgwctggk','kgmbbbbbbbgtgmgk',
     'kgmmmmmmmmmgmmgk','.kggggggggggggk.','..kkkkkkkkkkkk..'
   ]
   if(pixels.some(row=>row.length!==16))throw Error('Expected 16 pixels per credential row')
   pixels.forEach((row,y)=>[...row].forEach((p,x)=>{if(palette[p])b(x,y+1,1,1,palette[p])}))
 })
 texture('guild_board',64,b=>{
   for(let x=0;x<64;x++)for(let y=0;y<64;y++){
     const n=noise(x,y)
     b(x,y,1,1,n<2?0x4b2b21:n<6?0x653927:0x72442e)
   }
   for(let i=0;i<5;i++){
     const c=[ink,0xaf6933,0x854727,0x703b23,0x311e18][i]
     b(i,i,64-2*i,1,c);b(i,63-i,64-2*i,1,c);b(i,i,1,64-2*i,c);b(63-i,i,1,64-2*i,c)
   }
   for(const x of [2,60])for(const y of [2,60])b(x,y,2,2,gold)
   function note(x,y,w,h,color){
     b(x+1,y+1,w,h,ink);b(x,y,w,h,color)
     b(x+2,y+3,w-4,2,edge)
     for(let j=7;j<h-2;j+=3)b(x+2,y+j,w-5-noise(x,j)%4,1,0xa36d43)
     b(x+w-4,y+h-3,4,3,0xb99361)
     b(x+(w>>1)-1,y-1,3,3,0xab2524);b(x+(w>>1),y-1,1,1,0xffaa74)
   }
   note(7,9,15,21,0xffe0a1);note(25,16,14,17,0xb0cabc);note(42,8,14,18,0xf2b981)
   note(10,36,18,19,0xe3c58a);note(33,38,12,16,0xf1ab87);note(46,30,11,20,0xffe3b9)
   crest(b,32,8)
 })
 texture('guild_oak',16,b=>{
   for(let x=0;x<16;x++)for(let y=0;y<16;y++)b(x,y,1,1,y%5===0?0x42281f:noise(x,y)<4?0x88512f:0x693822)
 })
 texture('guild_cornerstone',16,b=>{
   for(let x=0;x<16;x++)for(let y=0;y<16;y++)b(x,y,1,1,noise(x,y)<4?0x455467:0x354457)
   b(0,0,16,1,0x79849a);b(0,15,16,1,0x222d3c)
   for(const x of [1,14])b(x,1,1,14,0x99703b)
   crest(b,8,8)
 })
 texture('guild_gold',16,b=>{
   for(let y=0;y<16;y++)b(0,y,16,1,y<3?0xffe39a:y<10?gold:y<13?0xc58232:0x804725)
 })
 texture('guild_crystal',16,b=>{
   for(let x=0;x<16;x++)for(let y=0;y<16;y++)
     b(x,y,1,1,x<2||y<2?0xd5fffb:x+y<12?0x89fafa:x<8?0x33dfd9:y>x?0x159fae:0x216689)
   b(5,3,1,7,0xeaffff);b(3,5,5,1,0xffffff)
 })
 const cube=(from,to,texture,uv=[0,0,16,16])=>({from,to,faces:Object.fromEntries(
   ['up','down','west','east','north','south'].map(side=>[side,{texture:'#'+texture,uv}]))})
 const elements=[
   cube([0,0,0],[16,2,16],'stone',[0,12,16,16]),
   cube([.5,2,.5],[15.5,3,15.5],'gold'),
   cube([1,3,1],[15,10,15],'stone'),
   cube([.5,10,.5],[15.5,11,15.5],'gold'),
   cube([2,11,2],[14,12,14],'stone',[0,0,16,2]),
   cube([5,12,5],[11,13,11],'gold'),
   {...cube([6,12,6],[10,16,10],'crystal'),shade:false,rotation:{axis:'y',angle:45,origin:[8,12,8]}}
 ]
 for(const x of [1,13])for(const z of [1,13])elements.push(cube([x,3,z],[x+2,12,z+2],'gold'))
 write('models/block/guild_cornerstone',{parent:'minecraft:block/block',textures:{particle:tex('guild_cornerstone'),stone:tex('guild_cornerstone'),gold:tex('guild_gold'),crystal:tex('guild_crystal')},elements})
 write('blockstates/guild_cornerstone',{variants:{'':{model:tex('guild_cornerstone')}}})
 write('models/item/guild_cornerstone',{parent:tex('guild_cornerstone')})
 const variants={}
 for(const right of [false,true])for(const top of [false,true]){
   const name='guild_board_'+(top?'upper':'lower')+'_'+(right?'right':'left')
   const slab=cube([0,0,14],[16,16,16],'wood')
   const u=right?8:0,v=top?0:8
   slab.faces.north={texture:'#board',uv:[u,v,u+8,v+8]}
   const elements=[slab]
   const x=right?0:14,y=top?14:0
   elements.push(cube([x,0,13],[x+2,16,14],'wood'),cube([0,y,13],[16,y+2,14],'wood'),
                 cube([x+.25,y+.25,12.75],[x+1.75,y+1.75,13],'gold'))
   write('models/block/'+name,{parent:'minecraft:block/block',textures:{particle:tex('guild_oak'),wood:tex('guild_oak'),board:tex('guild_board'),gold:tex('guild_gold')},elements})
   for(const [i,facing] of ['north','east','south','west'].entries())
     variants['facing='+facing+',right='+right+',top='+top]={model:tex(name),y:i*90}
 }
 write('blockstates/guild_board',{variants})
 write('models/item/guild_board',{parent:'minecraft:item/generated',textures:{layer0:tex('guild_board')}})
}
