import { type Node, type Edge, isPrior, kind, indexGraph } from '../topology'
import type { Point } from '../layout'
import { arrival, ripple } from './ripple'
import { partitionGraph } from './units'

export const starBox = { w: 110, h: 94 }
export const starLimit = 17

// Staggered rows reserve a caption below each centre. The same structure always
// gets the same layout, regardless of selected node, class, or API item order.
function slots(n: number, portrait: boolean) {
  const rows = portrait ? Math.ceil(n / 3) : n <= 7 ? 2 : n <= 14 ? 3 : 4
  const counts = Array<number>(rows).fill(Math.floor(n / rows))
  for (let i = 0; i < n % rows; i++) counts[(i + 1) % rows]++
  if (!portrait && rows === 3 && n % rows === 0) {
    counts[1]++
    counts[2]--
  }
  return counts.flatMap((count, row) =>
    Array.from({ length: count }, (_, col) => ({
      x: (col - (count - 1) / 2) * (portrait ? 122 : 150) + (row % 2 ? 1 : -1) * (portrait ? 5 : 19),
      y: row * (portrait ? 109 : 125) + 12 * Math.sin(col * 2.3 + row * 3.6),
    })),
  )
}

// Minimise weighted lengths, backward prerequisites and paths through other
// nodes. Precompute the seat costs so a swap only needs a table lookup per edge.
export function lessonStars(nodes: Node[], edges: Edge[], portrait = false) {
  const ids = nodes.map((n) => n.id).sort((a, b) => a - b)
  const cells = slots(ids.length, portrait)
  const positions = new Map(ids.map((id, i) => [id, i]))
  const costs = cells.map((a) =>
    cells.map((b) => {
      const dx = b.x - a.x,
        dy = b.y - a.y
      const length = Math.hypot(dx, dy)
      const near = cells.filter((p) => {
        if (a === p || b === p) return false
        const t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / (length * length || 1)
        return t > 0 && t < 1 && Math.hypot(p.x - a.x - t * dx, p.y - a.y - t * dy) < 54
      }).length
      const weight = length + near * 180
      return [weight, 2.5 * weight + Math.max(0, 68 - (portrait ? dy : dx)) * 1.7]
    }),
  )
  const links = edges
    .filter((e) => positions.has(e.sourceNodeId) && positions.has(e.targetNodeId))
    .map((e) => [positions.get(e.sourceNodeId)!, positions.get(e.targetNodeId)!, Number(isPrior(e))])
  const order = ids.map((_, i) => i)
  function score() {
    let sum = 0
    for (const [u, v, t] of links) sum += costs[order[u]][order[v]][t]
    return sum
  }
  let best = score()
  for (let pass = 0; pass < 6; pass++) {
    let changed = false
    for (let i = 0; i < ids.length; i++)
      for (let j = i + 1; j < ids.length; j++) {
        const a = order[i],
          b = order[j]
        order[i] = b
        order[j] = a
        const next = score()
        if (next < best - 0.01) {
          changed = true
          best = next
        } else {
          order[i] = a
          order[j] = b
        }
      }
    if (!changed) break
  }
  return new Map(ids.map((id, i) => [id, cells[order[i]]]))
}

export function starLines(edges: Edge[], points: Map<number, Point>) {
  const counts = new Map<string, number>()
  return edges.flatMap((e) => {
    const a = points.get(e.sourceNodeId),
      b = points.get(e.targetNodeId)
    if (!a || !b) return []
    const key = [e.sourceNodeId, e.targetNodeId].sort().join(':')
    const index = counts.get(key) ?? 0
    counts.set(key, index + 1)
    const dx = b.x - a.x,
      dy = b.y - a.y
    const length = Math.hypot(dx, dy) || 1
    const bend =
      (index % 2 ? -1 : 1) *
      (Math.min(length * 0.16, 52) + Math.floor(index / 2) * 30) *
      (e.sourceNodeId < e.targetNodeId ? 1 : -1)
    const c = { x: (a.x + b.x) / 2 - (dy * bend) / length, y: (a.y + b.y) / 2 + (dx * bend) / length }
    function port(p: Point) {
      const x = c.x - p.x,
        y = c.y - p.y
      const cut = Math.min(0.6, (y > Math.abs(x) * 0.85 ? 47 : 25) / (Math.hypot(x, y) || 1))
      return p.x + cut * x + ' ' + (p.y + cut * y)
    }
    return [{ e, type: kind(e), d: 'M' + port(a) + ' Q' + c.x + ' ' + c.y + ' ' + port(b) }]
  })
}

// One incoming beat, then one beat per shortest hop. Only real directed
// prerequisites may emit a signal. Keep the ambient preview under four seconds.
export function signals(nodes: Node[], edges: Edge[], active?: number) {
  const start = new Map<number, number>(),
    land = new Map<number, number>()
  const index = indexGraph(nodes, edges, [])
  if (active == null || !index.byId.has(active)) return { start, land }
  const parts = partitionGraph(index)
  const prior = ripple(index, parts, active, 'before')
  const next = ripple(index, parts, active, 'after')
  if (prior.issue || next.issue) return { start, land }
  const lead = prior.layers[1]?.length ? 1 : 0
  for (const e of edges) {
    if (!isPrior(e)) continue
    if (e.targetNodeId === active) {
      start.set(e.id, 0)
      land.set(active, 1)
    } else {
      const hop = next.depth.get(e.targetNodeId)
      if (!hop || hop > 3 || !arrival(next, e.sourceNodeId, e.targetNodeId, hop)) continue
      start.set(e.id, lead + hop - 1)
      land.set(e.targetNodeId, lead + hop)
    }
  }
  return { start, land }
}
