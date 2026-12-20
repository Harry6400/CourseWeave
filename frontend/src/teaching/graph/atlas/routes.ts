import { captionSize, unitSize } from './topicLabels'
import type { Point } from '../layout'
import { kind, type Index } from '../topology'
import type { meshLayout } from './mesh'

type Mesh = ReturnType<typeof meshLayout>
type Link = Mesh['links'][number]

// A nested topic belongs to its immediate parent, even if the two share a unit icon.
export function parentLinks(index: Index, mesh: Mesh) {
  const hubs = new Map(mesh.hubs.filter(h => h.unit.type === '单元').map(h => [h.unit.id, h]))
  return mesh.nodes.flatMap(child => {
    const parent = child.node.parentId ?? index.incident.get(child.id)?.find(e =>
      kind(e) === 'CONTAINS' && e.targetNodeId === child.id,
    )?.sourceNodeId
    if (parent == null || parent === child.id) return []
    const from = mesh.points.get(parent) ?? hubs.get(parent)
    return from ? [{ id: child.id, parent, group: child.group, d: route(from, child, 0.08).d }] : []
  })
}

/** The SVG stroke and the animated signal use the same quadratic, including during drags. */
export function route(a: Point, b: Point, bend: number) {
  const dx = b.x - a.x, dy = b.y - a.y
  const span = Math.hypot(dx, dy)
  const k = Math.min(1, 280 / (span || 1)) * bend
  const c = { x: (a.x + b.x) / 2 + dy * k, y: (a.y + b.y) / 2 - dx * k }
  const pair = (p: Point) => p.x.toFixed(1) + ' ' + p.y.toFixed(1)
  return { a, b, c, span, d: 'M' + pair(a) + 'Q' + pair(c) + ' ' + pair(b) }
}
export type Route = ReturnType<typeof route>
export function at({ a, b, c }: Route, t: number): Point {
  const u = 1 - t
  return {
    x: u * u * a.x + 2 * u * t * c.x + t * t * b.x,
    y: u * u * a.y + 2 * u * t * c.y + t * t * b.y,
  }
}

type Obstacle = Point & { id: number; radius: number; halfWidth: number; baseline: number; lines: number }
function obstacle(point: Point, id: number, title: string, radius: number, baseline: number): Obstacle {
  const caption = captionSize(title)
  return { x: point.x, y: point.y, id, radius, baseline, lines: caption.height, halfWidth: caption.width / 2 + 3 }
}

// Choose the least obstructed quadratic, prioritising dots over labels. Solve once per graph version.
function bendFor({ a, b, inside, id, prior }: Link, obstacles: Obstacle[]) {
  const side = (id % 2 ? 1 : -1) * (prior ? 1 : -1)
  const base = inside ? 0.1 : 0.06
  const near = obstacles.filter(h => h.id !== a.id && h.id !== b.id &&
    h.x >= Math.min(a.x, b.x) - 155 && h.x <= Math.max(a.x, b.x) + 155 &&
    h.y >= Math.min(a.y, b.y) - 155 && h.y <= Math.max(a.y, b.y) + 85,
  )
  let best = base * side, score = Infinity
  for (const bend of [best, -best, side * 0.24, -side * 0.24, side * 0.42, -side * 0.42]) {
    const curve = route(a, b, bend)
    const steps = Math.min(80, Math.max(6, Math.ceil(curve.span / 13)))
    let cost = Math.abs(bend)
    for (let i = 1; i < steps && cost < score; i++) {
      const p = at(curve, i / steps)
      for (const h of near) {
        const dx = Math.abs(p.x - h.x), dy = p.y - h.y
        if (dx > h.halfWidth) continue
        if (dx * dx + dy * dy < h.radius ** 2) cost += 4
        if (dy >= h.baseline && dy <= h.baseline + h.lines + 6) cost++
      }
    }
    if (cost < score) { best = bend; score = cost }
    if (score < 1) break
  }
  return best
}
export function routeBends({ links, hubs, nodes }: Mesh) {
  const obstacles = [
    ...nodes.map(p => obstacle(p, p.id, p.node.nodeName, 16, 15)),
    ...hubs.filter(h => h.unit.type === '单元').map(h => {
      const box = unitSize(h.unit.label)
      return { x: h.x, y: h.y, id: h.unit.id, radius: 0, halfWidth: box.width / 2 + 5,
        baseline: -box.height / 2 - 3, lines: box.height }
    }),
  ]
  const bends = new Map<number, number>()
  const occupied = new Map<string, number>()
  for (const edge of links.slice(0, 900)) {
    const { a, b } = edge
    const sign = a.id < b.id ? 1 : -1
    const key = Math.min(a.id, b.id) + '/' + Math.max(a.id, b.id)
    const other = occupied.get(key)
    const bend = other != null ? -sign * other : bendFor(edge, obstacles)
    occupied.set(key, bend * sign)
    bends.set(edge.id, bend)
  }
  return bends
}
