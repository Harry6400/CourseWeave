// 仅用于全新 portable 合成库，会开放练习、写入五份记录并发布讲评。口令从 stdin 读取。
const {chromium}=require('playwright')
const assert=require('node:assert/strict')
const password=require('node:fs').readFileSync(0,'utf8').trim()
const port=Number(process.argv[2])
assert(Number.isInteger(port)&&port>1024&&port<65536&&password)
const origin='http://127.0.0.1:'+port
const click=(p,text)=>p.getByText(text,{exact:true}).first().click()
const see=(p,text)=>p.getByText(text).filter({visible:true}).first().waitFor()
async function login(browser,user,path){
  const p=await browser.newPage({viewport:{width:1206,height:728},reducedMotion:'reduce'})
  p.setDefaultTimeout(5000)
  await p.route('**/*',r=>new URL(r.request().url()).origin===origin?r.continue():r.abort())
  await p.goto(origin+'/login')
  await p.getByPlaceholder('工号或学号').fill(user)
  const field=p.getByPlaceholder('密码',{exact:true})
  await field.fill(password)
  await field.press('Enter')
  await p.waitForURL(/\/(teacher|student)\//)
  await p.goto(origin+path)
  return p
}
async function run(browser){
  const teacher=await login(browser,'demoTeacher','/teacher/assistant?tab=today&classId=701')
  const lesson=teacher.locator('.lesson').filter({hasText:'用订单数据理解左连接'})
  await click(lesson,'课堂练习')
  await click(teacher,'反例验题')
  await click(teacher,'向本班开放练习')
  await see(teacher,'未首答')
  console.log('opened')
  const A=[1,0,2],B=[1,1,1],C=[1,1,2],D=[1,3,1,1],E=[1,1,1,1]
  let student
  for(const [i,rounds] of [[A,C,D],[B,B,D],[C,E],[A,C,E],[C,E]].entries()){
    const p=await login(browser,'demo'+(31+i),'/student/tasks')
    await p.setViewportSize([{width:390,height:780},{width:900,height:420},{width:1440,height:900},{width:1206,height:728},{width:390,height:780}][i])
    await click(p,'开始练习')
    for(const [j,rows] of rounds.entries()){
      const last=j===rounds.length-1
      await see(p,last?'本轮不提供提示':j?'再想一想':'首次作答')
      const dialog=p.locator('.el-dialog:visible')
      if(last)assert.equal(await dialog.getByText('再想一想').count(),0)
      const total=p.getByLabel('整数答案')
      assert.equal(await total.inputValue(),'')
      for(const [k,n] of rows.entries())await p.getByLabel('第'+(k+1)+'行输出').fill(String(n))
      await total.fill(String(rows.reduce((a,b)=>a+b)))
      await click(dialog,i===2&&!j?'还不确定':'有把握')
      if(i===2&&!j)await click(dialog,'想请老师再举一个例子')
      assert(await dialog.evaluate(d=>d.scrollWidth<=d.clientWidth+1&&d.getBoundingClientRect().bottom<=innerHeight+1))
      await click(dialog,'提交本轮')
    }
    await see(p,'合计 6 行')
    await click(p.locator('.el-dialog:visible'),'关闭')
    if(i===0)student=p
    else await p.close()
    console.log('completed',i+1)
  }
  await click(teacher.locator('.checks'),'刷新')
  for(const label of ['对 → 跳过 → 错 2 人','错 → 对 → 对 1 人','错 → 错 → 对 1 人','错 → 对 → 错 1 人','未首答 27 人'])await see(teacher,label)
  await click(teacher,'错 → 错 → 对 1 人')
  await see(teacher,'漏展开重复匹配')
  await click(teacher,'发布讲评')
  const note='先展开多次匹配，再检查零匹配的占位行。'
  await teacher.locator('.el-message-box textarea').fill(note)
  await click(teacher.locator('.el-message-box'),'发布讲评')
  await see(teacher,note)
  await click(student,'刷新课堂练习')
  await student.reload()
  await click(student,'查看解析')
  await see(student,note)
  console.log('paths and feedback OK')
}
;(async()=>{
  const browser=await chromium.launch()
  try{await run(browser)}finally{await browser.close()}
})().catch(e=>{console.error(e.message.split('\n').slice(0,4).join('\n'));process.exitCode=1})
