import { constellation } from './constellation'
import { isPrior, kind, type Index, type Node } from '../topology'
import type { Point } from '../layout'
import type { Partition, Unit } from './units'

export type Vertex = Point & {
  id: number
  group: number
  node: Node
  radius: number
  seed: number
}
type Hub = Point & { unit: Unit; degree: number; size: number; labelWidth: number }
const clamp = (n: number, min: number, max: number) => Math.max(min, Math.min(n, max))
const sq = (n: number) => n * n
const distance = (a: Point, b: Point) => Math.hypot(a.x - b.x, a.y - b.y)
const phase = 2.39996323
const wiggle = (i: number) => Math.sin((i + 1) * 30.73)

/** Place highly connected units nearby while keeping a stable, collision-free scaffold. */
function pack(parts: Partition, width: number, height: number, previous?: Map<number, number>) {
  // Opening the layer player takes space below the map. Rank slots on a reference
  // canvas so the controls cannot swap entire units while the teacher is reading.
  const grid = constellation(parts, width, clamp(width / 1.7, 396, 560))
  const rowHeight = width < 490 ? 172 : grid.slotWidth >= 156 ? 112 : 126
  const stageHeight = Math.max(height, grid.rows * rowHeight)
  const centers = grid.grid.map(({ x, y }, i) => ({
    x: clamp(x + wiggle(i) * Math.min(38, grid.slotWidth * 0.2), 66, width - 66),
    y: clamp(y + Math.cos(i * 4.25) * Math.min(38, grid.height / 11), 58, grid.height - 60),
  }))
  const n = centers.length
  const order = centers.map((_, i) => i)
  const groupIndex = new Map(parts.units.map((u, i) => [u.id, i]))
  const weights = Array.from({ length: n }, () => new Float64Array(n))
  for (const b of parts.bridges) {
    const i = groupIndex.get(b.source)!,
      j = groupIndex.get(b.target)!
    const weight = Math.sqrt(b.prior * 2 + b.count)
    weights[i][j] += weight
    weights[j][i] += weight
  }
  // Fixed pass count. Swap only when the weighted length of incident edges decreases.
  // Keep the same unit in the same slot when the teacher expands the map or adds a topic.
  const slots = parts.units.map(u => previous?.get(u.id))
  if (previous?.size === n && slots.every((slot): slot is number => slot != null)) {
    order.splice(0, n, ...slots)
  } else if (width > 480)
    for (let round = 0; round < 4; round++) {
      for (let i = 0; i < n; i++)
        for (let j = i + 1; j < n; j++) {
          let gain = 0
          for (let k = 0; k < n; k++)
            if (k !== i && k !== j && weights[i][k] !== weights[j][k]) {
              gain +=
                (weights[i][k] - weights[j][k]) *
                (distance(centers[order[i]], centers[order[k]]) - distance(centers[order[j]], centers[order[k]]))
            }
          if (gain > 1) [order[i], order[j]] = [order[j], order[i]]
        }
    }
  const hubs: Hub[] = parts.units.map((unit, i) => {
    const degree = weights[i].reduce((a, b) => a + b, 0)
    const labelWidth = Math.min(
      grid.slotWidth - 8,
      Math.max(
        54,
        Array.from(unit.label).reduce((sum, c) => sum + (c.charCodeAt(0) > 255 ? 13 : 7), 10),
      ),
    )
    const center = centers[order[i]]
    const y = clamp((center.y * stageHeight) / grid.height, 54, stageHeight - 62)
    return { x: center.x, y, unit, degree, size: clamp(13 + Math.sqrt(degree) * 1.55, 14, 23), labelWidth }
  })
  for (let pass = 0; pass < 16; pass++)
    for (let i = 0; i < n; i++)
      for (let j = 0; j < i; j++) {
        const a = hubs[i],
          b = hubs[j]
        const minX = Math.max((a.labelWidth + b.labelWidth) / 2 + 12, 119)
        const dx = (a.x - b.x) / minX,
          dy = (a.y - b.y) / 110
        const r = Math.hypot(dx, dy) || 1
        if (r >= 1) continue
        const shift = ((1 - r) * 0.52) / r
        for (const h of [a, b]) {
          const side = a === h ? 1 : -1
          h.x = clamp(h.x + side * dx * shift * minX, 64, width - 64)
          h.y = clamp(h.y + side * dy * shift * 110, 54, stageHeight - 62)
        }
      }
  return { hubs, height: stageHeight, slotWidth: grid.slotWidth, slots: new Map(hubs.map((h, i) => [h.unit.id, order[i]])) }
}

function clearLabel(p: Vertex, h: Hub) {
  const dx = p.x - h.x,
    dy = p.y - h.y
  const r = Math.hypot(dx, dy) || 0.01
  const free = h.size + p.radius + 10
  if (r < free) {
    p.x += (dx * (free - r)) / r
    p.y += (dy * (free - r)) / r
  }
  const labelY = h.y + h.size + 12
  const xMargin = h.labelWidth / 2 + 9 - Math.abs(p.x - h.x)
  const yMargin = 17 - Math.abs(p.y - labelY)
  if (xMargin <= 0 || yMargin <= 0) return
  if (xMargin < yMargin) p.x += Math.sign(p.x - h.x || 1) * xMargin
  else p.y += Math.sign(p.y - labelY || 1) * yMargin
}

/** Bounded damped springs for real topic edges. Only positions are computed here. */
export function meshLayout(index: Index, parts: Partition, width: number, height: number, focus?: number,
  previous?: Map<number, number>) {
  const { hubs, height: stageHeight, slotWidth, slots } = pack(parts, width, height, previous)
  const anchors = new Map(hubs.map((h) => [h.unit.id, h]))
  const maxVisible = index.nodes.length <= 300 ? 300 : Math.max(8, Math.floor(300 / hubs.length))
  const points = new Map<number, Vertex>()
  const degree = (node: Node) =>
    (index.before.get(node.id)?.length ?? 0) + (index.after.get(node.id)?.length ?? 0)
  const reach = clamp(slotWidth * 0.48, 54, 122)
  const omitted = new Map<number, number>()
  hubs.forEach(({ unit, x, y }, g) => {
    const members = unit.members.filter((n) => unit.type !== '单元' || n.id !== unit.id)
    const visible =
      members.length > maxVisible
        ? [...members].sort((a, b) => degree(b) - degree(a) || a.id - b.id).slice(0, maxVisible)
        : members
    if (members.length > maxVisible) {
      omitted.set(unit.id, members.length - maxVisible)
      const chosen = members.find((n) => n.id === focus)
      if (chosen && !visible.includes(chosen)) visible[visible.length - 1] = chosen
    }
    visible.forEach((node, i) => {
      const t = phase * (i + g * 1.4)
      const r = reach * (0.56 + ((i + 1) / visible.length) * 0.52)
      points.set(node.id, {
        id: node.id,
        group: unit.id,
        node,
        seed: t,
        radius: clamp(2.1 + Math.sqrt(degree(node)) * 1.34, 2.8, 8.5),
        x: x + Math.cos(t) * r,
        y: y + Math.sin(t) * r,
      })
    })
  })
  const nodes = [...points.values()]
  const links = index.edges.flatMap((e) => {
    const a = points.get(e.sourceNodeId),
      b = points.get(e.targetNodeId)
    if (!a || !b || a === b || kind(e) === 'CONTAINS') return []
    return [{ a, b, id: e.id, prior: isPrior(e), inside: a.group === b.group }]
  })
  const velocities = nodes.map(() => ({ x: 0, y: 0 }))
  const velocity = new Map(nodes.map((n, i) => [n.id, velocities[i]]))
  const springs = links.length <= 950 ? links : links.filter((l) => l.prior).slice(0, 950)
  for (let pass = 0; pass < 36; pass++) {
    const heat = 1 - pass / 36
    for (const { a, b, inside } of springs) {
      const d = distance(a, b) || 1
      const k = (inside ? (0.009 * (d - 52)) / d : 0.0032 * Math.min(1, 180 / d)) * heat
      const vx = (b.x - a.x) * k,
        vy = (b.y - a.y) * k
      const u = velocity.get(a.id)!,
        v = velocity.get(b.id)!
      u.x += vx
      u.y += vy
      v.x -= vx
      v.y -= vy
    }
    for (let i = 0; i < nodes.length; i++) {
      const p = nodes[i],
        vel = velocities[i],
        h = anchors.get(p.group)!
      const t = distance(p, h) || 1
      const pull = ((t - reach * (0.74 + 0.2 * Math.sin(p.seed))) * 0.065) / t
      vel.x = 0.64 * vel.x + (h.x - p.x) * pull
      vel.y = 0.64 * vel.y + (h.y - p.y) * pull
      p.x += vel.x * heat
      p.y += vel.y * heat
    }
    for (let i = 0; i < nodes.length; i++) {
      const a = nodes[i]
      for (let j = 0; j < i; j++) {
        const b = nodes[j]
        const dx = a.x - b.x,
          dy = a.y - b.y
        if (Math.abs(dx) > 45 || Math.abs(dy) > 45) continue
        const d = Math.sqrt(sq(dx) + sq(dy)) || 0.01
        const ideal = Math.max(24, Math.min(36, reach * 0.53))
        if (d >= ideal) continue
        const f = ((ideal - d) * 0.49) / d
        a.x += f * dx
        a.y += f * dy
        b.x -= f * dx
        b.y -= f * dy
      }
    }
    // Resolve constraints only after the last pair has displaced both ends.
    for (const a of nodes) {
      for (const h of hubs) clearLabel(a, h)
      a.x = clamp(a.x, 13, width - 13)
      a.y = clamp(a.y, 12, stageHeight - 13)
    }
  }
  return { hubs, nodes, points, links, omitted, height: stageHeight, slotWidth, slots }
}
