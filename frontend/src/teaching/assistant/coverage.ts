import type { Source } from './api'
import type { KnowledgeGraphData } from '../api/knowledge'

const aliases = [
  ['复合键', '组合键', '联合键'], ['连接键', '匹配键', '关联键'],
  ['左连接', '左外连接', 'left join', "how='left'", 'how="left"'], ['内连接', 'inner join'],
  ['重复键', '多次匹配', '一对多'], ['分组计数', '分组统计', 'groupby', '按人统计'],
  ['缺失值', '缺测', '空值', 'isna('], ['零值', '填零', '补零'],
  ['浅拷贝', '浅复制', '.copy()'], ['嵌套列表', '二维列表'], ['共享引用', '对象引用', '同一对象'],
  ['数据框', 'dataframe'], ['可视化', '绘图'], ['机器学习'], ['递归'], ['字典', 'dict('], ['列表推导式'],
] as const
const teaser = /预告|下(?:一)?[节次周章课]|以后再讲|暂不(?:要求|讲)|延伸阅读|下回/
const activity = /请|独立|试着|执行|解释|举例|逐行|判断|预测|比较|设计|写出|核对|验证|构造|计算|画出|说明|找出|指出|更换|对比/
const teaching = /代表|原因|表示|决定|保留|例如|因为|定义|指的是|产生|需要|用于|导致|应当|应先|先将|可以|如果|分别|不会|改变|创建|新建|匹配|返回|区别|计算|复制|意味着|会使|则|是|当.+时|=>|→|\.merge\(|\.groupby\(/
const clean = (s: string) => s.normalize('NFKC').toLowerCase().replace(/\s+/g, '')
const groups = aliases.map(items => ({ name: items[0], words: items.map(clean) }))
const terms = (s: string) => groups.filter(g => g.words.some(k => s.includes(k))).map(g => g.name)
const goalPrefix = /^(?:[-*•]\s*)?(?:(?:学习|教学|能力|课程)?目标\s*\d*|[（(]?\d+[）)、.])\s*[:：]?\s*/
const title = (t: string) => t.replace(/^#+\s*/, '').replace(goalPrefix, '').trim()
const ignored = (s: Source) => teaser.test(s.text) || s.role === 'DEFERRED'
export const fileKey = (s: Source) => s.fingerprint || s.source
export const current = (s: Source) => !ignored(s) && s.role !== 'HISTORY'
export const locate = (s: Source) => s.source + ' · ' + s.location + (s.fingerprint ? ' · ' + s.fingerprint.slice(0, 7) : '')

type Piece = { line: Source; index: number; terms: string[]; body: string }
export type Check = {
  goal: Piece
  lecture: Piece[]
  exercise: Piece[]
  old: Piece[]
  mentions: Piece[]
  complete: boolean
  status: string
}

function goalText(s: Source) {
  return s.role === 'SYLLABUS' && !ignored(s) && !!title(s.text) &&
    !/^\s*(?:#+\s*|第\s*\d+\s*章|目录$)/.test(s.text)
}

// A single occurrence never proves coverage. Keep small, inspectable lists of candidate sources.
// Unknown terminology uses a verb-stripped exact phrase; never claim a fuzzy synonym is a match.
export function audit(sources: Source[]) {
  const pieces: Piece[] = sources.map((line, index) => {
    const body = clean(line.text)
    return { line, index, body, terms: terms(body) }
  })
  const plans = new Set(pieces.filter(p => p.line.role === 'SYLLABUS').map(p => fileKey(p.line)))
  const referenced = pieces.filter(p => p.line.role !== 'SYLLABUS' && p.line.role !== 'DEFERRED')
  const goals = pieces.filter(p => goalText(p.line))
  const checks: Check[] = goals.map(goal => {
    const phrase = clean(title(goal.line.text)).replace(/^(理解|掌握|解释|能够|认识|学会|熟悉|会用|了解|正确使用)/, '').replace(/[。.!！]$/, '')
    const targets = goal.terms.length ? goal.terms : [phrase]
    const seen = (p: Piece, term: string) => goal.terms.length ? p.terms.includes(term) : term.length >= 2 && p.body.includes(term)
    const lecture: Piece[] = [], exercise: Piece[] = [], old: Piece[] = [], mentions: Piece[] = []
    const explained = new Set<string>(), tested = new Set<string>()
    for (const p of referenced) {
      const hits = targets.filter(t => seen(p, t))
      if (!hits.length) continue
      const track = (list: Piece[]) => { if (list.length < 8) list.push(p) }
      if (ignored(p.line) || p.body.length < 10) track(mentions)
      else if (p.line.role === 'HISTORY') track(old)
      else if (p.line.role === 'EXERCISE' && activity.test(p.line.text)) {
        track(exercise)
        hits.forEach(hit => tested.add(hit))
      } else if (['LESSON', 'EXAMPLE'].includes(p.line.role) && teaching.test(p.line.text)) {
        track(lecture)
        hits.forEach(hit => explained.add(hit))
      } else track(mentions)
    }
    const a = targets.every(t => explained.has(t)), b = targets.every(t => tested.has(t))
    return { goal, lecture, exercise, old, mentions, complete: a && b,
      status: a && b ? '两类依据齐备' : a ? '缺验证活动' : b ? '缺讲解' : '两类待补' }
  })
  const syllabusTerms = new Set(goals.flatMap(g => g.terms))
  const oldOnly = pieces.filter(p => p.line.role === 'HISTORY' && !ignored(p.line) && p.terms.some(t => !syllabusTerms.has(t)))
  const ordinary = referenced.filter(p => current(p.line) && p.body.length >= 10)
  const differing = checks.find(c => c.lecture.some(l => c.exercise.some(e => fileKey(e.line) !== fileKey(l.line))))
  return {
    checks, plans, oldOnly, ordinary, differing, complete: checks.filter(c => c.complete).length,
    teasers: pieces.filter(p => teaser.test(p.line.text)), goalCount: goals.length,
  }
}

export function samplePath(graph: KnowledgeGraphData) {
  const nodes = new Map(graph.nodes.map(n => [n.id, n]))
  const out = new Map<number, number[]>()
  const prior = graph.edges.filter(e => ['PREREQUISITE', 'PRECEDES'].includes(e.relationType) &&
    nodes.has(e.sourceNodeId) && nodes.has(e.targetNodeId))
  for (const e of prior) {
    const list = out.get(e.sourceNodeId) ?? []
    list.push(e.targetNodeId)
    out.set(e.sourceNodeId, list)
  }
  const count = new Map<number, number>()
  for (const id of out.keys()) {
    const seen = new Set<number>([id])
    for (const n of seen) (out.get(n) ?? []).forEach(neighbor => seen.add(neighbor))
    count.set(id, seen.size - 1)
  }
  const pairs = [...prior].sort((a, b) => (count.get(b.sourceNodeId) ?? 0) - (count.get(a.sourceNodeId) ?? 0) || a.id - b.id)
  return pairs.map(e => ({
    source: nodes.get(e.sourceNodeId)!, target: nodes.get(e.targetNodeId)!,
    downstream: count.get(e.sourceNodeId) ?? 0,
    questionable: /聚合|分组|groupby/i.test(nodes.get(e.sourceNodeId)!.nodeName) &&
      /左连接|左外连接|left join/i.test(nodes.get(e.targetNodeId)!.nodeName),
  })).sort((a,b) => Number(b.questionable) - Number(a.questionable))
}

export function sourceBundle(sources: Source[]) {
  return sources.filter(current).map(s => '[' + locate(s) + '] ' + s.text.replace(/\r?\n/g, ' ')).join('\n')
}

export function joinRows(counts: number[]) {
  const people = ['甲', '乙', '丙']
  const matches = counts.map((n, i) => Array.from({ length: n }, (_, j) => people[i]! + '·' + (j + 1)))
  return {
    inner: matches.flat(),
    left: matches.flatMap((row, i) => row.length ? row : [people[i] + '·空']),
    firstOnly: matches.map((row, i) => row[0] || people[i] + '·空'),
    counts: counts.map((n, i) => people[i] + ' ' + n),
    wrongCounts: counts.map((n, i) => people[i] + ' ' + Math.max(1, n)),
  }
}
