const fs=require('node:fs'), path=require('node:path'), z=require('node:zlib')
const root='src/main/resources/assets/isekai_life/'
function write(file,data){
  const dest=path.resolve(root,file)
  if(file.endsWith('.blueprint')&&!process.argv.includes('--force')){
    const locked=fs.existsSync(path.join(path.dirname(dest),'custom.lock'))
    const large=fs.existsSync(dest)&&fs.statSync(dest).size>4096
    if(locked||large){
      console.log('保留人工蓝图',file,locked?'custom.lock':'超过 4 KB')
      return
    }
  }
  fs.mkdirSync(path.dirname(root+file),{recursive:true})
  fs.writeFileSync(root+file,Buffer.isBuffer(data)?data:JSON.stringify(data,null,2)+'\n')
}
const names={copper_coin:'铜币',silver_coin:'银币',gold_coin:'金币',platinum_coin:'白金币',starter:'启动资金礼盒',guild_cornerstone:'协会基石',guild_module_anchor:'扩建锚点',receptionist_anchor:'接待台',guild_board:'委托板',guild_scroll:'回城卷轴'}
const models=['brick','iron_nugget','gold_nugget','ghast_tear','bundle','chiseled_stone_bricks','polished_andesite','lectern','bookshelf','paper']
const lang=JSON.parse(fs.readFileSync(root+'lang/zh_cn.json','utf8').replace(/^\uFEFF/,''))
Object.entries(names).forEach(([id,name],i)=>{
  const block=i>=5&&i<=8
  if(i===5||i===8)return // custom geometry in guild-models.cjs
  lang[(block?'block':'item')+'.isekai_life.'+id]=name
  if(fs.existsSync(root+"textures/item/"+id+".png"))return
  if(block) write('blockstates/'+id+'.json',{variants:{'':{model:'minecraft:block/'+(i===7?'cartography_table':models[i])}}})
  write('models/item/'+id+'.json',block?{parent:'minecraft:block/'+models[i]}:{parent:'minecraft:item/generated',textures:{layer0:'minecraft:item/'+models[i]}})
})
// Keep translations added by the rest of the mod intact.
const original=fs.readFileSync(root+'lang/zh_cn.json','utf8')
const additions=Object.entries(lang).filter(([k])=>!original.includes(JSON.stringify(k)))
if(additions.length&&original.trim()==='{}') write('lang/zh_cn.json',lang)
else if(additions.length) fs.writeFileSync(root+'lang/zh_cn.json',original.replace('{','{\n'+additions.map(([k,v])=>'  '+JSON.stringify(k)+': '+JSON.stringify(v)+',').join('\n')))
const cat=(...parts)=>Buffer.concat(parts), byte=n=>Buffer.from([n]), short=n=>Buffer.from([n>>8,n]), int=n=>cat(short(n>>16),short(n)), str=s=>cat(short(Buffer.byteLength(s)),Buffer.from(s))
const tag=(type,key,b)=>cat(byte(type),str(key),b), list=(key,type,items)=>tag(9,key,cat(byte(type),int(items.length),...items))
const merchants=['blacksmith','alchemist','tavern','appraisal','arcane_library']
const facilities=['guild_warehouse','training_dojo','eco_greenhouse','war_room']
// Hall coordinates are local. Keep the entryOffset aisles clear above the inlaid floor.
function buildHall(lv,set,lantern,stool,table,barrel,shelf){
  const high=lv>=3, royal=lv>=4, e=high?10:lv+5
  const timber=high?'stripped_dark_oak_log':'stripped_spruce_log'
  const stone=high?'deepslate_bricks':'stone_bricks'
  const accent=royal?'gilded_blackstone':'chiseled_stone_bricks'
  const roof=high?'deepslate_tile_stairs':'spruce_stairs'
  const crest=high?'blue':'red'
  const post=(x,z,start,end,name=timber)=>{
    for(let y=start;y<=end;y++)set(x,y,z,name)
  }
  const bracket=(x,y,z,facing,name='dark_oak_stairs')=>set(x,y,z,name,{half:'top',facing})

  for(let x=0;x<=16;x++)for(let z=0;z<=16;z++){
    const side=x===0||x===16, end=z===0||z===16
    const rise=Math.min(x,16-x), peak=e+rise
    let floor=(x+z)%4===0?'dark_oak_planks':'spruce_planks'
    if(side||end||z===9||z===12)floor=stone
    if(z<=5&&x>=7&&x<=10)floor=x===7||x===10?(royal?'gold_block':'yellow_terracotta'):crest+'_wool'
    set(x,0,z,floor)
    if(side||end){
      const n=side?z:x, door=side?10:8
      const pier=[0,4,7,10,13,16].includes(n)||n===door-1||n===door+2
      const axis=side?'z':'x'
      for(let y=1;y<peak;y++){
        if(n===door||n===door+1){
          if(y<=3)continue
          if(y===4){
            bracket(x,y,z,side?(n===door?'north':'south'):(n===door?'west':'east'),'stone_brick_stairs')
            continue
          }
        }
        if(y===5||y===e-1||y===e+2)set(x,y,z,timber,{axis})
        else if(y===1)set(x,y,z,pier?accent:stone)
        else if(pier||!side&&y>=e&&Math.abs(x-8)===peak-y)set(x,y,z,timber)
        else if((y>=2&&y<=3||high&&y>=6&&y<=8)&&!(x===0&&(z===3||z===4))){
          const glass=high?(y===3||y===8?'yellow':'light_blue')+'_stained_glass_pane':'glass_pane'
          set(x,y,z,glass,side?{north:'true',south:'true'}:{east:'true',west:'true'})
        }else set(x,y,z,high?(royal?'calcite':'white_terracotta'):'oak_planks')
      }
      if(!side&&Math.abs(x-8)<=(high?2:1)){
        const h=peak-1
        for(let y=e+3;y<h;y++)set(x,y,z,high?(x===8?'yellow':'blue')+'_stained_glass':'glass')
      }
    }
    if(x===8)set(x,peak,z,royal?'polished_blackstone_bricks':'dark_oak_log',royal?{}:{axis:'z'})
    else set(x,peak,z,end?'dark_oak_stairs':roof,{facing:x<8?'east':'west'})
  }

  // Recessed porch, transverse arches and paired entry standards.
  for(const z of [1,15]){
    for(let x=1;x<16;x++)set(x,5,z,timber,{axis:'x'})
    for(const x of [7,10]){
      post(x,z,1,4)
      set(x,1,z,accent)
      bracket(x,4,z===1?2:14,z===1?'north':'south')
      lantern(x,3,z===1?2:14)
      set(x,5,z===1?0:16,accent)
    }
    for(const x of [8,9])bracket(x,4,z,x===8?'west':'east','stone_brick_stairs')
    for(const x of [5,12]){
      set(x,1,z,'spruce_planks')
      set(x,1,z===1?2:14,'spruce_trapdoor',{open:'true',facing:z===1?'south':'north'})
      set(x,2,z,'oak_leaves',{persistent:'true'})
      if(lv>=2)set(x,3,z,crest+'_banner',{rotation:z===1?'0':'8'})
    }
    for(const x of [2,14])bracket(x,4,z,z===1?'north':'south')
  }
  for(const x of [1,15]){
    for(const z of [9,12]){
      if(x===1&&z===9&&high)continue
      post(x,z,1,4)
      set(x,1,z,accent)
    }
    for(const z of [10,11]){
      set(x,5,z,timber,{axis:'z'})
      bracket(x,4,z,z===10?'north':'south')
    }
  }

  for(let x=6;x<=10;x++){
    set(x,1,6,x===8?'isekai_life:receptionist_anchor':'dark_oak_slab',x===8?{}:{type:'top'})
    if(x===6||x===10){
      set(x,1,7,'barrel',{facing:'up'})
      set(x,2,7,'lantern')
      shelf(x,9)
      if(lv>=2)set(x,3,9,crest+'_banner',{rotation:'8'})
    }
  }
  set(7,1,9,'lectern',{facing:'north'})
  for(let i=0;i<4;i++){
    const z=4-i%2,y=1+(i>>1)
    set(0,y,z,timber)
    set(1,y,z,'isekai_life:guild_board',{facing:'east',right:String(i%2===1),top:String(i>=2)})
  }
  bracket(1,4,3,'west')
  lantern(1,3,3)
  stool(high?3:4,3,'east')
  barrel(1,2)
  table(13,3)
  stool(12,3,'west')
  stool(14,3,'east')
  set(1,1,14,'crafting_table')
  barrel(2,14)
  if(lv>=2){
    table(4,high?14:13)
    stool(3,high?14:13,'west')
    stool(5,high?14:13,'east')
    shelf(1,13)
    set(14,1,7,'cartography_table')
    barrel(15,7)
  }

  // Hearth and masonry flue, penetrating the east roof slope.
  post(14,14,1,e+4,'bricks')
  set(14,e+5,14,'stone_brick_slab')
  for(const x of [13,15])post(x,13,1,3,'stone_bricks')
  set(14,1,13,'campfire',{lit:'false',facing:'north'})
  set(14,1,12,'iron_bars',{west:'true',east:'true'})
  set(14,3,13,'chiseled_stone_bricks')
  set(14,4,13,'bricks')
  for(const z of [3,8,13]){
    for(let x=1;x<16;x++)set(x,e-1,z,timber,{axis:'x'})
    for(const x of [3,13]){
      if(!high)post(x,z,5,e-2,'chain')
      lantern(x,4,z)
    }
  }
  if(lv>=2){
    // Bracketed entrance canopy with a contrasting keystone and clerestory.
    for(const x of [7,10]){
      set(x,6,0,timber)
      set(x,7,0,accent)
      set(x,8,0,roof,{facing:x===7?'east':'west'})
    }
    for(const x of [8,9]){
      set(x,6,0,high?'blue_stained_glass':'glass')
      set(x,7,0,high?'yellow_stained_glass':'glass')
      set(x,8,0,timber,{axis:'x'})
      set(x,9,0,roof,{facing:x===8?'east':'west'})
    }
  }
  if(!high)return
  // U-shaped gallery. Ascend north from the west aisle onto the landing above the board.
  for(let x=1;x<=15;x++)for(let z=1;z<=15;z++){
    if(x<=3||x>=13||z>=13)set(x,5,z,'dark_oak_planks')
    if((x===3||x===13)&&z<13||z===13&&x>=3&&x<=13){
      const corner=z===13&&(x===3||x===13)
      set(x,6,z,'dark_oak_fence',corner?{north:'true',[x===3?'east':'west']:'true'}:
        z===13?{east:'true',west:'true'}:{north:'true',south:'true'})
    }
  }
  for(let i=0;i<5;i++){
    set(1,5,9-i,'air')
    set(1,1+i,9-i,'spruce_stairs',{facing:'north'})
    if(i>0)set(1,i,9-i,timber)
  }
  for(const x of [4,12])for(const z of [3,13]){
    post(x,z,1,8)
    for(const y of [1,5,8])set(x,y,z,accent)
    bracket(x<8?5:11,8,z,x<8?'west':'east')
  }
  post(8,8,8,e+7,'chain')
  for(let i=-2;i<=2;i++){
    set(8+i,7,8,'dark_oak_log',{axis:'x'})
    set(8,7,8+i,'dark_oak_log',{axis:'z'})
  }
  set(8,7,8,royal?'gold_block':'chiseled_stone_bricks')
  for(const [x,z] of [[6,8],[10,8],[8,6],[8,10],[8,8]]){
    set(x,6,z,'chain')
    lantern(x,5,z)
  }
  if(!royal)return
  for(const z of [2,3,4,6,7,8])post(15,z,6,7,'bookshelf')
  set(15,6,5,'lectern',{facing:'west'})
  for(const x of [5,11]){
    set(x,6,14,'chiseled_deepslate')
    set(x,7,14,'lantern')
    set(x,10,0,'gilded_blackstone')
  }
  if(lv!==5)return
  set(8,6,15,'enchanting_table')
  for(const x of [6,10]){
    set(x,6,15,'amethyst_block')
    set(x,7,15,'amethyst_cluster',{facing:'up'})
    set(x,7,13,'yellow_banner',{rotation:'8'})
  }
  // Four luminous faces below a stepped spire.
  for(let x=6;x<=10;x++)for(let z=6;z<=10;z++){
    const r=Math.max(Math.abs(x-8),Math.abs(z-8))
    if(r===2){
      const corner=x!==8&&z!==8&&Math.abs(x-8)===Math.abs(z-8)
      post(x,z,16,19,corner?timber:'yellow_stained_glass')
      set(x,17,z,corner?accent:'glowstone')
    }
    set(x,22-r,z,r===0?'gold_block':'deepslate_tiles')
  }
  set(8,23,8,'lightning_rod',{facing:'up'})
}

function room(file,lv,kind,station){
  const main=kind==='hall', dorm=kind==='dorm', w=main?17:dorm?15:9,d=w,height=main?[0,15,16,19,19,24][lv]:(dorm?5:4)+(w>>1)+1
  const palette=[], blocks=Array(w*d*height).fill(0), tiles=[]
  function set(x,y,z,name,props={}){
    if(x<0||x>=w||z<0||z>=d||y<0||y>=height)throw Error(file+" bounds "+[x,y,z])
    const state=JSON.stringify([name.includes(':')?name:'minecraft:'+name,props])
    if(!palette.includes(state)) palette.push(state)
    blocks[(y*d+z)*w+x]=palette.indexOf(state)
  }
  const ridge=w>>1
  const eaves=dorm?5:4
  const stair=(x,y,z,face,half='bottom')=>set(x,y,z,'spruce_stairs',{facing:face,half,shape:'straight',waterlogged:'false'})
  const beam=(x,y,z,axis='y')=>set(x,y,z,'stripped_spruce_log',{axis})
  const lantern=(x,y,z)=>set(x,y,z,'lantern',{hanging:'true',waterlogged:'false'})
  const shelf=(x,z)=>{set(x,1,z,'bookshelf');set(x,2,z,'bookshelf')}
  const barrel=(x,z)=>set(x,1,z,'barrel',{facing:'up'})
  const stool=(x,z,face)=>stair(x,1,z,face)
  const table=(x,z)=>{set(x,1,z,'spruce_fence');set(x,2,z,'spruce_pressure_plate')}
  const chest=(x,y,z,facing)=>set(x,y,z,'chest',{facing,type:'single',waterlogged:'false'})
  set(0,0,0,'air')
  if(main){
    buildHall(lv,set,lantern,stool,table,barrel,shelf)
    for(const [i,[x,z]] of [[-13,8],[13,8],[-13,24],[13,24],[0,24]].entries()){
      set(i+2,0,2,'isekai_life:guild_module_anchor')
      tiles.push(cat(...Object.entries({x:i+2,y:0,z:2,dx:x,dz:z,slot_id:i+1,facing:0}).map(([k,v])=>tag(3,k,int(v))),tag(8,'id',str('isekai_life:guild_module_anchor')),byte(0)))
    }
  }else{
    for(let x=0;x<w;x++)for(let z=0;z<d;z++){
      const end=x===0||x===w-1,side=z===0||z===d-1
      const rise=Math.min(x,w-1-x)
      const heightAt=eaves+rise
      set(x,0,z,end||side?'stone_bricks':(x===ridge||z===ridge?'dark_oak_planks':'spruce_planks'))
      if(!end&&!side&&x%3===0&&z%3===0)set(x,0,z,'polished_andesite')
      if(end||side)for(let y=1;y<heightAt;y++){
        const n=end?z:x
        if(y<=2&&n===ridge)continue
        if(end&&side||n===ridge-1||n===ridge+1)beam(x,y,z)
        else if(y===eaves-1||y===3)beam(x,y,z,end?'z':'x')
        else if((y===2||y===5)&&n%2===0)
          set(x,y,z,'glass_pane',end?{north:'true',south:'true'}:{east:'true',west:'true'})
        else set(x,y,z,y===1?'stone_bricks':lv>=3?'birch_planks':'oak_planks')
      }
      if(x===ridge)beam(x,heightAt,z,'z')
      else stair(x,heightAt,z,x<ridge?'east':'west')
      if((z===1||z===d-2)&&!end)beam(x,eaves-1,z,'x')
      if(end&&z!==ridge&&z%3===0)for(let y=1;y<eaves;y++)beam(x,y,z)
    }
    for(const x of [ridge-1,ridge+1]){
      for(let y=1;y<eaves-1;y++)beam(x,y,1)
      lantern(x, eaves-2,2)
      beam(x,eaves-1,2,'z')
    }
    for(const half of ['lower','upper'])set(ridge,half==='lower'?1:2,0,'spruce_door',{facing:'north',half,hinge:'left',open:'false',powered:'false'})
  }
  if(dorm){
    for(const x of [5,9,2,12].slice(0,lv)){
      for(const [z,part] of [[10,'foot'],[11,'head']])set(x,1,z,['','red','blue','cyan','purple'][lv]+'_bed',{part,facing:'south'})
      set(x,1,12,'spruce_slab',{type:'top'})
      if(lv>=2&&x!==12)for(let z=10;z<=12;z++)for(let y=1;y<=lv;y++)set(x+2, y,z,'spruce_planks')
    }
    for(let y=1;y<=eaves+3;y++)set(1,y,2,'bricks')
    set(1,1,3,'campfire',{lit:'false',facing:'east'})
    set(2,1,3,'iron_bars')
    shelf(13,1);shelf(13,2)
    if(lv>=2)barrel(12,3)
    if(lv>=3)set(12,1,2,'loom')
    if(lv>=4)set(12,1,1,'ender_chest')
    for(const x of [3,11]){
      for(let z=1;z<14;z++)beam(x,5,z,'z')
      for(const z of [4,9])lantern(x,4,z)
    }
  }else if(!main){
    for(let i=0;i<lv;i++)set(2+i*2,1,2,station)
    switch(kind){
      case 'blacksmith':set(1,1,2,'blast_furnace',{facing:'east'});set(2,1,6,'anvil',{facing:'east'});set(6,1,6,'grindstone');break
      case 'alchemist':set(1,1,2,'brewing_stand');shelf(7,2);set(2,1,6,'water_cauldron',{level:'3'});break
      case 'tavern':for(let x=1;x<=3;x++)barrel(x,6);table(6,5);stool(5,5,'west');stool(7,5,'east');break
      case 'appraisal':set(1,1,2,'amethyst_block');set(2,1,6,'lectern');shelf(7,6);break
      case 'arcane_library':for(const z of [2,3,5,6]){shelf(1,z);shelf(7,z)}set(4,1,5,'enchanting_table');break
      case 'guild_warehouse':for(const x of [1,7])for(const z of [1,3,5,7])for(const y of [1,2])chest(x,y,z,x===1?'east':'west');break
      case 'training_dojo':for(const x of [2,6])for(const z of [3,5,6])set(x,1,z,'oak_fence');set(4,1,6,'hay_block');set(4,2,6,'target');break
      case 'eco_greenhouse':for(const x of [2,6])for(let z=4;z<=6;z++){set(x,0,z,'farmland',{moisture:'7'});set(x,1,z,'wheat',{age:'1'})}set(1,0,5,'spruce_slab',{type:'bottom',waterlogged:'true'});break
      case 'war_room':table(4,5);set(2,1,6,'cartography_table');shelf(7,2);break
    }
  }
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
