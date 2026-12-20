import { questions, type Observation } from '../lesson'
import type { Retest, Team } from './types'

export const causes = [
  { title: '错配键', pattern: /错配键|漏掉?\S{0,4}键|只按日期|只用日期|连接键错误|多对多膨胀/,
    sample: '左表 A 线 1 日，右表 B 线 1 日。仅按日期会误配一行，改按线路和日期应为零行。' },
  { title: '错误去重', pattern: /错误去重|误删|去重后少|直接去重|随意去重|盲目去重/,
    sample: '同一日有订单 1 和 2。按日期去重会丢订单，先确认业务唯一键。' },
  { title: '缺失值处理', pattern: /忽略空值|缺失值未|空值报错|空值未|未处理(空值|缺失值)|漏判空值/,
    sample: '数值为 2 和空值。补零后均值为 1，排除空值后为 2，先核对统计口径。' },
]
export function explain(row: Observation) {
  if (row.correction) return { title: row.correction, reason: '教师调整' }
  for (const cause of causes) {
    const match = row.facts.match(cause.pattern)
    if (match) return { title: cause.title, reason: '事实含「' + match[0] + '」' }
  }
  return { title: '待核实', reason: '没有明确线索' }
}

export function day(date: Date, offset = 0) {
  const local = new Date(date)
  local.setDate(local.getDate() + offset)
  return [local.getFullYear(), String(local.getMonth()+1).padStart(2,'0'), String(local.getDate()).padStart(2,'0')].join('-')
}
export function scheduleRetests(list: Retest[], rows: Observation[], now = new Date()) {
  const ids = new Set(list.map(item => item.source))
  rows.forEach((row, index) => {
    row.id ||= now.getTime() + '-' + index
    if (ids.has(row.id)) return
    ids.add(row.id)
    list.push({ source: row.id, due: day(now, 7), variant: questions(row.topic).split('\n').pop()!,
      outcome: '待复测', evidence: '', date: '' })
  })
}
export function summary(list: Retest[]) {
  const count = (outcome: Retest['outcome']) => list.filter(item => item.outcome === outcome).length
  const pass = count('独立通过')
  const independent = pass + count('独立需练习')
  return { pass, independent, covered: independent + count('已作答待核实'), total: list.length,
    absent: count('缺席'), blank: count('未作答'), pending: count('待复测') }
}
export const roles = ['驾驶员', '审阅者', '测试者']
export function createTeam(task: string, members: string[], teams: Team[]): Team {
  const ids = members.map(id => id.trim())
  if (!task.trim() || ids.length !== 3 || ids.some(id => !id || id.length > 32) || new Set(ids).size !== 3)
    throw Error('请选择作业和三位不同的班内代号，每个代号最多 32 字')
  if (teams.some(team => team.task === task && team.members.some(id => ids.includes(id))))
    throw Error('同一作业中已有成员参加了其他小组')
  return { task, members: ids, round: 0, notes: Array(9).fill(''), explanations: ['', '', ''] }
}
export function coveredRoles(team: Team, member: number) {
  return roles.flatMap((_, round) => team.notes[round*3 + member]?.trim() ? [roles[(member + round)%3]] : [])
}
