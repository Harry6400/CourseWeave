import { createDesignPlan } from './design/types'
import { createPracticeState, type PracticeState } from './review/types'
import { createResearch, type Research } from './research/types'

export const taskTypes: Record<string,string> = { HOMEWORK: '编程作业', READING: '阅读', VIDEO: '视频', EXAM: '测验', CHECKIN: '签到' }
export const dimensions = ['原理解释','功能完整性','边界测试','可靠性判断','独立迁移']
export const criteria = ['能说清关键代码为什么这样写', '覆盖全部输入与预期输出', '能构造空值、重复或越界数据', '能指出可能出错的情形并验证', '换一份数据且撤去提示后仍能完成']
export type Level = '待核实' | '需练习' | '已展示'
export interface Observation { id?: string; correction?: string; alias: string; topic: string; task: string; help: string; facts: string; levels: Level[]; date: string }
export interface Round { question:string; topic:string; task:string; total:number; correct:number; wrong:number; unsure:number; extra:number; action:string; date:string }
export interface Survey { source:string; targets:string[]; covered:string[]; missing:string[]; unknown:string[]; note:string; date:string }
export interface Timeline { plan:number; done:number; total:number; weeks:number; action:string; date:string }
export interface Update { title:string; url:string; published:string; topic:string; chapter:string; version:string; note:string }
export function emptyDraft() {
  return { plan:createDesignPlan(), title:'', goal:'', type:'HOMEWORK', statement:'', aiPolicy:'可用 AI 理解报错，独立完成变式并说明修改依据。', startAt:'', dueAt:'', probes:'',
    knowledgeNodeIds: [] as number[], resourceIds: [] as number[], graphVersion: -1 }
}
export type Draft = ReturnType<typeof emptyDraft> & { citations?: import('../api/grounding').ProbeCitation[] }
export interface Cue {code:string; caption:string}
export interface Notebook {
  research: Research
  practice: PracticeState
  narration: Cue[]
  draft: Draft; designs: Draft[]; observations: Observation[]; rounds: Round[]; timeline: Timeline[]; surveys: Survey[]; updates: Update[]
}
export const fresh = (): Notebook => ({ practice:createPracticeState(), research:createResearch(), narration:[], draft:emptyDraft(), designs:[], observations:[], rounds:[], timeline:[], surveys:[], updates:[] })
export function restoreData(content: Partial<Notebook>, version: number): Notebook {
  const restoreDraft = (value?: Draft): Draft => {
    const draft = { ...emptyDraft(), ...value }
    if (draft.graphVersion < 0) draft.graphVersion = version
    return draft
  }
  return {
    ...fresh(),
    ...content,
    draft: restoreDraft(content.draft),
    designs: (content.designs ?? []).map(restoreDraft),
  }
}

export function questions(topic:string) {
  const data = /merge|合并|连接/i.test(topic)
  return [
    '预测 · ' + (data ? '右表多一条其他线路、同一天的记录，内连接会多一行吗？' : '运行前预测一个最小输入在「'+topic+'」下的输出。'),
    '解释 · ' + (data ? '为什么同时按线路与日期匹配？只按日期会多出哪些记录？' : '逐行说明实现「'+topic+'」时变量发生了哪些变化。'),
    '完整性 · 对照任务要求，指出没有覆盖的输入和输出。',
    '测试 · 写出一组重复数据和一组空输入，并说明预期结果。',
    '可靠性 · 选一条 AI 或同伴的建议，说明用什么证据接受或否决它。',
    '独立变式 · ' + (data ? '改用门店和日期作键，保留左表所有行，说明结果差异。' : '关闭提示，换一组输入条件重新实现，并解释如何验证。'),
  ].join('\n')
}
export function feedback(levels: Level[]) {
  const missing = dimensions.filter((_,i) => levels[i] === '待核实')
  const weak = dimensions.filter((_,i) => levels[i] === '需练习')
  const next = levels.findIndex(v => v === '需练习')
  const teacher = ['让学生逐行追踪变量，再用自己的话解释关键一步。','把目标拆成输入、约束和输出，逐条示范验收。','课堂补演一个普通样例通过、边界值失败的反例。','对照两份看似相同的输出，追问哪一行缺少依据。','撤去部分提示，换列名和业务背景再做一遍。']
  const student = ['给关键行写注释，再口述不用它会怎样。','逐条列出需求和对应的测试结果。','为重复键和空输入各写一个断言。','用最小数据复核一条模型建议，写明适用条件。','不用原答案，换一份数据独立完成并解释差异。']
  return { missing, weak, teacher: next >= 0 ? teacher[next] : missing.length ? '补充观察：' + missing.join('、') : '可安排一周后独立复测。',
    student: next >= 0 ? student[next] : missing.length ? '用一个具体例子展示「'+missing[0]+'」。' : '尝试迁移到不同业务的数据集。' }
}
export function poll(r:Round) {
  const n = r.correct+r.wrong+r.unsure
  if (![r.total,r.correct,r.wrong,r.unsure,r.extra].every(i=>Number.isInteger(i)&&i>=0) || !r.total || n>r.total || r.extra>n) return null
  return { answered:n, absent:r.total-n, rate:n ? Math.round(100*r.correct/n)+'%' : '暂无',
    suggestion:n/r.total < .6 ? '回应不足，延长思考时间，暂不判断掌握程度。' :
      r.correct/n < .75 ? '展示一组反例，同伴讨论后再投一次。' : r.extra ? '继续下一步，给需要的同学保留一个对照例子。' : '可以继续，课后用变式题再核实。' }
}
export function tally(input:string) {
  const answers=new Map<string,string[]>()
  let duplicates=0
  for (const raw of input.trim().split(/\r?\n/)) {
    const [id,status,extra,...rest]=raw.split(/[,，\t]/).map(s=>s.trim())
    if(!id||!['正确','错误','不确定'].includes(status)||rest.length||(extra&&extra!=='举例'))throw Error('每行填写匿名代号、正确/错误/不确定，第三列可填举例，用逗号分隔')
    if(answers.has(id))duplicates++
    answers.set(id,[status,extra])
  }
  const all=[...answers.values()]
  const count=(status:string)=>all.filter(v=>v[0]===status).length
  return { duplicates, correct:count('正确'), wrong:count('错误'), unsure:count('不确定'), extra:all.filter(v=>v[1]).length }
}

export function pace(p:Timeline) {
  if (![p.plan,p.done,p.total,p.weeks].every(n=>Number.isFinite(n)&&n>=0) || !p.total || !p.weeks || Math.max(p.done,p.plan)>p.total) return ''
  return (p.done===p.plan?'进度一致':p.done<p.plan?'落后 '+(p.plan-p.done)+' 课时，合并重复示范，保留独立练习':'超前 '+(p.done-p.plan)+' 课时，增加变式与互评')+
    '。建议剩余每周安排 '+((p.total-p.done)/p.weeks).toFixed(1)+' 课时。'
}

export function coverage(targets:string[],covered:string[],missing:string[]){
  const yes=targets.filter(t=>covered.includes(t))
  const no=targets.filter(t=>!covered.includes(t)&&missing.includes(t))
  return {targets:[...targets],covered:yes,missing:no,unknown:targets.filter(t=>!yes.includes(t)&&!no.includes(t))}
}

export function attachments(text:string, files:string[]) {
  const names = files.map(f=>f.toLowerCase())
  return text.split('\n').flatMap((line,index)=>Array.from(line.matchAll(/[\w\u4e00-\u9fff.-]+\.(?:csv|xlsx?|json|ipynb|py|txt|zip|parquet|md|pdf|docx?|pptx?|mp4|webm)\b/gi),m=>{
    const name=m[0].toLowerCase()
    const other=files.find(f=>f.toLowerCase().replace(/\.[^.]+$/,'')===name.replace(/\.[^.]+$/,''))
    return { line, index:index+1, file:m[0], problem:names.includes(name)?'':other?'实际为 '+other+'，请核对读取函数和格式':'未找到附件' }
  })).filter(m=>m.problem)
}

function table(raw:string) {
  if(raw.length>100000) throw Error('每张小表最多 10 万字符')
  const rows:string[][]=[]
  let cell='', quoted=false, row:string[]=[]
  const text=raw.replace(/^\uFEFF/,'').replace(/\r\n?/g,'\n')+'\n'
  for(let i=0;i<text.length;i++){
    const ch=text[i]
    if(ch==='"') {
      if(quoted && text[i+1]==='"'){cell+='"';i++} else quoted=!quoted
    } else if(!quoted&&(ch===','||ch==='\n')){
      row.push(cell);cell=''
      if(ch==='\n'){if(row.length>1||row[0])rows.push(row);row=[]}
    } else cell+=ch
  }
  const header=rows.shift()
  if(quoted||!header||!rows.length||rows.length>150||header.some(v=>!v)||new Set(header).size!==header.length||rows.some(r=>r.length!==header.length))throw Error('请检查 CSV 表头、引号和列数，每张表需要 1 到 150 行记录')
  return {header,rows}
}
export type JoinKey = readonly [string, string]

export function joinKeys(left:string, right:string, first:string, second:string) {
  const a = table(left), b = table(right)
  if (first === second || ![a,b].every(t => t.header.includes(first) && t.header.includes(second))) {
    throw Error('请填写两张表共有的两个不同列名')
  }
  const select = (t: typeof a) => {
    const x = t.header.indexOf(first), y = t.header.indexOf(second)
    return t.rows.map((row): JoinKey => [row[x], row[y]])
  }
  return { left: select(a), right: select(b) }
}

// Keep the existing right-major display order and only allocate labels for differing pairs.
export function compareJoinKeys(keys: ReturnType<typeof joinKeys>, drop: boolean,
  onPair?: (left: number, right: number, bothKeys: boolean, secondOnly: boolean) => void) {
  const seen = new Set<string>()
  const extra: string[] = [], missing: string[] = []
  let correct = 0, wrong = 0
  keys.right.forEach((key, j) => {
    const identity = JSON.stringify(key)
    const kept = !drop || !seen.has(identity)
    seen.add(identity)
    keys.left.forEach((other, i) => {
      if (other[1] !== key[1]) return
      const exact = other[0] === key[0]
      onPair?.(i, j, exact, kept)
      if (exact) correct++
      if (kept) wrong++
      if (exact !== kept) {
        const changes = exact ? missing : extra
        changes.push('左 ' + (i + 1) + ' 行 × 右 ' + (j + 1) + ' 行')
      }
    })
  })
  return { correct, wrong, extra, missing }
}

export function compareJoin(left:string, right:string, first:string, second:string, drop:boolean) {
  return compareJoinKeys(joinKeys(left, right, first, second), drop)
}
