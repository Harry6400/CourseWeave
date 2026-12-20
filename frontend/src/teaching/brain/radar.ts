import type { GraphInsight, InsightNode } from '../api/graphInsight'
import type { Brief } from '../workbench/classFocus'

export const measures = [
  { id: 'quotes', title: '确认引文', color: '#0b9786', unit: '条' },
  { id: 'designs', title: '教学设计', color: '#4c82d3', unit: '份' },
  { id: 'observed', title: '课堂观察', color: '#9270d3', unit: '人次' },
  { id: 'retest', title: '独立复测', color: '#de8e33', unit: '人次' },
] as const
export type Measure = (typeof measures)[number]['id']
export function value(r: InsightNode | undefined, id: Measure) {
  if (!r) return 0
  return id === 'retest' ? r.passed + r.needsPractice : r[id]
}
export function incomplete(data: GraphInsight, id: Measure) {
  return id === 'quotes' ? data.partialMaterials : data.partialNotebook
}
export function displayCount(amount: number, partial: boolean) {
  return partial ? (amount ? '≥' + amount : '待核对') : String(amount)
}
export function coverage(brief: Brief, snapshot: GraphInsight) {
  return measures.map((item) => ({
    ...item,
    count: brief.rows.filter((row) => value(row.record, item.id) > 0).length,
    partial: incomplete(snapshot, item.id),
  }))
}

export const filters = [
  ['all', '全部'],
  ['practice', '需复练'],
  ['pending', '待复测'],
  ['noSource', '缺引文'],
  ['noPlan', '缺设计'],
] as const
export type Filter = (typeof filters)[number][0] | Measure
export function matching(r: InsightNode, filter: Filter, data: GraphInsight) {
  switch (filter) {
    case 'all':
      return true
    case 'practice':
      return r.needsPractice > 0
    case 'pending':
      return r.pending > 0
    case 'noSource':
      return !data.partialMaterials && !r.quotes
    case 'noPlan':
      return !data.partialNotebook && !r.designs
    default:
      return value(r, filter) > 0
  }
}

export function brainLink(report: GraphInsight, id: number, page: 'ask' | 'planner' | 'radar') {
  const { courseId, classId, graphVersion: v } = report
  return { path: '/teacher/' + page, query: { courseId, classId, nodeId: id, v } }
}
