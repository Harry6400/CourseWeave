import { type Node, type Edge, isPrior, kind } from './topology'
export type Point = { x: number; y: number }
export const card = { w: 152, h: 56 }
export const smallCard = { w: 84, h: 46 }
export const portraitCard = { w: 116, h: 52 }
const step = { x: 222, y: 94 }

function neighbor(map: Map<number, number[]>, u: number, v: number) {
  if (!map.has(u)) map.set(u, [])
  map.get(u)!.push(v)
}

/** Stable longest-path layers followed by four barycentric ordering passes. No force simulation. */
export function layout(nodes: Node[], edges: Edge[], vertical = false, box = vertical ? smallCard : card) {
  const incoming = new Map<number, number[]>(),
    outgoing = new Map<number, number[]>()
  const order = new Map(nodes.map((n, i) => [n.id, i]))
  const strong = edges.filter((e) => isPrior(e) || kind(e) === 'CONTAINS')
  for (const e of strong.length ? strong : edges) {
    let u = e.sourceNodeId,
      v = e.targetNodeId
    if (!order.has(u) || !order.has(v)) continue
    if (!strong.length && order.get(u)! > order.get(v)!) [u, v] = [v, u]
    neighbor(incoming, v, u)
    neighbor(outgoing, u, v)
  }
  const rank = new Map<number, number>(),
    waiting = new Map<number, number>(),
    queue: number[] = []
  const singles: number[] = []
  for (const { id } of nodes) {
    rank.set(id, 0)
    if (!incoming.has(id) && !outgoing.has(id)) singles.push(id)
    else if (!incoming.has(id)) queue.push(id)
    else waiting.set(id, incoming.get(id)!.length)
  }
  for (let i = 0; i < queue.length; i++) {
    const u = queue[i]
    for (const v of outgoing.get(u) ?? []) {
      rank.set(v, Math.max(rank.get(v)!, rank.get(u)! + 1))
      waiting.set(v, waiting.get(v)! - 1)
      if (!waiting.get(v)) queue.push(v)
    }
  }
  const isolated = new Set(singles)
  const layers: number[][] = []
  for (const { id } of nodes) {
    if (isolated.has(id)) continue
    const column = rank.get(id)!
    if (!layers[column]) layers[column] = []
    layers[column].push(id)
  }
  const row = new Map<number, number>()
  function remember(layer: number[]) {
    layer.forEach((v, i) => row.set(v, i - (layer.length - 1) / 2))
  }
  layers.forEach(remember)
  for (let pass = 0; pass < 4; pass++) {
    const adjacent = pass % 2 ? outgoing : incoming
    for (const layer of pass % 2 ? [...layers].reverse() : layers) {
      if (!layer) continue
      const mean = new Map<number, number>()
      for (const id of layer) {
        const peers = adjacent.get(id)
        mean.set(
          id,
          peers?.length ? peers.reduce((sum, n) => sum + (row.get(n) ?? 0), 0) / peers.length : row.get(id)!,
        )
      }
      layer.sort((a, b) => mean.get(a)! - mean.get(b)!)
      remember(layer)
    }
  }
  const points = new Map<number, Point>()
  const rows = Math.max(0, ...layers.map((l) => l?.length ?? 0))
  layers.forEach((layer, x) =>
    layer.forEach((id) => points.set(id, { x: x * step.x, y: (row.get(id)! + (rows - 1) / 2) * step.y })),
  )
  const cols = layers.length || Math.ceil(Math.sqrt(singles.length))
  singles.forEach((id, i) =>
    points.set(id, { x: (i % cols) * step.x, y: (rows + Math.floor(i / cols)) * step.y }),
  )
  if (vertical) {
    const dx = box.w + (box.w === smallCard.w ? 10 : 16)
    const dy = box.h + (box.w === smallCard.w ? 48 : 36)
    for (const [id, p] of points) points.set(id, { x: (p.y / step.y) * dx, y: (p.x / step.x) * dy })
  }
  return points
}

/**
 * A small neighbourhood has a stable central concept. Start at the top and
 * place connected neighbours consecutively on a rectangular perimeter.
 * A lattice keeps names legible even when there are many siblings.
 */
export function neighbourhoodLayout(nodes: Node[], edges: Edge[], focus: number, box = card) {
  const n = nodes.length - 1
  const pool = new Set(nodes.map((node) => node.id))
  if (!pool.delete(focus) || n < 3 || n > 12) return null
  const adjacent = new Map<number, number[]>()
  for (const e of edges) {
    const a = e.sourceNodeId,
      b = e.targetNodeId
    if (!pool.has(a) || !pool.has(b)) continue
    neighbor(adjacent, a, b)
    neighbor(adjacent, b, a)
  }
  const ordered: number[] = []
  while (pool.size) {
    const last = ordered.at(-1)
    const near = last == null ? [] : (adjacent.get(last) ?? []).filter((id) => pool.has(id))
    const next = (near.length ? near : [...pool]).sort(
      (a, b) => (adjacent.get(b)?.length ?? 0) - (adjacent.get(a)?.length ?? 0) || a - b,
    )[0]
    ordered.push(next)
    pool.delete(next)
  }
  const cols = n > 10 ? 4 : 3
  const rows = n > 8 ? 4 : 3
  const slots: Point[] = []
  const dx = box.w + (box.w < 100 ? 16 : 36)
  const dy = box.h + (box.w < 100 ? 48 : 54)
  for (let x = 0; x < cols; x++) slots.push({ x, y: 0 })
  for (let y = 1; y < rows; y++) slots.push({ x: cols - 1, y })
  for (let x = cols - 2; x >= 0; x--) slots.push({ x, y: rows - 1 })
  for (let y = rows - 2; y > 0; y--) slots.push({ x: 0, y })
  const points = new Map([[focus, { x: 0, y: 0 }]])
  ordered.forEach((id, i) => {
    const p = slots[(1 + Math.round((i * slots.length) / n)) % slots.length]
    points.set(id, { x: (p.x - (cols - 1) / 2) * dx, y: (p.y - (rows - 1) / 2) * dy })
  })
  return points
}

export function bounds(points: Map<number, Point>, box = card) {
  const values = [...points.values()]
  if (!values.length) return { x: 0, y: 0, width: 1, height: 1 }
  const xs = values.map((p) => p.x),
    ys = values.map((p) => p.y)
  const x = Math.min(...xs),
    y = Math.min(...ys)
  return {
    x: x - box.w / 2,
    y: y - box.h / 2,
    width: Math.max(...xs) - x + box.w,
    height: Math.max(...ys) - y + box.h,
  }
}

export function wire(a: Point, b: Point, bend = 0, vertical = false, box = vertical ? smallCard : card) {
  const dx = b.x - a.x,
    dy = b.y - a.y
  const h = Math.sign(dx) || 1,
    v = Math.sign(dy) || 1
  // Give diagonal and straight links different ports so arrowheads stay distinct.
  const verticalPort = Math.abs(dy) > box.h + 12 && (vertical || Math.abs(dx) <= box.w + 12)
  if (verticalPort || (!vertical && Math.abs(dx) <= box.w + 12)) {
    const port = Math.sign(dx) * Math.min(box.w * 0.25, Math.abs(dx) / 5)
    const x1 = a.x + port,
      x2 = b.x - port
    const y1 = a.y + (v * box.h) / 2,
      y2 = b.y - v * (box.h / 2 + 3)
    const half = (y2 - y1) * 0.52
    const bypass = Math.abs(dy) > step.y * 1.5 && Math.abs(dx) < box.w / 2
    const curve = bend + (bypass ? box.w * 0.88 : 0)
    return `M${x1} ${y1} C${x1 + curve} ${y1 + half} ${x2 + curve} ${y2 - half} ${x2} ${y2}`
  }
  const port = Math.sign(dy) * Math.min(box.h * 0.24, Math.abs(dy) / 8)
  const y1 = a.y + port,
    y2 = b.y - port
  const x1 = a.x + (h * box.w) / 2,
    x2 = b.x - h * (box.w / 2 + 3)
  const half = (x2 - x1) * 0.52
  const lift = Math.abs(dx) > 1.75 * box.w && Math.abs(dy) < box.h ? 60 : 0
  const curve = bend - lift
  return `M${x1} ${y1} C${x1 + half} ${y1 + curve} ${x2 - half} ${y2 + curve} ${x2} ${y2}`
}
