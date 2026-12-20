import type { GraphInsight } from '../../api/graphInsight'
import { learningPath, tier, type Index, type Node } from '../../graph/topology'

export const durations = [15, 30, 45, 90] as const
export type Duration = (typeof durations)[number]

// Same breadth-first predecessor choice as learningPath. A single scan covers all possible starts.
export function oneLessonStarts(index: Index, steps: Activity[], target: number, budget: Duration) {
  const costs = new Map(steps.map(s => [s.node.id, s.minutes]))
  const minutes = costs.get(target)
  if (!minutes) return []
  const seen = new Set([target])
  const queue = [{ id: target, minutes, count: 1 }]
  for (let i = 0; i < queue.length; i++) {
    const part = queue[i]
    for (const id of index.before.get(part.id) ?? []) {
      if (seen.has(id) || !costs.has(id)) continue
      seen.add(id)
      // Visit even over-budget paths. An alternate branch cannot replace the graph's chosen shortest path.
      queue.push({ id, minutes: part.minutes + costs.get(id)!, count: part.count + 1 })
    }
  }
  return queue.filter(p => p.minutes + 3 <= budget)
    .sort((a,b) => b.count - a.count || b.minutes - a.minutes || a.id - b.id)
}

export function suggestGoal(index: Index, report: GraphInsight, initial?: number) {
  const eligible = index.nodes.filter((n) => n.status === 'CONFIRMED' && n.courseId === report.courseId)
  if (initial != null && eligible.some((n) => n.id === initial)) return initial
  const records = new Map(report.nodes.map((r) => [r.nodeId, r]))
  const count = (id: number, key: 'needsPractice' | 'pending') =>
    report.partialNotebook ? 0 : (records.get(id)?.[key] ?? 0)
  return eligible.sort(
    (a, b) =>
      count(b.id, 'needsPractice') - count(a.id, 'needsPractice') ||
      count(b.id, 'pending') - count(a.id, 'pending') ||
      (index.before.get(b.id)?.length ?? 0) - (index.before.get(a.id)?.length ?? 0) ||
      a.id - b.id,
  )[0]?.id
}

type Activity = {
  node: Node
  minutes: number
  practice: number
  pending: number
  focus: boolean
}

// Keep the topological order, first minimising lesson count and then balancing
// the remaining independent practice time. At most 90 / 5 candidates per end.
function allocate(activities: Activity[], budget: Duration) {
  const best = [{ count: 0, penalty: 0, start: 0, spare: 0 }]
  for (let end = 1; end <= activities.length; end++) {
    let spare = budget as number
    let slot = { count: Infinity, penalty: Infinity, start: 0, spare: 0 }
    for (let start = end - 1; start >= 0; start--) {
      spare -= activities[start].minutes
      if (spare < 3) break
      const count = best[start].count + 1
      const penalty = best[start].penalty + spare ** 2
      if (count < slot.count || (count === slot.count && penalty < slot.penalty)) {
        slot = { count, penalty, start, spare }
      }
    }
    best.push(slot)
  }
  const lessons = []
  for (let end = activities.length; end > 0; ) {
    const { start, spare } = best[end]
    let minute = 0
    const steps = activities.slice(start, end).map((item) => {
      minute += item.minutes
      return { ...item, start: minute - item.minutes, end: minute }
    })
    lessons.push({ steps, spare, order: steps.map((s) => s.node.id) })
    end = start
  }
  return lessons.reverse()
}

export function schedule(
  index: Index,
  report: GraphInsight,
  budget: Duration,
  target?: number,
  from?: number,
) {
  const fail = (issue: string) => ({ issue, lessons: [], order: [], omitted: [] })
  if (target == null || !index.byId.has(target)) return fail('请先在图谱中确认一个教学目标。')
  const path = learningPath(index, target, from)
  if (path.cycle) return fail('目标的先修关系存在循环，请先在图谱修正关系。')
  const eligible = (id: number) => {
    const node = index.byId.get(id)
    return node?.status === 'CONFIRMED' && node.courseId === report.courseId
  }
  if (path.missing || !path.order.every(eligible) || !path.omitted.every(eligible))
    return fail('先修点缺失或尚未确认，请在图谱核对后再安排。')
  if (!path.order.length) return fail('从所选起点无法沿先修关系到达目标，请换一个起点。')

  const records = new Map(report.nodes.map((n) => [n.nodeId, n]))
  const activities = path.order.map((id) => {
    const node = index.byId.get(id)!
    const practice = report.partialNotebook ? 0 : (records.get(id)?.needsPractice ?? 0)
    const pending = report.partialNotebook ? 0 : (records.get(id)?.pending ?? 0)
    const focus = id === target
    // Each activity fits the smallest budget even after the three-minute reserve.
    const minutes = 5 + tier(node) + (focus ? 2 : 0) + (practice ? 2 : pending ? 1 : 0)
    return { node, minutes, practice, pending, focus }
  })
  return {
    issue: '',
    lessons: allocate(activities, budget),
    order: path.order,
    omitted: path.omitted.map((id) => index.byId.get(id)!),
  }
}
