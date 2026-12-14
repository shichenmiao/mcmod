// Exercise the generator in a disposable directory, never on the artist's assets.
const fs=require('node:fs'), path=require('node:path'), assert=require('node:assert/strict')
const {execFileSync}=require('node:child_process')
const root=fs.mkdtempSync(path.join(require('node:os').tmpdir(),'guild-test-'))
const assets=path.join(root,'src/main/resources/assets/isekai_life')
const run=(...args)=>execFileSync(process.execPath,[path.join(__dirname,'guild-assets.cjs'),...args],{cwd:root,encoding:'utf8'})
try{
  fs.mkdirSync(path.join(assets,'lang'),{recursive:true})
  fs.writeFileSync(path.join(assets,'lang/zh_cn.json'),'{}')
  run()
  const hall=path.join(assets,'blueprints/guild/main_hall/hall_lv1.blueprint')
  const dorm=path.join(assets,'blueprints/guild/dormitory/dorm_lv1.blueprint')
  const ref=[fs.readFileSync(hall),fs.readFileSync(dorm)]
  fs.writeFileSync(path.join(path.dirname(hall),'custom.lock'),'')
  fs.writeFileSync(hall,'handcrafted')
  fs.writeFileSync(dorm,Buffer.alloc(4097,127))
  const logs=run()
  assert.match(logs,/custom.lock/)
  assert.match(logs,/4 KB/)
  assert.equal(fs.readFileSync(hall,'utf8'),'handcrafted')
  assert.deepEqual(fs.readFileSync(dorm),Buffer.alloc(4097,127))
  run('--force')
  assert.deepEqual(fs.readFileSync(hall),ref[0])
  assert.deepEqual(fs.readFileSync(dorm),ref[1])
  console.log('PASS: custom.lock / 4097 bytes / explicit force')
}finally{
  fs.rmSync(root,{recursive:true,force:true})
}
