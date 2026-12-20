import type { Index } from '../topology'
import type { Partition } from './units'
import type { GraphInsight } from '../../api/graphInsight'

export type Direction = 'before' | 'after'
export type Ripple = {
  origin: number
  direction: Direction
  layers: number[][]
  depth: Map<number, number>
  units: number
  follow: number[]
  issue?: string
}

// An edge inside the visible subgraph can lead to a shallower layer via a longer route.
// Only highlight an arrival on a shortest path, in the chosen traversal direction.
export function traversalEdge(wave: Ripple, source: number, target: number, step: number) {
  const forward = wave.direction === 'after'
  const to = wave.depth.get(forward ? target : source)
  if (wave.issue || to == null || to > step || wave.depth.get(forward ? source : target) !== to - 1)
    return 'other'
  return to === step ? 'current' : 'past'
}

export function arrival(wave: Ripple, source: number, target: number, step: number) {
  return traversalEdge(wave, source, target, step) === 'current'
}

/** One wave per shortest hop. Shared prerequisites enter once. */
export function ripple(
  index: Index,
  parts: Partition,
  origin: number,
  direction: Direction,
  report?: GraphInsight,
): Ripple {
  const depth = new Map<number, number>()
  const layers: number[][] = []
  const result: Ripple = { origin, direction, depth, layers, units: 0, follow: [] }
  if (!index.byId.has(origin)) return { ...result, issue: '请选择一个知识点' }
  const route = index[direction]
  const reverse = direction === 'before' ? index.after : index.before
  const topics = new Set<number>()
  const queue = [origin]
  depth.set(origin, 0)
  layers.push([origin])
  for (let i = 0; i < queue.length; i++) {
    const id = queue[i]
    const level = depth.get(id)! + 1
    for (const next of route.get(id) ?? []) {
      if (depth.has(next)) continue
      depth.set(next, level)
      queue.push(next)
      if (!layers[level]) layers[level] = []
      layers[level].push(next)
      const topic = parts.unitOf.get(next)
      if (topic) topics.add(topic.id)
    }
  }
  result.units = topics.size
  if (direction === 'after' && queue.some((id) => index.danglingAfter.has(id)))
    return { ...result, issue: '有缺失的后续节点，暂不能推演完整范围' }
  if (queue.some((id) => index.danglingPrior.has(id)))
    return { ...result, issue: '有缺失的先修节点，暂不能推演完整范围' }
  // Kahn's algorithm on the reachable subgraph, not on unrelated branches.
  const incoming = new Map(
    queue.map((id) => [id, (reverse.get(id) ?? []).filter((other) => depth.has(other)).length]),
  )
  const sorted = queue.filter((id) => incoming.get(id) === 0)
  for (let i = 0; i < sorted.length; i++) {
    for (const other of route.get(sorted[i]) ?? []) {
      const left = incoming.get(other)! - 1
      incoming.set(other, left)
      if (!left) sorted.push(other)
    }
  }
  if (sorted.length !== queue.length) return { ...result, issue: '这部分有先修环，请先核对关系' }
  // Suggest one branch per layer. Verified class retest records break ties
  // before structural fan-out. The counts are never a predicted mastery score.
  const evidence = new Map(
    report && !report.partialNotebook ? report.nodes.map((n) => [n.nodeId, n.needsPractice]) : [],
  )
  for (const ids of layers.slice(1)) {
    ids.sort(
      (a, b) =>
        (evidence.get(b) ?? 0) - (evidence.get(a) ?? 0) ||
        (route.get(b)?.length ?? 0) - (route.get(a)?.length ?? 0) ||
        a - b,
    )
    result.follow.push(ids[0])
  }
  return result
}
