import type { CoverageRow, DesignPlan } from './types'

export function matrix(goals: string, entries: CoverageRow[]) {
  const targets = [...new Set(goals.split(/\r?\n/).map(g=>g.trim()).filter(Boolean))]
  const rows = targets.map(goal=>entries.find(r=>r.goal===goal) ?? {goal,cells:['','',''],checked:false})
  const reviewed = rows.filter(r=>r.checked)
  const count = (items: CoverageRow[]) => items.flatMap(r=>r.cells).filter(c=>!c.trim()).length
  return {
    rows, missing: count(rows), checked: reviewed.length,
    rate: reviewed.length ? (100*count(reviewed)/(reviewed.length*3)).toFixed(1)+'%' : '待确认',
    detached: entries.filter(r=>!targets.includes(r.goal)),
  }
}

export const reasons = ['只描述结果','能说明步骤','能解释原理']
export function oralCard(topic: string) {
  const join = /merge|连接|合并/i.test(topic)
  return [
    '围绕「'+topic+'」，两份代码都跑通了。'+(join?'如果右表多一行同日不同线路的记录，结果会变吗？':'选一组最小输入，预测两份代码的输出。'),
    join?'指出这条新增记录会和哪一行配对，依据是什么？':'选关键一行，执行前后哪个变量变了？',
    join?'只按日期匹配会多出哪些行？为什么？':'省略关键一步，哪组输入会先出错？为什么？',
    join?'能否构造总行数相同、匹配对象却不同的反例？':'构造一组能区分两种写法的边界数据，说明预期。',
    '不用运行程序，你会用哪条断言检验刚才的解释？',
  ]
}
export function oralStep(reason: string) {
  const branch = reasons.indexOf(reason)
  return branch < 0 ? 0 : 1 + branch
}

type Transfer = DesignPlan['transfer']
export const stages = ['整例','半成品','仅测试','空白']
export function exercise(t: Transfer, i: 0|1) {
  const scene = t.scenes[i].trim()
  const [first,second] = t.columns.slice(i*2,i*2+2).map(s=>s.trim())
  const keys = JSON.stringify([first,second])
  const join = t.algorithm==='双键内连接'
  const action = join ? '将 left 和 right 按这两列做内连接' : '将 left 按这两列去重，保留第一次出现的记录'
  const values = i ? ['M','N'] : ['A','B']
  const [a,b] = values
  const data = 'left = pd.DataFrame([["'+a+'",1],["'+a+'",1],["'+b+'",1]], columns='+keys+')'
    + (join?'\nright = pd.DataFrame([["'+a+'",1],["'+a+'",2]], columns='+keys+')':'')
  const code = join ? 'left.merge(right, on='+keys+', how="inner")' : 'left.drop_duplicates(subset='+keys+', keep="first")'
  const test = 'assert sorted(out['+JSON.stringify(first)+'].tolist()) == ["'+a+'", "'+(join?a:b)+'"]'
  return {
    task: scene+' · 用 pandas 处理'+first+'和'+second+'。'+action+'，结果命名为 out。解释重复键对行数的影响。\n'+data,
    hints:['out = '+code+'\n'+test,'out = '+code.replace(keys,'___')+'\n'+test,test,''],
  }
}

export function pairError(t: Transfer) {
  const [a,b,c,d]=t.columns.map(s=>s.trim())
  const [x,y]=t.scenes.map(s=>s.trim())
  if (![a,b,c,d,x,y].every(Boolean)) return '请补全两个情境及各自的列名。'
  if (a===b || c===d) return '同一题需使用两个不同的列名。'
  if (x===y || a===c || b===d) return '变式须同时更换情境和两个对应列名。'
  return ''
}
