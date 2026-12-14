const fs=require('node:fs'), path=require('node:path'), z=require('node:zlib')
const root='src/main/resources/assets/isekai_life/'
function write(file,data){
  fs.mkdirSync(path.dirname(root+file),{recursive:true})
  fs.writeFileSync(root+file,Buffer.isBuffer(data)?data:JSON.stringify(data,null,2)+'\n')
}
const names={copper_coin:'铜币',silver_coin:'银币',gold_coin:'金币',platinum_coin:'白金币',starter:'启动资金礼盒',guild_cornerstone:'协会基石',guild_module_anchor:'扩建锚点',receptionist_anchor:'接待台',guild_board:'委托板',guild_scroll:'回城卷轴'}
const models=['brick','iron_nugget','gold_nugget','ghast_tear','bundle','chiseled_stone_bricks','polished_andesite','lectern','bookshelf','paper']
const lang=JSON.parse(fs.readFileSync(root+'lang/zh_cn.json','utf8').replace(/^\uFEFF/,''))
Object.entries(names).forEach(([id,name],i)=>{
  const block=i>=5&&i<=8
  lang[(block?'block':'item')+'.isekai_life.'+id]=name
  if(block) write('blockstates/'+id+'.json',{variants:{'':{model:'minecraft:block/'+(i===7?'cartography_table':models[i])}}})
  write('models/item/'+id+'.json',block?{parent:'minecraft:block/'+models[i]}:{parent:'minecraft:item/generated',textures:{layer0:'minecraft:item/'+models[i]}})
})
// Keep translations added by the rest of the mod intact.
const original=fs.readFileSync(root+'lang/zh_cn.json','utf8')
const additions=Object.entries(lang).filter(([k])=>!original.includes(JSON.stringify(k)))
if(additions.length) fs.writeFileSync(root+'lang/zh_cn.json',original.replace('{','{\n'+additions.map(([k,v])=>'  '+JSON.stringify(k)+': '+JSON.stringify(v)+',').join('\n')))
const cat=(...parts)=>Buffer.concat(parts), byte=n=>Buffer.from([n]), short=n=>Buffer.from([n>>8,n]), int=n=>cat(short(n>>16),short(n)), str=s=>cat(short(Buffer.byteLength(s)),Buffer.from(s))
const tag=(type,key,b)=>cat(byte(type),str(key),b), list=(key,type,items)=>tag(9,key,cat(byte(type),int(items.length),...items))
const merchants=['blacksmith','alchemist','tavern','appraisal','arcane_library']
const facilities=['guild_warehouse','training_dojo','eco_greenhouse','war_room']
function room(file,lv,kind,station){
  const main=kind==='hall', dorm=kind==='dorm', w=main?11:9,d=main?11:9,height=4+lv
  const palette=[], blocks=Array(w*d*height).fill(0), tiles=[]
  function set(x,y,z,name,props={}){
    const state=JSON.stringify([name.includes(':')?name:'minecraft:'+name,props])
    if(!palette.includes(state)) palette.push(state)
    blocks[(y*d+z)*w+x]=palette.indexOf(state)
  }
  set(0,0,0,'air')
  for(let x=0;x<w;x++) for(let z=0;z<d;z++){
    const end=x===0||x===w-1, side=z===0||z===d-1, center=w>>1
    set(x,0,z,lv>2?'polished_diorite':'spruce_planks')
    for(let y=1;y<height-1;y++){
      if(!end&&!side) continue
      if(y<=2&&((side&&x===center)||(end&&z===center))) continue
      set(x,y,z,end&&side?'spruce_log':y===2&&(x+z)%2===0?'glass':lv>1?'stone_bricks':'oak_planks')
    }
    set(x,height-1,z,end||side?'dark_oak_planks':(x+z)%4===0?'glowstone':kind==='eco_greenhouse'?'glass':'spruce_planks')
  }
  if(main){
    for(const [i,[x,z]] of [[-10,5],[10,5],[-10,15],[10,15],[0,15]].entries()){
      set(i+2,0,2,'isekai_life:guild_module_anchor')
      tiles.push(cat(...Object.entries({x:i+2,y:0,z:2,dx:x,dz:z,slot_id:i+1,facing:0}).map(([k,v])=>tag(3,k,int(v))),tag(8,'id',str('isekai_life:guild_module_anchor')),byte(0)))
    }
    for(let x=3;x<=7;x++)set(x,1,6,x===5?'isekai_life:receptionist_anchor':'spruce_planks')
    set(2,1,3,'isekai_life:guild_board')
    for(let i=1;i<=lv;i++)set(9,1,i,'bookshelf')
  } else if(dorm){
    for(const x of [1,3,5,7]){
      for(const [z,part] of [[5,'foot'],[6,'head']])set(x,1,z,['','red','blue','cyan','purple'][lv]+'_bed',{part,facing:'south'})
      if(lv>=2&&x!==7)for(let z=5;z<=7;z++)for(let y=1;y<lv+1;y++)set(x+1,y,z,'spruce_planks')
    }
  } else for(let i=0;i<lv;i++)set(2+i*2,1,2,station)
  const states=palette.map(s=>{
    const [id,props]=JSON.parse(s)
    return cat(tag(8,'Name',str(id)),tag(10,'Properties',cat(...Object.entries(props).map(([k,v])=>tag(8,k,str(v))),byte(0))),byte(0))
  })
  if(blocks.length%2)blocks.push(0)
  write('blueprints/guild/'+file+'.blueprint',z.gzipSync(cat(byte(10),str(''),tag(1,'version',byte(1)),tag(3,'mcversion',int(3465)),tag(2,'size_x',short(w)),tag(2,'size_y',short(height)),tag(2,'size_z',short(d)),list('palette',10,states),tag(11,'blocks',cat(int(blocks.length/2),...blocks.map(short))),list('tile_entities',10,tiles),list('entities',10,[]),list('required_mods',8,[str('isekai_life')]),byte(0))))
}
for(let i=1;i<=5;i++)room('main_hall/hall_lv'+i,i,'hall')
for(let i=1;i<=4;i++)room('dormitory/dorm_lv'+i,i,'dorm')
;[...merchants,...facilities].forEach((kind,j)=>{
  for(let i=1;i<=3;i++)room((j<5?'merchants':'facilities')+'/'+kind+'/lv'+i,i,kind,['smithing_table','cauldron','hay_block','cartography_table','bookshelf','barrel','target','moss_block','fletching_table'][j])
})
