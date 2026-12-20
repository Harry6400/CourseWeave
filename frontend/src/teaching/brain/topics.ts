import type { Index } from '../graph/topology'
import { partitionGraph, unitOrder } from '../graph/atlas/units'

// Work with the confirmed graph already checked by the caller. Inferred clusters are not course units.
export function chapters(index: Index) {
  const units = partitionGraph(index).units.filter(u => u.type === '单元')
  const groups = units.map((u, i) => {
    const ids = unitOrder(index, u.id)
    const points = u.members.filter(n => n.id !== u.id)
    const sorted = ids.length === points.length && points.every(p => ids.includes(p.id))
      ? ids.map(id => index.byId.get(id)!) : points
    const root = index.byId.get(u.id)
    const code = root?.nodeCode?.match(/^PU(\d+)$/)?.[1]
    return { label: u.label, number: code || String(i + 1).padStart(2, '0'), id: u.id, points: sorted }
  })
  const byPoint = new Map<number, typeof groups[number]>()
  for (const g of groups) {
    byPoint.set(g.id, g)
    for (const n of g.points) byPoint.set(n.id, g)
  }
  return { groups, byPoint, ungrouped: index.nodes.filter(n => !byPoint.has(n.id)) }
}
