import type { KnowledgeNodeRecord } from '../../api/knowledge'
import { dimensions, type Level, type Notebook } from '../lesson'
import { pairError } from '../design/rules'
import type { Retest } from '../review/types'

function statusOf(test?: Retest) {
  if (!test) return '未安排'
  switch (test.outcome) {
    case '独立通过':
    case '独立需练习':
      return test.variant.trim() && test.evidence.trim() ? test.outcome : '证据不全待核实'
    case '待复测':
    case '缺席':
    case '未作答':
    case '已作答待核实':
      return test.outcome
    default: return '证据不全待核实'
  }
}

function recommend(levels: Level[], status: ReturnType<typeof statusOf>, checkTransfer: boolean) {
  // A verified retest covers transfer on one variant. It cannot certify the other four criteria.
  const earlier = status === '独立通过' ? levels.slice(0, 4) : levels
  const practice = earlier.indexOf('需练习')
  const missing = earlier.indexOf('待核实')
  const focus = practice >= 0 ? practice : missing >= 0 ? missing : 4
  const point = dimensions[focus]
  if (status === '缺席' || status === '未作答')
    return { focus, group: '另约补测', reason: status + '，另约同难度变式。保留原观察，暂不判断本次表现。' }
  if (status.endsWith('待核实'))
    return { focus, group: '核对复测', reason: '先核对变式、独立作答条件和实际证据。卡片只参考原观察。' }
  if (status === '独立通过') {
    if (practice >= 0 || missing >= 0)
      return { focus, group: '核实单项', reason: '本次变式已通过。原观察中「' + point + '」' + earlier[focus] + '，再听一次解释。' }
    return { focus: 5, group: '拓展迁移', reason: '本次变式已通过，其他四项均有展示。再改变一项约束。' }
  }
  if (status === '独立需练习' || practice >= 0) {
    const why = practice >= 0 ? '从原观察的「' + point + '」开始复练。' : '先定位换情境时卡住的一步。'
    return { focus: practice >= 0 ? practice : 4, group: '练习 · ' + (practice >= 0 ? point : '独立迁移'),
      reason: (status === '独立需练习' ? '独立复测仍需练习。' : '尚无一周复测结论。') + why }
  }
  if (checkTransfer)
    return { focus: 4, group: '核实迁移', reason: '题对的空白档或迁移题尚未独立完成。先核对情境变化，再独立验证。' }
  return missing >= 0
    ? { focus, group: '补证 · ' + point, reason: '原观察中「' + point + '」待核实。请用一次具体操作补证。' }
    : { focus, group: '换题验证', reason: '原观察五项均有展示。另给一道新题，核实独立作答过程。' }
}

export function differentiate(book: Notebook, nodes: KnowledgeNodeRecord[], task: string, topic: string) {
  const designs = [book.draft, ...book.designs].filter(d => d.title === task)
  const matches = nodes.filter(n => n.nodeName === topic)
  const conflict = designs.length > 1 || matches.length > 1
  const design = designs[0]
  // The design only stores one pair, without a topic ID or an observation ID. Treat it as context only.
  const transfer = design?.plan.transfer
  const algorithm = ['多键连接','双键连接','双键内连接'].includes(topic) ? '双键内连接'
    : ['数据去重','双键去重'].includes(topic) ? '双键去重' : ''
  const pair = algorithm && transfer?.algorithm === algorithm && !pairError(transfer) &&
    matches.length === 1 && design.knowledgeNodeIds.length === 1 && design.knowledgeNodeIds[0] === matches[0].id
    ? transfer : undefined
  const tests = new Map(book.practice.retests.map(r => [r.source, r]))
  const seen = new Set<string>()
  // Match LearningEvidence.project: exact task/topic, newest valid insertion per trimmed alias.
  const students = book.observations.flatMap(row => {
    const alias = row.alias.trim()
    if (conflict || !task.trim() || !topic.trim() || row.task !== task || row.topic !== topic ||
        !alias || !row.facts.trim() || seen.has(alias)) return []
    seen.add(alias)
    const levels = dimensions.map((_, i) => {
      const value = row.levels[i]
      return value === '已展示' || value === '需练习' ? value : '待核实'
    })
    const test = row.id?.trim() ? tests.get(row.id) : undefined
    const status = statusOf(test)
    const marks = pair?.alias.trim() === alias ? pair.results.slice(3,5) : []
    const paired = marks.length === 2 && marks.every(m => ['独立完成','部分完成','未完成'].includes(m))
    const comparison = paired ? '空白档 ' + marks[0] + ' · 迁移 B ' + marks[1] : ''
    return [{ alias, row, levels, status, test, comparison,
      ...recommend(levels, status, paired && marks.some(m => m !== '独立完成')) }]
  })
  const groups = new Map<string, number>()
  for (const { group } of students) groups.set(group, (groups.get(group) || 0) + 1)
  return { students, groups, conflict }
}
