const fs=require('node:fs'),z=require('node:zlib')
const dir='src/main/resources/assets/isekai_life/textures/item/'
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

const colors={o:0x271e3b,p:0x764194,v:0xd68edd,w:0xfff9ea,g:0xf4bf56,a:0x6cdeff,b:0x476fc3,r:0xd63371,h:0xff94bf,t:0x4f395a}
function sprite(name,rows){png(name,16,16,box=>rows.forEach((row,y)=>[...row].forEach((c,x)=>{if(colors[c])box(x,y,1,1,colors[c])})))}
sprite('crown_of_permafrost',[
'','o..............o','owo....oo....owo','owao..owwo..oawo','oawao.oaa o.oawao'.replace(' ',''),'.owaboowwoobawo.','o.awboaawaobwa.o','owoaboawwaobao wo'.replace(' ',''),'.oawbaabbaabwao.','..oabwwaawwbao..','...owabwwbawo...','...obbaaaabbo...','....oooabbooo...','.......oo.......'])
sprite('true_delusion',[
'..o..........o..','..wo..w...w.ow..','o.wo.o....o.ow.o','owwo.wo..ow.owwo','.oawowo..owowao.','..oawwo..owwao..','...oawo..owao...','...owao..oawo...','..v.owo..owo.v..','.vwv.oovvoo.vwv.','..v.owvwwvwo.v..','...oavwvvwvao...','....ooavvaoo....','......oooo......'])
sprite('bewitching_venom',[
'.......oo.......','......owgo......','.....ogppgo.....','......ohro......','.....owhpro.....','....owhhrrpo....','...owhhrrrrpo...','..owhhrrrrrppo..','..ohhrrrvrrppo..','..ohrrrrwvrppo..','..orrrrvrrpppo..','...orrrrppppo...','....oppppppo....','.....oogg oo.....'.replace(' ',''),'.......oo.......'])
for(let n=0;n<=10;n++){
 let rows=['....ooooo.......','...owwwggo......','..owggggggo.....','..oggooogggo....','..ooo...oggo....','.........oggo...','.........oggo...','.........oggo...','........ogggo...','.......oggggo...','..oo..oggggo....','.owwooggggo.....','.owggggggo......','..ooggggo.......','....oooo........']
 rows=rows.map(r=>r.replaceAll('g',n>6?'g':n>3?'v':n?'r':'t'))
 for(let i=0;i<n;i++){let y=14-i;rows[y]=rows[y].slice(0,14)+'w'}
 sprite('cat_lives_'+n,rows)
}
